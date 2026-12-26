package com.erick.pcmc2

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Colores del tema. Mismos valores que la versión Python. */
data class Palette(
    val id: String, val label: String, val dark: Boolean,
    val bg: Color, val sidebar: Color, val card: Color, val card2: Color, val border: Color,
    val text: Color, val muted: Color, val accent: Color, val accentHover: Color, val onAccent: Color,
    val green: Color, val onGreen: Color, val red: Color, val yellow: Color,
    val warnBg: Color, val warnText: Color, val safeBg: Color, val tab: Color, val rowLine: Color,
    val backdrop: Int = Dwm.NONE, val rim: Color = Color.Transparent,
)

private fun c(hex: String) = Color(("ff" + hex.removePrefix("#")).toLong(16).toInt())

private fun pal(id: String, label: String, dark: Boolean, v: Map<String, String>, onAccent: String = "#ffffff") = Palette(
    id, label, dark, c(v["BG"]!!), c(v["SIDEBAR"]!!), c(v["CARD"]!!), c(v["CARD2"]!!), c(v["BORDER"]!!),
    c(v["TEXT"]!!), c(v["MUTED"]!!), c(v["ACCENT"]!!), c(v["ACCENT_HOVER"]!!), c(onAccent),
    c(v["GREEN"]!!), c(v["ON_GREEN"]!!), c(v["RED"]!!), c(v["YELLOW"]!!),
    c(v["WARN_BG"]!!), c(v["WARN_TEXT"]!!), c(v["SAFE_BG"]!!), c(v["TAB_SELECTED"]!!), c(v["ROW_LINE"]!!),
)

val THEMES: List<Palette> = listOf(
    pal("dark", "Modo oscuro", true, mapOf(
        "BG" to "#121318", "SIDEBAR" to "#181a21", "CARD" to "#1e2029", "CARD2" to "#252834", "BORDER" to "#2e3140",
        "TEXT" to "#e8e9f0", "MUTED" to "#9a9db0", "ACCENT" to "#7c5cff", "ACCENT_HOVER" to "#6a4ae6",
        "GREEN" to "#2fd39b", "ON_GREEN" to "#0d0e12", "RED" to "#ff5c72", "YELLOW" to "#ffc857",
        "WARN_BG" to "#2a1d22", "WARN_TEXT" to "#ffb3bd", "SAFE_BG" to "#1f2a26", "TAB_SELECTED" to "#4b4278", "ROW_LINE" to "#2f3342")),
    pal("light", "Modo claro", false, mapOf(
        "BG" to "#f3f4f8", "SIDEBAR" to "#e8eaf1", "CARD" to "#ffffff", "CARD2" to "#e6e8f0", "BORDER" to "#d3d6e2",
        "TEXT" to "#1b1d26", "MUTED" to "#5b6075", "ACCENT" to "#6246ea", "ACCENT_HOVER" to "#5135d6",
        "GREEN" to "#0f9f6e", "ON_GREEN" to "#ffffff", "RED" to "#d93650", "YELLOW" to "#a86b00",
        "WARN_BG" to "#fde8eb", "WARN_TEXT" to "#a0233a", "SAFE_BG" to "#e4f6ee", "TAB_SELECTED" to "#d3c8f6", "ROW_LINE" to "#e4e6ee")),
    pal("glass_solid", "Glass", false, mapOf(
        "BG" to "#e4ecf6", "SIDEBAR" to "#f3f7fc", "CARD" to "#fbfdff", "CARD2" to "#e9f0f9", "BORDER" to "#cdd9e8",
        "TEXT" to "#13233a", "MUTED" to "#5a6b83", "ACCENT" to "#2f7cf6", "ACCENT_HOVER" to "#1f68dc",
        "GREEN" to "#0e9a6c", "ON_GREEN" to "#ffffff", "RED" to "#d93650", "YELLOW" to "#9e6500",
        "WARN_BG" to "#fde8eb", "WARN_TEXT" to "#a0233a", "SAFE_BG" to "#e2f4ee", "TAB_SELECTED" to "#cfe0fb", "ROW_LINE" to "#e3eaf3")),
    pal("medianoche", "Medianoche", true, mapOf(
        "BG" to "#0b1224", "SIDEBAR" to "#0f1a33", "CARD" to "#14213d", "CARD2" to "#1b2a4a", "BORDER" to "#253659",
        "TEXT" to "#e6ecf8", "MUTED" to "#94a3c4", "ACCENT" to "#4c8dff", "ACCENT_HOVER" to "#3a78e8",
        "GREEN" to "#2fd39b", "ON_GREEN" to "#08101f", "RED" to "#ff5c72", "YELLOW" to "#ffc857",
        "WARN_BG" to "#2a1d2b", "WARN_TEXT" to "#ffb3bd", "SAFE_BG" to "#13302c", "TAB_SELECTED" to "#284272", "ROW_LINE" to "#22335a")),
    pal("atardecer", "Atardecer", true, mapOf(
        "BG" to "#1f1612", "SIDEBAR" to "#2a1d17", "CARD" to "#2f221b", "CARD2" to "#3b2b22", "BORDER" to "#4d382c",
        "TEXT" to "#f6e9df", "MUTED" to "#c4a896", "ACCENT" to "#e8803f", "ACCENT_HOVER" to "#d26f30",
        "GREEN" to "#7fd38f", "ON_GREEN" to "#1a120d", "RED" to "#ff6b6b", "YELLOW" to "#ffcc66",
        "WARN_BG" to "#3a1f1f", "WARN_TEXT" to "#ffb8a8", "SAFE_BG" to "#24301f", "TAB_SELECTED" to "#6a4128", "ROW_LINE" to "#45322a"),
        onAccent = "#1a120d"),
)

