package com.erick.pcmc2

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Estado de la pantalla Limpieza. Vive fuera de la pantalla: al cambiar de sección no se pierde ni se vuelve a analizar. */
class CleanState(private val scope: CoroutineScope) {
    val cats = allCategories()
    val items = mutableStateMapOf<String, List<CItem>>()
    val notes = mutableStateMapOf<String, String>()
    val selected = mutableStateMapOf<String, Boolean>().also { m -> cats.forEach { m[it.id] = it.defaultOn } }
    var scanning by mutableStateOf(false)
    var scanLabel by mutableStateOf("")
    var cleaning by mutableStateOf(false)
    var progress by mutableStateOf(0f)
    var status by mutableStateOf("")
    var scanned by mutableStateOf(false)
    var confirm by mutableStateOf(false)
    var warnings by mutableStateOf<List<Category>>(emptyList())
    var result by mutableStateOf<List<String>?>(null)
    val log = mutableStateListOf<String>()       // «Registro en vivo»
    var sortIdx by mutableStateOf(0)             // 0 = tamaño, 1 = nombre
    var asc by mutableStateOf(false)
    var viewCat by mutableStateOf<Category?>(null)   // «Ver lista» de una categoría
    @Volatile var cancel = false
    private var job: Job? = null
    fun say(t: String) { log += t; while (log.size > 400) log.removeAt(0) }
    fun sorted(): List<Category> {
        return when {
            sortIdx == 0 && asc -> cats.sortedBy { size(it) }
            sortIdx == 0 -> cats.sortedByDescending { size(it) }          // estable: sin analizar queda en el orden de siempre
            asc -> cats.sortedBy { it.name.lowercase() }
            else -> cats.sortedByDescending { it.name.lowercase() }
        }
    }
    fun recommended() { cats.forEach { selected[it.id] = it.defaultOn } }
    fun none() { cats.forEach { selected[it.id] = false } }

    fun size(c: Category) = items[c.id]?.sumOf { it.size } ?: 0L
    val totalSelected get() = cats.filter { selected[it.id] == true }.sumOf { size(it) }
    val countSelected get() = cats.filter { selected[it.id] == true }.sumOf { items[it.id]?.size ?: 0 }

    fun scan() {
        if (scanning || cleaning) return
        scanning = true; scanned = false; cancel = false; items.clear(); notes.clear(); status = ""; log.clear(); say("Analizando tu PC... (solo se lee, no se borra nada)")
        job = scope.launch(Dispatchers.IO) {
            val seen = HashSet<String>()
            val procs = runningProcesses()
            for ((n, c) in cats.withIndex()) {
                if (cancel) break
                scanLabel = "Analizando: ${c.name}"
                progress = n / cats.size.toFloat()
                val r = try { c.scan(seen, procs) { cancel } } catch (e: Exception) { c.note = "No se pudo leer: ${e.message}"; emptyList() }
                items[c.id] = r
                if (c.note.isNotEmpty()) notes[c.id] = c.note
                say("${c.name}: ${if (r.isEmpty()) "nada que limpiar" else "${fmtSize(r.sumOf { it.size })} en ${fmtNum(r.size)} elementos"}")
            }
            withContext(Dispatchers.Main) { scanning = false; scanned = !cancel; progress = 0f; status = if (cancel) "Análisis cancelado" else "Análisis listo. Elige qué limpiar."; say(status) }
        }
    }

    fun rows(): List<ConfirmRow> {
        val out = ArrayList<ConfirmRow>()
        for (c in cats) {
            if (selected[c.id] != true) continue
            val its = items[c.id] ?: continue
            if (its.isEmpty()) continue
            out += ConfirmRow("${c.name}  (${fmtNum(its.size)})", its.sumOf { it.size }, group = true)
            for (i in its.sortedByDescending { it.size }) out += ConfirmRow(i.label, i.size)
        }
        return out
    }

    fun askConfirm() {
        warnings = cats.filter { selected[it.id] == true && it.warning.isNotEmpty() && (items[it.id]?.isNotEmpty() == true) }
        confirm = true
    }

