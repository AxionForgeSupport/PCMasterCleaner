package com.erick.pcmc2

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale
import java.util.concurrent.TimeUnit

const val APP_NAME = "PC Master Cleaner"
const val APP_VERSION = "2.3.0"

val ENV: Map<String, String> = System.getenv()
fun env(name: String, def: String = ""): String = ENV[name] ?: ENV.entries.firstOrNull { it.key.equals(name, true) }?.value ?: def

val SYSROOT: String get() = env("SystemRoot", "C:\\Windows")
val SYSDRIVE: String get() = env("SystemDrive", "C:") + "\\"
val USER_HOME: String get() = System.getProperty("user.home")
val LOCAL: String get() = env("LOCALAPPDATA", "$USER_HOME\\AppData\\Local")
val ROAMING: String get() = env("APPDATA", "$USER_HOME\\AppData\\Roaming")
val PROGRAMDATA: String get() = env("ProgramData", "C:\\ProgramData")
val LOCALLOW: String get() = File(LOCAL).parent + "\\LocalLow"

fun join(a: String, b: String) = File(a, b).path

/** 1536 -> "1,5 KB". Usa coma decimal como en español. */
fun fmtSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var v = bytes.toDouble()
    var i = -1
    while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
    val txt = if (v >= 100) String.format(Locale.US, "%.0f", v) else if (v >= 10) String.format(Locale.US, "%.1f", v) else String.format(Locale.US, "%.2f", v)
    return txt.replace('.', ',') + " " + units[i]
}

fun fmtNum(n: Long): String = String.format(Locale.US, "%,d", n).replace(',', '.')
fun fmtNum(n: Int): String = fmtNum(n.toLong())

fun now(): String = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))

// ---------------------------------------------------------------- procesos sin ventana
private val tmpDir: File by lazy { File(dataDir(), "tmp").also { it.mkdirs() } }
private val vbs: File by lazy {
    File(tmpDir, "oculto.vbs").also {
        it.writeText("WScript.Quit CreateObject(\"WScript.Shell\").Run(\"cmd /c \"\"\" & WScript.Arguments(0) & \"\"\"\", 0, True)\r\n")
    }
}

data class Out(val code: Int, val text: String) {
    val ok get() = code == 0
    fun lastLine(): String = text.lines().map { it.trim() }.lastOrNull { it.isNotEmpty() }?.take(200) ?: "?"
}

/**
 * Ejecuta una línea de comandos SIN mostrar ventana (wscript es de interfaz gráfica, no abre consola).
 * Si wscript falla, cae al método directo.
 */
fun runCmd(commandLine: String, timeoutSec: Long = 60): Out {
    val id = System.nanoTime()
    val outF = File(tmpDir, "o$id.txt")
    val bat = File(tmpDir, "c$id.cmd")
    try {
        bat.writeText("@echo off\r\nchcp 65001 >nul\r\n$commandLine > \"${outF.path}\" 2>&1\r\nexit /b %errorlevel%\r\n", StandardCharsets.UTF_8)
        val p = ProcessBuilder("wscript.exe", "//B", "//Nologo", vbs.path, bat.path).start()
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            return Out(-2, "Tiempo agotado")
        }
        val text = if (outF.exists()) outF.readText(StandardCharsets.UTF_8) else ""
        return Out(p.exitValue(), text.trim())
    } catch (e: Exception) {
        return runDirect(listOf("cmd", "/c", commandLine), timeoutSec)
    } finally {
        outF.delete(); bat.delete()
    }
}

fun runDirect(args: List<String>, timeoutSec: Long = 60): Out = try {
    val p = ProcessBuilder(args).redirectErrorStream(true).start()
    val t = StringBuilder()
    val reader = Thread { p.inputStream.bufferedReader(StandardCharsets.UTF_8).forEachLine { t.appendLine(it) } }
    reader.isDaemon = true; reader.start()
    if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) { p.destroyForcibly(); Out(-2, "Tiempo agotado") }
    else { reader.join(2000); Out(p.exitValue(), t.toString().trim()) }
} catch (e: Exception) { Out(-1, e.message ?: "error") }

fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""

/** Ejecuta un script de PowerShell (sin ventana). */
fun powershell(script: String, timeoutSec: Long = 90): Out {
    val prefix = "[Console]::OutputEncoding=[System.Text.Encoding]::UTF8; \$ProgressPreference='SilentlyContinue'; "
    val enc = Base64.getEncoder().encodeToString((prefix + script).toByteArray(StandardCharsets.UTF_16LE))
    return runCmd("powershell -NoProfile -NonInteractive -ExecutionPolicy Bypass -EncodedCommand $enc", timeoutSec)
}

