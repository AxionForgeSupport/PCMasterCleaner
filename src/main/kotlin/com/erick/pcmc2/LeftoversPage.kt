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

/**
 * RESTOS DE PROGRAMAS DESINSTALADOS: carpetas de primer nivel de AppData que parecen de un programa que ya no está
 * instalado. Solo MUESTRA; ninguna viene marcada. NO toca el registro (las claves huérfanas quedan fuera a propósito).
 * Lo marcado va a la Papelera de reciclaje (se puede recuperar).
 */
private val GENERIC = setOf(
    "microsoft", "windows", "windowsapps", "common files", "archivos comunes", "microsoft shared", "microsoft.net", "dotnet", "internet explorer",
    "windows defender", "windows mail", "windows media player", "windows nt", "windows photo viewer", "windows portable devices", "windows security",
    "windowspowershell", "modifiableswindowsapps", "reference assemblies", "msbuild", "package cache", "packages", "installer", "google", "nvidia",
    "nvidia corporation", "amd", "ati technologies", "intel", "intel corporation", "realtek", "adobe", "apple", "apple computer", "mozilla", "oracle",
    "java", "valve", "steam", "epic games", "electronic arts", "ea games", "ubisoft", "programs", "temp", "tmp", "cache", "caches", "crashdumps", "comms",
    "connecteddevicesplatform", "d3dscache", "fontcache", "history", "logs", "virtualstore", "publishers", "users", "public", "default", "desktop",
    "documents", "downloads", "music", "pictures", "videos", "favorites", "links", "saved games", "searches", "contacts", "onedrive", "start menu",
    "startup", "templates", "application data", "local settings", "my documents", "ssh", "git", "python", "node", "npm", "nuget", "pip",
    "packagemanagement", "squirreltemp", "updates", "update", "uninstall information", "windows kits", "windows sidebar", "microsoft sdks", "iis",
    "iis express", "vs", "visual studio", "msi", "setup", "installshield", "downloaded installations", "sun", "llc", "inc", "software", "systems",
    "games", "tools", "app", "apps", "data", "local", "roaming", "locallow", "shared", "common", "corporation", "company", "user data",
)
private val PROTECTED = setOf(
    "packages", "temp", "programs", "microsoft", "google", "mozilla", "adobe", "nvidia", "nvidia corporation", "intel", "amd", "d3dscache", "crashdumps",
    "comms", "connecteddevicesplatform", "publishers", "virtualstore", "placeholdertilelogofolder", "peerdistrepub", "tiledatalayer", "diagnostics",
    "squirreltemp", "pip", "npm", "node-gyp", "npm-cache", "yarn", "pnpm", "nuget", "cargo", "rustup", ".net", "dotnet", "python", "microsoft edge",
    "windows", "onedrive", "gh", "git", "ssh", "gnupg", "mcp", "powershell", "pcmasterclear", "pc master clear", "pcmasterclear2", "pc master clear 2",
    "uv", "android", "gradle", ".gradle", "jetbrains", "claude", "claude-data", "code", "docker", "ollama",
)
private val NOISE = setOf("version", "x64", "x86", "64-bit", "32-bit", "64bit", "32bit", "inc", "inc.", "llc", "ltd", "ltd.", "gmbh", "corp", "corp.", "corporation",
    "co", "co.", "s.a.", "sa", "s.l.", "srl", "limited", "bv", "b.v.", "the", "ag", "plc", "pty", "edition", "ver")
private val COMMON = setOf(
    "internet", "visual", "game", "games", "studio", "update", "updater", "driver", "drivers", "audio", "video", "media", "player", "mobile", "cloud", "office",
    "system", "security", "manager", "launcher", "client", "service", "services", "runtime", "tools", "tool", "helper", "plugin", "plugins", "online", "desktop",
    "control", "center", "centre", "assistant", "browser", "download", "downloads", "remote", "connect", "share", "sync", "backup", "free", "pro", "professional",
    "home", "smart", "power", "web", "network", "graphics", "sound", "display", "device", "devices", "support", "settings", "config", "server", "viewer", "editor",
    "reader", "converter", "recorder", "creator", "maker", "monitor", "utility", "utilities", "suite", "package", "framework", "library", "redistributable",
    "microsoft", "windows", "google", "apple", "adobe", "nvidia", "intel", "amd", "realtek", "sdk", "kit", "camera", "chat", "music", "photo", "photos", "files",
    "file", "disk", "data", "local", "user", "users", "common", "shared", "program", "programs", "application",
)

fun normName(name: String): String {
    var s = name.lowercase().replace(Regex("\\(.*?\\)"), " ").replace(Regex("[®™©]"), " ")
    val keep = s.split(Regex("[\\s_\\-.,]+")).map { it.trim() }.filter { it.isNotEmpty() && it !in NOISE && !Regex("v?\\d+([.\\d]*)?[a-z]?").matches(it) }
    return keep.joinToString(" ").trim()
}

