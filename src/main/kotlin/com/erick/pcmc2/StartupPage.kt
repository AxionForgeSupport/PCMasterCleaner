package com.erick.pcmc2

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Un elemento que arranca con Windows. kind: FILE (acceso en la carpeta Inicio), TASK (tarea al iniciar sesión), RUN (clave «Run» del registro: solo se muestra). */
class StartItem(
    val name: String, val command: String, val origin: String, val kind: String, val enabled: Boolean, val impact: String, val desc: String,
    val file: String = "", val stored: String = "", val taskPath: String = "", val taskName: String = "",
) {
    val key get() = when (kind) { "FILE" -> file; "TASK" -> "task:$taskPath$taskName"; else -> "run:$origin:$name" }
}

class StartupState(private val scope: CoroutineScope) {
    val items = mutableStateListOf<StartItem>()
    val picked = mutableStateMapOf<String, Boolean>()
    var loading by mutableStateOf(false)
    var loaded by mutableStateOf(false)
    var message by mutableStateOf("")
    var result by mutableStateOf<List<String>?>(null)
    val selected get() = items.filter { picked[it.key] == true }

    private val offDir get() = File(dataDir(), "inicio-desactivados").also { it.mkdirs() }
    private val offIndex get() = File(offDir, "indice.tsv")
    private fun readOff(): List<Pair<String, String>> = try { if (!offIndex.exists()) emptyList() else offIndex.readLines().mapNotNull { l -> l.split("\t").takeIf { it.size == 2 }?.let { it[0] to it[1] } } } catch (_: Exception) { emptyList() }
    private fun writeOff(l: List<Pair<String, String>>) { try { offIndex.writeText(l.joinToString("\n") { it.first + "\t" + it.second }) } catch (_: Exception) {} }

    private fun impactOf(size: Long) = if (size >= 100L * 1024 * 1024) "Alto" else if (size >= 20L * 1024 * 1024) "Medio" else "Bajo"
    private fun descOf(d: String, co: String) = if (d.isBlank()) "Programa que se abre solo al iniciar Windows." else if (co.isBlank()) d.trim() else "${d.trim()} (${co.trim()})"