private fun argb(v: Long) = Color(v.toInt())

/** Mica: fondo de Windows 11 que toma el color del escritorio. Las tarjetas son blancas casi transparentes. */
val MICA_PALETTE = Palette(
    "mica", "Mica", true,
    bg = Color.Transparent, sidebar = argb(0x40000000), card = argb(0x14FFFFFF), card2 = argb(0x24FFFFFF), border = argb(0x22FFFFFF),
    text = argb(0xFFF4F5F8), muted = argb(0xFFB4B8C6), accent = argb(0xFF6CA8FF), accentHover = argb(0xFF8DBBFF), onAccent = argb(0xFF06101F),
    green = argb(0xFF3DDC9E), onGreen = argb(0xFF06150F), red = argb(0xFFFF6B80), yellow = argb(0xFFFFD166),
    warnBg = argb(0x66401E26), warnText = argb(0xFFFFC2CB), safeBg = argb(0x55154034), tab = argb(0x55456AA8), rowLine = argb(0x1FFFFFFF),
    backdrop = Dwm.MICA, rim = argb(0x30FFFFFF),
)

/** Glass líquido: acrílico real de Windows (desenfoque del fondo) con luz en los bordes de cada panel. */
val LIQUID_PALETTE = Palette(
    "liquid", "Glass líquido", true,
    bg = Color.Transparent, sidebar = argb(0x59081020), card = argb(0x2E4A6AA0), card2 = argb(0x403E5C8C), border = argb(0x66AFC8F0),
    text = argb(0xFFFFFFFF), muted = argb(0xFFD2DCEE), accent = argb(0xFF3C7DF0), accentHover = argb(0xFF5A92F5), onAccent = argb(0xFFFFFFFF),
    green = argb(0xFF14A877), onGreen = argb(0xFFFFFFFF), red = argb(0xFFD13A55), yellow = argb(0xFFFFDC80),
    warnBg = argb(0x80502030), warnText = argb(0xFFFFD6DC), safeBg = argb(0x70104A3C), tab = argb(0x80305AA0), rowLine = argb(0x33FFFFFF),
    backdrop = Dwm.ACRYLIC, rim = argb(0xAAEAF2FF),
)

/** El tema «Glass» de la app vieja: vidrio real de Windows (acrílico) con luz en los bordes de cada panel. */
val GLASS_PALETTE = LIQUID_PALETTE.copy(id = "glass", label = "Glass")

/** Si Windows no puede dibujar el efecto (o se apaga «Desenfoque de Windows»), se usa la misma paleta pero con colores sólidos. */
fun solidFallback(p: Palette): Palette = when (p.id) {
    "mica" -> p.copy(bg = c("#202124"), sidebar = c("#1a1b1e"), card = c("#2a2b30"), card2 = c("#34353b"), border = c("#3d3f46"), warnBg = c("#3a2227"), safeBg = c("#1d3329"), tab = c("#3a4f78"), rowLine = c("#383a40"), backdrop = Dwm.NONE)
    "glass", "liquid" -> THEMES.first { it.id == "glass_solid" }.copy(id = p.id, label = p.label)   // como la vieja: sin desenfoque, Glass claro
    else -> p
}

/** Los cinco temas de la app vieja, en este orden: cada uno con su propio menú. */
val PICKER_THEMES: List<Palette> get() = listOf("atardecer", "medianoche", "glass", "light", "dark").map { themeById(it) }

val ALL_THEMES: List<Palette> get() = THEMES + MICA_PALETTE + LIQUID_PALETTE

fun themeById(id: String): Palette = if (id == "glass" || id == "liquid") GLASS_PALETTE else ALL_THEMES.firstOrNull { it.id == id } ?: THEMES[0]

fun lerpPalette(a: Palette, b: Palette, t: Float): Palette = Palette(
    b.id, b.label, b.dark,
    lerp(a.bg, b.bg, t), lerp(a.sidebar, b.sidebar, t), lerp(a.card, b.card, t), lerp(a.card2, b.card2, t), lerp(a.border, b.border, t),
    lerp(a.text, b.text, t), lerp(a.muted, b.muted, t), lerp(a.accent, b.accent, t), lerp(a.accentHover, b.accentHover, t), lerp(a.onAccent, b.onAccent, t),
    lerp(a.green, b.green, t), lerp(a.onGreen, b.onGreen, t), lerp(a.red, b.red, t), lerp(a.yellow, b.yellow, t),
    lerp(a.warnBg, b.warnBg, t), lerp(a.warnText, b.warnText, t), lerp(a.safeBg, b.safeBg, t), lerp(a.tab, b.tab, t), lerp(a.rowLine, b.rowLine, t),
    b.backdrop, lerp(a.rim, b.rim, t),
)

val LocalPalette = compositionLocalOf { THEMES[0] }

/**
 * Cambio de tema suave y barato: UNA sola animación (0→1, 180 ms) que mezcla los colores; solo se recompone
 * mientras dura, y las pantallas pesadas usan listas perezosas, así que el costo es mínimo.
 */
@Composable
fun rememberAnimatedPalette(targetId: String): Palette {
    val target = themeById(targetId)
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val prog = remember { Animatable(1f) }
    LaunchedEffect(targetId) {
        if (to.id != targetId) {
            from = lerpPalette(from, to, prog.value)   // parte desde lo que se ve ahora (sin saltos si se cambia rápido)
            to = target
            prog.snapTo(0f)
            prog.animateTo(1f, tween(180, easing = FastOutSlowInEasing))
        }
    }
    return if (prog.value >= 1f) to else lerpPalette(from, to, prog.value)
}
