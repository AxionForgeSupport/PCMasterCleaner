package com.erick.pcmc2

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ------------------------------------------------------------------------------------------ RESTAURACIÓN
class RestorePoint(val seq: Int, val date: String, val desc: String)

/** Puntos de restauración de Windows: verlos, crear uno ahora y borrar los viejos (el más reciente siempre se conserva). */
class RestoreState(private val scope: CoroutineScope) {
    val points = mutableStateListOf<RestorePoint>()
    var sel by mutableStateOf<Int?>(null)
    var loading by mutableStateOf(false)
    var loaded by mutableStateOf(false)
    var working by mutableStateOf(false)
    var info by mutableStateOf("")
    var confirm by mutableStateOf(false)
    var result by mutableStateOf<List<String>?>(null)

    fun load() {
        if (loading) return
        loading = true; points.clear(); sel = null
        scope.launch(Dispatchers.IO) {
            val o = powershell("\$ErrorActionPreference='Stop'; try { Get-ComputerRestorePoint | ForEach-Object { \"\$(\$_.SequenceNumber)|\$([Management.ManagementDateTimeConverter]::ToDateTime(\$_.CreationTime).ToString('dd/MM/yyyy HH:mm'))|\$(\$_.Description)\" } } catch { 'ERR|' + \$_.Exception.Message }", 60)
            val prot = powershell("if (@(Get-CimInstance Win32_ShadowStorage -ErrorAction SilentlyContinue).Count -gt 0) { 'si' } else { 'no' }", 30).text.contains("si")
            val list = o.text.lines().map { it.trim() }.filter { it.count { c -> c == '|' } >= 2 && !it.startsWith("ERR|") }.mapNotNull { l -> val x = l.split("|", limit = 3); x[0].toIntOrNull()?.let { RestorePoint(it, x[1], x[2]) } }.sortedByDescending { it.seq }
            val err = o.text.lines().firstOrNull { it.startsWith("ERR|") }
            withContext(Dispatchers.Main) {
                points.addAll(list); loading = false; loaded = true
                info = if (err != null && list.isEmpty()) "No se pudieron leer los puntos: ${err.removePrefix("ERR|")} (abre la app como administrador)." else
                    "${list.size} ${if (list.size == 1) "punto" else "puntos"} de restauración · Protección del sistema en C: ${if (prot || list.isNotEmpty()) "activada" else "desactivada o no se pudo leer"}"
            }
        }
    }

    fun create() {
        if (working) return
        working = true
        scope.launch(Dispatchers.IO) {
            val o = powershell("Enable-ComputerRestore -Drive \$env:SystemDrive -ErrorAction SilentlyContinue; Checkpoint-Computer -Description 'PC Master Cleaner - manual' -RestorePointType MODIFY_SETTINGS -ErrorAction Stop", 240)
            val log = listOf(if (o.ok) "Punto de restauración creado." else "No se pudo crear (necesita administrador; Windows solo permite uno cada 24 horas): ${o.lastLine()}")
            History.add("Restauración", 0, if (o.ok) 1 else 0, "punto creado a mano", Logs.save("restauracion", log))
            withContext(Dispatchers.Main) { working = false; result = log; loaded = false; loading = false; load() }
        }
    }

    fun delete(pt: RestorePoint) {
        confirm = false; working = true
        scope.launch(Dispatchers.IO) {
            val o = powershell("Add-Type -TypeDefinition 'using System.Runtime.InteropServices; public class SRP { [DllImport(\"srclient.dll\")] public static extern int SRRemoveRestorePoint(int n); }'; [SRP]::SRRemoveRestorePoint(${pt.seq})", 90)
            val ok = o.text.trim().lines().lastOrNull()?.trim() == "0"
            val log = listOf(if (ok) "Punto ${pt.seq} borrado (${pt.date} · ${pt.desc})." else "No se pudo borrar el punto ${pt.seq}: ${o.lastLine()} (necesita administrador).")
            History.add("Restauración", 0, if (ok) 1 else 0, "punto borrado", Logs.save("restauracion", log), if (ok) 0 else 1)
            withContext(Dispatchers.Main) { working = false; result = log; loading = false; load() }
        }
    }
}

