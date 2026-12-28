package com.erick.pcmc2

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ------------------------------------------------------------------------------------------ APPS INSTALADAS
data class AppInfo(val name: String, val version: String, val publisher: String, val size: Long, val uninstall: String, val location: String, val installed: String = "")
data class WinApp(val name: String, val full: String, val version: String, val size: Long, val publisher: String = "", val installed: Long = 0, val system: Boolean = false) {
    /** «B9ECED6F.ArmouryCrate» -> «Armoury Crate» */
    val pretty: String get() = name.substringAfter('.').replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), " ").ifBlank { name }
}

/** SOLO LECTURA de la lista de programas instalados (la que Windows muestra en «Aplicaciones instaladas»). */
fun readInstalledPrograms(): Pair<List<AppInfo>, String> {
    val a = powershell("\$keys='HKLM:\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\*','HKLM:\\SOFTWARE\\WOW6432Node\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\*','HKCU:\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\*'; " +
        "Get-ItemProperty \$keys -ErrorAction SilentlyContinue | Where-Object { \$_.DisplayName -and \$_.SystemComponent -ne 1 -and -not \$_.ParentKeyName } | " +
        "ForEach-Object { (@(\$_.DisplayName,\$_.DisplayVersion,\$_.Publisher,\$_.EstimatedSize,\$_.UninstallString,\$_.InstallLocation,\$_.InstallDate) -join [char]1) }", 90)
    val list = a.text.lines().mapNotNull { l ->
        val x = l.split('\u0001'); if (x.size < 6 || x[0].isBlank()) null
        else AppInfo(x[0].trim(), x[1], x[2], (x[3].toLongOrNull() ?: 0L) * 1024, x[4], x[5], x.getOrElse(6) { "" }.trim().let { d -> if (d.length == 8 && d.all { it.isDigit() }) "${d.substring(6)}/${d.substring(4, 6)}/${d.substring(0, 4)}" else "" })
    }.distinctBy { it.name.lowercase() + it.version }.sortedByDescending { it.size }
    return list to a.lastLine()
}

/** Apps de la Tienda. Las de «Sistema» (firmadas por Windows pero que se pueden quitar) piden confirmación extra. */
fun readStoreApps(withSizes: Boolean): List<WinApp> {
    val size = if (withSizes) "try { if (\$_.InstallLocation) { \$s=(Get-ChildItem -LiteralPath \$_.InstallLocation -Recurse -File -ErrorAction SilentlyContinue | Measure-Object Length -Sum).Sum } } catch {};" else ""
    val w = powershell("Get-AppxPackage | Where-Object { -not \$_.NonRemovable -and -not \$_.IsFramework } | " +
        "ForEach-Object { \$s=0; $size \$pub=''; try { \$pub=(Get-AppxPackageManifest -Package \$_.PackageFullName).Package.Properties.PublisherDisplayName } catch {}; if (-not \$pub -or \$pub -like 'ms-resource*') { \$pub=((\$_.Publisher -split ',')[0] -replace '^CN=','') }; " +
        "\$d=0; try { \$d=([DateTimeOffset](Get-Item -LiteralPath \$_.InstallLocation).CreationTime).ToUnixTimeMilliseconds() } catch {}; " +
        "(@(\$_.Name,\$_.PackageFullName,\$_.Version,\$s,\$pub,\$d,\$_.SignatureKind) -join [char]1) }", 400)
    return w.text.lines().mapNotNull { l -> val x = l.split('\u0001'); if (x.size < 7) null else WinApp(x[0], x[1], x[2], x[3].toLongOrNull() ?: 0L, x[4], x[5].toLongOrNull() ?: 0L, x[6].equals("System", true)) }.sortedByDescending { it.size }
}

class AppsState(private val scope: CoroutineScope) {
    val apps = mutableStateListOf<AppInfo>()
    val checked = mutableStateMapOf<String, Boolean>()
    var query by mutableStateOf("")
    var sortIdx by mutableStateOf(0)       // 0 tamaño, 1 nombre, 2 fecha, 3 editor, 4 versión
    var asc by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var loaded by mutableStateOf(false)
    var sizing by mutableStateOf(false)
    var message by mutableStateOf("")
    var confirm by mutableStateOf(false)
    var result by mutableStateOf<List<String>?>(null)
    fun key(a: AppInfo) = a.name + "|" + a.version

