package com.erick.pcmc2

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Typeface
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.skia.FontStyle

private fun sysFont(name: String, fallback: FontFamily): FontFamily {
    val tf = org.jetbrains.skia.FontMgr.default.matchFamilyStyle(name, FontStyle.NORMAL) ?: return fallback
    return FontFamily(Typeface(tf))
}
val UiFont: FontFamily by lazy { sysFont("Segoe UI", FontFamily.SansSerif) }
val IconFont: FontFamily by lazy { sysFont("Segoe Fluent Icons", sysFont("Segoe MDL2 Assets", FontFamily.SansSerif)) }
val MonoFont: FontFamily by lazy { sysFont("Consolas", FontFamily.Monospace) }

@Composable
fun T(
    text: String, size: Int = 14, color: Color = LocalPalette.current.text, bold: Boolean = false,
    modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE, mono: Boolean = false,
) {
    BasicText(
        tr(text), modifier,
        style = TextStyle(color = color, fontSize = size.sp, fontFamily = if (mono) MonoFont else UiFont, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal),
        maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    )
}

/** Marcador: en vez de un glifo de fuente se dibuja el icono original de la app. */
const val G_APPICON = "app-icon"

@Composable
fun Glyph(code: String, size: Int = 18, color: Color = LocalPalette.current.text, modifier: Modifier = Modifier) {
    if (code == G_APPICON) { Image(painterResource("icon.png"), null, modifier.size((if (size > 20) size else size + 4).dp)); return }
    BasicText(code, modifier, style = TextStyle(color = color, fontSize = size.sp, fontFamily = IconFont))
}

@Composable
fun Card(modifier: Modifier = Modifier, pad: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(p.card).border(1.dp, p.border, RoundedCornerShape(12.dp)).padding(pad), content = content)
}

enum class Kind { Primary, Green, Danger, Ghost }

