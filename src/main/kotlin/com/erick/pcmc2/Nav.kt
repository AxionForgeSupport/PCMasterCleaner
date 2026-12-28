package com.erick.pcmc2

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.animateColorAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Typeface
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicText

/**
 * MENÚS POR TEMA (copiados de la app vieja): cada tema navega distinto.
 *  - Modo oscuro: riel negro de todo el alto, iconos que se pliegan/expanden.
 *  - Modo claro: óvalo blanco flotante con el activo como círculo negro.
 *  - Glass: píldora de cristal con buscador y secciones.
 *  - Medianoche: barra de vidrio curva con perfil, submenú y tarjeta de disco.
 *  - Atardecer: barra de cuero con moneda dorada, secciones y tarjeta crema del disco.
 */
const val DONATE_URL = "https://paypal.me/ErickTavares"
fun openDonate() { try { java.awt.Desktop.getDesktop().browse(java.net.URI(DONATE_URL)) } catch (_: Exception) {} }

const val LOCAL_TEXT = "100% local · sin anuncios · sin telemetría"
const val ADMIN_TEXT = "Sin administrador: algunas limpiezas se saltan"
const val DONATE_TEXT = "Donar para el cafecito"

val NAV_SECTIONS: List<Pair<String, List<Page>>> = listOf(
    "PRINCIPAL" to listOf(Page.CLEAN, Page.DISK, Page.GIGAS, Page.FORECAST, Page.HEALTH, Page.DUP),
    "PROGRAMAS" to listOf(Page.STARTUP, Page.APPS, Page.WINAPPS, Page.DOCKER),
    "SISTEMA" to listOf(Page.RESTORE, Page.HISTORY),
    "AYUDA" to listOf(Page.MANUAL),
)
val NAV_PAGES: List<Page> = NAV_SECTIONS.flatMap { it.second }

// Iconos de Segoe Fluent Icons
const val G_LOGO = "\uE74D"
const val G_HEART = "\uEB51"
const val G_WARN = "\uE7BA"
const val G_LOCK = "\uE72E"
const val G_SEARCH = "\uE721"
const val G_LEFT = "\uE76B"
const val G_RIGHT = "\uE76C"
const val G_DOWN = "\uE70D"
const val G_DISK = "\uEDA2"

private fun hx(s: String) = Color(("ff" + s.removePrefix("#")).toLong(16).toInt())
private fun versionText() = (if (I18n.isEn) "version " else "versión ") + APP_VERSION

class NavCtx(val current: Page, val onSelect: (Page) -> Unit, val admin: Boolean)

/** Estado plegado/expandido de cada menú (se recuerda entre aperturas). */
class Flag(private val key: String, default: Boolean) {
    var on by mutableStateOf(Config.get(key, if (default) "1" else "0") == "1")
    fun toggle() { on = !on; Config.set(key, if (on) "1" else "0") }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Tip(text: String, content: @Composable () -> Unit) {
    TooltipArea(
        tooltip = {
            Box(Modifier.clip(RoundedCornerShape(6.dp)).background(hx("#1c1c21")).padding(horizontal = 9.dp, vertical = 5.dp)) { T(text, 12, hx("#f4f4f6")) }
        },
        delayMillis = 350, tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(16.dp, 8.dp)), content = content,
    )
}