fun isAdmin(): Boolean = try {
    runDirect(listOf("cmd", "/c", "net session >nul 2>&1 && echo si"), 10).text.contains("si")
} catch (e: Exception) { false }

fun freeBytes(path: String): Long = try { File(path).usableSpace } catch (e: Exception) { 0 }
fun totalBytes(path: String): Long = try { File(path).totalSpace } catch (e: Exception) { 0 }

// ---------------------------------------------------------------- datos de la app
/**
 * Carpeta de datos. v2.3.0: se llama PCMasterCleaner. Si existe la anterior (PCMasterClear2) se JUNTA con la nueva sin perder nada:
 * los archivos que falten se pasan y, en config.properties, se agregan los ajustes que la nueva no tenga (tema, aviso de administrador...).
 * Cuando todo se pasó bien, la carpeta vieja se quita.
 */
private var datosRevisados = false
fun dataDir(): File {
    val nuevo = File(LOCAL, "PCMasterCleaner"); nuevo.mkdirs()
    if (!datosRevisados) {
        datosRevisados = true
        val viejo = File(LOCAL, "PCMasterClear2")
        if (viejo.isDirectory) try {
            var todoBien = true
            viejo.walkTopDown().filter { it.isFile }.forEach { f ->
                val rel = f.relativeTo(viejo).path
                val dest = File(nuevo, rel)
                try {
                    if (rel.equals("config.properties", true) && dest.exists()) {
                        val tengo = dest.readLines().mapNotNull { l -> l.split("=", limit = 2).takeIf { it.size == 2 }?.get(0) }.toSet()
                        val faltan = f.readLines().filter { l -> l.split("=", limit = 2).let { it.size == 2 && it[0] !in tengo } }
                        if (faltan.isNotEmpty()) dest.appendText((if (dest.readText().endsWith("\n") || dest.length() == 0L) "" else "\n") + faltan.joinToString("\n"))
                    } else if (!dest.exists()) { dest.parentFile.mkdirs(); f.copyTo(dest) }
                } catch (_: Exception) { todoBien = false }
            }
            if (todoBien) viejo.deleteRecursively()
        } catch (_: Exception) {}
    }
    return nuevo
}

object Config {
    private val f = File(dataDir(), "config.properties")
    private val map = HashMap<String, String>()
    init { try { if (f.exists()) f.readLines().forEach { l -> l.split("=", limit = 2).takeIf { it.size == 2 }?.let { map[it[0]] = it[1] } } } catch (_: Exception) {} }
    fun get(k: String, d: String = ""): String = map[k] ?: d
    fun set(k: String, v: String) { map[k] = v; try { f.writeText(map.entries.joinToString("\n") { "${it.key}=${it.value}" }) } catch (_: Exception) {} }
}

/** Historial: una línea por limpieza. fecha \t sección \t bytes \t cantidad \t nota */
object History {
    private val f = File(dataDir(), "historial.tsv")
    data class Entry(val date: String, val section: String, val freed: Long, val count: Int, val note: String, val log: String = "", val skipped: Int = 0)
    fun add(section: String, freed: Long, count: Int, note: String = "", log: String = "", skipped: Int = 0) {
        try { f.appendText("${now()}\t$section\t$freed\t$count\t${note.replace('\t', ' ').replace('\n', ' ')}\t$log\t$skipped\n") } catch (_: Exception) {}
    }
    fun all(): List<Entry> = try {
        if (!f.exists()) emptyList() else f.readLines().mapNotNull { l ->
            val p = l.split("\t"); if (p.size < 5) null else Entry(p[0], p[1], p[2].toLongOrNull() ?: 0, p[3].toIntOrNull() ?: 0, p[4], p.getOrElse(5) { "" }, p.getOrElse(6) { "0" }.toIntOrNull() ?: 0)
        }.reversed()
    } catch (_: Exception) { emptyList() }
    fun clear() { try { f.delete() } catch (_: Exception) {} }
}

fun openInExplorer(path: String) {
    try { ProcessBuilder("explorer.exe", "/select,", path).start() } catch (_: Exception) {}
}
fun openFolder(path: String) {
    try { ProcessBuilder("explorer.exe", path).start() } catch (_: Exception) {}
}

fun exists(p: String) = Files.exists(Paths.get(p))
