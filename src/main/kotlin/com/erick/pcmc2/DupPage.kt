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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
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
import java.io.FileInputStream
import java.security.MessageDigest
import javax.swing.JFileChooser
import javax.swing.UIManager

class DupGroup(val size: Long, val files: List<String>)

private fun hashFile(path: String, limit: Long = Long.MAX_VALUE): String {
    val md = MessageDigest.getInstance("SHA-256"); val buf = ByteArray(1 shl 20); var read = 0L
    FileInputStream(path).use { ins ->
        while (read < limit) {
            val n = ins.read(buf, 0, minOf(buf.size.toLong(), limit - read).toInt()); if (n <= 0) break
            md.update(buf, 0, n); read += n
        }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}

fun chooseFolder(): String? {
    return try {
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) } catch (_: Exception) {}
        val fc = JFileChooser(USER_HOME); fc.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY; fc.dialogTitle = "Elige una carpeta"
        if (fc.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) fc.selectedFile.path else null
    } catch (_: Exception) { null }
}

class DupState(private val scope: CoroutineScope) {
    val folders = mutableStateListOf<String>().also { l -> File(USER_HOME, "Downloads").takeIf { it.isDirectory }?.let { l += it.path } }
    val groups = mutableStateListOf<DupGroup>()
    val marked = mutableStateMapOf<String, Boolean>()
    var scanning by mutableStateOf(false)
    var status by mutableStateOf("")
    var done by mutableStateOf(false)
    var confirm by mutableStateOf(false)
    var problem by mutableStateOf("")
    var sel by mutableStateOf<String?>(null)   // archivo elegido para «Abrir ubicación»
    var working by mutableStateOf(false)
    var result by mutableStateOf<List<String>?>(null)
    @Volatile var cancel = false

    fun addFolder() { scope.launch(Dispatchers.IO) { chooseFolder()?.let { if (it !in folders) withContext(Dispatchers.Main) { folders += it } } } }

    fun scan() {
        if (scanning || folders.isEmpty()) return
        scanning = true; done = false; cancel = false; groups.clear(); marked.clear()
        scope.launch(Dispatchers.IO) {
            val bySize = HashMap<Long, MutableList<String>>(); var n = 0
            for (root in folders) {
                if (Safety.isSystem(root)) continue
                walkFiles(root, excludes = listOf(SYSROOT, env("ProgramFiles", "C:\\Program Files"), env("ProgramFiles(x86)", "C:\\Program Files (x86)")), cancelled = { cancel }) { e ->
                    if (e.size >= 1024 * 1024) bySize.getOrPut(e.size) { ArrayList() } += e.path
                    if (++n % 500 == 0) status = "Recorriendo archivos... ${fmtNum(n)}"
                }
            }
            val cand = bySize.filter { it.value.size > 1 }
            var i = 0
            val found = ArrayList<DupGroup>()
            for ((size, paths) in cand) {
                if (cancel) break
                status = "Comparando contenido (${++i}/${cand.size})..."
                val quick = paths.groupBy { try { hashFile(it, 64 * 1024) } catch (_: Exception) { "x" + it } }.values.filter { it.size > 1 }
                for (g in quick) {
                    val full = g.groupBy { try { hashFile(it) } catch (_: Exception) { "y" + it } }.values.filter { it.size > 1 }
                    full.forEach { found += DupGroup(size, it.sorted()) }
                }
            }
            found.sortByDescending { it.size * (it.files.size - 1) }
            withContext(Dispatchers.Main) { groups.addAll(found); scanning = false; done = !cancel; status = if (cancel) "Cancelado" else "${fmtNum(found.size)} grupos de duplicados" }
        }
    }

    /** Marca TODAS menos la primera de cada grupo (nunca se marca el grupo completo). */
    fun markExtras() { marked.clear(); groups.forEach { g -> g.files.drop(1).forEach { marked[it] = true } } }
    val selectedFiles get() = groups.flatMap { g -> g.files.filter { marked[it] == true }.map { it to g.size } }
    val selectedBytes get() = selectedFiles.sumOf { it.second }

    fun askConfirm() {
        problem = ""
        val all = groups.firstOrNull { g -> g.files.all { marked[it] == true } }
        if (all != null) { problem = "En un grupo están marcadas TODAS las copias (${File(all.files[0]).name}). Deja al menos una sin marcar."; return }
        confirm = true
    }

    fun delete() {
        confirm = false; working = true
        val files = selectedFiles
        scope.launch(Dispatchers.IO) {
            // A la Papelera de Windows (se puede recuperar), no borrado definitivo.
            val list = File(dataDir(), "tmp/borrar.txt"); list.parentFile.mkdirs(); list.writeText(files.joinToString("\n") { it.first }, Charsets.UTF_8)
            val o = powershell("Add-Type -AssemblyName Microsoft.VisualBasic; Get-Content -LiteralPath ${psq(list.path)} -Encoding UTF8 | ForEach-Object { if (\$_) { try { [Microsoft.VisualBasic.FileIO.FileSystem]::DeleteFile(\$_, 'OnlyErrorDialogs', 'SendToRecycleBin') } catch { Write-Output ('FALLO|' + \$_ + '|' + \$_.Exception.Message) } } }", 600)
            list.delete()
            val fails = o.text.lines().filter { it.startsWith("FALLO|") }
            val failedPaths = fails.map { it.split("|").getOrElse(1) { "" } }.toSet()
            val okFiles = files.filter { it.first !in failedPaths }
            val freed = okFiles.sumOf { it.second }
            val log = mutableListOf("Enviados a la Papelera: ${okFiles.size} archivos · ${fmtSize(freed)} (puedes recuperarlos desde la Papelera)")
            fails.take(20).forEach { log += it.replace("FALLO|", "No se pudo: ").replace("|", " → ") }
            History.add("Duplicados", freed, okFiles.size, "enviados a la Papelera", Logs.save("duplicados", log), fails.size)
            withContext(Dispatchers.Main) {
                working = false; result = log
                val gone = okFiles.map { it.first }.toSet()
                val rest = groups.map { g -> DupGroup(g.size, g.files.filter { it !in gone }) }.filter { it.files.size > 1 }
                groups.clear(); groups.addAll(rest); marked.clear()
            }
        }
    }
}