/** Fila clicable con fondo que cambia al pasar el mouse. */
@Composable
fun Hit(modifier: Modifier, shape: Shape, bg: Color, hoverBg: Color, border: Color? = null, onClick: (() -> Unit)?, content: @Composable RowScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }
    val hover by src.collectIsHoveredAsState()
    val pal = LocalPalette.current
    val fx = (hover && onClick != null)
    var m = modifier.hoverable(src).themeHoverLift(pal, fx).clip(shape).background(if (fx) hoverBg else bg).themeHoverFx(pal, fx, shape)
    if (border != null) m = m.border(1.dp, border, shape)
    if (onClick != null) m = m.clickable(interactionSource = src, indication = null, onClick = onClick)
    Row(m, verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
private fun Serif(text: String, size: Int, color: Color, bold: Boolean = true, modifier: Modifier = Modifier) {
    BasicText(tr(text), modifier, style = TextStyle(color = color, fontSize = size.sp, fontFamily = SerifFont, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal), maxLines = 1, overflow = TextOverflow.Clip)
}

private val SerifFont: FontFamily by lazy {
    val tf = org.jetbrains.skia.FontMgr.default.matchFamilyStyle("Georgia", org.jetbrains.skia.FontStyle.NORMAL)
    if (tf == null) FontFamily.Serif else FontFamily(Typeface(tf))
}

private val diskInfo: Pair<Long, Long> by lazy { val t = totalBytes("C:\\"); (t - freeBytes("C:\\")) to t }
private fun diskPct() = if (diskInfo.second > 0) (diskInfo.first * 100.0 / diskInfo.second).toInt() else 0
private fun diskText() = if (I18n.isEn) "Disk C: ${diskPct()} % used" else "Disco C: ${diskPct()} % usado"

@Composable
fun ThemedNav(themeId: String, ctx: NavCtx) {
    when (themeId) {
        "dark" -> RailNav(RAIL_DARK, false, 214, "nav_dark_exp", ctx)
        "light" -> RailNav(RAIL_LIGHT, true, 228, "nav_light_exp", ctx)
        "glass", "liquid" -> GlassNav(ctx)
        "medianoche" -> CurvedNav(ctx)
        "atardecer" -> FolioNav(ctx)
        else -> GlassNav(ctx)
    }
}

// ------------------------------------------------------------------------------------------ Oscuro y Claro: el riel
class RailLook(val rail: Color, val edge: Color, val icon: Color, val iconOn: Color, val hover: Color, val active: Color, val logo: Color, val title: Color, val warn: Color)
val RAIL_DARK = RailLook(hx("#121214"), hx("#2b2b31"), hx("#9d9da8"), hx("#ffffff"), hx("#25252b"), hx("#f26b5b"), hx("#f26b5b"), hx("#ffffff"), hx("#ffc857"))
val RAIL_LIGHT = RailLook(hx("#fbfaf8"), hx("#dedbd4"), hx("#3b3b3b"), hx("#ffffff"), hx("#ecebe6"), hx("#111111"), hx("#2f6b52"), hx("#161616"), hx("#b36b00"))

@Composable
private fun RailItem(look: RailLook, glyph: String, label: String, active: Boolean, exp: Boolean, tint: Color? = null, bold: Boolean = false, tip: String = label, onClick: (() -> Unit)?) {
    val fg = if (active) look.iconOn else tint ?: look.icon
    val row: @Composable () -> Unit = {
        Hit(Modifier.padding(horizontal = 11.dp, vertical = 1.dp).fillMaxWidth().height(40.dp), RoundedCornerShape(20.dp),
            if (active) look.active else Color.Transparent, if (active) look.active else look.hover, onClick = onClick) {
            Box(Modifier.width(40.dp).fillMaxHeight(), contentAlignment = Alignment.Center) { Glyph(glyph, 18, fg) }
            if (exp) T(label, 13, if (active || bold) (if (active) look.iconOn else look.title) else fg, bold = active || bold, maxLines = 1)
        }
    }
    if (exp) row() else Tip(tip) { row() }
}

@Composable
fun RailNav(look: RailLook, floating: Boolean, expandedW: Int, flagKey: String, ctx: NavCtx) {
    val flag = remember(flagKey) { Flag(flagKey, false) }
    val exp = flag.on
    val w by animateDpAsState(if (exp) expandedW.dp else 62.dp, tween(200, easing = FastOutSlowInEasing))
    val shape = RoundedCornerShape(31.dp)
    val local = tr(LOCAL_TEXT); val adminTxt = tr(ADMIN_TEXT)
    Column(Modifier.fillMaxHeight().padding(start = 8.dp, top = 14.dp, bottom = 14.dp).width(w)) {
        if (floating) Box(Modifier.fillMaxWidth().height(52.dp)) { RailItem(look, G_APPICON, "PC Master Cleaner", false, exp, tint = look.logo, bold = true, tip = "PC Master Cleaner · ${versionText()}", onClick = null) }
        Column(Modifier.weight(1f).fillMaxWidth().clip(shape).background(look.rail).border(1.dp, look.edge, shape).padding(vertical = 10.dp)) {
            if (!floating) RailItem(look, G_APPICON, "PC Master Cleaner", false, exp, tint = look.logo, bold = true, tip = "PC Master Cleaner · ${versionText()}", onClick = null)
            // flecha para plegar / expandir, en la misma columna que los iconos
            Box(Modifier.padding(start = 17.dp, top = 2.dp, bottom = 6.dp)) {
                Tip(if (exp) "Plegar menú" else "Expandir menú") {
                    Hit(Modifier.size(28.dp), CircleShape, look.hover, look.edge, onClick = { flag.toggle() }) {
                        Box(Modifier.fillMaxHeight().width(28.dp), contentAlignment = Alignment.Center) { Glyph(if (exp) G_LEFT else G_RIGHT, 11, look.icon) }
                    }
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                NAV_PAGES.forEach { pg -> RailItem(look, pg.glyph, pg.label, pg == ctx.current, exp) { ctx.onSelect(pg) } }
            }
            Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(look.edge))
            if (!floating) {
                if (!ctx.admin) RailItem(look, G_WARN, "Solo ver", false, exp, tint = look.warn, tip = adminTxt, onClick = null)
                RailItem(look, G_LOCK, "100% local", false, exp, tip = local, onClick = null)
            }
            RailItem(look, G_HEART, DONATE_TEXT, false, exp, onClick = { openDonate() })
            RailItem(look, Page.SETTINGS.glyph, Page.SETTINGS.label, ctx.current == Page.SETTINGS, exp) { ctx.onSelect(Page.SETTINGS) }
        }
        if (floating) Column(Modifier.padding(top = 6.dp)) {
            if (!ctx.admin) RailItem(look, G_WARN, "Solo ver", false, exp, tint = look.warn, tip = adminTxt, onClick = null)
            RailItem(look, G_LOCK, "100% local", false, exp, tip = local, onClick = null)
        }
    }
}

// ------------------------------------------------------------------------------------------ Glass: panel de cristal con pastilla líquida
private val LiquidEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** Etiqueta flotante de cristal que aparece a la derecha del icono cuando el panel está angosto. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GlassTip(text: String, content: @Composable () -> Unit) {
    val dark = LocalPalette.current.dark
    TooltipArea(
        tooltip = {
            val shape = RoundedCornerShape(12.dp)
            Box(
                Modifier.clip(shape)
                    .background(if (dark) Color(0xE60E1626) else Color(0xF2FFFFFF))
                    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.22f else 0.5f), Color.White.copy(alpha = 0.04f))))
                    .border(1.dp, if (dark) Color.White.copy(alpha = 0.40f) else Color(0x33000000), shape)
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) { T(text, 12, if (dark) Color.White else Color(0xFF13233A), bold = true, maxLines = 1) }
        },
        delayMillis = 120,
        tooltipPlacement = TooltipPlacement.ComponentRect(anchor = Alignment.CenterEnd, alignment = Alignment.CenterEnd, offset = DpOffset(10.dp, 0.dp)),
        content = content,
    )
}

