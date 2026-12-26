package com.erick.pcmc2

import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/** Un elemento de la lista que se muestra ANTES de borrar. */
class CItem(val path: String, val size: Long, val label: String = path, val tree: Boolean = false, val action: Boolean = false)

class CleanResult {
    var freed = 0L
    val deleted = ArrayList<Pair<String, Long>>()
    val skipped = ArrayList<Pair<String, String>>()
    val notes = ArrayList<String>()
}

private const val HOUR = 60L * 60 * 1000

fun existingDirs(vararg p: String) = p.filter { it.isNotEmpty() && File(it).isDirectory }
fun existingDirs(p: List<String>) = p.filter { it.isNotEmpty() && File(it).isDirectory }

/** Carpetas hijas de [parent] cuyo nombre cumple [name]. */
fun globDirs(parent: String, name: Regex): List<String> =
    File(parent).listFiles()?.filter { it.isDirectory && name.matches(it.name) }?.map { it.path } ?: emptyList()

fun globFiles(parent: String, name: Regex): List<String> =
    File(parent).listFiles()?.filter { it.isFile && name.matches(it.name) }?.map { it.path } ?: emptyList()

fun runningProcesses(): Set<String> {
    val o = runCmd("tasklist /fo csv /nh", 25)
    return o.text.lines().mapNotNull { Regex("^\"([^\"]+)\"").find(it)?.groupValues?.get(1)?.lowercase() }.toSet()
}

fun deleteTree(path: String, onSkip: (String, String) -> Unit) {
    val rp = Paths.get(path)
    if (Safety.isReparse(path)) { onSkip(path, "es un enlace, no se toca"); return }
    try {
        Files.walkFileTree(rp, object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (attrs.isSymbolicLink || attrs.isOther) { onSkip(dir.toString(), "es un enlace, no se toca"); return FileVisitResult.SKIP_SUBTREE }
                return FileVisitResult.CONTINUE
            }
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                if (attrs.isSymbolicLink || attrs.isOther) { onSkip(file.toString(), "es un enlace, no se toca"); return FileVisitResult.CONTINUE }
                val (ok, why) = deleteFile(file.toString()); if (!ok) onSkip(file.toString(), why)
                return FileVisitResult.CONTINUE
            }
            override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult { onSkip(file.toString(), reasonOf(exc)); return FileVisitResult.CONTINUE }
            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                try { Files.delete(dir) } catch (_: Exception) {}
                return FileVisitResult.CONTINUE
            }
        })
    } catch (e: Exception) { onSkip(path, reasonOf(e)) }
}

abstract class Category(
    val id: String, val name: String, val desc: String,
    val defaultOn: Boolean = true, val warning: String = "",
    val minAgeMs: Long = 0, val patterns: List<Regex>? = null,
) {
    var note: String = ""
    open fun roots(): List<String> = emptyList()
    open fun excludes(): List<String> = emptyList()
    /** Programas que, si están abiertos, impiden limpiar todo (nombre del .exe -> nombre bonito). */
    open val exes: Map<String, String> = emptyMap()

    open fun scan(seen: MutableSet<String>, procs: Set<String>, cancelled: () -> Boolean): List<CItem> {
        note = ""
        val out = ArrayList<CItem>()
        for (r in roots()) {
            if (cancelled()) break
            val f = File(r)
            if (f.isFile) {
                val k = Safety.norm(r)
                if (seen.add(k) && !Safety.isReparse(r)) out += CItem(r, f.length())
                continue
            }
            walkFiles(r, minAgeMs, excludes(), patterns, cancelled) { e ->
                if (seen.add(Safety.norm(e.path))) out += CItem(e.path, e.size)
            }
        }
        val open = exes.filter { it.key in procs }.values.toSet()
        if (open.isNotEmpty() && out.isNotEmpty()) note = "Abiertos: ${open.joinToString(", ")}. Ciérralos para limpiar más."
        return out
    }

    open fun before(log: (String) -> Unit) {}
    open fun after(log: (String) -> Unit) {}

    open fun clean(items: List<CItem>, log: (String) -> Unit, progress: (Int, Int) -> Unit, cancelled: () -> Boolean): CleanResult {
        val res = CleanResult()
        val rootsN = roots().map(Safety::norm)
        before(log)
        try {
            for ((n, it) in items.withIndex()) {
                if (cancelled()) { res.notes += "Cancelado por el usuario"; break }
                if (n % 20 == 0) progress(n, items.size)
                if (!Safety.safeFast(it.path, rootsN)) { res.skipped += it.path to "fuera de las rutas permitidas (protegido)"; continue }
                if (!Files.exists(Paths.get(it.path), LinkOption.NOFOLLOW_LINKS)) continue
                if (Safety.isReparse(it.path)) { res.skipped += it.path to "es un enlace, no se toca"; continue }
                val (ok, why) = deleteFile(it.path)
                if (ok) { res.freed += it.size; res.deleted += it.path to it.size } else res.skipped += it.path to why
            }
            progress(items.size, items.size)
            removeEmptyDirs(roots().filter { File(it).isDirectory })
        } finally { after(log) }
        return res
    }
}