fun psq(s: String) = "'" + s.replace("'", "''") + "'"

@Composable
fun DupPage(s: DupState) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize()) {
        PageTitle("Duplicados", "Busca archivos idénticos por su contenido (no solo por el nombre). Tú eliges cuáles borrar; siempre queda al menos una copia.")
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.card).padding(18.dp)) {
            Column(Modifier.weight(1f)) {
                T("Carpetas donde buscar:", 14, p.text, bold = true)
                Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(82.dp).clip(RoundedCornerShape(8.dp)).background(p.bg).padding(10.dp)) {
                    Column(Modifier.verticalScroll(rememberScrollState())) { s.folders.forEach { T(it, 12, p.text, mono = true, maxLines = 1) } }
                }
                T("Por seguridad se saltan Windows, Archivos de programa, AppData, Documentos e Imágenes, salvo que agregues tú mismo esas carpetas. Se ignoran archivos de menos de 1 MB.", 11, p.muted, modifier = Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.width(180.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Agregar carpeta", Kind.Ghost, enabled = !s.scanning, modifier = Modifier.fillMaxWidth()) { s.addFolder() }
                Btn("Quitar todas", Kind.Ghost, enabled = !s.scanning && s.folders.isNotEmpty(), modifier = Modifier.fillMaxWidth()) { s.folders.clear() }
            }
            Spacer(Modifier.width(12.dp))
            if (s.scanning) Btn("Cancelar", Kind.Ghost, modifier = Modifier.width(190.dp).height(76.dp)) { s.cancel = true }
            else Btn("Buscar duplicados", Kind.Primary, enabled = s.folders.isNotEmpty() && !s.working, modifier = Modifier.width(190.dp).height(76.dp)) { s.scan() }
        }
        if (s.status.isNotEmpty()) T(s.status, 12, p.muted, modifier = Modifier.padding(top = 6.dp))
        if (s.problem.isNotEmpty()) Notice(s.problem, warn = true, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(10.dp))
        TableBox(Modifier.weight(1f).fillMaxWidth()) {
            THead("Grupo / archivo   (clic en la casilla para marcar)" to Modifier.weight(1f), "Tamaño" to Modifier.width(110.dp), "Modificado" to Modifier.width(110.dp), startPad = 12.dp)
            Spacer(Modifier.height(4.dp))
            ListBox(Modifier.weight(1f).fillMaxWidth()) {
                for (g in s.groups) {
                    item {
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp).padding(horizontal = 12.dp)) {
                            T("${g.files.size} copias de ${File(g.files[0]).name}", 14, p.text, bold = true, modifier = Modifier.weight(1f), maxLines = 1)
                            T("sobran ${fmtSize(g.size * (g.files.size - 1))}", 12, p.accent, bold = true)
                        }
                    }
                    items(g.files.size) { i ->
                        val f = g.files[i]
                        TRow(s.sel == f, { s.sel = f }) {
                            Check(s.marked[f] == true) { s.marked[f] = it }
                            Spacer(Modifier.width(10.dp))
                            Cell(f, Modifier.weight(1f), LocalPalette.current.muted, size = 12, mono = true)
                            Cell(fmtSize(g.size), Modifier.width(110.dp), p.text)
                            Cell(fmtDate(File(f).lastModified()), Modifier.width(110.dp), p.muted)
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Btn("Marcar copias extra", Kind.Ghost, enabled = s.groups.isNotEmpty()) { s.markExtras() }
            Spacer(Modifier.width(8.dp))
            Btn("Desmarcar todo", Kind.Ghost, enabled = s.marked.isNotEmpty()) { s.marked.clear() }
            Spacer(Modifier.width(8.dp))
            Btn("Abrir ubicación", Kind.Ghost, enabled = s.sel != null) { s.sel?.let { openInExplorer(it) } }
            Spacer(Modifier.weight(1f))
            if (s.selectedFiles.isNotEmpty()) T("${s.selectedFiles.size} marcados · ${fmtSize(s.selectedBytes)}", 12, p.muted, modifier = Modifier.padding(end = 12.dp))
            Btn("Borrar marcados", Kind.Danger, enabled = s.selectedFiles.isNotEmpty() && !s.working && !s.scanning, modifier = Modifier.height(40.dp)) { s.askConfirm() }
        }
    }
    if (s.confirm) {
        val rows = remember(s.confirm) { s.selectedFiles.map { ConfirmRow(it.first, it.second) } }
        ConfirmDeleteDialog("¿Enviar a la Papelera?", rows, s.selectedBytes, rows.size,
            extra = "Se envían a la Papelera de Windows: podrás recuperarlos. En cada grupo queda al menos una copia.",
            confirmText = "Sí, enviar a la Papelera", onConfirm = { s.delete() }, onCancel = { s.confirm = false })
    }
    s.result?.let { InfoDialog("Resultado", it) { s.result = null } }
}
