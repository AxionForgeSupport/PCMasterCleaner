package com.erick.pcmc2

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Cursor
import java.awt.GraphicsEnvironment

enum class Page(val label: String, val glyph: String) {
    CLEAN("Limpieza", ""), DISK("Disco", ""), GIGAS("Gigas ocultos", ""), FORECAST("Pronóstico", ""),
    HEALTH("Salud del disco", ""), DUP("Duplicados", ""), STARTUP("Inicio", ""), APPS("Apps", ""),
    LEFTOVERS("Restos de programas", ""), WINAPPS("Apps de Windows", ""), RESTORE("Restauración", ""), DOCKER("Docker e IA", ""), HISTORY("Historial", ""),
    MANUAL("Manual de usuario", ""), SETTINGS("Configuración", ""),
}

fun main(args: Array<String>) {
    if ("--selftest" in args) { selfTest(); return }
    if ("--selftest-delete" in args) { deleteSelfTest(); return }
    if ("--selftest-new" in args) { selfTestNew(); return }
    if ("--selftest-sched" in args) { selfTestSched(); return }
    if ("--scheduled" in args) { Scheduler.runScheduled(); return }
    System.setProperty("skiko.renderApi", "DIRECT3D")  // Windows: dibuja con la GPU, más fluido
    // Para pruebas: --page=settings --theme=glass abre esa pantalla/tema directamente.
    val startPage = args.firstOrNull { it.startsWith("--page=") }?.substringAfter("=")?.let { n -> Page.values().firstOrNull { it.name.equals(n, true) } }
        ?: if ("--scheduled-ask" in args) Page.CLEAN else Page.CLEAN
    val startTheme = args.firstOrNull { it.startsWith("--theme=") }?.substringAfter("=")
    val startLang = args.firstOrNull { it.startsWith("--lang=") }?.substringAfter("=")
    if (startLang != null) I18n.setLang(startLang, save = false)
    val askAtStart = "--scheduled-ask" in args
    args.firstOrNull { it.startsWith("--tab=") }?.substringAfter("=")?.let { SettingsTab.current = it }
    // Permiso de administrador desde el principio (como la app vieja). --no-admin-gate y la tarea programada «preguntar» no lo piden.
    val needAdmin = "--no-admin-gate" !in args && !askAtStart && !isAdmin()
    application {
        var mainOpen by remember { mutableStateOf(!needAdmin) }
        if (needAdmin && !mainOpen) {
            if (adminNoticeOn()) AdminGateWindow(onClose = ::exitApplication, onGranted = ::exitApplication)
            else LaunchedEffect(Unit) {
                // Sin el aviso informativo: Windows pide el permiso (UAC) directamente; si no se da, se abre en modo limitado
                if (withContext(Dispatchers.IO) { relaunchAsAdmin() }) exitApplication() else mainOpen = true
            }
        }
        if (mainOpen) {
            val state = rememberWindowState(size = DpSize(1240.dp, 800.dp), position = WindowPosition(Alignment.Center))
            Window(
                onCloseRequest = ::exitApplication, title = "$APP_NAME", state = state, icon = painterResource("icon.png"),
                undecorated = true, transparent = true,
            ) { App(startPage, startTheme, this, state, ::exitApplication, askAtStart) }
        }
    }
}