// ----------------------------------------------------------------------------- categorías
class WinTemp : Category("win_temp", "Archivos temporales de Windows", "C:\\Windows\\Temp y la carpeta temporal de tu usuario (%TEMP%).", minAgeMs = HOUR) {
    override fun roots(): List<String> {
        val r = mutableListOf(join(SYSROOT, "Temp"))
        val t = env("TEMP")
        if (t.isNotEmpty() && Safety.norm(t) != Safety.norm(join(LOCAL, "Temp"))) r += t
        return r
    }
}

class AppTemp : Category("app_temp", "Archivos temporales de aplicaciones", "%LOCALAPPDATA%\\Temp: restos que dejan los programas e instaladores.", minAgeMs = HOUR) {
    override fun excludes() = listOf(dataDir().path)  // nunca la carpeta de la propia app
    override fun roots() = listOf(join(LOCAL, "Temp"))
}

class InternetTemp : Category("inetcache", "Archivos temporales de internet", "Caché de internet de Windows (INetCache). Nunca toca contraseñas, cookies ni favoritos.") {
    override fun roots() = existingDirs(join(LOCAL, "Microsoft\\Windows\\INetCache"))
}

class Prefetch : Category("prefetch", "Prefetch", "Datos de arranque rápido de programas. Windows los vuelve a crear; la primera vez algunos programas abren un poco más lento.",
    defaultOn = false, patterns = listOf(Regex(".*\\.pf"))) {
    override fun roots() = listOf(join(SYSROOT, "Prefetch"))
}

class RecycleBin : Category("recycle", "Papelera de reciclaje", "Vacía la Papelera. Lo que está ahí ya no se podrá recuperar.") {
    override fun roots() = ('C'..'Z').map { "$it:\\\$Recycle.Bin" }.filter { File(it).exists() }
}

private fun chromiumProfiles(userData: String): List<String> =
    File(userData).listFiles()?.filter { it.isDirectory && File(it, "Preferences").isFile }?.map { it.path } ?: emptyList()

private val CHROMIUM_CACHE = listOf("Cache", "Code Cache", "GPUCache", "DawnCache", "DawnGraphiteCache", "DawnWebGPUCache",
    "Service Worker\\CacheStorage", "Service Worker\\ScriptCache")
private val CHROMIUM_ROOT_CACHE = listOf("ShaderCache", "GrShaderCache", "GraphiteDawnCache")
private fun chromiumCache(base: String) = (CHROMIUM_CACHE + CHROMIUM_ROOT_CACHE).map { join(base, it) }

private val BROWSERS get() = mapOf("Chrome" to join(LOCAL, "Google\\Chrome\\User Data"), "Edge" to join(LOCAL, "Microsoft\\Edge\\User Data"))

class BrowserCache : Category("browsers", "Caché de navegadores", "Caché de Chrome, Edge y Firefox. NO toca cookies, contraseñas, historial ni marcadores.") {
    override val exes = mapOf("chrome.exe" to "Chrome", "msedge.exe" to "Edge", "firefox.exe" to "Firefox")
    override fun roots(): List<String> {
        val r = mutableListOf<String>()
        for (ud in BROWSERS.values) {
            for (prof in chromiumProfiles(ud)) r += CHROMIUM_CACHE.map { join(prof, it) }
            r += CHROMIUM_ROOT_CACHE.map { join(ud, it) }
        }
        for (prof in globDirs(join(LOCAL, "Mozilla\\Firefox\\Profiles"), Regex(".*"))) r += listOf("cache2", "startupCache", "thumbnails", "jumpListCache").map { join(prof, it) }
        return existingDirs(r)
    }
}

