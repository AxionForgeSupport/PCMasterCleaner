package com.erick.pcmc2

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

// ------------------------------------------------------------------------------------------ DISCO
class DiskEntry(val name: String, val path: String, val size: Long, val isDir: Boolean, val files: Int = 0)

/** Manda archivos a la Papelera de Windows (se pueden recuperar). Devuelve los que fallaron. */
fun sendToRecycle(paths: List<String>): List<String> {
    val list = File(dataDir(), "tmp/papelera.txt"); list.parentFile.mkdirs(); list.writeText(paths.joinToString("\n"), Charsets.UTF_8)
    val o = powershell("Add-Type -AssemblyName Microsoft.VisualBasic; Get-Content -LiteralPath ${psq(list.path)} -Encoding UTF8 | ForEach-Object { if (\$_) { try { [Microsoft.VisualBasic.FileIO.FileSystem]::DeleteFile(\$_, 'OnlyErrorDialogs', 'SendToRecycleBin') } catch { Write-Output ('FALLO|' + \$_) } } }", 300)
    list.delete()
    return o.text.lines().filter { it.startsWith("FALLO|") }.map { it.removePrefix("FALLO|") }
}

class DiskState(private val scope: CoroutineScope) {
    var path by mutableStateOf(SYSDRIVE)
    val entries = mutableStateListOf<DiskEntry>()   // carpetas más grandes
    val big = mutableStateListOf<DiskEntry>()       // 100 archivos más grandes
    var tab by mutableStateOf(0)
    var selected by mutableStateOf<String?>(null)
    var scanning by mutableStateOf(false)
    var progress by mutableStateOf(0f)
    var status by mutableStateOf("")
    var confirmDelete by mutableStateOf<DiskEntry?>(null)
    var result by mutableStateOf<List<String>?>(null)
    @Volatile var cancel = false

    fun choose() { scope.launch(Dispatchers.IO) { chooseFolder()?.let { withContext(Dispatchers.Main) { path = it } } } }

    fun scan() {
        if (scanning) return
        val root = path.trim().trim('"')
        if (!File(root).isDirectory) { status = "Esa carpeta no existe."; return }
        scanning = true; cancel = false; entries.clear(); big.clear(); selected = null; progress = 0f; status = ""
        scope.launch(Dispatchers.IO) {
            val top = File(root).listFiles()?.toList() ?: emptyList()
            val files = top.filter { it.isFile }
            val dirs = top.filter { it.isDirectory && !Safety.isReparse(it.path) }
            val topFiles = ArrayList<DiskEntry>()
            var floor = 0L
            fun offer(e: FileEntry) {
                if (e.size <= floor && topFiles.size >= 100) return
                synchronized(topFiles) {
                    topFiles += DiskEntry(File(e.path).name, e.path, e.size, false)
                    topFiles.sortByDescending { it.size }
                    while (topFiles.size > 100) topFiles.removeAt(topFiles.size - 1)
                    if (topFiles.size >= 100) floor = topFiles.last().size
                }
            }
            var loose = 0L
            files.forEach { loose += it.length(); offer(FileEntry(it.path, it.length(), 0)) }
            if (loose > 0) entries.add(DiskEntry("(archivos sueltos aquí)", root, loose, false, files.size))
            val sem = Semaphore(4); var done = 0
            coroutineScope {
                dirs.map { dir ->
                    async {
                        sem.withPermit {
                            if (cancel) return@withPermit
                            status = "Midiendo ${dir.name}..."
                            var total = 0L; var n = 0
                            walkFiles(dir.path, cancelled = { cancel }) { e -> total += e.size; n++; offer(e) }
                            withContext(Dispatchers.Main) {
                                entries.add(DiskEntry(dir.name, dir.path, total, true, n)); entries.sortByDescending { it.size }
                                done++; progress = done / dirs.size.toFloat()
                            }
                        }
                    }
                }.awaitAll()
            }
            withContext(Dispatchers.Main) { synchronized(topFiles) { big.addAll(topFiles) }; scanning = false; status = if (cancel) "Cancelado" else "Listo"; progress = 0f }
        }
    }

