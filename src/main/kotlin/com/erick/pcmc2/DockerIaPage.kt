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
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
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

enum class DKind { CONTAINER, IMAGE, BUILD, MODEL, NPM }

class DItem(val kind: DKind, val ref: String, val name: String, val size: Long, val detail: String, val blocked: String = "")

private val UNITS = mapOf("B" to 1.0, "KB" to 1e3, "MB" to 1e6, "GB" to 1e9, "TB" to 1e12, "KIB" to 1024.0, "MIB" to 1048576.0, "GIB" to 1073741824.0)
fun dockerBytes(t: String?): Long {
    val m = Regex("""\s*([\d.,]+)\s*([A-Za-z]*)""").find(t ?: "") ?: return 0
    val n = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return 0
    return (n * (UNITS[m.groupValues[2].ifEmpty { "B" }.uppercase()] ?: 1.0)).toLong()
}

/** Lee un campo "Clave":"valor" de una línea JSON simple (sin librería externa). */
private fun jf(line: String, key: String): String = Regex("\"$key\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(line)?.groupValues?.get(1)?.replace("\\\\", "\\") ?: ""

private fun findExe(name: String, extras: List<String>): String {
    val o = runDirect(listOf("where.exe", name), 10)
    if (o.ok) o.text.lines().firstOrNull { it.isNotBlank() && File(it.trim()).isFile }?.let { return it.trim() }
    return extras.firstOrNull { File(it).isFile } ?: ""
}

class DockerState(private val scope: CoroutineScope) {
    val items = mutableStateListOf<DItem>()
    val checked = mutableStateMapOf<String, Boolean>()
    var scanning by mutableStateOf(false)
    var done by mutableStateOf(false)
    var dockerNote by mutableStateOf("")
    var ollamaNote by mutableStateOf("")
    var npmNote by mutableStateOf("")
    var dockerExe = ""; var ollamaExe = ""; var dockerActive = false; var npmDir = ""
    var confirm by mutableStateOf(false)
    var working by mutableStateOf(false)
    var result by mutableStateOf<List<String>?>(null)

    fun key(i: DItem) = "${i.kind}:${i.ref}"
    val selected get() = items.filter { checked[key(it)] == true && it.blocked.isEmpty() }
    val selectedBytes get() = selected.sumOf { it.size }

    fun scan() {
        if (scanning) return
        scanning = true; done = false; items.clear(); checked.clear(); dockerNote = ""; ollamaNote = ""; npmNote = ""
        scope.launch(Dispatchers.IO) {
            val found = ArrayList<DItem>()
            val pf = env("ProgramFiles", "C:\\Program Files")
            // ---- Docker
            dockerExe = findExe("docker", listOf("$pf\\Docker\\Docker\\resources\\bin\\docker.exe"))
            if (dockerExe.isEmpty()) dockerNote = if (File(join(LOCAL, "Docker")).isDirectory) "No se encontró el programa «docker»." else "Docker no está instalado."
            else {
                val v = runCmd("${q(dockerExe)} version --format {{.Server.Version}}", 15)
                dockerActive = v.ok && v.text.isNotBlank() && !v.text.contains("error", true) && !v.text.contains("cannot connect", true)
                if (!dockerActive) dockerNote = "Docker no está en marcha. Abre Docker Desktop para ver y limpiar sus contenedores e imágenes."
                else {
                    dockerNote = "Docker está en marcha. Los volúmenes (datos de tus bases de datos) NO se tocan."
                    val ps = runCmd("${q(dockerExe)} ps -a -s --no-trunc --format {{json .}}", 45).text.lines().filter { it.trim().startsWith("{") }
                    val enMarcha = HashSet<String>(); val detenidos = ArrayList<String>()
                    for (l in ps) {
                        val st = (jf(l, "State").ifEmpty { jf(l, "Status") }).lowercase()
                        if (st.startsWith("running") || st.startsWith("up") || st.startsWith("paused") || st.startsWith("restarting")) enMarcha += jf(l, "Image")
                        else if (st.startsWith("exited") || st.startsWith("created") || st.startsWith("dead") || jf(l, "Status").lowercase().contains("exited")) detenidos += l
                    }
                    val usadasDet = detenidos.map { jf(it, "Image") }.toSet()
                    for (l in detenidos) found += DItem(DKind.CONTAINER, jf(l, "ID"), "Contenedor «${jf(l, "Names").ifEmpty { jf(l, "ID").take(12) }}»", dockerBytes(jf(l, "Size").substringBefore("(")), "Detenido (${jf(l, "Status")}). Imagen: ${jf(l, "Image")}")
                    val imgs = runCmd("${q(dockerExe)} images --no-trunc --format {{json .}}", 45).text.lines().filter { it.trim().startsWith("{") }
                    for (l in imgs) {
                        val repo = jf(l, "Repository").ifEmpty { "<none>" }; val tag = jf(l, "Tag").ifEmpty { "<none>" }; val id = jf(l, "ID")
                        val ref = if (repo != "<none>" && tag != "<none>") "$repo:$tag" else id
                        val corto = id.removePrefix("sha256:").take(12)
                        if (enMarcha.any { it == ref || it == id || it == corto || it == repo }) continue
                        val porDet = listOf(ref, repo, corto).any { it in usadasDet }
                        found += DItem(DKind.IMAGE, ref, "Imagen «${if (ref != id) ref else corto}»", dockerBytes(jf(l, "Size")),
                            if (porDet) "La usa un contenedor detenido: solo se borra si también eliges ese contenedor." else "Ninguna aplicación en marcha la usa. Se puede volver a bajar.")
                    }
                    val df = runCmd("${q(dockerExe)} system df --format {{json .}}", 45).text.lines().firstOrNull { jf(it, "Type").lowercase().startsWith("build") }
                    val rec = df?.let { dockerBytes(jf(it, "Reclaimable")) } ?: 0L
                    if (rec > 50L * 1024 * 1024) found += DItem(DKind.BUILD, "build-cache", "Caché de compilación de Docker", rec, "Restos de construir imágenes. Se regenera sola.")
                }
            }
            // ---- Ollama: SOLO modelos que el usuario marque uno por uno
            ollamaExe = findExe("ollama", listOf(join(LOCAL, "Programs\\Ollama\\ollama.exe"), "$pf\\Ollama\\ollama.exe"))
            val dir = ollamaModelsDir()
            val models = listModels(dir)
            ollamaNote = when {
                models.isEmpty() && ollamaExe.isEmpty() -> "Ollama no está instalado."
                models.isEmpty() -> "No se encontraron modelos."
                else -> "Los modelos NUNCA se marcan solos: marca cada uno que quieras borrar. Si lo borras, tendrás que bajarlo otra vez."
            }
            for ((name, unique, _) in models) found += DItem(DKind.MODEL, name, "Modelo «$name»", unique, "Modelo de inteligencia artificial.",
                if (ollamaExe.isEmpty()) "No se encontró el programa de Ollama para borrarlo." else "")
            // ---- npm
            val npm = findExe("npm.cmd", emptyList()).ifEmpty { findExe("npm", emptyList()) }
            npmDir = join(LOCAL, "npm-cache")
            if (npm.isNotEmpty()) { val o = runCmd("${q(npm)} config get cache", 25); o.text.lines().lastOrNull { it.isNotBlank() }?.trim()?.let { if (o.ok && File(it).isDirectory) npmDir = it } }
            if (File(npmDir).isDirectory) for (sub in listOf("_cacache", "_logs")) {
                val f = File(npmDir, sub)
                if (f.isDirectory && !Safety.isReparse(f.path)) { val s = treeSize(f.path).first; if (s >= 1024 * 1024) found += DItem(DKind.NPM, f.path, "Caché de npm: $sub", s, "Se vuelve a llenar sola.") }
            } else npmNote = "No se encontró caché de npm."
            withContext(Dispatchers.Main) { items.addAll(found); scanning = false; done = true }
        }
    }

    /** Lee los manifiestos de Ollama. Devuelve (nombre, bytes que se recuperan, bytes totales). */
    private fun listModels(dir: String): List<Triple<String, Long, Long>> {
        val mans = LinkedHashMap<String, Map<String, Long>>()
        for (sub in listOf("manifests", "manifests-v2")) {
            val root = File(dir, sub)
            if (!root.isDirectory) continue
            root.walkTopDown().filter { it.isFile }.forEach { f ->
                val parts = f.relativeTo(root).path.split('\\', '/')
                if (parts.size < 4) return@forEach
                val host = parts[parts.size - 4]; val ns = parts[parts.size - 3]; val model = parts[parts.size - 2]; val tag = parts.last()
                var base = if (ns == "library") model else "$ns/$model"
                if (host != "registry.ollama.ai" && host != "ollama.com" && ns != "library") base = "$host/$base"
                val name = "$base:$tag"
                if (name in mans) return@forEach
                val txt = try { f.readText() } catch (_: Exception) { return@forEach }
                val layers = HashMap<String, Long>()
                Regex("\"digest\"\\s*:\\s*\"([^\"]+)\"[^}]*?\"size\"\\s*:\\s*(\\d+)|\"size\"\\s*:\\s*(\\d+)[^}]*?\"digest\"\\s*:\\s*\"([^\"]+)\"").findAll(txt).forEach { m ->
                    if (m.groupValues[1].isNotEmpty()) layers[m.groupValues[1]] = m.groupValues[2].toLong() else layers[m.groupValues[4]] = m.groupValues[3].toLong()
                }
                mans[name] = layers
            }
        }
        val count = HashMap<String, Int>(); mans.values.forEach { l -> l.keys.forEach { count[it] = (count[it] ?: 0) + 1 } }
        return mans.map { (n, l) -> Triple(n, l.filter { count[it.key] == 1 }.values.sum(), l.values.sum()) }.sortedByDescending { it.second }
    }

    fun rows() = selected.map { ConfirmRow("${it.name}   [${it.kind.name.lowercase()}]", it.size) }

    fun delete() {
        confirm = false; working = true
        val chosen = selected.sortedBy { it.kind.ordinal }  // contenedores antes que imágenes
        scope.launch(Dispatchers.IO) {
            val log = ArrayList<String>(); var freed = 0L; var ok = 0
            for (i in chosen) {
                val (good, why) = when (i.kind) {
                    DKind.CONTAINER -> if (dockerActive) runCmd("${q(dockerExe)} rm ${q(i.ref)}", 120).let { it.ok to it.lastLine() } else false to "Docker no está en marcha"
                    DKind.IMAGE -> if (dockerActive) runCmd("${q(dockerExe)} rmi ${q(i.ref)}", 180).let { it.ok to it.lastLine() } else false to "Docker no está en marcha"
                    DKind.BUILD -> if (dockerActive) runCmd("${q(dockerExe)} builder prune -af", 300).let { it.ok to it.lastLine() } else false to "Docker no está en marcha"
                    DKind.MODEL -> if (ollamaExe.isNotEmpty()) runCmd("${q(ollamaExe)} rm ${q(i.ref)}", 180).let { it.ok to it.lastLine() } else false to "No se encontró Ollama"
                    DKind.NPM -> if (File(i.ref).name in listOf("_cacache", "_logs") && Safety.within(i.ref, npmDir) && !Safety.isReparse(i.ref)) {
                        val sk = ArrayList<String>(); deleteContents(i.ref) { f, _ -> sk += f }; true to if (sk.isEmpty()) "" else "${sk.size} saltados"
                    } else false to "fuera de las rutas permitidas"
                }
                if (good) { freed += i.size; ok++; log += "Borrado: ${i.name} (${fmtSize(i.size)})" } else log += "No se pudo: ${i.name} → $why"
            }
            log.add(0, "Recuperado (estimado): ${fmtSize(freed)} · $ok de ${chosen.size} elementos")
            History.add("Docker e IA", freed, ok, "", Logs.save("docker_ia", log), chosen.size - ok)
            withContext(Dispatchers.Main) { working = false; result = log; items.removeAll { it in chosen && log.any { l -> l.startsWith("Borrado: ${it.name}") } }; checked.clear() }
        }
    }
}

@Composable
fun DockerIaPage(s: DockerState) {
    val p = LocalPalette.current
    fun sum(k: Set<DKind>) = s.items.filter { it.kind in k }.sumOf { it.size }
    Column(Modifier.fillMaxSize()) {
        PageTitle("Docker e IA", "Mira cuánto ocupan Docker, Ollama (modelos de inteligencia artificial) y la caché de npm, y limpia lo que sobra. Antes de borrar siempre verás la lista exacta y cuánto se recupera. Los modelos de Ollama solo se borran si los marcas tú, uno por uno.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Btn(if (s.scanning) "Analizando..." else "Analizar", Kind.Primary, enabled = !s.scanning && !s.working, modifier = Modifier.width(150.dp).height(40.dp)) { s.scan() }
            T(if (s.done) "Análisis listo." else "Presiona «Analizar».", 12, p.muted, modifier = Modifier.padding(start = 14.dp))
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val h = Modifier.weight(1f)
            Tile("Docker", if (s.done) fmtSize(sum(setOf(DKind.CONTAINER, DKind.IMAGE, DKind.BUILD))) else "—", if (s.done) s.dockerNote.ifEmpty { "Se puede recuperar" } else "Sin analizar", h)
            Tile("Ollama (modelos de IA)", if (s.done) fmtSize(sum(setOf(DKind.MODEL))) else "—", if (s.done) s.ollamaNote.ifEmpty { "Se puede recuperar" } else "Sin analizar", h)
            Tile("Caché de npm", if (s.done) fmtSize(sum(setOf(DKind.NPM))) else "—", if (s.done) s.npmNote.ifEmpty { "Se vuelve a llenar sola" } else "Sin analizar", h)
        }
        Spacer(Modifier.height(12.dp))
        if (s.items.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            T(if (s.scanning) "Analizando..." else if (s.done) "No se encontró nada que limpiar." else "Todavía no se analizó nada.", 13, p.muted, modifier = Modifier.padding(top = 30.dp))
        } else ListBox(modifier = Modifier.weight(1f).fillMaxWidth()) {
            items(s.items.size) { i ->
                val it = s.items.getOrNull(i) ?: return@items
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(p.card).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Check(s.checked[s.key(it)] == true, enabled = it.blocked.isEmpty()) { v -> s.checked[s.key(it)] = v }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        T(it.name, 15, p.text, bold = true, maxLines = 1)
                        T(it.detail, 12, p.muted, maxLines = 2)
                        if (it.blocked.isNotEmpty()) T(it.blocked, 12, p.yellow)
                    }
                    T(fmtSize(it.size), 15, p.accent, bold = true, modifier = Modifier.padding(start = 10.dp))
                }
            }
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Btn("Marcar lo seguro", Kind.Ghost, enabled = s.items.isNotEmpty()) { s.items.filter { it.kind != DKind.MODEL && it.blocked.isEmpty() && !it.detail.startsWith("La usa un contenedor") }.forEach { s.checked[s.key(it)] = true } }
            Spacer(Modifier.width(10.dp))
            Btn("Desmarcar todo", Kind.Ghost) { s.checked.clear() }
            T("Marca lo que quieras limpiar.", 12, p.muted, modifier = Modifier.padding(start = 14.dp).weight(1f))
            Btn("Limpiar lo marcado", Kind.Danger, enabled = s.selected.isNotEmpty() && !s.working && !s.scanning, modifier = Modifier.height(40.dp)) { s.confirm = true }
        }
    }
    if (s.confirm) {
        val rows = remember(s.confirm) { s.rows() }
        ConfirmDeleteDialog("¿Borrar esto?", rows, s.selectedBytes, s.selected.size,
            warning = if (s.selected.any { it.kind == DKind.MODEL }) "Vas a borrar modelos de Ollama. Si los quieres de nuevo tendrás que volver a bajarlos." else "",
            extra = "Se usan los comandos oficiales (docker rm / rmi, ollama rm) sin --force.", onConfirm = { s.delete() }, onCancel = { s.confirm = false })
    }
    s.result?.let { InfoDialog("Resultado", it) { s.result = null } }
}