/** La pastilla: ocupa exactamente una fila y se desliza suave de una a otra (posición y alto con la misma animación, sin estirarse). */
@Composable
private fun LiquidPill(top: Float, bottom: Float, alpha: Float, dark: Boolean, accent: Color, snap: Boolean, strength: Float = 1f) {
    val spec: androidx.compose.animation.core.AnimationSpec<Float> = if (snap) androidx.compose.animation.core.snap() else tween(220, easing = LiquidEase)
    val topY by animateFloatAsState(top, spec)
    val hgt by animateFloatAsState((bottom - top).coerceAtLeast(1f), spec)
    val botY = topY + hgt
    val shape = RoundedCornerShape(14.dp)
    val fill = if (dark) Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.16f)))
               else Brush.verticalGradient(listOf(accent.copy(alpha = 0.26f), accent.copy(alpha = 0.12f)))
    val edge = if (dark) Color.White.copy(alpha = 0.55f) else accent.copy(alpha = 0.45f)
    Box(
        Modifier.padding(horizontal = 8.dp).fillMaxWidth()
            .layout { m, c ->
                val h = (botY - topY).coerceAtLeast(1f).toInt()
                val pl = m.measure(Constraints.fixed(c.maxWidth, h))
                layout(c.maxWidth, h) { pl.place(0, 0) }
            }
            .graphicsLayer { translationY = topY; this.alpha = alpha * strength }
            .clip(shape).background(fill).border(1.dp, edge, shape)
    )
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun GlassNav(ctx: NavCtx) {
    val p = LocalPalette.current
    val flag = remember { Flag("nav_glass_exp", false) }
    val exp = flag.on
    val w by animateDpAsState(if (exp) 224.dp else 68.dp, spring(dampingRatio = 0.82f, stiffness = 230f))
    val prog = ((w.value - 68f) / (224f - 68f)).coerceIn(0f, 1f)
    var query by remember { mutableStateOf("") }
    val shape = RoundedCornerShape(28.dp)
    val frameBrush = Brush.verticalGradient(listOf(Color.White.copy(alpha = if (p.dark) 0.60f else 0.9f), Color.White.copy(alpha = if (p.dark) 0.14f else 0.5f)))
    val actFg = if (p.dark) Color.White else p.accent

    // posición de cada fila (para la pastilla) y fila bajo el mouse
    val rects = remember { mutableStateMapOf<String, Pair<Float, Float>>() }
    // El scroll mueve las filas con una capa y NO avisa a onGloballyPositioned: se guardan las coordenadas y se recalculan al desplazar.
    val coords = remember { HashMap<String, androidx.compose.ui.layout.LayoutCoordinates>() }
    val navScroll = rememberScrollState()
    var viewport by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var panelCoords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    var scrollView by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    fun refresh() {
        val pc = panelCoords ?: return
        coords.forEach { (k, c) ->
            if (c.isAttached && pc.isAttached) {
                val v = (c.positionInRoot().y - pc.positionInRoot().y) to c.size.height.toFloat()
                if (rects[k] != v) rects[k] = v
            }
        }
        val sc = scrollView
        if (sc != null && sc.isAttached && pc.isAttached) {
            val t = sc.positionInRoot().y - pc.positionInRoot().y
            val vv = t to (t + sc.size.height)
            if (viewport != vv) viewport = vv
        }
    }
    LaunchedEffect(Unit) { snapshotFlow { navScroll.value }.collect { refresh() } }
    var hovered by remember { mutableStateOf<String?>(null) }
    var panelY by remember { mutableStateOf(0f) }
    var tipKey by remember { mutableStateOf<String?>(null) }
    var tipText by remember { mutableStateOf("") }
    val activeKey = ctx.current.name
    // la pastilla queda fija en la pantalla abierta: solo se mueve al hacer clic (el mouse solo ilumina suave la fila)
    // marca fuerte fija en la pantalla abierta (solo cambia con clic) + marca suave que sigue al puntero y se desvanece al salir del panel
    var lastHover by remember { mutableStateOf<String?>(null) }
    var panelHover by remember { mutableStateOf(false) }
    val pillKey = activeKey

    @Composable
    fun item(key: String, glyph: String, label: String, tip: String = label, height: Int = 40, onClick: (() -> Unit)?) {
        val src = remember { MutableInteractionSource() }
        val hover by src.collectIsHoveredAsState()
        val clickable = onClick != null
        LaunchedEffect(hover) {
            if (hover) { tipKey = key; tipText = tip } else if (tipKey == key) tipKey = null
        }
        DisposableEffect(key) { onDispose { rects.remove(key); coords.remove(key); if (hovered == key) hovered = null; if (tipKey == key) tipKey = null } }
        val under = clickable && pillKey == key
        val soft by animateFloatAsState(if (hover && clickable && !under) 1f else 0f, tween(180))
        val fg by animateColorAsState(if (under || (hover && clickable)) actFg else p.text, tween(180))
        val row: @Composable () -> Unit = {
            Box(
                Modifier.padding(horizontal = 8.dp, vertical = 1.dp).fillMaxWidth().height(height.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .onGloballyPositioned { c -> coords[key] = c; refresh() }
                    .hoverable(src)
                    .onPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Enter) { if (clickable) { hovered = key; lastHover = key } }
                    .onPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Exit) { if (hovered == key) hovered = null }
                    .then(if (clickable) Modifier.clickable(interactionSource = src, indication = null, onClick = onClick!!) else Modifier),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (key == activeKey) Box(Modifier.padding(start = 1.dp).width(3.dp).height(16.dp).clip(RoundedCornerShape(2.dp)).background(p.accent))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(52.dp).fillMaxHeight(), contentAlignment = Alignment.Center) { Glyph(glyph, 17, fg) }
                    T(label, 13, fg, bold = key == activeKey, maxLines = 1, modifier = Modifier.graphicsLayer { alpha = prog })
                }
            }
        }
        row()
    }

    BoxWithConstraints(Modifier.fillMaxHeight().padding(12.dp).zIndex(10f)) {
        Box(
            Modifier.width(w).heightIn(max = maxHeight).clip(shape)
                .background(p.sidebar)
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (p.dark) 0.16f else 0.35f), Color.White.copy(alpha = if (p.dark) 0.04f else 0.1f))))
                .border(1.2.dp, frameBrush, shape)
                .onGloballyPositioned { panelY = it.positionInRoot().y; panelCoords = it; refresh() }
                .onPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Enter) { panelHover = true }
                .onPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Exit) { panelHover = false }
        ) {
            // marca suave que sigue al puntero
            val softTgt = lastHover?.let { rects[it] }
            val softA by animateFloatAsState(if (panelHover && softTgt != null) 1f else 0f, tween(if (panelHover) 160 else 380))
            class LastSoft { var v: Pair<Float, Float>? = null }
            val ls0 = remember { LastSoft() }
            if (softTgt != null) ls0.v = softTgt
            val softShown = ls0.v
            if (softShown != null && softA > 0.001f) LiquidPill(softShown.first, softShown.first + softShown.second, softA, p.dark, p.accent, navScroll.isScrollInProgress, 0.4f)
            // pastilla líquida detrás de las filas
            val tgt = rects[pillKey] ?: rects[activeKey]
            val vp = viewport
            val inScroll = NAV_PAGES.any { it.name == pillKey }
            val hiddenByScroll = inScroll && tgt != null && vp != null && (tgt.first + tgt.second / 2f < vp.first || tgt.first + tgt.second / 2f > vp.second)
            class Last { var v: Pair<Float, Float>? = null }
            val last = remember { Last() }
            if (tgt != null) last.v = tgt
            val shown = last.v
            if (shown != null) LiquidPill(shown.first, shown.first + shown.second, if (tgt != null && !hiddenByScroll) 1f else 0f, p.dark, p.accent, navScroll.isScrollInProgress)

            Column(Modifier.padding(vertical = 10.dp)) {
                // cabecera
                if (exp) Row(Modifier.padding(horizontal = 12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(G_APPICON, 34, p.accent)
                    Column(Modifier.padding(start = 8.dp).weight(1f)) { T(APP_NAME, 14, p.text, bold = true, maxLines = 1); T(versionText(), 10, p.muted, maxLines = 1) }
                    Tip("Plegar menú") { Hit(Modifier.size(28.dp), RoundedCornerShape(10.dp), p.card2, p.border, onClick = { flag.toggle() }) { Box(Modifier.fillMaxHeight().width(28.dp), contentAlignment = Alignment.Center) { Glyph(G_LEFT, 11, p.text) } } }
                } else Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    GlassTip("$APP_NAME · ${versionText()}") { Glyph(G_APPICON, 34, p.accent) }
                    Spacer(Modifier.height(6.dp))
                    GlassTip("Expandir menú") { Hit(Modifier.size(28.dp), RoundedCornerShape(10.dp), p.card2, p.border, onClick = { flag.toggle() }) { Box(Modifier.fillMaxHeight().width(28.dp), contentAlignment = Alignment.Center) { Glyph(G_RIGHT, 11, p.text) } } }
                }
                Spacer(Modifier.height(6.dp))
                // buscador
                if (exp) Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp).fillMaxWidth().height(34.dp).clip(RoundedCornerShape(12.dp)).background(p.card2).border(1.dp, p.border, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) T("Buscar pantallas", 12, p.muted)
                    BasicTextField(query, { query = it }, singleLine = true, textStyle = TextStyle(color = p.text, fontSize = 12.sp, fontFamily = UiFont), cursorBrush = SolidColor(p.text), modifier = Modifier.fillMaxWidth())
                } else item("search", G_SEARCH, "Buscar pantallas") { flag.toggle() }
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().height(1.dp).background(p.border))
                // pantallas
                Column(Modifier.weight(1f, fill = false).onGloballyPositioned { scrollView = it; refresh() }.verticalScroll(navScroll)) {
                    if (exp) {
                        val q = query.trim().lowercase()
                        var any = false
                        NAV_SECTIONS.forEach { (title, pages) ->
                            val shownPages = pages.filter { q.isEmpty() || tr(it.label).lowercase().contains(q) }
                            if (shownPages.isNotEmpty()) {
                                any = true
                                T(title, 10, p.muted, bold = true, modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 2.dp))
                                shownPages.forEach { pg -> item(pg.name, pg.glyph, pg.label) { ctx.onSelect(pg) } }
                            }
                        }
                        if (!any) T("Ninguna pantalla coincide", 11, p.muted, modifier = Modifier.padding(16.dp))
                    } else NAV_PAGES.forEach { pg -> item(pg.name, pg.glyph, tr(pg.label)) { ctx.onSelect(pg) } }
                }
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().height(1.dp).background(p.border))
                // pie: avisos, Donar y Configuración
                if (exp) {
                    T(LOCAL_TEXT, 10, p.muted, modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp))
                    if (!ctx.admin) T(ADMIN_TEXT, 10, p.yellow, bold = true, modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp))
                } else {
                    item("lock", G_LOCK, LOCAL_TEXT, onClick = null)
                    if (!ctx.admin) item("warn", G_WARN, ADMIN_TEXT, onClick = null)
                }
                item("donate", G_HEART, DONATE_TEXT, height = if (exp) 36 else 40) { openDonate() }
                item(Page.SETTINGS.name, Page.SETTINGS.glyph, Page.SETTINGS.label) { ctx.onSelect(Page.SETTINGS) }
            }
        }
        // etiqueta flotante (solo con el panel angosto): se desliza de un icono al siguiente
        val d = LocalDensity.current
        val tr0 = rects[tipKey ?: ""]
        val showTip = !exp && tipKey != null && tr0 != null
        val tipA by animateFloatAsState(if (showTip) 1f else 0f, tween(160))
        val lastY = remember { floatArrayOf(0f) }
        if (tr0 != null) lastY[0] = tr0.first + tr0.second / 2f
        val tipY by animateFloatAsState(lastY[0], spring(dampingRatio = 0.8f, stiffness = 500f))
        if (tipA > 0.01f) {
            val dk = p.dark
            val ls = RoundedCornerShape(12.dp)
            Box(
                Modifier.graphicsLayer { alpha = tipA; translationX = (w.toPx() + 8.dp.toPx()) + (1f - tipA) * -8.dp.toPx(); translationY = tipY - 15.dp.toPx() }
                    .height(30.dp).clip(ls)
                    .background(if (dk) Color(0xE60E1626) else Color(0xF2FFFFFF))
                    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dk) 0.22f else 0.5f), Color.White.copy(alpha = 0.04f))))
                    .border(1.dp, if (dk) Color.White.copy(alpha = 0.40f) else Color(0x33000000), ls)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) { T(tipText, 12, if (dk) Color.White else Color(0xFF13233A), bold = true, maxLines = 1) }
        }
    }
}