    fun clean(restorePoint: Boolean) {
        confirm = false; cleaning = true; cancel = false; result = null; log.clear(); say("Limpiando... (solo lo que confirmaste)")
        job = scope.launch(Dispatchers.IO) {
            val chosen = cats.filter { selected[it.id] == true && items[it.id]?.isNotEmpty() == true }
            val log = ArrayList<String>()
            var freed = 0L; var deletedCount = 0; var skippedCount = 0
            val totalFiles = chosen.sumOf { items[it.id]!!.size }.coerceAtLeast(1)
            var base = 0
            if (restorePoint) {
                status = "Creando punto de restauración..."
                val o = powershell("Enable-ComputerRestore -Drive \$env:SystemDrive -ErrorAction SilentlyContinue; Checkpoint-Computer -Description 'PC Master Cleaner - antes de limpiar' -RestorePointType MODIFY_SETTINGS -ErrorAction Stop", 180)
                log += if (o.ok) "Punto de restauración creado." else "No se pudo crear el punto de restauración (necesita administrador; Windows solo permite uno cada 24 h): ${o.lastLine()}"
            }
            for (c in chosen) {
                if (cancel) { log += "Cancelado por el usuario"; break }
                status = "Limpiando: ${c.name}"; say(status)
                val its = items[c.id]!!
                val r = c.clean(its, { log += it }, { done, _ -> progress = (base + done) / totalFiles.toFloat() }, { cancel })
                base += its.size
                freed += r.freed; deletedCount += r.deleted.size; skippedCount += r.skipped.size
                log += "${c.name}: liberado ${fmtSize(r.freed)} · borrados ${fmtNum(r.deleted.size)} · saltados ${fmtNum(r.skipped.size)}"; say(log.last())
                r.skipped.take(15).forEach { log += "    saltado: ${it.first}  →  ${it.second}" }
                if (r.skipped.size > 15) log += "    ... y ${fmtNum(r.skipped.size - 15)} más saltados"
                r.notes.forEach { log += it }
            }
            log.add(0, "Total liberado: ${fmtSize(freed)} (${fmtNum(deletedCount)} elementos; ${fmtNum(skippedCount)} saltados por estar en uso o protegidos)")
            val logName = Logs.save("limpieza", log)
            History.add("Limpieza", freed, deletedCount, "", logName, skippedCount)
            say(log[0])
            withContext(Dispatchers.Main) {
                cleaning = false; progress = 0f; status = "Listo: liberado ${fmtSize(freed)}"; result = log
                items.clear(); scanned = false
            }
        }
    }
}