class BrowserCookies : Category("cookies", "Cookies de navegadores (opcional)", "Borra las cookies de Chrome, Edge y Firefox: se cerrará tu sesión en las páginas web. Las contraseñas guardadas NO se tocan.",
    defaultOn = false, warning = "Vas a borrar las COOKIES de tus navegadores.\n\nEsto cierra tu sesión en todas las páginas (correo, redes sociales, bancos...) y tendrás que volver a entrar.\nTus contraseñas guardadas NO se borran.") {
    override val exes = mapOf("chrome.exe" to "Chrome", "msedge.exe" to "Edge", "firefox.exe" to "Firefox")
    override fun roots(): List<String> {
        val r = mutableListOf<String>()
        for (ud in BROWSERS.values) for (prof in chromiumProfiles(ud))
            for (f in listOf("Network\\Cookies", "Network\\Cookies-journal", "Cookies", "Cookies-journal")) r += join(prof, f)
        for (prof in globDirs(join(ROAMING, "Mozilla\\Firefox\\Profiles"), Regex(".*")))
            for (f in listOf("cookies.sqlite", "cookies.sqlite-wal", "cookies.sqlite-shm")) r += join(prof, f)
        return r.filter { File(it).isFile }
    }
}

private fun steamDir(): String {
    val pf86 = env("ProgramFiles(x86)", "C:\\Program Files (x86)")
    return listOf(join(pf86, "Steam"), join(env("ProgramFiles", "C:\\Program Files"), "Steam")).firstOrNull { File(it).isDirectory } ?: ""
}

class SteamCache : Category("steam", "Caché de Steam", "Caché web y temporales del cliente de Steam, registros y volcados de errores. Nunca toca los juegos instalados ni las partidas guardadas.") {
    override val exes = mapOf("steam.exe" to "Steam", "steamwebhelper.exe" to "Steam")
    override fun roots(): List<String> {
        val st = steamDir(); val r = mutableListOf<String>()
        if (st.isNotEmpty()) r += listOf(join(st, "appcache\\httpcache"), join(st, "logs"), join(st, "dumps"))
        val hc = join(LOCAL, "Steam\\htmlcache")
        r += chromiumCache(hc) + chromiumCache(join(hc, "Default"))
        return existingDirs(r)
    }
}

class DiscordCache : Category("discord", "Caché de Discord", "Imágenes, archivos temporales y datos en caché de Discord. Nunca toca los mensajes ni la cuenta (no se cierra la sesión).") {
    override val exes = mapOf("discord.exe" to "Discord", "discordptb.exe" to "Discord PTB", "discordcanary.exe" to "Discord Canary")
    override fun roots() = existingDirs(listOf("discord", "discordptb", "discordcanary").flatMap { chromiumCache(join(ROAMING, it)) })
}

class SpotifyCache : Category("spotify", "Caché de Spotify", "Música y datos temporales que Spotify guarda al reproducir. Nunca toca la música descargada para escuchar sin conexión ni la cuenta.") {
    override val exes = mapOf("spotify.exe" to "Spotify")
    override fun roots(): List<String> {
        val bases = mutableListOf(join(LOCAL, "Spotify"))
        for (pkg in globDirs(join(LOCAL, "Packages"), Regex("SpotifyAB\\.SpotifyMusic_.*"))) bases += join(pkg, "LocalCache\\Spotify")
        val r = mutableListOf<String>()
        for (b in bases) { r += join(b, "Data"); r += chromiumCache(join(b, "Browser")); r += chromiumCache(join(b, "Default")) }
        return existingDirs(r)
    }
}

class ZoomCache : Category("zoom", "Caché de Zoom", "Archivos temporales y registros de Zoom. Nunca toca las grabaciones guardadas.") {
    override val exes = mapOf("zoom.exe" to "Zoom")
    override fun roots(): List<String> {
        val z = join(ROAMING, "Zoom")
        return existingDirs(join(z, "logs"), join(z, "Temp"), join(z, "data\\WebviewCache"), join(z, "data\\WebviewCacheX86"), join(z, "data\\WebviewCacheX64"))
    }
}