// ------------------------------------------------------------------------------------------ Medianoche: barra de vidrio curva
private object Curva {
    val glass = hx("#16223e"); val glassTop = hx("#24375f"); val rim = hx("#d6e4ff"); val rimSoft = hx("#4f6694")
    val text = hx("#e8eefb"); val muted = hx("#8ea3c9"); val box = hx("#22335a"); val boxEdge = hx("#3d5585"); val hover = hx("#203157")
    val hoverEdge = hx("#7d9bd6"); val active = hx("#2b4071"); val cardLeft = hx("#ece7dd"); val cardInk = hx("#121a2c"); val cardMuted = hx("#6d7488")
    val cardRight = hx("#0c1530"); val crystal = hx("#9cc4ff"); val online = hx("#2fd39b"); val soloVer = hx("#ffc857")
}

private fun curvedPath(w: Float, h: Float, r: Float, bow: Float): Path {
    val n = 48
    val pts = ArrayList<Offset>()
    for (i in 0..n) pts += Offset(w - 1 - bow * Math.sin(Math.PI * i / n).toFloat(), r + (h - 2 * r) * i / n)
    for (a in 0..90 step 10) { val t = Math.toRadians(a.toDouble()); pts += Offset(w - 1 - r + r * Math.cos(t).toFloat(), h - 1 - r + r * Math.sin(t).toFloat()) }
    for (a in 90..180 step 10) { val t = Math.toRadians(a.toDouble()); pts += Offset(r + r * Math.cos(t).toFloat(), h - 1 - r + r * Math.sin(t).toFloat()) }
    for (i in 0..n) pts += Offset(bow * Math.sin(Math.PI * (n - i) / n).toFloat(), h - r - (h - 2 * r) * i / n)
    for (a in 180..270 step 10) { val t = Math.toRadians(a.toDouble()); pts += Offset(r + r * Math.cos(t).toFloat(), r + r * Math.sin(t).toFloat()) }
    for (a in 270..360 step 10) { val t = Math.toRadians(a.toDouble()); pts += Offset(w - 1 - r + r * Math.cos(t).toFloat(), r + r * Math.sin(t).toFloat()) }
    return Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
}