@Composable
fun Btn(text: String, kind: Kind = Kind.Primary, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    val src = remember { MutableInteractionSource() }
    val hover by src.collectIsHoveredAsState()
    val bg = when (kind) {
        Kind.Primary -> if (hover) p.accentHover else p.accent
        Kind.Green -> p.green.copy(alpha = if (hover) 0.85f else 1f)
        Kind.Danger -> p.red.copy(alpha = if (hover) 0.85f else 1f)
        Kind.Ghost -> if (hover) p.border else p.card2
    }
    val fg = when (kind) { Kind.Primary -> p.onAccent; Kind.Green -> p.onGreen; Kind.Danger -> Color.White; Kind.Ghost -> p.text }
    Box(
        modifier.hoverable(src).themeHoverLift(p, hover && enabled).clip(RoundedCornerShape(8.dp)).background(bg.copy(alpha = bg.alpha * (if (enabled) 1f else 0.4f))).themeHoverFx(p, hover && enabled, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { T(text, 14, fg.copy(alpha = if (enabled) 1f else 0.7f), bold = true, maxLines = 1) }
}

@Composable
fun Check(checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier.size(20.dp).clip(RoundedCornerShape(5.dp))
            .background(if (checked) p.accent else Color.Transparent)
            .border(1.5.dp, if (checked) p.accent else p.muted, RoundedCornerShape(5.dp))
            .clickable(enabled = enabled) { onChange(!checked) },
        contentAlignment = Alignment.Center,
    ) { if (checked) Glyph("", 12, p.onAccent) }
}

@Composable
fun Bar(frac: Float, modifier: Modifier = Modifier, color: Color = LocalPalette.current.accent) {
    val p = LocalPalette.current
    Box(modifier.height(8.dp).clip(RoundedCornerShape(4.dp)).background(p.card2).drawBehind {
        drawRoundRect(color, size = Size(size.width * frac.coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(size.height / 2))
    })
}

@Composable
fun PageTitle(title: String, subtitle: String = "") {
    val p = LocalPalette.current
    Column(Modifier.padding(bottom = 14.dp)) {
        T(title, 24, p.text, bold = true)
        if (subtitle.isNotEmpty()) T(subtitle, 13, p.muted, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
fun Notice(text: String, warn: Boolean = false, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (warn) p.warnBg else p.safeBg).padding(12.dp)) {
        T(text, 13, if (warn) p.warnText else p.text)
    }
}

/** Contenedor con barra de desplazamiento para pantallas con contenido normal (no listas enormes). */
@Composable
fun ScrollPage(content: @Composable ColumnScope.() -> Unit) {
    val st = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(st).padding(end = 12.dp), content = content)
        VerticalScrollbar(rememberScrollbarAdapter(st), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
fun ListBox(modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) {
    Box(modifier) {
        LazyColumn(Modifier.fillMaxSize().padding(end = 12.dp), state = state, content = content)
        VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
fun Line() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(LocalPalette.current.rowLine))
}

/** Capa modal ligera (sin ventanas nuevas): un velo + una tarjeta centrada. */
@Composable
fun Modal(onDismiss: (() -> Unit)?, width: Dp = 760.dp, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
            .pointerInput(Unit) { detectTapGestures { onDismiss?.invoke() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = width).fillMaxWidth(0.92f).heightIn(max = 640.dp).clip(RoundedCornerShape(14.dp)).background(p.card)
                .border(1.dp, p.border, RoundedCornerShape(14.dp)).pointerInput(Unit) { detectTapGestures { } }.padding(20.dp),
            content = content,
        )
    }
}

class ConfirmRow(val label: String, val size: Long, val group: Boolean = false)

/**
 * REGLA DE ERICK: antes de borrar, SIEMPRE esta lista con tamaños y la confirmación.
 * Muestra todas las filas (lista perezosa, aguanta decenas de miles) y no borra hasta pulsar el botón.
 */
@Composable
fun ConfirmDeleteDialog(
    title: String, rows: List<ConfirmRow>, totalBytes: Long, count: Int, warning: String = "",
    confirmText: String = "Sí, borrar", extra: String = "", onConfirm: () -> Unit, onCancel: () -> Unit,
) {
    val p = LocalPalette.current
    Modal(onCancel) {
        T(title, 20, p.text, bold = true)
        T("Revisa la lista. No se borra nada hasta que confirmes.", 13, p.muted, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
        if (warning.isNotEmpty()) Notice(warning, warn = true, modifier = Modifier.padding(bottom = 8.dp))
        if (extra.isNotEmpty()) T(extra, 12, p.muted, modifier = Modifier.padding(bottom = 6.dp))
        Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(p.bg)) {
            ListBox(Modifier.fillMaxSize().padding(8.dp)) {
                items(rows.size) { i ->
                    val r = rows[i]
                    Row(Modifier.fillMaxWidth().padding(vertical = if (r.group) 6.dp else 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        T(r.label, if (r.group) 14 else 12, if (r.group) p.text else p.muted, bold = r.group, maxLines = 1, mono = !r.group, modifier = Modifier.weight(1f))
                        T(fmtSize(r.size), if (r.group) 14 else 12, if (r.group) p.accent else p.muted, bold = r.group, maxLines = 1, modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            T("${fmtNum(count)} elementos · ${fmtSize(totalBytes)}", 14, p.text, bold = true, modifier = Modifier.weight(1f))
            Btn("Cancelar", Kind.Ghost, onClick = onCancel)
            Spacer(Modifier.width(8.dp))
            Btn(confirmText, Kind.Danger, onClick = onConfirm)
        }
    }
}

@Composable
fun InfoDialog(title: String, lines: List<String>, onClose: () -> Unit) {
    val p = LocalPalette.current
    Modal(onClose, 640.dp) {
        T(title, 20, p.text, bold = true)
        Box(Modifier.weight(1f).padding(vertical = 10.dp).clip(RoundedCornerShape(8.dp)).background(p.bg)) {
            ListBox(Modifier.fillMaxSize().padding(8.dp)) {
                items(lines.size) { i -> T(lines[i], 12, p.muted, mono = true, modifier = Modifier.padding(vertical = 1.dp)) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { Btn("Cerrar", onClick = onClose) }
    }
}