class TeamsCache : Category("teams", "Caché de Microsoft Teams", "Archivos temporales y datos en caché de Teams (clásico y nuevo). Nunca toca los archivos ni los chats.") {
    override val exes = mapOf("teams.exe" to "Teams", "ms-teams.exe" to "Teams")
    override fun roots(): List<String> {
        val old = join(ROAMING, "Microsoft\\Teams")
        val r = chromiumCache(old).toMutableList(); r += join(old, "tmp")
        for (pkg in globDirs(join(LOCAL, "Packages"), Regex("MSTeams_.*"))) {
            val web = join(pkg, "LocalCache\\Microsoft\\MSTeams\\EBWebView")
            r += chromiumCache(web) + chromiumCache(join(web, "Default"))
        }
        return existingDirs(r)
    }
}

class OfficeCache : Category("office", "Caché de Office", "Caché de complementos, servicios web y registros de Microsoft Office. Nunca toca tus documentos.") {
    override fun roots(): List<String> {
        val off = join(LOCAL, "Microsoft\\Office")
        val r = mutableListOf<String>()
        for (ver in globDirs(off, Regex("1\\d\\.0"))) {
            val wef = join(ver, "Wef")
            File(wef).listFiles()?.filter { !it.name.equals("webview2", true) }?.forEach { r += it.path }
            r += join(ver, "WebServiceCache"); r += join(ver, "Floodgate")
        }
        r += join(off, "OTele"); r += join(off, "SolutionPackages")
        r += join(LOCAL, "Microsoft\\Windows\\INetCache\\Content.MSO")
        return r.filter { File(it).exists() }
    }
}

class OneDriveCache : Category("onedrive", "Caché de OneDrive", "Registros y archivos temporales de la app de OneDrive. Nunca toca tus archivos (siguen en la nube y en tu carpeta OneDrive).") {
    override fun roots(): List<String> {
        val od = join(LOCAL, "Microsoft\\OneDrive")
        return existingDirs(listOf(join(od, "logs"), join(od, "setup\\logs")) + chromiumCache(join(od, "EBWebView\\Default")))
    }
}

class StoreCache : Category("storecache", "Caché de la Tienda de Windows", "Caché de la Microsoft Store (lo mismo que hace WSReset). Nunca toca las apps instaladas.") {
    override fun roots(): List<String> {
        val r = mutableListOf<String>()
        for (pkg in globDirs(join(LOCAL, "Packages"), Regex("Microsoft\\.WindowsStore_.*"))) r += listOf(join(pkg, "LocalCache"), join(pkg, "AC\\INetCache"), join(pkg, "TempState"))
        return existingDirs(r)
    }
}

class WindowsUpdate : Category("winupdate", "Restos de Windows Update", "Descargas ya instaladas en C:\\Windows\\SoftwareDistribution\\Download. Se detiene el servicio de Windows Update mientras se limpia.") {
    override fun roots() = listOf(join(SYSROOT, "SoftwareDistribution\\Download"))
    override fun before(log: (String) -> Unit) { log("Deteniendo el servicio Windows Update..."); runCmd("net stop wuauserv", 120); runCmd("net stop bits", 120) }
    override fun after(log: (String) -> Unit) { log("Arrancando de nuevo el servicio Windows Update..."); runCmd("net start bits", 120); runCmd("net start wuauserv", 120) }
}

class WinLogs : Category("logs", "Archivos de registro (logs)", "Registros de Windows en C:\\Windows\\Logs, incluidos los registros CBS.", minAgeMs = 24 * HOUR) {
    override fun roots() = listOf(join(SYSROOT, "Logs"))
    override fun excludes() = listOf(join(SYSROOT, "Logs\\MeasuredBoot"))
}

class MemoryDumps : Category("dumps", "Volcados de memoria y minidumps", "Archivos que Windows guarda cuando hay una pantalla azul (C:\\Windows\\Minidump, MEMORY.DMP).") {
    override fun roots(): List<String> {
        val r = mutableListOf(join(SYSROOT, "Minidump"), join(SYSROOT, "MEMORY.DMP"))
        File(join(SYSROOT, "LiveKernelReports")).walkTopDown().maxDepth(3).filter { it.isFile && it.extension.equals("dmp", true) }.forEach { r += it.path }
        return r.filter { File(it).exists() }
    }
}