fun nameMatches(folder: String, target: String): Boolean {
    val f = normName(folder); val t = normName(target)
    if (f.isEmpty() || t.isEmpty() || f in GENERIC) return false
    if (f == t || f.replace(" ", "") == t.replace(" ", "")) return f.replace(" ", "").length >= 3 && f !in COMMON
    val fw = f.split(" "); val tw = t.split(" ")
    val common: List<String> = when {
        fw.size < tw.size && tw.take(fw.size) == fw -> if (fw.size < 2) return false else fw
        tw.size < fw.size && fw.take(tw.size) == tw -> tw
        else -> return false
    }
    val text = common.joinToString(" ")
    if (text.replace(" ", "").length < 4 || text in GENERIC) return false
    if (common.size == 1 && (common[0] in COMMON || common[0].length < 5)) return false
    return true
}

class Installed(apps: List<AppInfo>, store: List<WinApp>) {
    private val names = ArrayList<String>(); private val publishers = ArrayList<String>(); private val texts = ArrayList<String>(); private val words = HashSet<String>()
    init {
        for (a in apps) { names += a.name; if (a.publisher.isNotBlank()) publishers += a.publisher; texts += "${a.location} ${a.uninstall} ${a.name}".lowercase() }
        for (s in store) { names += s.name; texts += s.name.lowercase() }
        (names + publishers).forEach { words += normName(it).split(" ") }
    }
    /** ¿Esta carpeta es de algo que SIGUE instalado? (criterio amplio: ante la duda, sí) */
    fun matches(folder: String): Boolean {
        val f = normName(folder)
        if (f.isEmpty()) return true
        if ((names + publishers).any { nameMatches(folder, it) }) return true
        val flat = f.replace(" ", "")
        if (flat.length >= 3) {
            if (names.any { flat in normName(it).replace(" ", "") }) return true
            if (flat in words) return true
            val low = folder.lowercase(); if (texts.any { low in it }) return true
        }
        return false
    }
}

class Leftover(val name: String, val path: String, val size: Long, val where: String, val days: Int)

class LeftoversState(private val scope: CoroutineScope) {
    val found = mutableStateListOf<Leftover>()
    val checked = mutableStateMapOf<String, Boolean>()
    var scanning by mutableStateOf(false)
    var done by mutableStateOf(false)
    var label by mutableStateOf("")
    var confirm by mutableStateOf(false)
    var working by mutableStateOf(false)
    var result by mutableStateOf<List<String>?>(null)
    @Volatile var cancel = false
    private var installed: Installed? = null

    val selected get() = found.filter { checked[it.path] == true }

    fun scan() {
        if (scanning) return
        scanning = true; done = false; cancel = false; found.clear(); checked.clear()
        scope.launch(Dispatchers.IO) {
            label = "Leyendo la lista de programas instalados..."
            val (apps, _) = readInstalledPrograms(); val store = readStoreApps(withSizes = false)
            val inst = Installed(apps, store); installed = inst
            // programas abiertos: nombre y carpeta del .exe
            val procs = powershell("Get-Process | Where-Object { \$_.Path } | ForEach-Object { \$_.Name + [char]1 + \$_.Path }", 40).text.lines()
                .mapNotNull { val x = it.split('\u0001'); if (x.size == 2) x[0].lowercase() to x[1] else null }
            val out = ArrayList<Leftover>()
            val minAge = System.currentTimeMillis() - 30L * 86400_000
            for ((tag, base) in listOf("Roaming" to ROAMING, "Local" to LOCAL, "LocalLow" to LOCALLOW)) {
                File(base).listFiles()?.filter { it.isDirectory }?.forEach { e ->
                    if (cancel) return@forEach
                    val n = normName(e.name); val low = e.name.lowercase()
                    if (n.isEmpty() || n in GENERIC || low in PROTECTED || n in PROTECTED || e.name.startsWith(".")) return@forEach
                    if (Safety.isReparse(e.path) || Safety.isSystem(e.path) || Safety.isPersonal(e.path)) return@forEach
                    if (inst.matches(e.name)) return@forEach
                    val flat = n.replace(" ", "").replace("-", "")
                    if (procs.any { (nm, exe) -> Safety.within(exe, e.path) || (flat.length >= 3 && nm.replace(" ", "").replace("-", "") == flat) }) return@forEach
                    label = "Mirando $tag\\${e.name}"
                    var size = 0L; var newest = e.lastModified()
                    walkFiles(e.path, cancelled = { cancel }) { f -> size += f.size; if (f.mtime > newest) newest = f.mtime }
                    if (size < 100 * 1024 || newest > minAge) return@forEach
                    out += Leftover(e.name, e.path, size, tag, ((System.currentTimeMillis() - newest) / 86400_000).toInt())
                }
            }
            out.sortByDescending { it.size }
            withContext(Dispatchers.Main) { found.addAll(out); scanning = false; done = !cancel; label = "" }
        }
    }