@Composable
fun CurvedNav(ctx: NavCtx) {
    val flag = remember { Flag("nav_curva_exp", true) }
    val groupFlag = remember { Flag("nav_curva_group", true) }
    val exp = flag.on
    val w by animateDpAsState(if (exp) 236.dp else 90.dp, tween(200, easing = FastOutSlowInEasing))
    val c = Curva
    val computer = remember { (System.getenv("COMPUTERNAME") ?: "PC").trim().ifEmpty { "PC" } }
    val initials = remember {
        val parts = computer.replace("-", " ").replace("_", " ").split(" ").filter { it.isNotEmpty() }
        (if (parts.size > 1) parts.take(2).joinToString("") { it.take(1) } else computer.take(2)).uppercase()
    }

    @Composable
    fun boxed(glyph: String, size: Int = 28, color: Color = c.text, bg: Color = c.box) {
        Box(Modifier.size(size.dp).clip(RoundedCornerShape(8.dp)).background(bg).border(1.dp, c.boxEdge, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) { Glyph(glyph, (size * 0.55f).toInt(), color) }
    }

    @Composable
    fun item(glyph: String, label: String, active: Boolean, small: Boolean = false, onClick: (() -> Unit)?) {
        val row: @Composable () -> Unit = {
            val sm = small && exp
            Hit(Modifier.padding(horizontal = 2.dp, vertical = 1.dp).fillMaxWidth().height(if (sm) 28.dp else if (exp) 38.dp else 42.dp), RoundedCornerShape(if (sm) 10.dp else 12.dp),
                if (active) c.active else Color.Transparent, if (active) c.active else c.hover, border = if (active) c.rim else null, onClick = onClick) {
                if (sm) T("•  " + tr(label), 12, if (active) c.text else c.muted, maxLines = 1, modifier = Modifier.padding(start = 10.dp))
                else {
                    Box(Modifier.width(if (exp) 38.dp else 62.dp).fillMaxHeight(), contentAlignment = Alignment.Center) { boxed(glyph, if (exp) 28 else 32) }
                    if (exp) T(label, 13, c.text, bold = true, maxLines = 1)
                }
            }
        }
        if (exp) row() else Tip(label) { row() }
    }

    Box(Modifier.fillMaxHeight().padding(12.dp).width(w)) {
        Box(Modifier.fillMaxSize().drawBehind {
            val path = curvedPath(size.width, size.height, 26.dp.toPx(), 9.dp.toPx())
            drawPath(path, Brush.verticalGradient(0f to c.glassTop, (90.dp.toPx() / size.height).coerceIn(0.01f, 1f) to c.glass, 1f to c.glass))
            drawPath(path, c.rimSoft, style = Stroke(2.dp.toPx()))
            drawLine(c.rim.copy(alpha = 0.55f), Offset(36.dp.toPx(), 1.dp.toPx()), Offset(size.width - 36.dp.toPx(), 1.dp.toPx()), 2.dp.toPx())
        })
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            // cabecera
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (exp) Arrangement.Start else Arrangement.Center) {
                Glyph(G_APPICON, 28, c.crystal)
                if (exp) {
                    T("P C   M A S T E R   C L E A N E R", 9, c.muted, bold = true, maxLines = 1, modifier = Modifier.padding(start = 8.dp).weight(1f))
                    Tip("Plegar menú") { Hit(Modifier.size(30.dp), RoundedCornerShape(10.dp), c.box, c.hover, border = c.boxEdge, onClick = { flag.toggle() }) { Box(Modifier.fillMaxHeight().width(30.dp), contentAlignment = Alignment.Center) { T("«", 14, c.text, bold = true) } } }
                }
            }
            if (!exp) Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
                Tip("Expandir menú") { Hit(Modifier.size(30.dp), RoundedCornerShape(10.dp), c.box, c.hover, border = c.boxEdge, onClick = { flag.toggle() }) { Box(Modifier.fillMaxHeight().width(30.dp), contentAlignment = Alignment.Center) { T("»", 14, c.text, bold = true) } } }
            }
            Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(c.rimSoft))
            // perfil
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (exp) Arrangement.Start else Arrangement.Center) {
                val status = if (ctx.admin) c.online else c.soloVer
                val avatar: @Composable () -> Unit = {
                    Box(Modifier.size(44.dp)) {
                        Box(Modifier.fillMaxSize().clip(CircleShape).background(c.box).border(2.dp, c.rim, CircleShape), contentAlignment = Alignment.Center) { T(initials, 14, c.text, bold = true) }
                        Box(Modifier.align(Alignment.BottomEnd).padding(end = 1.dp, bottom = 1.dp).size(11.dp).clip(CircleShape).background(status))
                    }
                }
                if (exp) {
                    avatar()
                    Column(Modifier.padding(start = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            T(computer.take(14), 14, c.text, bold = true, maxLines = 1)
                            Box(Modifier.padding(start = 6.dp).clip(RoundedCornerShape(8.dp)).background(c.cardLeft).padding(horizontal = 6.dp, vertical = 1.dp)) { T(if (ctx.admin) "ADMIN" else "SOLO VER", 8, c.cardInk, bold = true, maxLines = 1) }
                        }
                        T("100% local · sin anuncios", 9, c.muted, maxLines = 1)
                    }
                } else Tip("$computer · ${if (ctx.admin) "ADMIN" else tr("SOLO VER")}\n${tr(LOCAL_TEXT)}") { avatar() }
            }
            Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(c.rimSoft))
            // menú
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                if (exp) T("MENÚ", 9, c.muted, bold = true, modifier = Modifier.padding(start = 8.dp, bottom = 2.dp))
                listOf(Page.CLEAN, Page.DISK, Page.GIGAS, Page.FORECAST, Page.HEALTH, Page.DUP).forEach { pg -> item(pg.glyph, pg.label, pg == ctx.current) { ctx.onSelect(pg) } }
                val kids = listOf(Page.STARTUP, Page.APPS, Page.WINAPPS, Page.DOCKER)
                if (exp) {
                    Hit(Modifier.padding(horizontal = 2.dp, vertical = 1.dp).fillMaxWidth().height(38.dp), RoundedCornerShape(12.dp), Color.Transparent, c.hover, onClick = { groupFlag.toggle() }) {
                        Box(Modifier.width(38.dp).fillMaxHeight(), contentAlignment = Alignment.Center) { boxed(Page.APPS.glyph) }
                        T("Programas", 13, c.text, bold = true, maxLines = 1, modifier = Modifier.weight(1f))
                        Glyph(if (groupFlag.on) G_DOWN else G_RIGHT, 11, c.muted, Modifier.padding(end = 10.dp))
                    }
                    if (groupFlag.on) Row(Modifier.padding(start = 16.dp, end = 2.dp)) {
                        Box(Modifier.padding(top = 2.dp, bottom = 10.dp).width(1.dp).height((kids.size * 30).dp).background(c.rimSoft))
                        Column(Modifier.padding(start = 6.dp)) { kids.forEach { pg -> item(pg.glyph, pg.label, pg == ctx.current, small = true) { ctx.onSelect(pg) } } }
                    }
                } else kids.forEach { pg -> item(pg.glyph, pg.label, pg == ctx.current) { ctx.onSelect(pg) } }
                listOf(Page.RESTORE, Page.HISTORY, Page.MANUAL).forEach { pg -> item(pg.glyph, pg.label, pg == ctx.current) { ctx.onSelect(pg) } }
            }
            Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(c.rimSoft))
            // tarjeta del disco, Configuración y Donar
            if (exp) Row(Modifier.padding(bottom = 6.dp).fillMaxWidth().height(50.dp).clip(RoundedCornerShape(12.dp))) {
                Column(Modifier.weight(1f).fillMaxHeight().background(c.cardLeft).padding(horizontal = 10.dp), verticalArrangement = Arrangement.Center) {
                    T(diskText().uppercase(), 8, c.cardMuted, bold = true, maxLines = 1)
                    Serif("${fmtSize(diskInfo.first)} / ${fmtSize(diskInfo.second)}", 12, c.cardInk)
                }
                Box(Modifier.width(46.dp).fillMaxHeight().background(c.cardRight), contentAlignment = Alignment.Center) { Glyph(G_DISK, 18, c.crystal) }
            } else Box(Modifier.fillMaxWidth().padding(bottom = 6.dp), contentAlignment = Alignment.Center) { Tip(diskText()) { boxed(G_DISK, 40, c.crystal, c.cardRight) } }
            item(Page.SETTINGS.glyph, Page.SETTINGS.label, ctx.current == Page.SETTINGS) { ctx.onSelect(Page.SETTINGS) }
            item(G_HEART, DONATE_TEXT, false) { openDonate() }
        }
    }
}

