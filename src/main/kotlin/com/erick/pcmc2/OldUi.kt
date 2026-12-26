package com.erick.pcmc2

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Piezas comunes de las pantallas (como las de la app vieja): tarjetas de resumen, tablas, búsqueda. */

fun fmtDate(ms: Long): String = if (ms <= 0) "—" else DateTimeFormatter.ofPattern("dd/MM/yyyy").format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

/** Tarjeta de resumen: título pequeño, valor grande y una línea de explicación. */
@Composable
fun Tile(title: String, value: String, sub: String, modifier: Modifier = Modifier, valueColor: Color = LocalPalette.current.text, dot: Color? = null) {
    val p = LocalPalette.current
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(p.card).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(title, 12, p.muted, modifier = Modifier.weight(1f))
            if (dot != null) Box(Modifier.width(10.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).background(dot))
        }
        T(value, 22, valueColor, bold = true, modifier = Modifier.padding(top = 6.dp), maxLines = 1)
        T(sub, 11, p.muted, modifier = Modifier.padding(top = 6.dp), maxLines = 2)
    }
}

/** Encabezado de tabla: cada columna lleva su modificador (peso o ancho). */
@Composable
fun THead(vararg cols: Pair<String, Modifier>, startPad: Dp = 12.dp) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(p.card2).padding(vertical = 9.dp).padding(start = startPad, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        cols.forEach { (t, m) -> T(t, 12, p.muted, bold = true, modifier = m, maxLines = 1) }
    }
}

/** Texto de celda alineado a la derecha / izquierda dentro de una fila de tabla. */
@Composable
fun Cell(text: String, modifier: Modifier, color: Color = LocalPalette.current.text, bold: Boolean = false, right: Boolean = false, size: Int = 13, mono: Boolean = false) {
    androidx.compose.foundation.text.BasicText(
        tr(text), modifier, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        style = TextStyle(color = color, fontSize = size.sp, fontFamily = if (mono) MonoFont else UiFont, fontWeight = if (bold) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal, textAlign = if (right) TextAlign.End else TextAlign.Start),
    )
}

/** Caja grande de tabla (fondo de tarjeta, esquinas redondeadas). */
@Composable
fun TableBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(p.card).padding(10.dp), content = content)
}

/** Campo de texto de una línea con el estilo de la app. */
@Composable
fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Box(modifier.height(40.dp).clip(RoundedCornerShape(8.dp)).background(p.card2).border(1.dp, p.border, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
        if (value.isEmpty()) T(hint, 13, p.muted)
        BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = p.text, fontSize = 13.sp, fontFamily = UiFont), cursorBrush = SolidColor(p.text), modifier = Modifier.fillMaxWidth())
    }
}

/** «Ordenar por [opción] [▼/▲]» como en la vieja. */
@Composable
fun SortBar(options: List<String>, index: Int, asc: Boolean, onIndex: (Int) -> Unit, onAsc: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        T("Ordenar por", 12, p.muted, modifier = Modifier.padding(end = 8.dp))
        Drop(options.map { tr(it) }, tr(options[index]), 150.dp) { onIndex(it) }
        Spacer(Modifier.width(6.dp))
        Hit(Modifier.width(40.dp).height(36.dp), RoundedCornerShape(8.dp), p.card2, p.border, onClick = { onAsc(!asc) }) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Glyph(if (asc) "" else "", 11, p.text) }
        }
    }
}

/** Fila de tabla clicable (selección resaltada). */
@Composable
fun TRow(selected: Boolean, onClick: (() -> Unit)?, content: @Composable RowScope.() -> Unit) {
    val p = LocalPalette.current
    Hit(Modifier.fillMaxWidth().padding(vertical = 1.dp), RoundedCornerShape(8.dp), if (selected) p.tab else Color.Transparent, if (selected) p.tab else p.card2, onClick = onClick ?: {}) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

/** Botón chico (para «Ver lista» dentro de cada categoría). */
@Composable
fun SmallBtn(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPalette.current
    Hit(modifier.height(30.dp), RoundedCornerShape(7.dp), p.card2, p.border, onClick = if (enabled) onClick else null) {
        Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) { T(text, 12, if (enabled) p.text else p.muted, bold = true, maxLines = 1) }
    }
}

/** Registros guardados de cada operación (para el Historial y «Ver registros guardados»). */
object Logs {
    fun dir(): File = File(dataDir(), "registros").also { it.mkdirs() }
    /** Guarda las líneas y devuelve el nombre del archivo (para anotarlo en el historial). */
    fun save(kind: String, lines: List<String>): String = try {
        val name = java.time.LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")) + "_" + kind + ".log"
        File(dir(), name).writeText(lines.joinToString("\n"), Charsets.UTF_8); name
    } catch (_: Exception) { "" }
    fun read(name: String): String? = try { if (name.isBlank()) null else File(dir(), name).takeIf { it.isFile }?.readText(Charsets.UTF_8) } catch (_: Exception) { null }
}