    fun load() {
        if (loading) return
        loading = true; items.clear(); picked.clear(); message = ""
        scope.launch(Dispatchers.IO) {
            val list = ArrayList<StartItem>()
            val ps = "\$ErrorActionPreference='SilentlyContinue'; \$sh=New-Object -ComObject WScript.Shell; \$sep=[char]1; " +
                "function info(\$c){ \$exe=\$c; if(\$c -match '^\\s*\"([^\"]+)\"'){\$exe=\$matches[1]} elseif(\$c -match '^\\s*(.+?\\.(exe|lnk|bat|cmd))'){\$exe=\$matches[1]}; \$exe=[Environment]::ExpandEnvironmentVariables(\$exe); " +
                "if(\$exe -like '*.lnk' -and (Test-Path -LiteralPath \$exe)){ \$t=\$sh.CreateShortcut(\$exe).TargetPath; if(\$t){\$exe=\$t} }; \$sz=0;\$d='';\$co=''; " +
                "if(\$exe -and (Test-Path -LiteralPath \$exe -PathType Leaf)){ \$i=Get-Item -LiteralPath \$exe; \$sz=\$i.Length; \$d=\$i.VersionInfo.FileDescription; \$co=\$i.VersionInfo.CompanyName }; \"\$sz\$sep\$d\$sep\$co\" }; " +
                "foreach(\$e in @(@('user',\"\$env:APPDATA\\Microsoft\\Windows\\Start Menu\\Programs\\Startup\"),@('all',\"\$env:ProgramData\\Microsoft\\Windows\\Start Menu\\Programs\\StartUp\"))){ Get-ChildItem -LiteralPath \$e[1] -File -Force | Where-Object { \$_.Name -ne 'desktop.ini' } | ForEach-Object { 'F'+\$sep+\$_.BaseName+\$sep+\$_.FullName+\$sep+\$e[0]+\$sep+(info \$_.FullName) } }; " +
                "Get-CimInstance Win32_StartupCommand | Where-Object { \$_.Location -notlike '*Startup*' } | ForEach-Object { 'R'+\$sep+\$_.Name+\$sep+\$_.Command+\$sep+\$_.Location+\$sep+(info \$_.Command) }; " +
                "foreach(\$h in 'HKCU','HKLM'){ foreach(\$sub in 'Run','Run32','StartupFolder'){ \$k=\"\$h`:\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Explorer\\StartupApproved\\\$sub\"; if(Test-Path \$k){ \$pp=Get-ItemProperty \$k; \$pp.PSObject.Properties | Where-Object { \$_.Name -notlike 'PS*' } | ForEach-Object { 'A'+\$sep+\$h+\$sep+\$sub+\$sep+\$_.Name+\$sep+(\$(if((\$_.Value[0] % 2) -eq 0){'1'}else{'0'})) } } } }; " +
                "Get-ScheduledTask | Where-Object { \$_.TaskPath -notlike '\\Microsoft\\*' -and (\$_.Triggers | Where-Object { \$_.CimClass.CimClassName -match 'LogonTrigger|BootTrigger' }) } | ForEach-Object { \$act=(\$_.Actions | Select-Object -First 1); \$cmd=(\$act.Execute+' '+\$act.Arguments).Trim(); 'T'+\$sep+\$_.TaskName+\$sep+\$_.TaskPath+\$sep+\$cmd+\$sep+\$_.State+\$sep+(info \$act.Execute) }"
            val o = powershell(ps, 120)
            val approved = HashMap<String, Boolean>()
            val recs = o.text.lines().map { it.split('\u0001') }
            for (x in recs) if (x[0] == "A" && x.size >= 5) approved["${x[1]}:${x[2]}:${x[3].lowercase()}"] = x[4] == "1"
            fun inf(x: List<String>, at: Int): Triple<Long, String, String> = Triple(x.getOrNull(at)?.toLongOrNull() ?: 0L, x.getOrNull(at + 1) ?: "", x.getOrNull(at + 2) ?: "")
            for (x in recs) when (x[0]) {
                "F" -> if (x.size >= 7) {
                    val (sz, d, co) = inf(x, 4); val h = if (x[3] == "user") "HKCU" else "HKLM"
                    val en = approved["$h:StartupFolder:${File(x[2]).name.lowercase()}"] ?: true
                    list += StartItem(x[1], x[2], if (x[3] == "user") "Carpeta Inicio (tu usuario)" else "Carpeta Inicio (todos)", "FILE", en, impactOf(sz), descOf(d, co), file = x[2])
                }
                "R" -> if (x.size >= 7) {
                    val (sz, d, co) = inf(x, 4); val user = x[3].startsWith("HKU", true) || x[3].startsWith("HKCU", true); val h = if (user) "HKCU" else "HKLM"
                    val en = approved["$h:Run:${x[1].lowercase()}"] ?: approved["$h:Run32:${x[1].lowercase()}"] ?: true
                    list += StartItem(x[1], x[2], if (user) "Registro (solo tu usuario)" else "Registro (todos los usuarios)", "RUN", en, impactOf(sz), descOf(d, co))
                }
                "T" -> if (x.size >= 8) {
                    val (sz, d, co) = inf(x, 5)
                    list += StartItem(x[1], x[3], "Tarea al iniciar sesión", "TASK", !x[4].equals("Disabled", true), impactOf(sz), descOf(d, co), taskPath = x[2], taskName = x[1])
                }
            }
            // accesos que esta app desactivó antes (están guardados aparte y se pueden volver a activar)
            for ((orig, stored) in readOff()) if (File(stored).isFile) list += StartItem(File(orig).nameWithoutExtension, orig, if (orig.contains("ProgramData", true)) "Carpeta Inicio (todos)" else "Carpeta Inicio (tu usuario)", "FILE", false, "Bajo", "Acceso desactivado por esta app.", file = orig, stored = stored)
            val vistos = HashSet<String>(); list.retainAll { vistos.add(it.kind + "|" + it.name.lowercase() + "|" + it.origin) }
            val order = mapOf("Alto" to 0, "Medio" to 1, "Bajo" to 2)
            list.sortWith(compareBy({ order[it.impact] ?: 3 }, { it.name.lowercase() }))
            withContext(Dispatchers.Main) { items.addAll(list); loading = false; loaded = true }
        }
    }