@Composable
fun App(startPage: Page, startTheme: String?, ws: FrameWindowScope, wstate: WindowState, onClose: () -> Unit, askAtStart: Boolean = false) {
    val scope = rememberCoroutineScope()
    var themeId by remember { mutableStateOf(startTheme ?: Config.get("theme", "dark")) }
    var backdropOk by remember { mutableStateOf(true) }
    val animated = rememberAnimatedPalette(themeId)
    var vidrio by remember { mutableStateOf(Config.get("vidrio", "1") != "0") }   // «Desenfoque de Windows» del tema Glass
    val palette = if ((!backdropOk || !vidrio) && animated.backdrop != Dwm.NONE) solidFallback(animated) else animated
    var page by remember { mutableStateOf(startPage) }
    var restoreOn by remember { mutableStateOf(Config.get("restore", "1") == "1") }
    var forecastRefresh by remember { mutableStateOf(0) }
    val admin by produceState(false) { value = withContext(Dispatchers.IO) { isAdmin() } }

    // Los estados viven aquí: al cambiar de pantalla no se pierde nada ni se vuelve a analizar.
    val clean = remember { CleanState(scope) }
    val gigas = remember { GigasState(scope) }
    val disk = remember { DiskState(scope) }
    val health = remember { HealthState(scope) }
    val dup = remember { DupState(scope) }
    val startup = remember { StartupState(scope) }
    val apps = remember { AppsState(scope) }
    val leftovers = remember { LeftoversState(scope) }
    val docker = remember { DockerState(scope) }
    val restore = remember { RestoreState(scope) }

    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { Forecast.record() }; forecastRefresh++ }
    // Programada con «preguntar»: la tarea abre la app ya analizando; el borrado sigue pidiendo tu confirmación.
    LaunchedEffect(askAtStart) {
        if (askAtStart) { val ids = Scheduler.load().cats; clean.cats.forEach { clean.selected[it.id] = it.id in ids }; page = Page.CLEAN; clean.scan() }
    }
    LaunchedEffect(themeId, vidrio) {
        val t = themeById(themeId)
        val type = if (!vidrio && t.backdrop != Dwm.NONE) Dwm.NONE else t.backdrop
        backdropOk = Dwm.backdrop(ws.window.windowHandle, type, t.dark) || type == Dwm.NONE
    }
    // Si la limpieza programada estaba activa pero Windows ya no tiene la tarea (p. ej. tras reinstalar), se vuelve a crear
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { val c = Scheduler.load(); if (c.active && Scheduler.nextRun() == null) Scheduler.apply(c) }
    }
    // Tamaño mínimo REAL de la ventana: el borde nativo de Windows también la redimensiona y no pasaba por el tope del arrastre propio
    LaunchedEffect(Unit) { ws.window.minimumSize = java.awt.Dimension(960, 620) }
    val maximized = wstate.placement == WindowPlacement.Maximized

    CompositionLocalProvider(LocalPalette provides palette) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().clip(RoundedCornerShape(if (maximized) 0.dp else 8.dp)).background(palette.bg)) {
                TitleBar(ws, wstate, onClose)
                Row(Modifier.weight(1f)) {
                    ThemedNav(themeId, NavCtx(page, { page = it }, admin))
                    Box(Modifier.weight(1f).fillMaxHeight().padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 18.dp)) {
                        PageHost(page) {
                            when (it) {
                                Page.CLEAN -> CleanPage(clean, admin, restoreOn) { page = Page.LEFTOVERS }
                                Page.DISK -> DiskPage(disk)
                                Page.GIGAS -> GigasPage(gigas) { page = Page.DOCKER }
                                Page.FORECAST -> ForecastPage(forecastRefresh) { scope.launch(Dispatchers.IO) { Forecast.record(true); withContext(Dispatchers.Main) { forecastRefresh++ } } }
                                Page.HEALTH -> HealthPage(health)
                                Page.DUP -> DupPage(dup)
                                Page.STARTUP -> StartupPage(startup)
                                Page.APPS -> AppsPage(apps) { page = Page.LEFTOVERS }
                                Page.WINAPPS -> WinAppsPage(apps)
                                Page.RESTORE -> RestorePage(restore, admin)
                                Page.LEFTOVERS -> LeftoversPage(leftovers, apps)
                                Page.DOCKER -> DockerIaPage(docker)
                                Page.HISTORY -> HistoryPage()
                                Page.MANUAL -> ManualPage()
                                Page.SETTINGS -> SettingsPage(themeId, { themeId = it; Config.set("theme", it) }, restoreOn, { restoreOn = it; Config.set("restore", if (it) "1" else "0") }, admin, vidrio, { vidrio = it; Config.set("vidrio", if (it) "1" else "0") })
                            }
                        }
                    }
                }
            }
            if (!maximized) ResizeEdges(wstate)
        }
    }
}