    fun delete(e: DiskEntry) {
        confirmDelete = null
        scope.launch(Dispatchers.IO) {
            val failed = if (Safety.isSystem(e.path)) listOf(e.path) else sendToRecycle(listOf(e.path))
            val ok = failed.isEmpty()
            if (ok) History.add("Disco", e.size, 1, "a la Papelera: ${e.name}")
            withContext(Dispatchers.Main) {
                result = listOf(if (ok) "Enviado a la Papelera: ${e.path} (${fmtSize(e.size)}). Puedes recuperarlo desde la Papelera." else "No se pudo borrar: ${e.path}")
                if (ok) { big.remove(e); selected = null }
            }
        }
    }
}

@Composable
fun DiskPage(s: DiskState) {
    val p = LocalPalette.current
    val rows = if (s.tab == 0) s.entries else s.big
    val totalAll = s.entries.sumOf { it.size }.coerceAtLeast(1)
    Column(Modifier.fillMaxSize()) {
        PageTitle("Disco", "Mira qué carpetas y archivos ocupan más espacio. Puedes abrir su ubicación o borrar un archivo que tú elijas (se envía a la Papelera).")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(s.path, { s.path = it }, "C:\\", Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Btn("Elegir...", Kind.Ghost, enabled = !s.scanning, modifier = Modifier.height(40.dp)) { s.choose() }
            Spacer(Modifier.width(10.dp))
            if (s.scanning) Btn("Cancelar", Kind.Ghost, modifier = Modifier.height(40.dp)) { s.cancel = true } else Btn("Analizar disco", Kind.Primary, modifier = Modifier.height(40.dp)) { s.scan() }
        }
        if (s.scanning) { Spacer(Modifier.height(8.dp)); Bar(s.progress.coerceAtLeast(0.02f), Modifier.fillMaxWidth(), p.green); T(s.status, 12, p.muted, modifier = Modifier.padding(top = 4.dp), maxLines = 1) }
        else if (s.status.isNotEmpty()) T(s.status, 12, p.muted, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Seg(listOf("Carpetas más grandes", "100 archivos más grandes"), s.tab, 200.dp, tab = true) { s.tab = it; s.selected = null } }
        Spacer(Modifier.height(8.dp))
        TableBox(Modifier.weight(1f).fillMaxWidth()) {
            if (s.tab == 0) THead("Carpeta" to Modifier.weight(1f), "Tamaño" to Modifier.width(110.dp), "% del total" to Modifier.width(110.dp), "Archivos" to Modifier.width(100.dp))
            else THead("Archivo" to Modifier.weight(1f), "Tamaño" to Modifier.width(110.dp), "Carpeta" to Modifier.weight(1.2f))
            Spacer(Modifier.height(4.dp))
            ListBox(Modifier.weight(1f).fillMaxWidth()) {
                items(rows.size) { i ->
                    val e = rows.getOrNull(i) ?: return@items
                    TRow(s.selected == e.path, { s.selected = e.path }) {
                        if (s.tab == 0) {
                            Cell(e.name, Modifier.weight(1f)); Cell(fmtSize(e.size), Modifier.width(110.dp), p.accent, bold = true)
                            Cell("%.1f %%".format(e.size * 100.0 / totalAll), Modifier.width(110.dp), p.muted); Cell(fmtNum(e.files), Modifier.width(100.dp), p.muted)
                        } else {
                            Cell(e.name, Modifier.weight(1f)); Cell(fmtSize(e.size), Modifier.width(110.dp), p.accent, bold = true)
                            Cell(File(e.path).parent ?: "", Modifier.weight(1.2f), p.muted, size = 12)
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Btn("Abrir ubicación", Kind.Ghost, enabled = s.selected != null) { s.selected?.let { openInExplorer(it) } }
            Spacer(Modifier.width(10.dp))
            val sel = s.big.firstOrNull { it.path == s.selected }
            Btn("Borrar archivo seleccionado", Kind.Danger, enabled = s.tab == 1 && sel != null) { s.confirmDelete = sel }
            T("Los archivos de Windows y de programas instalados no se pueden borrar desde aquí.", 11, p.muted, modifier = Modifier.padding(start = 14.dp), maxLines = 2)
        }
    }
    s.confirmDelete?.let { e ->
        val blocked = Safety.isSystem(e.path)
        ConfirmDeleteDialog("¿Enviar este archivo a la Papelera?", listOf(ConfirmRow(e.path, e.size)), e.size, 1,
            warning = if (blocked) "Es un archivo de Windows o de un programa instalado: no se puede borrar desde aquí." else "",
            extra = "Va a la Papelera de Windows: puedes recuperarlo.", confirmText = "Sí, enviar a la Papelera",
            onConfirm = { if (!blocked) s.delete(e) else s.confirmDelete = null }, onCancel = { s.confirmDelete = null })
    }
    s.result?.let { InfoDialog("Resultado", it) { s.result = null } }
}

// ------------------------------------------------------------------------------------------ PRONÓSTICO
object Forecast {
    private val f = File(dataDir(), "muestras.tsv")
    class Sample(val t: Long, val free: Long, val total: Long)
    fun samples(): List<Sample> = try {
        if (!f.exists()) emptyList() else f.readLines().mapNotNull { l -> val p = l.split("\t"); if (p.size < 3) null else Sample(p[0].toLong(), p[1].toLong(), p[2].toLong()) }
    } catch (_: Exception) { emptyList() }

    /** Guarda el espacio libre de C: como mucho una vez cada 3 horas (o siempre si [force]). */
    fun record(force: Boolean = false) {
        try {
            val last = samples().lastOrNull()
            val t = System.currentTimeMillis()
            if (!force && last != null && t - last.t < 3 * 3600_000) return
            f.appendText("$t\t${freeBytes(SYSDRIVE)}\t${totalBytes(SYSDRIVE)}\n")
        } catch (_: Exception) {}
    }

    /** Bytes por día que crece el uso (regresión lineal). null si no hay datos suficientes. */
    fun growthPerDay(s: List<Sample>): Double? {
        val cut = System.currentTimeMillis() - 90L * 86400_000
        val d = s.filter { it.t >= cut }
        if (d.size < 2 || d.last().t - d.first().t < 12 * 3600_000) return null
        val xs = d.map { (it.t - d.first().t) / 86400_000.0 }; val ys = d.map { (it.total - it.free).toDouble() }
        val mx = xs.average(); val my = ys.average()
        val den = xs.sumOf { (it - mx) * (it - mx) }
        if (den == 0.0) return null
        return xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) } / den
    }
}

@Composable
fun ForecastPage(refresh: Int, onRecord: () -> Unit) {
    val p = LocalPalette.current
    val s = androidx.compose.runtime.remember(refresh) { Forecast.samples() }
    val g = Forecast.growthPerDay(s)
    val free = freeBytes(SYSDRIVE); val total = totalBytes(SYSDRIVE); val used = total - free
    val last = s.lastOrNull()
    val histDays = if (s.size >= 2) ((s.last().t - s.first().t) / 86400_000.0).toInt().coerceAtLeast(1) else 0
    val freePct = if (total > 0) (free * 100 / total).toInt() else 0
    val days = if (g != null && g > 1024.0 * 1024) free / g else null
    val col = when { days == null -> p.green; days < 30 -> p.red; days < 90 -> p.yellow; else -> p.green }
    val fmtT = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm")
    Column(Modifier.fillMaxSize()) {
        PageTitle("Pronóstico del disco", "El programa anota de vez en cuando cuánto espacio libre le queda a tu disco C: y, con ese historial, calcula en cuántos días se llenaría si sigues usándolo igual. Solo se guardan la fecha y el espacio libre: nada personal.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Btn("Actualizar", Kind.Primary, modifier = Modifier.width(150.dp).height(40.dp)) { onRecord() }
            T(if (last != null) "Última lectura: ${fmtT.format(java.util.Date(last.t))}" else "Sin lecturas todavía", 12, p.muted, modifier = Modifier.padding(start = 14.dp))
        }
        Spacer(Modifier.height(12.dp))
        ScrollPage {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.card).padding(22.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 6.dp).size(26.dp).clip(RoundedCornerShape(13.dp)).background(if (g == null) p.muted else col))
                Column(Modifier.padding(start = 16.dp)) {
                    when {
                        g == null -> { T("Reuniendo datos...", 22, p.text, bold = true); T("Necesito medidas de al menos 12 horas de diferencia. Abre la app en días distintos o pulsa «Actualizar» más tarde.", 13, p.muted, modifier = Modifier.padding(top = 4.dp)) }
                        days == null -> { T("Tu disco no se está llenando.", 22, p.green, bold = true); T("El uso crece menos de 1 MB por día.", 13, p.muted, modifier = Modifier.padding(top = 4.dp)) }
                        else -> {
                            T(if (days > 3650) "A este ritmo, tu disco no se llenará en los próximos 10 años." else "A este ritmo, tu disco se llena en unos ${fmtNum(days.toLong())} días.", 22, p.text, bold = true)
                            T("Pierdes unos ${fmtSize(g.toLong())} de espacio libre cada día (calculado con los últimos $histDays días de historial).", 13, p.muted, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile("Libre ahora", fmtSize(free), "$freePct % del disco libre", Modifier.weight(1f), if (freePct < 10) p.red else p.green, dot = if (freePct < 10) p.red else if (freePct < 20) p.yellow else p.green)
                Tile("Usado", fmtSize(used), "de ${fmtSize(total)} en total", Modifier.weight(1f))
                Tile("Ritmo de uso", if (g == null) "—" else (if (g > 0) "-" else "+") + fmtSize(Math.abs(g).toLong()) + "/día", "Espacio libre que pierdes por día", Modifier.weight(1f))
                Tile("Historial", "${s.size} registros", "$histDays días de historial", Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.card).padding(18.dp)) {
                T("Espacio libre en C: con el tiempo", 14, p.text, bold = true)
                Spacer(Modifier.height(8.dp))
                val maxFree = (s.maxOfOrNull { it.free } ?: free).coerceAtLeast(1)
                val t0 = s.firstOrNull()?.t ?: System.currentTimeMillis()
                val tLast = last?.t ?: t0
                val endT = if (days != null && days < 3650) tLast + (days * 86400_000).toLong() else tLast
                Row(Modifier.fillMaxWidth().height(190.dp)) {
                    Column(Modifier.width(70.dp).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                        for (k in 4 downTo 0) T(if (k == 0) "0 B" else fmtSize(maxFree * k / 4), 10, p.muted)
                    }
                    val line = p.accent; val grid = p.rowLine; val red = p.red
                    Canvas(Modifier.weight(1f).fillMaxHeight()) {
                        for (k in 0..4) drawLine(grid, Offset(0f, size.height * k / 4f), Offset(size.width, size.height * k / 4f), 1f)
                        val span = (endT - t0).coerceAtLeast(1).toFloat()
                        fun xy(t: Long, f: Long) = Offset((t - t0) / span * size.width, size.height - f.toFloat() / maxFree * (size.height - 6f))
                        if (s.size >= 2) {
                            val path = Path(); s.forEachIndexed { i, m -> val o = xy(m.t, m.free); if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
                            drawPath(path, line, style = Stroke(width = 3f))
                            val lo = xy(last!!.t, last.free); drawCircle(line, 6f, lo)
                            if (days != null && days < 3650) drawLine(red, lo, Offset(size.width, size.height), 3f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3f, 8f)))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(start = 70.dp, top = 6.dp)) {
                    T(fmtDate(t0), 10, p.muted, modifier = Modifier.weight(1f))
                    if (endT > tLast) { T("llena", 10, p.red, bold = true, modifier = Modifier.padding(end = 8.dp)); T(fmtDate(endT), 10, p.muted) }
                }
            }
            T("El historial está en ${File(dataDir(), "muestras.tsv").path}. El cálculo ignora las limpiezas grandes, así que no se confunde si liberas espacio de golpe.", 11, p.muted, modifier = Modifier.padding(top = 12.dp))
        }
    }
}

// ------------------------------------------------------------------------------------------ SALUD
class DiskHealth(val name: String, val media: String, val health: String, val size: Long, val temp: String, val wear: String, val hours: String, val errors: String)

class HealthState(private val scope: CoroutineScope) {
    val disks = mutableStateListOf<DiskHealth>()
    var loading by mutableStateOf(false)
    var note by mutableStateOf("")
    fun load() {
        if (loading) return
        loading = true; disks.clear(); note = ""
        scope.launch(Dispatchers.IO) {
            val o = powershell("Get-PhysicalDisk | ForEach-Object { \$d=\$_; \$r=\$null; try { \$r=\$d | Get-StorageReliabilityCounter -ErrorAction Stop } catch {}; " +
                "(@(\$d.FriendlyName,\$d.MediaType,\$d.HealthStatus,\$d.Size,\$r.Temperature,\$r.Wear,\$r.PowerOnHours,(\$r.ReadErrorsTotal + \$r.WriteErrorsTotal)) -join '|') }", 90)
            val list = o.text.lines().map { it.trim() }.filter { it.count { c -> c == '|' } >= 7 }.map { l ->
                val x = l.split("|"); DiskHealth(x[0], x[1], x[2], x[3].toLongOrNull() ?: 0, x[4], x[5], x[6], x[7])
            }
            withContext(Dispatchers.Main) {
                disks.addAll(list); loading = false
                note = if (list.isEmpty()) "No se pudo leer la salud del disco. Prueba reiniciando la app como administrador (Configuración). ${o.lastLine()}" else ""
            }
        }
    }
}

@Composable
fun HealthPage(s: HealthState) {
    val p = LocalPalette.current
    var sel by androidx.compose.runtime.remember { mutableStateOf(0) }
    val d = s.disks.getOrNull(sel.coerceIn(0, (s.disks.size - 1).coerceAtLeast(0)))
    val wear = d?.wear?.toIntOrNull(); val temp = d?.temp?.toIntOrNull()?.takeIf { it > 0 }; val hours = d?.hours?.toLongOrNull()
    val ok = d?.health.equals("Healthy", true)
    Column(Modifier.fillMaxSize()) {
        PageTitle("Salud del disco", "Lee el estado real de tu SSD: cuánta vida le queda, qué tan caliente está, cuántas horas lleva encendido y cuántos datos se han guardado en él. Solo se lee: no se escribe nada en el disco.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Btn(if (s.loading) "Leyendo..." else "Leer salud del disco", Kind.Primary, enabled = !s.loading, modifier = Modifier.height(40.dp)) { s.load() }
            if (s.loading) T("Leyendo el disco...", 12, p.muted, modifier = Modifier.padding(start = 12.dp))
            if (s.disks.size > 1) { Spacer(Modifier.width(14.dp)); s.disks.forEachIndexed { i, x -> Btn(x.name.take(22), if (i == sel) Kind.Primary else Kind.Ghost) { sel = i }; Spacer(Modifier.width(6.dp)) } }
        }
        if (s.note.isNotEmpty()) Notice(s.note, warn = true, modifier = Modifier.padding(top = 10.dp))
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.card).padding(22.dp)) {
            if (d == null) T("Presiona «Leer salud del disco»", 22, p.text, bold = true)
            else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(18.dp).clip(RoundedCornerShape(9.dp)).background(if (ok) p.green else p.red))
                    T(if (ok) "Tu disco está sano." else "Atención: ${d.health.ifEmpty { "estado desconocido" }}", 22, p.text, bold = true, modifier = Modifier.padding(start = 12.dp))
                }
                T("${d.name} · ${d.media} · ${fmtSize(d.size)}", 13, p.muted, modifier = Modifier.padding(top = 6.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val life = wear?.let { 100 - it }
            val h = Modifier.weight(1f).height(150.dp)
            Tile("Vida útil restante", if (life != null) "$life %" else "—", if (life != null) (if (life >= 50) "Todo bien" else if (life >= 20) "Conviene vigilar" else "Haz copias de seguridad ya") else "Este disco no informa ese dato", h, if (life == null) p.muted else if (life >= 50) p.green else if (life >= 20) p.yellow else p.red)
            Tile("Temperatura", if (temp != null) "$temp °C" else "—", if (temp != null) (if (temp < 55) "Normal" else if (temp < 70) "Algo caliente" else "Muy caliente") else "Este disco no informa ese dato", h, if (temp == null) p.muted else if (temp < 55) p.green else if (temp < 70) p.yellow else p.red)
            Tile("Horas de encendido", if (hours != null && hours > 0) fmtNum(hours) else "—", if (hours != null && hours > 0) "unos ${fmtNum(hours / 24)} días en total" else "Este disco no informa ese dato", h)
            Tile("Datos escritos", "—", "Este disco no informa ese dato", h, p.muted)
        }
        T("Verde: todo bien. Amarillo: conviene vigilar y hacer copias de seguridad. Rojo: hay un problema serio. Gris: este disco no informa ese dato.", 11, p.muted, modifier = Modifier.padding(top = 14.dp))
    }
}

@Composable
fun Stat(label: String, value: String) {
    val p = LocalPalette.current
    Column { T(label, 12, p.muted); T(value, 16, p.text, bold = true) }
}