    fun rows() = selected.map { ConfirmRow("${it.where}\\${it.name}   [${it.path}]", it.size) }

    fun delete() {
        confirm = false; working = true
        val chosen = selected; val inst = installed
        scope.launch(Dispatchers.IO) {
            val bases = listOf(ROAMING, LOCAL, LOCALLOW).map(Safety::norm)
            val log = ArrayList<String>(); var freed = 0L; var ok = 0
            for (r in chosen) {
                // Revisión final justo antes de borrar: solo carpetas de primer nivel de AppData, nada genérico ni de un programa instalado.
                val parent = Safety.norm(File(r.path).parent ?: "")
                val name = File(r.path).name
                val safe = File(r.path).isDirectory && !Safety.isReparse(r.path) && parent in bases && normName(name) !in GENERIC && name.lowercase() !in PROTECTED &&
                    !Safety.isSystem(r.path) && !Safety.isPersonal(r.path) && (inst == null || !inst.matches(name))
                if (!safe) { log += "Saltado (no pasó la revisión de seguridad): ${r.path}"; continue }
                val o = powershell("Add-Type -AssemblyName Microsoft.VisualBasic; [Microsoft.VisualBasic.FileIO.FileSystem]::DeleteDirectory(${psq(r.path)}, 'OnlyErrorDialogs', 'SendToRecycleBin')", 180)
                if (o.ok) { ok++; freed += r.size; log += "A la Papelera: ${r.name} (${fmtSize(r.size)})" } else log += "No se pudo: ${r.name} → ${o.lastLine()}"
            }
            History.add("Restos de programas", freed, ok, "enviados a la Papelera")
            log.add(0, "Enviados a la Papelera: $ok de ${chosen.size} carpetas · ${fmtSize(freed)} (puedes recuperarlos desde la Papelera)")
            withContext(Dispatchers.Main) { working = false; result = log; found.removeAll { f -> log.any { it.startsWith("A la Papelera: ${f.name} ") } }; checked.clear() }
        }
    }
}

@Composable
fun LeftoversPage(s: LeftoversState, @Suppress("UNUSED_PARAMETER") apps: AppsState) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize()) {
        PageTitle("Restos de programas", "Carpetas de AppData de programas que ya no están instalados. Ninguna viene marcada; lo que marques va a la Papelera. No toca el registro.")
        Card(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(if (s.done) "${fmtNum(s.found.size)} carpetas · ${fmtSize(s.found.sumOf { it.size })}" else "Aún no se ha buscado", 18, p.text, bold = true)
                    T(if (s.scanning) s.label else "Seleccionado: ${fmtSize(s.selected.sumOf { it.size })}", 13, p.muted, maxLines = 1)
                }
                if (s.scanning) Btn("Cancelar", Kind.Ghost) { s.cancel = true }
                else {
                    Btn("Buscar", Kind.Primary, enabled = !s.working) { s.scan() }
                    Spacer(Modifier.width(8.dp))
                    Btn("Borrar marcados...", Kind.Green, enabled = s.selected.isNotEmpty() && !s.working) { s.confirm = true }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        ListBox(modifier = Modifier.weight(1f).fillMaxWidth()) {
            items(s.found.size) { i ->
                val r = s.found.getOrNull(i) ?: return@items
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Check(s.checked[r.path] == true) { v -> s.checked[r.path] = v }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        T(r.name, 15, p.text, bold = true, maxLines = 1)
                        T("No hay ningún programa instalado con este nombre y nada dentro cambió hace ${r.days} días o más.", 12, p.muted, maxLines = 1)
                        T(r.path, 11, p.muted, mono = true, maxLines = 1)
                    }
                    Btn("Ver", Kind.Ghost) { openFolder(r.path) }
                    T(fmtSize(r.size), 15, p.accent, bold = true, modifier = Modifier.padding(start = 12.dp))
                }
                Line()
            }
        }
    }
    if (s.confirm) {
        val rows = remember(s.confirm) { s.rows() }
        ConfirmDeleteDialog("¿Enviar a la Papelera?", rows, s.selected.sumOf { it.size }, rows.size,
            extra = "Van a la Papelera de Windows: puedes recuperarlos. Si un programa los sigue usando, los volverá a crear.",
            confirmText = "Sí, enviar a la Papelera", onConfirm = { s.delete() }, onCancel = { s.confirm = false })
    }
    s.result?.let { InfoDialog("Resultado", it) { s.result = null } }
}
