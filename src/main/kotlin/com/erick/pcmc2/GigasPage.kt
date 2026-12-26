package com.erick.pcmc2

import androidx.compose.foundation.clickable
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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

enum class GKind(val label: String) { DOCKER("Docker / WSL"), APPDATA("AppData"), NODE("node_modules"), CACHE("Caché"), OLLAMA("Ollama") }

class Giant(val kind: GKind, val name: String, val path: String, val size: Long, val desc: String, val deletable: Boolean, val reason: String = "")

/** Borra el CONTENIDO de una carpeta (deja la carpeta). Nunca sigue enlaces. */
fun deleteContents(dir: String, onSkip: (String, String) -> Unit) {
    File(dir).listFiles()?.forEach { f ->
        if (Safety.isReparse(f.path)) { onSkip(f.path, "es un enlace, no se toca"); return@forEach }
        if (f.isDirectory) deleteTree(f.path, onSkip) else { val (ok, why) = deleteFile(f.path); if (!ok) onSkip(f.path, why) }
    }
}

private fun mbOf(n: Int) = n.toLong() * 1024 * 1024

private fun knownCaches(): List<Triple<String, String, String>> {
    val h = USER_HOME
    return listOf(
        Triple("Caché de npm", join(LOCAL, "npm-cache"), "Paquetes de Node ya descargados. Se vuelven a bajar solos."),
        Triple("Caché de pip", join(LOCAL, "pip\\cache"), "Paquetes de Python descargados. Se regeneran."),
        Triple("Caché de Yarn", join(LOCAL, "Yarn\\Cache"), "Paquetes de Yarn descargados. Se regeneran."),
        Triple("Caché de Gradle", join(h, ".gradle\\caches"), "Dependencias de Gradle (Android/Kotlin). Se vuelven a bajar al compilar, tarda más la primera vez."),
        Triple("Caché de NuGet (descargas)", join(LOCAL, "NuGet\\v3-cache"), "Paquetes de .NET descargados. Se regeneran."),
        Triple("Caché de VS Code", join(ROAMING, "Code\\CachedData"), "Datos precompilados de VS Code. Se regeneran."),
        Triple("Caché de VS Code (extensiones)", join(ROAMING, "Code\\CachedExtensionVSIXs"), "Instaladores de extensiones ya instaladas. Se regeneran."),
    )
}

/** Procesos que, si están abiertos, hacen que no se deba limpiar esa caché. */
private val cacheProcs = mapOf("Caché de npm" to listOf("node.exe", "npm.exe"), "Caché de pip" to listOf("pip.exe", "python.exe"),
    "Caché de Yarn" to listOf("node.exe"), "Caché de Gradle" to listOf("java.exe", "javaw.exe", "gradle.exe"),
    "Caché de VS Code" to listOf("code.exe"), "Caché de VS Code (extensiones)" to listOf("code.exe"))

class GigasState(private val scope: CoroutineScope) {
    val found = mutableStateListOf<Giant>()
    val checked = mutableStateMapOf<String, Boolean>()
    var scanning by mutableStateOf(false)
    var label by mutableStateOf("")
    var done by mutableStateOf(false)
    var confirm by mutableStateOf(false)
    var working by mutableStateOf(false)
    var result by mutableStateOf<List<String>?>(null)
    @Volatile var cancel = false

    val selected get() = found.filter { checked[it.path] == true && it.deletable }