    fun setEnabled(on: Boolean) {
        val chosen = selected.filter { it.enabled != on }
        if (chosen.isEmpty()) { message = if (selected.isEmpty()) "Marca primero un programa de la lista." else if (on) "Esos ya están activos." else "Esos ya están desactivados."; return }
        message = ""
        scope.launch(Dispatchers.IO) {
            val log = ArrayList<String>(); val idx = readOff().toMutableList()
            for (i in chosen) when (i.kind) {
                "FILE" -> try {
                    if (!on) {
                        val dest = File(offDir, "${System.currentTimeMillis()}_${File(i.file).name}")
                        java.nio.file.Files.move(java.nio.file.Paths.get(i.file), dest.toPath()); idx += i.file to dest.path; log += "Desactivado: ${i.name} (el acceso se guardó aparte; puedes volver a activarlo)"
                    } else {
                        java.nio.file.Files.move(java.nio.file.Paths.get(i.stored), java.nio.file.Paths.get(i.file)); idx.removeAll { it.first == i.file }; log += "Activado: ${i.name}"
                    }
                } catch (e: Exception) { log += "No se pudo ${if (on) "activar" else "desactivar"} ${i.name}: ${e.message}" }
                "TASK" -> {
                    val o = powershell("${if (on) "Enable" else "Disable"}-ScheduledTask -TaskPath ${psq(i.taskPath)} -TaskName ${psq(i.taskName)} -ErrorAction Stop | Out-Null", 60)
                    log += if (o.ok) "${if (on) "Activada" else "Desactivada"}: ${i.name}" else "No se pudo cambiar ${i.name}: ${o.lastLine()} (puede pedir administrador)"
                }
                else -> log += "No se puede cambiar «${i.name}» desde aquí: Windows la guarda en el registro y esta app no escribe en el registro. Cámbiala en el Administrador de tareas → Inicio."
            }
            writeOff(idx)
            History.add("Inicio", 0, chosen.size, "", Logs.save("inicio", log))
            withContext(Dispatchers.Main) { result = log; loading = false; load() }
        }
    }
}

@Composable
fun StartupPage(s: StartupState) {
    val p = LocalPalette.current
    androidx.compose.runtime.LaunchedEffect(Unit) { if (!s.loaded) s.load() }
    Column(Modifier.fillMaxSize()) {
        PageTitle("Inicio", "Programas que se abren solos al encender la PC. Desactivar los que no usas hace que Windows arranque más rápido. No se borra nada: puedes volver a activarlos.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Btn("Activar", Kind.Green, enabled = s.selected.isNotEmpty() && !s.loading, modifier = Modifier.width(120.dp).height(40.dp)) { s.setEnabled(true) }
            Spacer(Modifier.width(8.dp))
            Btn("Desactivar", Kind.Danger, enabled = s.selected.isNotEmpty() && !s.loading, modifier = Modifier.width(130.dp).height(40.dp)) { s.setEnabled(false) }
            Spacer(Modifier.width(8.dp))
            Btn(if (s.loading) "Leyendo..." else "Actualizar", Kind.Ghost, enabled = !s.loading, modifier = Modifier.height(40.dp)) { s.load() }
            Spacer(Modifier.width(8.dp))
            Btn("Administrador de tareas", Kind.Ghost, modifier = Modifier.height(40.dp)) { try { ProcessBuilder("taskmgr.exe", "/0", "/startup").start() } catch (_: Exception) {} }
            T("Impacto: estimación según el programa y su tamaño.", 11, p.muted, modifier = Modifier.padding(start = 14.dp), maxLines = 1)
        }
        if (s.message.isNotEmpty()) Notice(s.message, warn = true, modifier = Modifier.padding(top = 8.dp))
        T("Las entradas «Registro» las guarda Windows en su registro y esta app no lo toca: para cambiarlas usa el Administrador de tareas (pestaña Inicio). Los accesos de la carpeta Inicio y las tareas sí se activan y desactivan aquí.", 11, p.muted, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
        TableBox(Modifier.weight(1f).fillMaxWidth()) {
            THead("Estado" to Modifier.width(110.dp), "Programa" to Modifier.weight(1f), "Impacto" to Modifier.width(80.dp), "Qué hace" to Modifier.weight(1.5f), "Origen" to Modifier.weight(1f))
            Spacer(Modifier.height(4.dp))
            ListBox(Modifier.weight(1f).fillMaxWidth()) {
                items(s.items.size) { i ->
                    val it = s.items.getOrNull(i) ?: return@items
                    val col = if (it.enabled) p.text else p.muted
                    TRow(s.picked[it.key] == true, { s.picked[it.key] = s.picked[it.key] != true }) {
                        Cell(if (it.enabled) "● Activo" else "○ Desactivado", Modifier.width(110.dp), col, size = 12)
                        Cell(it.name, Modifier.weight(1f), col)
                        Cell(it.impact, Modifier.width(80.dp), col)
                        Cell(it.desc, Modifier.weight(1.5f), col)
                        Cell(it.origin, Modifier.weight(1f), col, size = 12)
                    }
                }
            }
        }
    }
    s.result?.let { InfoDialog("Resultado", it) { s.result = null } }
}
