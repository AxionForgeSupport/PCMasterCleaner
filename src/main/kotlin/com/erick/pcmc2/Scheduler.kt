package com.erick.pcmc2

import java.io.File

/**
 * LIMPIEZA PROGRAMADA con el Programador de tareas de Windows (schtasks.exe, herramienta oficial).
 * Esta app no escribe en el registro: es Windows quien guarda su propia tarea.
 *
 * Dos modos:
 *  - «ask»  (por defecto): a la hora elegida se ABRE la app, analiza y te muestra la lista; tú confirmas.
 *  - «auto»: limpia sola SOLO las categorías seguras que marcaste (sin cookies, hibernación, Windows.old, DISM
 *    ni Papelera). Solo se puede activar después de ver y aceptar esa lista.
 */
object Scheduler {
    const val TASK = "PC Master Cleaner - Limpieza programada"
    private const val OLD_TASK = "PC Master Clear 2 - Limpieza programada"   // nombre anterior (2.1/2.2): se quita al guardar
    private fun dropOld() { if (runCmd("schtasks /query /TN \"$OLD_TASK\"", 30).ok) runCmd("schtasks /delete /TN \"$OLD_TASK\" /F", 30) }

    /** Categorías que se pueden limpiar sin nadie delante y sin permisos de administrador. */
    val SAFE_IDS = listOf("win_temp", "app_temp", "inetcache", "browsers", "thumbs", "shaders", "crash", "steam", "discord",
        "spotify", "zoom", "teams", "storecache", "onedrive", "office")

    val DAY_CODES = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
    val DAY_FULL = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")
    val DAY_NAMES = listOf("Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom")

    data class Cfg(
        val active: Boolean = false, val freq: String = "semanal", val day: Int = 0, val hour: Int = 3, val minute: Int = 0,
        val mode: String = "ask", val cats: List<String> = SAFE_IDS,
    )

    fun load(): Cfg {
        fun g(k: String, d: String) = Config.get("prog_$k", d)
        val freq = g("freq", "semanal").takeIf { it in listOf("diaria", "semanal", "mensual") } ?: "semanal"
        val day = (g("day", "0").toIntOrNull() ?: 0).let { if (freq == "semanal") it.coerceIn(0, 6) else it.coerceIn(1, 28) }.let { if (freq == "mensual" && it < 1) 1 else it }
        return Cfg(
            g("active", "0") == "1", freq, day, (g("hour", "3").toIntOrNull() ?: 3).coerceIn(0, 23), (g("minute", "0").toIntOrNull() ?: 0).coerceIn(0, 59),
            if (g("mode", "ask") == "auto") "auto" else "ask", g("cats", SAFE_IDS.joinToString(",")).split(",").filter { it in SAFE_IDS },
        )
    }

    fun save(c: Cfg) {
        Config.set("prog_active", if (c.active) "1" else "0"); Config.set("prog_freq", c.freq); Config.set("prog_day", c.day.toString())
        Config.set("prog_hour", c.hour.toString()); Config.set("prog_minute", c.minute.toString()); Config.set("prog_mode", c.mode)
        Config.set("prog_cats", c.cats.joinToString(","))
    }

    private fun exePath(): String? {
        val cmd = ProcessHandle.current().info().command().orElse("")
        return if (cmd.endsWith("PC Master Cleaner.exe", true)) cmd else null
    }

    /** Crea/actualiza la tarea (si está activa) o la borra. Devuelve (ok, detalle). */
    fun apply(c: Cfg): Pair<Boolean, String> {
        dropOld()
        if (!c.active) return remove()
        val exe = exePath() ?: return false to "La limpieza programada solo funciona con la app instalada (no desde el modo de desarrollo)."
        val st = "%02d:%02d".format(c.hour, c.minute)
        val sched = when (c.freq) { "semanal" -> "/SC WEEKLY /D ${DAY_CODES[c.day]} /ST $st"; "mensual" -> "/SC MONTHLY /D ${c.day} /ST $st"; else -> "/SC DAILY /ST $st" }
        val arg = if (c.mode == "auto") "--scheduled" else "--scheduled-ask"
        val o = runCmd("schtasks /create /F /TN \"$TASK\" /TR \"\\\"$exe\\\" $arg\" $sched /IT", 60)
        return o.ok to o.lastLine()
    }

    fun remove(): Pair<Boolean, String> {
        dropOld()
        if (!runCmd("schtasks /query /TN \"$TASK\"", 30).ok) return true to ""
        val o = runCmd("schtasks /delete /TN \"$TASK\" /F", 30)
        return o.ok to o.lastLine()
    }

    /** Próxima ejecución según Windows, o null si no hay tarea. */
    fun nextRun(): String? {
        val o = runCmd("schtasks /query /TN \"$TASK\" /FO LIST /V", 30)
        if (!o.ok) return null
        return o.text.lines().firstOrNull { it.trim().startsWith("Next Run Time", true) || it.trim().startsWith("Hora próxima", true) || it.trim().startsWith("Próxima", true) }?.substringAfter(":")?.trim() ?: "—"
    }

    /** Modo automático: sin ventana. Limpia solo lo marcado y lo seguro, y lo guarda en el Historial. */
    fun runScheduled() {
        val c = load()
        val log = File(dataDir(), "limpieza-programada.log")
        val lines = ArrayList<String>()
        fun w(s: String) { lines += s; try { log.appendText("${now()}  $s\n") } catch (_: Exception) {} }
        if (!c.active || c.mode != "auto") { w("Tarea ejecutada pero no está activa en modo automático: no se hace nada."); return }
        var freed = 0L; var count = 0
        try {
            val procs = runningProcesses()
            val seen = HashSet<String>()
            for (cat in allCategories().filter { it.id in c.cats && it.id in SAFE_IDS }) {
                val items = cat.scan(seen, procs) { false }
                if (items.isEmpty()) continue
                val r = cat.clean(items, {}, { _, _ -> }, { false })
                freed += r.freed; count += r.deleted.size
                w("${cat.name}: ${fmtSize(r.freed)} · borrados ${r.deleted.size} · saltados ${r.skipped.size}")
            }
        } catch (e: Exception) { w("Error: ${e.message}") }
        w("Total liberado: ${fmtSize(freed)}")
        History.add("Limpieza programada", freed, count, "automática", Logs.save("limpieza_programada", lines))
    }
}
