package com.erick.pcmc2

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.system.exitProcess


/** Prueba por consola, SOLO LECTURA: cada pantalla analiza y se imprime lo que encontró (no borra nada). */
fun selfTest() {
    val sc = kotlinx.coroutines.CoroutineScope(Dispatchers.Default)
    fun waitFor(what: String, cond: () -> Boolean) { val t = System.currentTimeMillis(); while (!cond() && System.currentTimeMillis() - t < 240_000) Thread.sleep(300); println("[$what] ${(System.currentTimeMillis() - t)} ms") }
    val d = DockerState(sc); d.scan(); waitFor("docker/ollama/npm") { d.done }
    println("  nota docker: ${d.dockerNote} | ollama: ${d.ollamaNote}")
    d.items.forEach { println("  ${it.kind} ${it.name} ${fmtSize(it.size)} ${it.blocked}") }
    val a = AppsState(sc); a.load(); a.loadWin(); waitFor("apps") { !a.loading && !a.wLoading }
    println("  programas: ${a.apps.size} (primeros: ${a.apps.take(3).joinToString { it.name + " " + fmtSize(it.size) }}) · appx: ${a.winApps.size}")
    val st = StartupState(sc); st.load(); waitFor("inicio") { !st.loading }
    println("  inicio: ${st.items.size} ${st.items.take(3).joinToString { it.name }}")
    val h = HealthState(sc); h.load(); waitFor("salud") { !h.loading }
    println("  discos: ${h.disks.joinToString { it.name + " " + it.health + " " + it.temp + "C wear=" + it.wear + " h=" + it.hours }} ${h.note}")
    val g = GigasState(sc); g.scan(); waitFor("gigas") { g.done || !g.scanning }
    g.found.forEach { println("  ${it.kind} ${it.name} ${fmtSize(it.size)} borrable=${it.deletable}") }
    println("admin=${isAdmin()}  runCmd sin ventana: ${runCmd("echo hola").text}")
    kotlin.system.exitProcess(0)
}

/** Prueba del borrado en carpetas CREADAS POR LA PRUEBA (nunca datos reales): valida la regla de carpetas personales. */
fun deleteSelfTest() {
    class Probe(val root: String) : Category("probe", "probe", "probe") { override fun roots() = listOf(root) }
    fun make(dir: File): File { dir.mkdirs(); File(dir, "sub").mkdirs(); File(dir, "a.tmp").writeText("x".repeat(1000)); File(dir, "sub/b.tmp").writeText("y".repeat(2000)); return dir }
    // 1) carpeta permitida (Temp): debe borrar y liberar 3000 bytes
    val ok = make(File(LOCAL, "Temp/pmc2_selftest_ok"))
    val c1 = Probe(ok.path); val it1 = c1.scan(HashSet(), emptySet()) { false }
    val r1 = c1.clean(it1, {}, { _, _ -> }, { false })
    println("TEMP permitido: encontrados=${it1.size} borrados=${r1.deleted.size} liberado=${r1.freed} saltados=${r1.skipped.size} existe_carpeta=${ok.exists()} archivos_restantes=${ok.walkTopDown().count { it.isFile }}")
    ok.deleteRecursively()
    // 2) carpeta PERSONAL (Escritorio): NO debe borrar nada
    val bad = make(File(USER_HOME, "Desktop/__pmc2_selftest_personal__"))
    val c2 = Probe(bad.path); val it2 = c2.scan(HashSet(), emptySet()) { false }
    val r2 = c2.clean(it2, {}, { _, _ -> }, { false })
    println("PERSONAL (Escritorio): encontrados=${it2.size} borrados=${r2.deleted.size} saltados=${r2.skipped.size} (${r2.skipped.firstOrNull()?.second}) archivos_restantes=${bad.walkTopDown().count { it.isFile }}")
    bad.deleteRecursively()
    // 3) enlace/junction: no se debe seguir
    val real = make(File(LOCAL, "Temp/pmc2_selftest_real")); val holder = File(LOCAL, "Temp/pmc2_selftest_junction"); holder.mkdirs()
    val link = File(holder, "enlace")
    runDirect(listOf("cmd", "/c", "mklink", "/J", link.path, real.path), 15)
    val c3 = Probe(holder.path); val it3 = c3.scan(HashSet(), emptySet()) { false }; val r3 = c3.clean(it3, {}, { _, _ -> }, { false })
    println("JUNCTION: encontrados=${it3.size} (debe ser 0) archivos_reales_intactos=${real.walkTopDown().count { it.isFile }} (debe ser 2)")
    runDirect(listOf("cmd", "/c", "rmdir", link.path), 15); holder.deleteRecursively(); real.deleteRecursively()
    kotlin.system.exitProcess(0)
}


/** Prueba de solo lectura de Restos de programas e Inicio (no borra ni desactiva nada). */
fun selfTestNew() {
    val sc = kotlinx.coroutines.CoroutineScope(Dispatchers.Default)
    fun waitFor(c: () -> Boolean) { val t = System.currentTimeMillis(); while (!c() && System.currentTimeMillis() - t < 300_000) Thread.sleep(300) }
    val l = LeftoversState(sc); l.scan(); waitFor { l.done || (!l.scanning && l.found.isNotEmpty()) }
    println("restos: ${l.found.size} carpetas"); l.found.take(15).forEach { println("  ${it.where}\${it.name}  ${fmtSize(it.size)}  hace ${it.days} días") }
    val s = StartupState(sc); s.load(); waitFor { !s.loading }
    println("inicio: ${s.items.groupBy { it.kind }.mapValues { it.value.size }}"); s.items.filter { it.kind != "INFO" }.forEach { println("  [${it.kind}] ${it.name}  ${it.command.take(70)}") }
    println("tarea programada actual: ${Scheduler.nextRun()}  cfg=${Scheduler.load()}")
    kotlin.system.exitProcess(0)
}

/** Prueba de la tarea programada con la app INSTALADA: crea la tarea, la lee y la quita. Resultado en un archivo. */
fun selfTestSched() {
    val out = File(dataDir(), "selftest-sched.txt"); out.writeText("")
    fun w(s: String) = out.appendText(s + "\n")
    val before = Scheduler.load()
    val cfg = before.copy(active = true, freq = "semanal", day = 0, hour = 3, minute = 0, mode = "ask")
    val (ok, why) = Scheduler.apply(cfg); w("crear: ok=$ok $why")
    w("próxima ejecución: ${Scheduler.nextRun()}")
    val (ok2, why2) = Scheduler.remove(); w("quitar: ok=$ok2 $why2")
    w("después de quitar: ${Scheduler.nextRun()}")
    kotlin.system.exitProcess(0)
}