@Composable
fun CleanPage(s: CleanState, admin: Boolean, restorePointOn: Boolean, onLeftovers: () -> Unit) {
    val p = LocalPalette.current
    val busy = s.scanning || s.cleaning
    Column(Modifier.fillMaxSize()) {
        // tarjeta de arriba: total encontrado y botones grandes
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.card).padding(horizontal = 22.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("Tamaño total encontrado (estimación)", 12, p.muted)
                T(if (s.scanned) fmtSize(s.totalSelected) else if (s.scanning) "Analizando..." else if (s.cleaning) "Limpiando..." else "Presiona «Analizar»", 30, p.text, bold = true, modifier = Modifier.padding(vertical = 2.dp))
                T("Libre ahora en C: ${fmtSize(freeBytes(SYSDRIVE))}", 12, p.muted)
            }
            if (busy) Btn("Cancelar", Kind.Ghost, modifier = Modifier.width(150.dp).height(52.dp)) { s.cancel = true }
            else {
                Btn("Analizar", Kind.Primary, modifier = Modifier.width(190.dp).height(52.dp)) { s.scan() }
                Spacer(Modifier.width(14.dp))
                Btn("Limpiar", Kind.Green, enabled = s.scanned && s.totalSelected + s.countSelected > 0, modifier = Modifier.width(190.dp).height(52.dp)) { s.askConfirm() }
            }
        }
        if (!admin) {
            Spacer(Modifier.height(8.dp))
            Notice("Sin permisos de administrador algunas categorías (Prefetch, Windows Update, logs) se saltan. Puedes reiniciar como administrador en Configuración.", warn = true)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.weight(1f).fillMaxWidth()) {
            // ---- categorías
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    T("Categorías", 16, p.text, bold = true, modifier = Modifier.weight(1f))
                    SmallBtn("Recomendadas", enabled = !s.cleaning) { s.recommended() }
                    Spacer(Modifier.width(8.dp))
                    SmallBtn("Ninguna", enabled = !s.cleaning) { s.none() }
                    Spacer(Modifier.width(10.dp))
                    SortBar(listOf("Tamaño", "Nombre"), s.sortIdx, s.asc, { s.sortIdx = it }, { s.asc = it })
                }
                val ordered = s.sorted()
                ListBox(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    item {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(p.card).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(32.dp))
                            Column(Modifier.weight(1f)) {
                                T("Restos de programas desinstalados", 15, p.text, bold = true)
                                T("Carpetas de AppData de programas que ya no están instalados. Tú eliges cuáles borrar.", 12, p.muted, maxLines = 2)
                            }
                            Spacer(Modifier.width(10.dp))
                            SmallBtn("Buscar restos", enabled = !busy) { onLeftovers() }
                        }
                    }
                    items(ordered.size) { i ->
                        val c = ordered[i]
                        val its = s.items[c.id]
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(p.card)
                                .clickable(enabled = !s.cleaning) { s.selected[c.id] = s.selected[c.id] != true }.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Check(s.selected[c.id] == true, enabled = !s.cleaning) { s.selected[c.id] = it }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                T(c.name, 15, p.text, bold = true, maxLines = 1)
                                T(c.desc, 12, p.muted, maxLines = 2)
                                s.notes[c.id]?.let { T(it, 12, p.yellow) }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                T(if (its == null) "—" else if (its.isEmpty()) "vacío" else fmtSize(its.sumOf { it.size }), 14, if (its.isNullOrEmpty()) p.muted else p.accent, bold = true)
                                Spacer(Modifier.height(6.dp))
                                SmallBtn("Ver lista") { s.viewCat = c }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
            // ---- panel de la derecha: estado, progreso y registro en vivo
            Column(Modifier.width(380.dp).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(p.card).padding(18.dp)) {
                T(if (s.scanning) "Analizando..." else if (s.cleaning) "Limpiando..." else "Listo", 17, p.text, bold = true)
                Spacer(Modifier.height(10.dp))
                Bar(if (busy) s.progress.coerceAtLeast(0.03f) else 0.04f, Modifier.fillMaxWidth(), p.green)
                if (busy) T(if (s.scanning) s.scanLabel else s.status, 12, p.muted, modifier = Modifier.padding(top = 6.dp), maxLines = 1)
                T("Registro en vivo", 12, p.muted, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                val ls = rememberLazyListState()
                LaunchedEffect(s.log.size) { if (s.log.isNotEmpty()) ls.scrollToItem(s.log.size - 1) }
                Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(p.bg).padding(10.dp)) {
                    val lines = if (s.log.isEmpty()) listOf("Bienvenido. Presiona «Analizar» para ver cuánto espacio puedes recuperar.", "Nada se borra hasta que revises la lista y presiones «Limpiar».").map { tr(it) } else s.log.toList()
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), state = ls) { items(lines.size) { i -> T(lines[i], 11, p.text, mono = true, modifier = Modifier.padding(vertical = 1.dp)) } }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { Btn("Ver registros guardados", Kind.Ghost) { openFolder(Logs.dir().path) } }
            }
        }
    }

    if (s.confirm) {
        val rows = remember(s.confirm) { s.rows() }
        ConfirmDeleteDialog(
            "¿Borrar esto?", rows, s.totalSelected, s.countSelected,
            warning = s.warnings.joinToString("\n\n") { "• ${it.name}: ${it.warning}" },
            extra = if (restorePointOn) "Antes de borrar se intentará crear un punto de restauración." else "",
            onConfirm = { s.clean(restorePointOn) }, onCancel = { s.confirm = false },
        )
    }
    s.viewCat?.let { c ->
        val its = s.items[c.id]
        Modal({ s.viewCat = null }, 820.dp) {
            T(c.name, 20, p.text, bold = true)
            T(if (its == null) "Primero presiona «Analizar»: la lista aparece después del análisis." else if (its.isEmpty()) "No se encontró nada para limpiar en esta categoría." else "${fmtNum(its.size)} elementos · ${fmtSize(its.sumOf { it.size })}. Nada se borra desde aquí.", 13, p.muted, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
            Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(p.bg)) {
                val sorted = remember(its) { its?.sortedByDescending { it.size } ?: emptyList() }
                ListBox(Modifier.fillMaxSize().padding(8.dp)) {
                    items(sorted.size) { i ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            T(sorted[i].label, 12, p.muted, mono = true, maxLines = 1, modifier = Modifier.weight(1f))
                            T(fmtSize(sorted[i].size), 12, p.text, modifier = Modifier.padding(start = 10.dp))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) { Btn("Cerrar") { s.viewCat = null } }
        }
    }
    s.result?.let { InfoDialog("Resultado de la limpieza", it) { s.result = null } }
}