    // ---- Apps de Windows (Tienda)
    val winApps = mutableStateListOf<WinApp>()
    val checkedWin = mutableStateMapOf<String, Boolean>()
    var wQuery by mutableStateOf("")
    var wSortIdx by mutableStateOf(0)      // 0 nombre, 1 tamaño, 2 editor, 3 fecha
    var wAsc by mutableStateOf(true)
    var wLoading by mutableStateOf(false)
    var wLoaded by mutableStateOf(false)
    var confirmWin by mutableStateOf(false)
    var wResult by mutableStateOf<List<String>?>(null)

    val selectedApps get() = apps.filter { checked[key(it)] == true }
    val selectedWin get() = winApps.filter { checkedWin[it.full] == true }

    fun shown(): List<AppInfo> {
        val q = query.trim().lowercase()
        val l = apps.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.publisher.lowercase().contains(q) }
        fun date(a: AppInfo) = a.installed.split("/").reversed().joinToString("")
        val sorted = when (sortIdx) { 0 -> l.sortedBy { it.size }; 1 -> l.sortedBy { it.name.lowercase() }; 2 -> l.sortedBy { date(it) }; 3 -> l.sortedBy { it.publisher.lowercase() }; else -> l.sortedBy { it.version } }
        return if (asc) sorted else sorted.reversed()
    }
    fun shownWin(): List<WinApp> {
        val q = wQuery.trim().lowercase()
        val l = winApps.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.publisher.lowercase().contains(q) }
        val sorted = when (wSortIdx) { 0 -> l.sortedBy { it.pretty.lowercase() }; 1 -> l.sortedBy { it.size }; 2 -> l.sortedBy { it.publisher.lowercase() }; else -> l.sortedBy { it.installed } }
        return if (wAsc) sorted else sorted.reversed()
    }

    /** SOLO LECTURA: lee la lista de programas instalados; no escribe nada en el registro. */
    fun load() {
        if (loading) return
        loading = true; apps.clear(); checked.clear(); message = ""
        scope.launch(Dispatchers.IO) {
            val (list, err) = readInstalledPrograms()
            withContext(Dispatchers.Main) {
                apps.addAll(list); loading = false; loaded = true
                if (list.isEmpty()) message = "No se pudo leer la lista de programas: $err"
            }
            // los que no traen tamaño: se miden en su carpeta de instalación
            val pend = list.filter { it.size == 0L && it.location.isNotBlank() && File(it.location).isDirectory && !Safety.isReparse(it.location) }
            if (pend.isNotEmpty()) {
                withContext(Dispatchers.Main) { sizing = true }
                for (a in pend) {
                    val sz = treeSize(a.location).first
                    withContext(Dispatchers.Main) { val i = apps.indexOfFirst { it.name == a.name && it.version == a.version }; if (i >= 0) apps[i] = apps[i].copy(size = sz) }
                }
                withContext(Dispatchers.Main) { sizing = false }
            }
        }
    }

    fun loadWin() {
        if (wLoading) return
        wLoading = true; winApps.clear(); checkedWin.clear()
        scope.launch(Dispatchers.IO) {
            val wl = readStoreApps(withSizes = true)
            withContext(Dispatchers.Main) { winApps.addAll(wl); wLoading = false; wLoaded = true }
        }
    }

    /** Abre, uno tras otro, el desinstalador PROPIO de cada programa (con sus pasos normales de Windows). Esta app no toca el registro. */
    fun uninstallSelected() {
        confirm = false
        val chosen = selectedApps
        scope.launch(Dispatchers.IO) {
            val log = ArrayList<String>()
            for (a in chosen) {
                try {
                    val pr = ProcessBuilder("cmd", "/c", a.uninstall).start()
                    log += "Desinstalador abierto: ${a.name}"
                    pr.waitFor()
                } catch (e: Exception) { log += "No se pudo abrir el desinstalador de ${a.name}: ${e.message}" }
            }
            History.add("Apps", chosen.sumOf { it.size }, chosen.size, "desinstaladores abiertos", Logs.save("apps", log))
            withContext(Dispatchers.Main) { result = log; checked.clear(); loading = false; load() }
        }
    }

    fun removeWin() {
        confirmWin = false; wLoading = true
        val chosen = selectedWin
        scope.launch(Dispatchers.IO) {
            val log = ArrayList<String>(); var freed = 0L; var ok = 0
            for (w in chosen) {
                val o = powershell("Remove-AppxPackage -Package ${psq(w.full)} -ErrorAction Stop", 180)
                if (o.ok) { ok++; freed += w.size; log += "Quitada: ${w.name}" } else log += "No se pudo quitar ${w.name}: ${o.lastLine()}"
            }
            History.add("Apps de Windows", freed, ok, "", Logs.save("apps_de_windows", log), chosen.size - ok)
            withContext(Dispatchers.Main) { wLoading = false; wResult = log; winApps.removeAll { w -> log.any { it == "Quitada: ${w.name}" } }; checkedWin.clear() }
        }
    }
}