// ------------------------------------------------------------------------------------------ Atardecer: barra de cuero
private object Folio {
    val leather = hx("#4b2e22"); val edge = hx("#6b4636"); val text = hx("#efe1cf"); val muted = hx("#b9977f"); val hover = hx("#5d3b2d")
    val active = hx("#f1e6d4"); val activeHover = hx("#f7eee1"); val ink = hx("#3a2418"); val coin = hx("#c99a3b"); val coinEdge = hx("#efd38f")
    val card = hx("#f1e6d4"); val cardMuted = hx("#7d5f4b"); val bar = hx("#c99a3b"); val barBg = hx("#d8c7ad"); val warn = hx("#ffc857")
}

@Composable
fun FolioNav(ctx: NavCtx) {
    val flag = remember { Flag("nav_folio_exp", true) }
    val exp = flag.on
    val w by animateDpAsState(if (exp) 216.dp else 70.dp, tween(200, easing = FastOutSlowInEasing))
    val f = Folio
    val shape = RoundedCornerShape(22.dp)

    @Composable
    fun item(glyph: String, label: String, active: Boolean, onClick: (() -> Unit)?) {
        val row: @Composable () -> Unit = {
            Hit(Modifier.padding(horizontal = 4.dp, vertical = 1.dp).fillMaxWidth().height(36.dp), RoundedCornerShape(12.dp),
                if (active) f.active else Color.Transparent, if (active) f.activeHover else f.hover, onClick = onClick) {
                Box(Modifier.width(if (exp) 36.dp else 46.dp).fillMaxHeight(), contentAlignment = Alignment.Center) { Glyph(glyph, 16, if (active) f.ink else f.text) }
                if (exp) T(label, 13, if (active) f.ink else f.text, bold = true, maxLines = 1)
            }
        }
        if (exp) row() else Tip(label) { row() }
    }

    Box(Modifier.fillMaxHeight().padding(14.dp).width(w)) {
        Column(Modifier.fillMaxSize().clip(shape).background(f.leather).border(1.dp, f.edge, shape).padding(vertical = 12.dp)) {
            // cabecera: moneda dorada, nombre con serifa y versión en versalitas
            Row(Modifier.padding(horizontal = if (exp) 14.dp else 0.dp).fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (exp) Arrangement.Start else Arrangement.Center) {
                val coin: @Composable () -> Unit = { Glyph(G_APPICON, 38, f.ink) }
                if (exp) {
                    coin()
                    Column(Modifier.padding(start = 10.dp)) { Serif(APP_NAME, 13, f.text); T(versionText().uppercase().toCharArray().joinToString(" "), 8, f.muted, bold = true, maxLines = 1) }
                } else Tip("$APP_NAME · ${versionText()}") { coin() }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                (NAV_SECTIONS + ("AJUSTES" to listOf(Page.SETTINGS))).forEach { (title, pages) ->
                    if (exp) T(title.toCharArray().joinToString(" "), 9, f.muted, bold = true, modifier = Modifier.padding(start = 20.dp, top = 10.dp, bottom = 2.dp))
                    else Box(Modifier.padding(vertical = 6.dp).fillMaxWidth(), contentAlignment = Alignment.Center) { Box(Modifier.width(30.dp).height(1.dp).background(f.edge)) }
                    pages.forEach { pg -> item(pg.glyph, pg.label, pg == ctx.current) { ctx.onSelect(pg) } }
                    if (title == "AJUSTES") item(G_HEART, DONATE_TEXT, false) { openDonate() }
                }
            }
            // pie: tarjeta crema con el disco, avisos y plegar
            if (exp) Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(f.card).padding(horizontal = 12.dp, vertical = 8.dp)) {
                T(diskText().uppercase().toCharArray().joinToString(" "), 7, f.cardMuted, bold = true, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) { Glyph(G_DISK, 15, f.ink); Spacer(Modifier.width(6.dp)); Serif("${fmtSize(diskInfo.first)} de ${fmtSize(diskInfo.second)}", 12, f.ink) }
                Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(f.barBg)) { Box(Modifier.fillMaxWidth(diskPct() / 100f).fillMaxHeight().background(f.bar)) }
            } else Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) { Tip(diskText()) { Glyph(G_DISK, 18, f.text) } }
            if (exp) {
                T(LOCAL_TEXT, 9, f.muted, modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp))
                if (!ctx.admin) T(ADMIN_TEXT, 9, f.warn, bold = true, modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp))
            } else Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Tip(if (ctx.admin) LOCAL_TEXT else "$LOCAL_TEXT\n$ADMIN_TEXT") { Glyph(if (ctx.admin) G_LOCK else G_WARN, 16, if (ctx.admin) f.text else f.warn) } }
            Tip(if (exp) "Plegar menú" else "Expandir menú") {
                Hit(Modifier.padding(horizontal = 10.dp, vertical = 2.dp).fillMaxWidth().height(28.dp), RoundedCornerShape(10.dp), Color.Transparent, f.hover, onClick = { flag.toggle() }) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = if (exp) Alignment.CenterStart else Alignment.Center) { T(if (exp) "‹   Plegar menú" else "›", 12, f.muted, modifier = if (exp) Modifier.padding(start = 8.dp) else Modifier) }
                }
            }
        }
    }
}