    fun scan() {
        if (scanning) return
        scanning = true; done = false; cancel = false; found.clear(); checked.clear()
        scope.launch(Dispatchers.IO) {
            val procs = runningProcesses()
            fun add(g: Giant) = synchronized(found) { found.add(g); found.sortByDescending { it.size } }
            // 1) discos virtuales de Docker y WSL
            label = "Buscando discos virtuales de Docker y WSL..."
            val vh = mutableListOf<File>()
            File(join(LOCAL, "Docker")).walkTopDown().maxDepth(5).filter { it.isFile && it.extension.equals("vhdx", true) }.forEach { vh += it }
            globDirs(join(LOCAL, "Packages"), Regex(".*")).forEach { pkg -> File(pkg, "LocalState").listFiles()?.filter { it.isFile && it.extension.equals("vhdx", true) }?.forEach { vh += it } }
            for (f in vh) if (f.length() >= mbOf(200)) add(Giant(GKind.DOCKER, f.name, f.path, f.length(),
                "Disco virtual donde Docker/WSL guarda todo. Crece y no se achica solo. No se borra a mano: perderías todo lo de dentro.", false, "Solo informativo"))
            // 2) Ollama (se gestiona en «Docker e IA»)
            val om = ollamaModelsDir()
            if (File(om).isDirectory) { label = "Midiendo Ollama..."; val s = treeSize(om) { cancel }.first; if (s > 0) add(Giant(GKind.OLLAMA, "Modelos de Ollama", om, s, "Modelos de IA. Se eligen uno por uno en «Docker e IA».", false, "Ve a Docker e IA")) }
            // 3) cachés conocidas
            for ((name, path, desc) in knownCaches()) {
                if (cancel) break
                if (!File(path).isDirectory || Safety.isReparse(path)) continue
                label = "Midiendo: $name"
                val s = treeSize(path) { cancel }.first
                if (s < mbOf(100)) continue
                val open = (cacheProcs[name] ?: emptyList()).filter { it in procs }
                add(Giant(GKind.CACHE, name, path, s, desc, open.isEmpty(), if (open.isEmpty()) "" else "Cierra ${open.joinToString()} para limpiarla"))
            }
            // 4) node_modules viejos (proyectos sin tocar hace 90 días o más)
            val limite = System.currentTimeMillis() - 90L * 86400_000
            val skip = setOf("node_modules", ".git", ".venv", "venv", "site-packages", "\$recycle.bin", ".cache", ".gradle", ".m2", ".nuget", ".cargo", ".rustup", ".ollama", ".docker", ".vscode", "appdata", "windows.old")
            val stack = ArrayDeque<Pair<File, Int>>(); stack.addLast(File(USER_HOME) to 0)
            while (stack.isNotEmpty() && !cancel) {
                val (d, lvl) = stack.removeLast()
                label = "Buscando node_modules: ${d.name}"
                d.listFiles()?.forEach { e ->
                    if (!e.isDirectory || Safety.isReparse(e.path)) return@forEach
                    val n = e.name.lowercase()
                    if (n == "node_modules") {
                        val proj = e.parentFile
                        if (File(proj, "package.json").isFile) {
                            val last = listOf(e, File(proj, "package.json"), File(proj, "package-lock.json"), File(proj, "yarn.lock"), File(proj, "pnpm-lock.yaml")).maxOf { if (it.exists()) it.lastModified() else 0L }
                            if (last < limite) {
                                val s = treeSize(e.path) { cancel }.first
                                if (s >= mbOf(50)) add(Giant(GKind.NODE, "node_modules de «${proj.name}»", e.path, s, "Librerías de un proyecto sin tocar hace 90 días o más. Se vuelven a bajar con «npm install»; tu código no se toca.", true))
                            }
                        }
                    } else if (n !in skip && lvl < 6) stack.addLast(e to lvl + 1)
                }
            }
            // 5) AppData grande (solo informativo)
            val knownPaths = knownCaches().map { Safety.norm(it.second) }.toSet()
            val appDirs = listOf("Local" to LOCAL, "Roaming" to ROAMING, "LocalLow" to LOCALLOW).flatMap { (tag, base) ->
                (File(base).listFiles()?.filter { it.isDirectory && !Safety.isReparse(it.path) && !it.name.equals("PCMasterCleaner", true) && Safety.norm(it.path) !in knownPaths } ?: emptyList()).map { tag to it }
            }
            label = "Midiendo AppData..."
            val sem = kotlinx.coroutines.sync.Semaphore(4)
            coroutineScope {
                appDirs.map { (tag, e) ->
                    this@coroutineScope.async {
                        sem.withPermit {
                            if (cancel) return@withPermit
                            val s = treeSize(e.path) { cancel }.first
                            if (s >= mbOf(500)) add(Giant(GKind.APPDATA, "AppData\\$tag\\${e.name}", e.path, s, "Datos guardados por el programa «${e.name}». Solo informativo: ábrela y revisa qué contiene.", false, "Solo informativo"))
                        }
                    }
                }.forEach { it.await() }
            }
            withContext(Dispatchers.Main) { scanning = false; done = !cancel; label = "" }
        }
    }

    fun rows(): List<ConfirmRow> = selected.map { ConfirmRow("${it.name}   [${it.path}]", it.size) }

    fun delete() {
        confirm = false; working = true
        val chosen = selected
        scope.launch(Dispatchers.IO) {
            val log = ArrayList<String>(); var freed = 0L
            for (g in chosen) {
                label = "Borrando ${g.name}..."
                val skipped = ArrayList<Pair<String, String>>()
                val okSafe = when (g.kind) {
                    GKind.NODE -> File(g.path).name == "node_modules" && File(File(g.path).parentFile, "package.json").isFile && !Safety.isReparse(g.path) && !Safety.isSystem(g.path)
                    GKind.CACHE -> knownCaches().any { Safety.norm(it.second) == Safety.norm(g.path) } && !Safety.isReparse(g.path)
                    else -> false
                }
                if (!okSafe) { log += "Saltado (no pasó la revisión de seguridad): ${g.path}"; continue }
                val before = treeSize(g.path).first
                if (g.kind == GKind.NODE) deleteTree(g.path) { f, w -> skipped += f to w } else deleteContents(g.path) { f, w -> skipped += f to w }
                val after = if (File(g.path).exists()) treeSize(g.path).first else 0L
                val f = (before - after).coerceAtLeast(0); freed += f
                log += "${g.name}: liberado ${fmtSize(f)}" + if (skipped.isNotEmpty()) " (${skipped.size} saltados: ${skipped.first().second})" else ""
            }
            log.add(0, "Total liberado: ${fmtSize(freed)}")
            History.add("Gigas ocultos", freed, chosen.size, "", Logs.save("gigas", log))
            withContext(Dispatchers.Main) { working = false; label = ""; result = log; found.removeAll { it in chosen }; checked.clear() }
        }
    }
}