class ThumbCache : Category("thumbs", "Caché de miniaturas e iconos", "Miniaturas de fotos y videos e IconCache.db. Windows las vuelve a crear. Algunas están en uso por el Explorador y se saltan.") {
    override fun roots(): List<String> {
        val exp = join(LOCAL, "Microsoft\\Windows\\Explorer")
        return (globFiles(exp, Regex("(?i)thumbcache_.*\\.db")) + globFiles(exp, Regex("(?i)iconcache_.*\\.db")) + join(LOCAL, "IconCache.db")).filter { File(it).isFile }
    }
}

class ShaderCache : Category("shaders", "Caché de sombreadores DirectX", "Caché de gráficos de DirectX y de tu tarjeta (NVIDIA, AMD o Intel). Se vuelve a generar al jugar.",
    warning = "La caché de gráficos se vuelve a armar sola. Al abrir tus juegos por primera vez pueden dar tironcitos mientras se recrea.") {
    override fun roots(): List<String> = existingDirs(
        join(LOCAL, "D3DSCache"), join(LOCAL, "NVIDIA\\DXCache"), join(LOCAL, "NVIDIA\\GLCache"), join(LOCALLOW, "NVIDIA\\PerDriverVersion\\DXCache"),
        join(LOCAL, "AMD\\DxCache"), join(LOCAL, "AMD\\DxcCache"), join(LOCAL, "AMD\\GLCache"), join(LOCAL, "AMD\\VkCache"), join(LOCALLOW, "Intel\\ShaderCache"))
}

class DeliveryOpt : Category("delivery", "Optimización de entrega", "Archivos de actualizaciones que Windows comparte con otras PCs. Se pueden borrar sin problema.") {
    override fun roots() = existingDirs(
        join(SYSROOT, "ServiceProfiles\\NetworkService\\AppData\\Local\\Microsoft\\Windows\\DeliveryOptimization\\Cache"),
        join(SYSROOT, "SoftwareDistribution\\DeliveryOptimization"))
}

class CrashReports : Category("crash", "Informes de errores y bloqueos", "Informes que se guardan cuando un programa se cierra solo (Reporte de errores de Windows y CrashDumps).") {
    override fun roots(): List<String> {
        val r = mutableListOf<String>()
        for (wer in listOf(join(PROGRAMDATA, "Microsoft\\Windows\\WER"), join(LOCAL, "Microsoft\\Windows\\WER"))) for (d in listOf("ReportArchive", "ReportQueue", "Temp")) r += join(wer, d)
        r += join(LOCAL, "CrashDumps")
        return existingDirs(r)
    }
}

class Hibernation : Category("hiberfil", "Archivo de hibernación", "C:\\hiberfil.sys: el archivo que Windows usa para hibernar. Al borrarlo se DESACTIVA la hibernación.", defaultOn = false,
    warning = "Vas a borrar el archivo de hibernación (hiberfil.sys).\n\nPara eso se DESACTIVA la hibernación de Windows: el equipo ya no podrá hibernar (y el «Inicio rápido» también se apaga). Puedes volver a activarla con el comando «powercfg /hibernate on».") {
    override fun roots() = listOf(join(SYSDRIVE, "hiberfil.sys"))
    override fun scan(seen: MutableSet<String>, procs: Set<String>, cancelled: () -> Boolean): List<CItem> {
        val f = File(SYSDRIVE, "hiberfil.sys")
        return if (f.exists()) listOf(CItem(f.path, f.length(), "${f.path}   (se desactiva la hibernación)", action = true)) else emptyList()
    }
    override fun clean(items: List<CItem>, log: (String) -> Unit, progress: (Int, Int) -> Unit, cancelled: () -> Boolean): CleanResult {
        val res = CleanResult(); if (items.isEmpty()) return res
        log("Desactivando la hibernación (powercfg /hibernate off)...")
        val o = runCmd("powercfg /hibernate off", 120)
        if (!File(SYSDRIVE, "hiberfil.sys").exists()) { res.freed = items[0].size; res.deleted += items[0].path to items[0].size }
        else res.skipped += items[0].path to "Windows no quitó el archivo (código ${o.code}; necesita administrador)"
        return res
    }
}