@Composable
fun AppsPage(s: AppsState, onLeftovers: () -> Unit) {
    val p = LocalPalette.current
    androidx.compose.runtime.LaunchedEffect(Unit) { if (!s.loaded) s.load() }
    val list = s.shown()
    Column(Modifier.fillMaxSize()) {
        PageTitle("Apps", "Programas instalados. Ordénalos con «Ordenar por» (nombre, fecha, tamaño, editor o versión). Marca con la casilla uno o varios programas y desinstálalos todos a la vez. Cada desinstalador se abre con sus pasos normales de Windows.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(s.query, { s.query = it }, "Buscar programa...", Modifier.width(280.dp))
            Spacer(Modifier.width(14.dp))
            SortBar(listOf("Tamaño", "Nombre", "Fecha", "Editor", "Versión"), s.sortIdx, s.asc, { s.sortIdx = it }, { s.asc = it })
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Btn(if (s.selectedApps.size == list.size && list.isNotEmpty()) "Quitar selección" else "Seleccionar todo", Kind.Ghost, modifier = Modifier.height(40.dp)) {
                if (s.selectedApps.size == list.size) s.checked.clear() else list.forEach { s.checked[s.key(it)] = true }
            }
            Spacer(Modifier.width(8.dp))
            Btn(if (s.loading) "Leyendo..." else "Actualizar", Kind.Ghost, enabled = !s.loading, modifier = Modifier.height(40.dp)) { s.load() }
            Spacer(Modifier.width(8.dp))
            Btn("Buscar residuos", Kind.Ghost, modifier = Modifier.height(40.dp)) { onLeftovers() }
            Spacer(Modifier.weight(1f))
            Btn("Desinstalar", Kind.Danger, enabled = s.selectedApps.isNotEmpty() && !s.loading, modifier = Modifier.width(140.dp).height(40.dp)) { s.confirm = true }
        }
        T("${s.apps.size} programas" + if (s.sizing) " · calculando tamaños..." else "", 11, p.muted, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { Glyph("\uE82F", 13, p.yellow); T("Marca las apps que quieras quitar y toca «Desinstalar».", 12, p.text, modifier = Modifier.padding(start = 8.dp)) }
        if (s.message.isNotEmpty()) Notice(s.message, warn = true, modifier = Modifier.padding(bottom = 8.dp))
        TableBox(Modifier.weight(1f).fillMaxWidth()) {
            THead("Programa   (marca la casilla para elegir)" to Modifier.weight(1.6f), "Tamaño" to Modifier.width(100.dp), "Editor" to Modifier.weight(1f), "Versión" to Modifier.width(120.dp), "Instalado" to Modifier.width(100.dp))
            Spacer(Modifier.height(4.dp))
            ListBox(Modifier.weight(1f).fillMaxWidth()) {
                items(list.size) { i ->
                    val a = list[i]
                    TRow(s.checked[s.key(a)] == true, { s.checked[s.key(a)] = s.checked[s.key(a)] != true }) {
                        Check(s.checked[s.key(a)] == true) { s.checked[s.key(a)] = it }
                        Spacer(Modifier.width(10.dp))
                        Cell(a.name, Modifier.weight(1.6f).padding(end = 6.dp))
                        Cell(if (a.size > 0) fmtSize(a.size) else "—", Modifier.width(100.dp), p.text, right = true)
                        Cell(a.publisher, Modifier.weight(1f).padding(start = 12.dp))
                        Cell(a.version, Modifier.width(120.dp))
                        Cell(a.installed.ifEmpty { "—" }, Modifier.width(100.dp), p.muted)
                    }
                }
            }
        }
    }
    if (s.confirm) {
        val rows = remember(s.confirm) { s.selectedApps.map { ConfirmRow("${it.name} ${it.version}", it.size) } }
        ConfirmDeleteDialog("¿Desinstalar estos programas?", rows, s.selectedApps.sumOf { it.size }, rows.size,
            extra = "Se abrirá el desinstalador del propio programa, uno tras otro; tú terminas ahí cada proceso. Esta app no modifica el registro de Windows.",
            confirmText = "Abrir desinstaladores", onConfirm = { s.uninstallSelected() }, onCancel = { s.confirm = false })
    }
    s.result?.let { InfoDialog("Resultado", it) { s.result = null } }
}

@Composable
fun WinAppsPage(s: AppsState) {
    val p = LocalPalette.current
    androidx.compose.runtime.LaunchedEffect(Unit) { if (!s.wLoaded) s.loadWin() }
    val list = s.shownWin()
    var extra by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        PageTitle("Apps de Windows", "Aplicaciones de la Microsoft Store instaladas para tu usuario. Las apps importantes del sistema no aparecen aquí. Marca con la casilla una o varias apps y desinstálalas todas a la vez. Si desinstalas una, la puedes volver a instalar desde la Microsoft Store.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(s.wQuery, { s.wQuery = it }, "Buscar app...", Modifier.width(280.dp))
            Spacer(Modifier.width(14.dp))
            SortBar(listOf("Nombre", "Tamaño", "Editor", "Fecha"), s.wSortIdx, s.wAsc, { s.wSortIdx = it }, { s.wAsc = it })
            Spacer(Modifier.weight(1f))
            Btn(if (s.selectedWin.size == list.size && list.isNotEmpty()) "Quitar selección" else "Seleccionar todo", Kind.Ghost, modifier = Modifier.height(40.dp)) {
                if (s.selectedWin.size == list.size) s.checkedWin.clear() else list.forEach { s.checkedWin[it.full] = true }
            }
            Spacer(Modifier.width(8.dp))
            Btn(if (s.wLoading) "Leyendo..." else "Actualizar", Kind.Ghost, enabled = !s.wLoading, modifier = Modifier.height(40.dp)) { s.loadWin() }
        }
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            T("${s.winApps.size} apps", 11, p.muted, modifier = Modifier.weight(1f))
            Btn("Desinstalar marcadas", Kind.Danger, enabled = s.selectedWin.isNotEmpty() && !s.wLoading, modifier = Modifier.height(36.dp)) { extra = s.selectedWin.any { it.system }; s.confirmWin = true }
        }
        TableBox(Modifier.weight(1f).fillMaxWidth()) {
            THead("App   (marca la casilla para elegir)" to Modifier.weight(1.3f), "Editor" to Modifier.weight(1f), "Versión" to Modifier.width(110.dp), "Tamaño" to Modifier.width(90.dp), "Tipo" to Modifier.width(70.dp), "Instalado" to Modifier.width(100.dp))
            Spacer(Modifier.height(4.dp))
            ListBox(Modifier.weight(1f).fillMaxWidth()) {
                items(list.size) { i ->
                    val w = list[i]; val col = if (w.system) p.yellow else p.text
                    TRow(s.checkedWin[w.full] == true, { s.checkedWin[w.full] = s.checkedWin[w.full] != true }) {
                        Check(s.checkedWin[w.full] == true) { s.checkedWin[w.full] = it }
                        Spacer(Modifier.width(10.dp))
                        Cell(w.pretty, Modifier.weight(1.3f).padding(end = 6.dp), col)
                        Cell(w.publisher, Modifier.weight(1f), col)
                        Cell(w.version, Modifier.width(110.dp), col)
                        Cell(if (w.size > 0) fmtSize(w.size) else "—", Modifier.width(90.dp), col, right = true)
                        Cell(if (w.system) "Sistema" else "App", Modifier.width(70.dp).padding(start = 10.dp), col)
                        Cell(fmtDate(w.installed), Modifier.width(100.dp), if (w.system) p.yellow else p.muted)
                    }
                }
            }
        }
        T("Las marcadas como «Sistema» son de Windows: piden una confirmación extra antes de desinstalarlas.", 11, p.muted, modifier = Modifier.padding(top = 8.dp))
    }
    if (s.confirmWin) {
        val rows = remember(s.confirmWin) { s.selectedWin.map { ConfirmRow(it.name + " " + it.version + if (it.system) "   [SISTEMA]" else "", it.size) } }
        ConfirmDeleteDialog("¿Quitar estas apps de Windows?", rows, s.selectedWin.sumOf { it.size }, rows.size,
            warning = if (extra) "Entre las marcadas hay apps de «Sistema» (de Windows). Quitarlas puede quitar funciones de Windows, aunque se pueden reinstalar desde la Microsoft Store." else "",
            extra = "Se usa el comando oficial Remove-AppxPackage. Puedes volver a instalarlas desde la Tienda.",
            confirmText = "Sí, quitar", onConfirm = { s.removeWin() }, onCancel = { s.confirmWin = false })
    }
    s.wResult?.let { InfoDialog("Resultado", it) { s.wResult = null } }
}
