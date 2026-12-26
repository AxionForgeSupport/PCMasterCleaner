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

/** Reglas: qué carpetas NUNCA se tocan. Misma lógica que la versión Python. */
object Safety {
    fun norm(p: String): String = try { Paths.get(p).toAbsolutePath().normalize().toString().lowercase().trimEnd('\\') } catch (_: Exception) { p.lowercase() }

    fun within(path: String, root: String): Boolean {
        val p = norm(path); val r = norm(root)
        return p == r || p.startsWith("$r\\")
    }

    private fun knownDirs(): List<String> {
        val h = USER_HOME
        val out = mutableListOf<String>()
        for (n in listOf("Documents", "Desktop", "Pictures", "Videos", "Music", "Downloads", "OneDrive", "Favorites", "Contacts", "Saved Games", "Searches", "Links")) out += "$h\\$n"
        val pub = env("PUBLIC", "C:\\Users\\Public")
        for (n in listOf("Documents", "Desktop", "Pictures", "Videos", "Music", "Downloads")) out += "$pub\\$n"
        return out.map(::norm)
    }
    val personal: List<String> by lazy { knownDirs() }
    private val home by lazy { norm(USER_HOME) }

    private val system: List<String> by lazy {
        listOf(SYSROOT, env("ProgramFiles", "C:\\Program Files"), env("ProgramFiles(x86)", "C:\\Program Files (x86)"), PROGRAMDATA,
            "C:\\System Volume Information", "C:\\Recovery", "C:\\\$Recycle.Bin", "C:\\Boot", "C:\\EFI").map(::norm)
    }

    fun isPersonal(path: String): Boolean {
        val p = norm(path)
        if (personal.any { within(p, it) }) return true
        return File(p).parent?.let { norm(it) == home } == true  // archivos sueltos en la carpeta del usuario
    }

    fun isSystem(path: String): Boolean = system.any { within(path, it) }

    fun isReparse(path: String): Boolean = try {
        val a = Files.readAttributes(Paths.get(path), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        a.isSymbolicLink || a.isOther
    } catch (_: Exception) { true }

    /** Solo se limpia lo que está DENTRO de una ruta permitida y fuera de carpetas personales. */
    fun safeForCleaning(path: String, roots: List<String>): Boolean = !isPersonal(path) && roots.any { within(path, it) }

    /** Igual que [safeForCleaning] pero con las raíces ya normalizadas (rápido para miles de archivos). */
    fun safeFast(path: String, rootsNorm: List<String>): Boolean {
        val p = norm(path)
        if (personal.any { p == it || p.startsWith("$it\\") }) return false
        if (File(p).parent?.let { norm(it) == home } == true) return false
        return rootsNorm.any { p == it || p.startsWith("$it\\") }
    }
}

class FileEntry(val path: String, val size: Long, val mtime: Long)

/**
 * Recorre archivos sin seguir enlaces ni junctions. [onFile] se llama por cada archivo; devuelve false para parar.
 */
fun walkFiles(
    root: String,
    minAgeMs: Long = 0,
    excludes: List<String> = emptyList(),
    patterns: List<Regex>? = null,
    cancelled: () -> Boolean = { false },
    onFile: (FileEntry) -> Unit,
) {
    val rp: Path = try { Paths.get(root) } catch (_: Exception) { return }
    if (!Files.isDirectory(rp, LinkOption.NOFOLLOW_LINKS)) return
    if (Safety.isReparse(root)) return
    val ex = excludes.filter { it.isNotEmpty() }.map(Safety::norm)
    val now = System.currentTimeMillis()
    Files.walkFileTree(rp, object : SimpleFileVisitor<Path>() {
        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
            if (cancelled()) return FileVisitResult.TERMINATE
            if (attrs.isSymbolicLink || attrs.isOther) return FileVisitResult.SKIP_SUBTREE
            if (ex.isNotEmpty()) { val n = Safety.norm(dir.toString()); if (ex.any { n == it || n.startsWith("$it\\") }) return FileVisitResult.SKIP_SUBTREE }
            return FileVisitResult.CONTINUE
        }
        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            if (attrs.isSymbolicLink || attrs.isOther || !attrs.isRegularFile) return FileVisitResult.CONTINUE
            if (minAgeMs > 0 && now - attrs.lastModifiedTime().toMillis() < minAgeMs) return FileVisitResult.CONTINUE
            if (patterns != null) { val n = file.fileName.toString().lowercase(); if (patterns.none { it.matches(n) }) return FileVisitResult.CONTINUE }
            onFile(FileEntry(file.toString(), attrs.size(), attrs.lastModifiedTime().toMillis()))
            return FileVisitResult.CONTINUE
        }
        override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult = FileVisitResult.CONTINUE
    })
}

fun treeSize(root: String, cancelled: () -> Boolean = { false }): Pair<Long, Int> {
    var total = 0L; var n = 0
    walkFiles(root, cancelled = cancelled) { total += it.size; n++ }
    return total to n
}

fun reasonOf(e: Exception): String = when {
    e is java.nio.file.NoSuchFileException -> "ya no existe"
    e is java.nio.file.AccessDeniedException -> "acceso denegado (en uso o protegido)"
    e is java.nio.file.FileSystemException && (e.message ?: "").contains("being used") -> "en uso por otro programa"
    e is java.nio.file.DirectoryNotEmptyException -> "no está vacía"
    else -> (e.message ?: e.javaClass.simpleName).take(120)
}

/** Borra un archivo. Devuelve (ok, motivo). Quita el atributo de solo lectura y reintenta una vez. */
fun deleteFile(path: String): Pair<Boolean, String> {
    val p = Paths.get(path)
    return try { Files.delete(p); true to "" }
    catch (e: java.nio.file.NoSuchFileException) { true to "ya no existía" }
    catch (e: Exception) {
        try { File(path).setWritable(true); Files.delete(p); true to "" } catch (e2: Exception) { false to reasonOf(e2) }
    }
}

/** Quita carpetas vacías DENTRO de las raíces (nunca la raíz). */
fun removeEmptyDirs(roots: List<String>) {
    for (root in roots) {
        val rp = Paths.get(root)
        if (!Files.isDirectory(rp, LinkOption.NOFOLLOW_LINKS) || Safety.isReparse(root)) continue
        try {
            Files.walkFileTree(rp, object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes) =
                    if (attrs.isSymbolicLink || attrs.isOther) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE
                override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                    if (dir != rp && !Safety.isPersonal(dir.toString())) try { Files.delete(dir) } catch (_: Exception) {}
                    return FileVisitResult.CONTINUE
                }
                override fun visitFileFailed(file: Path, exc: IOException) = FileVisitResult.CONTINUE
            })
        } catch (_: Exception) {}
    }
}