// ------------------------------------------------------------------------------------------ barra de título propia
@Composable
fun TitleBar(ws: FrameWindowScope, state: WindowState, onClose: () -> Unit) {
    val p = LocalPalette.current
    val maximized = state.placement == WindowPlacement.Maximized
    Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
        // Arrastrar la ventana por la barra (la ventana sin marco no lo trae)
        Row(
            Modifier.weight(1f).fillMaxHeight().padding(start = 12.dp)
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { toggleMaximize(ws, state) }) }
                .pointerInput(Unit) {
                    var start: java.awt.Point? = null; var win: java.awt.Point? = null
                    detectDragGestures(
                        onDragStart = { start = java.awt.MouseInfo.getPointerInfo().location; win = ws.window.location },
                        onDrag = { _, _ ->
                            val s = start; val w = win
                            if (s != null && w != null && state.placement != WindowPlacement.Maximized) {
                                val cur = java.awt.MouseInfo.getPointerInfo().location
                                ws.window.setLocation(w.x + cur.x - s.x, w.y + cur.y - s.y)
                            }
                        },
                    )
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(painterResource("icon.png"), null, Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            T("$APP_NAME", 12, p.muted)
        }
        CaptionButton("", p.text) { state.isMinimized = true }
        CaptionButton(if (maximized) "" else "", p.text) { toggleMaximize(ws, state) }
        CaptionButton("", p.text, danger = true, onClick = onClose)
    }
}

private fun toggleMaximize(ws: FrameWindowScope, state: WindowState) {
    if (state.placement == WindowPlacement.Maximized) state.placement = WindowPlacement.Floating
    else {
        // Que al maximizar no tape la barra de tareas
        try { ws.window.maximizedBounds = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds } catch (_: Exception) {}
        state.placement = WindowPlacement.Maximized
    }
}

@Composable
fun CaptionButton(glyph: String, color: Color, danger: Boolean = false, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hover by src.collectIsHoveredAsState()
    Box(
        Modifier.width(46.dp).fillMaxHeight().hoverable(src)
            .background(if (hover) (if (danger) Color(0xFFE81123) else Color.White.copy(alpha = 0.12f)) else Color.Transparent)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Glyph(glyph, 10, if (hover && danger) Color.White else color) }
}

/** Bordes finos para cambiar el tamaño de la ventana (la ventana sin marco de Windows no los trae). */
@Composable
fun ResizeEdges(state: WindowState) {
    val d = LocalDensity.current
    fun cur(c: Int) = PointerIcon(Cursor.getPredefinedCursor(c))
    fun resize(dx: Float, dy: Float) {
        val w = (state.size.width + with(d) { dx.toDp() }).coerceAtLeast(960.dp)
        val h = (state.size.height + with(d) { dy.toDp() }).coerceAtLeast(620.dp)
        state.size = DpSize(w, h)
    }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.align(Alignment.CenterEnd).width(5.dp).fillMaxHeight().pointerHoverIcon(cur(Cursor.E_RESIZE_CURSOR))
            .pointerInput(Unit) { detectDragGestures { _, drag -> resize(drag.x, 0f) } })
        Box(Modifier.align(Alignment.BottomCenter).height(5.dp).fillMaxWidth().pointerHoverIcon(cur(Cursor.S_RESIZE_CURSOR))
            .pointerInput(Unit) { detectDragGestures { _, drag -> resize(0f, drag.y) } })
        Box(Modifier.align(Alignment.BottomEnd).size(12.dp).pointerHoverIcon(cur(Cursor.SE_RESIZE_CURSOR))
            .pointerInput(Unit) { detectDragGestures { _, drag -> resize(drag.x, drag.y) } })
    }
}

/** Cambio de pantalla barato: solo una capa gráfica (opacidad + desplazamiento); no recompone nada por fotograma. */
@Composable
fun PageHost(page: Page, content: @Composable (Page) -> Unit) {
    val a = remember(page) { Animatable(0f) }
    LaunchedEffect(page) { a.animateTo(1f, tween(170, easing = FastOutSlowInEasing)) }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = a.value; translationX = (1f - a.value) * 28f }) { content(page) }
}