class OldWindows : Category("oldwin", "Instalaciones antiguas de Windows", "Windows.old, \$Windows.~BT y \$Windows.~WS. Si los borras ya no podrás volver a la versión anterior de Windows.", defaultOn = false,
    warning = "Vas a borrar la instalación ANTERIOR de Windows (Windows.old y carpetas de actualización).\n\nDespués ya NO podrás volver a la versión anterior de Windows desde Configuración.\nTu Windows actual y tus archivos no se tocan.") {
    private val folders = listOf("Windows.old", "\$Windows.~BT", "\$Windows.~WS")
    override fun roots() = folders.map { join(SYSDRIVE, it) }.filter { File(it).isDirectory }
    override fun scan(seen: MutableSet<String>, procs: Set<String>, cancelled: () -> Boolean): List<CItem> =
        roots().filter { !Safety.isReparse(it) }.map { r -> val (s, n) = treeSize(r, cancelled); CItem(r, s, "$r   (carpeta completa: ${fmtNum(n)} archivos)", tree = true) }
    override fun clean(items: List<CItem>, log: (String) -> Unit, progress: (Int, Int) -> Unit, cancelled: () -> Boolean): CleanResult {
        val res = CleanResult()
        for ((n, it) in items.withIndex()) {
            if (cancelled()) break
            progress(n, items.size)
            val p = it.path
            if (Safety.norm(File(p).parent ?: "") != Safety.norm(SYSDRIVE) || File(p).name !in folders || Safety.isReparse(p)) { res.skipped += p to "ruta no permitida"; continue }
            val before = freeBytes(SYSDRIVE)
            log("Borrando $p...")
            deleteTree(p) { f, why -> res.skipped += f to why }
            val freed = (freeBytes(SYSDRIVE) - before).coerceAtLeast(0)
            if (!File(p).exists()) { res.freed += freed; res.deleted += p to it.size }
            else { val left = treeSize(p).first; res.freed += (it.size - left).coerceAtLeast(0); res.deleted += "$p (parcial)" to (it.size - left).coerceAtLeast(0) }
        }
        return res
    }
}

class ComponentStore : Category("dism", "Limpieza del almacén de componentes (DISM)", "Quita versiones viejas de componentes de Windows que ya fueron reemplazadas. Puede tardar de 5 a 30 minutos.", defaultOn = false,
    warning = "Se ejecutará: DISM /Online /Cleanup-Image /StartComponentCleanup\n\nEs seguro y lo hace el propio Windows, pero puede tardar de 5 a 30 minutos. No apagues la PC mientras tanto.") {
    override fun scan(seen: MutableSet<String>, procs: Set<String>, cancelled: () -> Boolean): List<CItem> {
        note = "El tamaño se mide al terminar"
        return listOf(CItem("DISM", 0, "Acción: DISM /Online /Cleanup-Image /StartComponentCleanup (el tamaño se mide al terminar)", action = true))
    }
    override fun clean(items: List<CItem>, log: (String) -> Unit, progress: (Int, Int) -> Unit, cancelled: () -> Boolean): CleanResult {
        val res = CleanResult(); progress(0, 1)
        val before = freeBytes(SYSDRIVE)
        log("Ejecutando DISM (puede tardar varios minutos, no cierres el programa)...")
        val o = runCmd(q(join(SYSROOT, "System32\\Dism.exe")) + " /Online /Cleanup-Image /StartComponentCleanup", 3 * 3600)
        val freed = (freeBytes(SYSDRIVE) - before).coerceAtLeast(0)
        if (o.ok) { res.freed = freed; res.deleted += "DISM StartComponentCleanup" to freed } else res.skipped += "DISM StartComponentCleanup" to "DISM devolvió el código ${o.code} (necesita administrador)"
        return res
    }
}

fun allCategories(): List<Category> = listOf(
    WinTemp(), AppTemp(), InternetTemp(), Prefetch(), RecycleBin(), BrowserCache(), BrowserCookies(),
    SteamCache(), DiscordCache(), SpotifyCache(), ZoomCache(), TeamsCache(), OfficeCache(), OneDriveCache(),
    StoreCache(), WindowsUpdate(), WinLogs(), MemoryDumps(), ThumbCache(), ShaderCache(), DeliveryOpt(),
    Hibernation(), OldWindows(), CrashReports(), ComponentStore())