fun ollamaModelsDir(): String { val e = env("OLLAMA_MODELS"); return if (e.isNotEmpty() && File(e).isDirectory) e else join(USER_HOME, ".ollama\\models") }

@Composable
fun GigasPage(s: GigasState, onGoDocker: () -> Unit) {
    val p = LocalPalette.current
    val total = s.found.sumOf { it.size }
    val clean = s.found.filter { it.deletable }.sumOf { it.size }
    Column(Modifier.fillMaxSize()) {
        PageTitle("Gigas ocultos", "Aquí ves el espacio que ocupa lo que no aparece en las carpetas normales: el disco de Docker, AppData, node_modules viejos, los modelos de Ollama y cachés grandes. Solo se pueden limpiar las cosas que se vuelven a generar solas; el resto es informativo.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (s.scanning) Btn("Cancelar", Kind.Ghost, modifier = Modifier.height(40.dp)) { s.cancel = true }
            else Btn("Buscar gigas ocultos", Kind.Primary, enabled = !s.working, modifier = Modifier.height(40.dp)) { s.scan() }
            T(if (s.scanning || s.working) s.label else "Presiona «Buscar gigas ocultos». Puede tardar un par de minutos.", 12, p.muted, modifier = Modifier.padding(start = 14.dp), maxLines = 1)
        }
        Spacer(Modifier.height(12.dp))
        val shown = s.done || s.found.isNotEmpty()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile("Total encontrado", if (shown) fmtSize(total) else "—", "Todo lo que pesa más de lo normal", Modifier.weight(1f))
            Tile("Se puede limpiar", if (shown) fmtSize(clean) else "—", "Datos que el programa vuelve a generar solo", Modifier.weight(1f), if (shown) p.green else p.text)
            Tile("Solo informativo", if (shown) fmtSize(total - clean) else "—", "No se borra desde aquí: puede ser importante", Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        if (s.found.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            T(if (s.scanning) "Buscando..." else if (s.done) "No se encontró nada grande." else "Todavía no se buscó nada.", 13, p.muted, modifier = Modifier.padding(top = 30.dp))
        } else ListBox(modifier = Modifier.weight(1f).fillMaxWidth()) {
            items(s.found.size) { i ->
                val g = s.found.getOrNull(i) ?: return@items
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(p.card).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (g.deletable) { Check(s.checked[g.path] == true) { s.checked[g.path] = it }; Spacer(Modifier.width(12.dp)) } else Spacer(Modifier.width(32.dp))
                    Column(Modifier.weight(1f)) {
                        T(g.name, 15, p.text, bold = true, maxLines = 1)
                        T(g.desc, 12, p.muted, maxLines = 2)
                        T(g.path, 11, p.muted, maxLines = 1, mono = true)
                        if (g.reason.isNotEmpty()) T(g.reason, 12, p.yellow)
                    }
                    Spacer(Modifier.width(10.dp))
                    if (g.kind == GKind.OLLAMA) SmallBtn("Abrir") { onGoDocker() }
                    else if (!g.deletable) SmallBtn("Ver carpeta") { openFolder(File(g.path).let { if (it.isFile) it.parent else it.path }) }
                    Spacer(Modifier.width(10.dp))
                    T(fmtSize(g.size), 15, p.accent, bold = true)
                }
            }
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Btn("Marcar todo lo limpiable", Kind.Ghost, enabled = s.found.any { it.deletable }) { s.found.filter { it.deletable }.forEach { s.checked[it.path] = true } }
            Spacer(Modifier.width(10.dp))
            Btn("Desmarcar todo", Kind.Ghost) { s.checked.clear() }
            T("Marca lo que quieras limpiar.", 12, p.muted, modifier = Modifier.padding(start = 14.dp).weight(1f))
            Btn("Limpiar lo marcado", Kind.Danger, enabled = s.selected.isNotEmpty() && !s.working && !s.scanning, modifier = Modifier.height(40.dp)) { s.confirm = true }
        }
    }
    if (s.confirm) {
        val rows = remember(s.confirm) { s.rows() }
        ConfirmDeleteDialog("¿Borrar estas carpetas?", rows, s.selected.sumOf { it.size }, s.selected.size,
            warning = "Los node_modules se vuelven a crear con «npm install»; las cachés se regeneran solas. Tu código y tus datos no se tocan.",
            onConfirm = { s.delete() }, onCancel = { s.confirm = false })
    }
    s.result?.let { InfoDialog("Resultado", it) { s.result = null } }
}