@Composable
fun RestorePage(s: RestoreState, admin: Boolean) {
    val p = LocalPalette.current
    LaunchedEffect(Unit) { if (!s.loaded) s.load() }
    val sel = s.points.firstOrNull { it.seq == s.sel }
    val newest = s.points.firstOrNull()?.seq
    Column(Modifier.fillMaxSize()) {
        PageTitle("Restauración", "Antes de cada limpieza se crea un punto de restauración: si algo sale mal, puedes regresar la PC a como estaba. Aquí ves y administras esos puntos.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Btn(if (s.working) "Trabajando..." else "Crear punto ahora", Kind.Green, enabled = !s.working, modifier = Modifier.height(40.dp)) { s.create() }
            Spacer(Modifier.width(8.dp))
            Btn("Borrar seleccionado", Kind.Danger, enabled = sel != null && sel.seq != newest && !s.working, modifier = Modifier.height(40.dp)) { s.confirm = true }
            Spacer(Modifier.width(8.dp))
            Btn("Actualizar", Kind.Ghost, enabled = !s.loading, modifier = Modifier.height(40.dp)) { s.load() }
            Spacer(Modifier.weight(1f))
            Btn("Abrir «Restaurar sistema» de Windows", Kind.Ghost, modifier = Modifier.height(40.dp)) { try { ProcessBuilder("rstrui.exe").start() } catch (_: Exception) {} }
        }
        T(if (s.loading) "Leyendo..." else s.info, 11, p.muted, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
        if (!admin) Notice("Sin permisos de administrador Windows no deja leer, crear ni borrar puntos de restauración. Reinicia como administrador en Configuración.", warn = true, modifier = Modifier.padding(bottom = 8.dp))
        TableBox(Modifier.weight(1f).fillMaxWidth()) {
            THead("N°" to Modifier.width(70.dp), "Fecha" to Modifier.width(170.dp), "Descripción" to Modifier.weight(1f))
            Spacer(Modifier.height(4.dp))
            ListBox(Modifier.weight(1f).fillMaxWidth()) {
                items(s.points.size) { i ->
                    val pt = s.points[i]
                    TRow(s.sel == pt.seq, { s.sel = pt.seq }) {
                        Cell("${pt.seq}", Modifier.width(70.dp)); Cell(pt.date, Modifier.width(170.dp)); Cell(pt.desc + if (pt.seq == newest) "   (más reciente, se conserva)" else "", Modifier.weight(1f))
                    }
                }
            }
        }
        T("El punto más reciente siempre se conserva y no se puede borrar desde aquí.", 11, p.muted, modifier = Modifier.padding(top = 8.dp))
    }
    if (s.confirm && sel != null) ConfirmDeleteDialog("¿Borrar este punto de restauración?", listOf(ConfirmRow("N° ${sel.seq} · ${sel.date} · ${sel.desc}", 0)), 0, 1,
        extra = "No se puede deshacer. El punto más reciente no se toca.", confirmText = "Sí, borrar", onConfirm = { s.delete(sel) }, onCancel = { s.confirm = false })
    s.result?.let { InfoDialog("Resultado", it) { s.result = null } }
}

// ------------------------------------------------------------------------------------------ HISTORIAL
@Composable
fun HistoryPage() {
    val p = LocalPalette.current
    var refresh by remember { mutableStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    var sel by remember { mutableStateOf<Int?>(null) }
    var shown by remember { mutableStateOf("") }
    val all = remember(refresh) { History.all() }
    Column(Modifier.fillMaxSize()) {
        PageTitle("Historial", "Cada limpieza queda anotada: cuándo fue, qué se borró y cuánto espacio se liberó.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Btn("Ver registro de esta limpieza", Kind.Primary, enabled = sel != null, modifier = Modifier.height(40.dp)) {
                val e = sel?.let { all.getOrNull(it) }
                shown = Logs.read(e?.log ?: "") ?: "Esta operación no guardó un registro detallado."
            }
            Spacer(Modifier.width(8.dp))
            Btn("Carpeta de registros", Kind.Ghost, modifier = Modifier.height(40.dp)) { openFolder(Logs.dir().path) }
            Spacer(Modifier.width(8.dp))
            Btn("Borrar historial...", Kind.Ghost, enabled = all.isNotEmpty(), modifier = Modifier.height(40.dp)) { confirm = true }
            Spacer(Modifier.weight(1f))
            T((if (I18n.isEn) "Total freed with " else "Total liberado con ") + "$APP_NAME: ${fmtSize(all.sumOf { it.freed })}", 13, p.green, bold = true)
        }
        Spacer(Modifier.height(10.dp))
        TableBox(Modifier.weight(1.3f).fillMaxWidth()) {
            THead("Fecha" to Modifier.weight(1.3f), "Tipo" to Modifier.weight(1.2f), "Liberado" to Modifier.weight(0.9f), "Borrados" to Modifier.weight(0.8f), "Saltados" to Modifier.weight(0.8f))
            Spacer(Modifier.height(4.dp))
            ListBox(Modifier.weight(1f).fillMaxWidth()) {
                items(all.size) { i ->
                    val e = all[i]
                    TRow(sel == i, { sel = i; shown = "" }) {
                        Cell(e.date, Modifier.weight(1.3f)); Cell(e.section, Modifier.weight(1.2f)); Cell(fmtSize(e.freed), Modifier.weight(0.9f), p.accent, bold = true)
                        Cell(fmtNum(e.count), Modifier.weight(0.8f), p.green); Cell(fmtNum(e.skipped), Modifier.weight(0.8f), p.yellow)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.card).padding(14.dp)) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                T(shown.ifEmpty { "Elige una fila y presiona «Ver registro de esta limpieza»." }, 11, if (shown.isEmpty()) p.muted else p.text, mono = shown.isNotEmpty())
            }
        }
    }
    if (confirm) {
        val size = File(dataDir(), "historial.tsv").length()
        ConfirmDeleteDialog("¿Borrar el historial?", listOf(ConfirmRow("historial.tsv (${all.size} operaciones)", size)), size, 1,
            extra = "Es solo el registro de esta app; no afecta a tus archivos. Los registros guardados se quedan en su carpeta.", onConfirm = { History.clear(); confirm = false; refresh++; sel = null }, onCancel = { confirm = false })
    }
}
