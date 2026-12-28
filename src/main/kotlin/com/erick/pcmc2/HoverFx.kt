package com.erick.pcmc2

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.unit.dp

/**
 * Efecto al pasar el mouse, distinto en cada tema (Glass tiene el suyo en Nav.kt y no se toca):
 *  - Atardecer: luz cálida que sigue al cursor + brasa en el borde de abajo.
 *  - Medianoche: destello azul que cruza el botón + borde estelar.
 *  - Modo claro: tinte suave con línea de acento que crece desde el centro (sin mover el botón).
 *  - Modo oscuro: borde neón con resplandor hacia adentro.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.themeHoverFx(p: Palette, hover: Boolean, shape: Shape): Modifier {
    val kind = when (p.id) { "atardecer" -> 1; "medianoche" -> 2; "light" -> 3; "dark" -> 4; else -> 0 }
    if (kind == 0) return this
    val t by animateFloatAsState(if (hover) 1f else 0f, tween(if (hover) 240 else 320, easing = FastOutSlowInEasing))
    // El destello solo avanza al entrar; al salir se queda donde esté y se desvanece con t (antes saltaba al inicio).
    val sweepA = remember { Animatable(0f) }
    LaunchedEffect(hover) { if (hover) { sweepA.snapTo(0f); sweepA.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) } }
    val sweep = sweepA.value
    var pos by remember { mutableStateOf(Offset.Unspecified) }
    val acc = p.accent
    val m = this
        .onPointerEvent(PointerEventType.Move) { pos = it.changes.first().position }
        .onPointerEvent(PointerEventType.Enter) { pos = it.changes.first().position }
    return m.drawBehind {
        if (t <= 0.001f) return@drawBehind
        val w = size.width; val h = size.height
        when (kind) {
            1 -> {
                val c = if (pos != Offset.Unspecified) pos else Offset(w / 2, h / 2)
                drawRect(Brush.radialGradient(listOf(Color(0xFFFFB35A).copy(alpha = 0.42f * t), acc.copy(alpha = 0.16f * t), Color.Transparent), center = c, radius = maxOf(w * 0.7f, 90f)))
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color(0xFFFFD28A).copy(alpha = 0.95f * t), Color.Transparent)), Offset(w * (0.5f - 0.5f * t), h - 2.5.dp.toPx()), Size(w * t, 2.5.dp.toPx()))
            }
            2 -> {
                drawRect(acc.copy(alpha = 0.10f * t))
                val band = h * 1.6f + w * 0.35f
                val x = -band + sweep * (w + band * 2)
                drawRect(Brush.linearGradient(listOf(Color.Transparent, Color(0xFFBFD6FF).copy(alpha = 0.40f * t), Color.Transparent), Offset(x, 0f), Offset(x + band, h * 0.6f)))
            }
            3 -> {
                drawRect(Brush.verticalGradient(listOf(acc.copy(alpha = 0.04f * t), acc.copy(alpha = 0.16f * t))))
                val lw = w * t
                drawRect(acc.copy(alpha = 0.95f * t), Offset((w - lw) / 2, h - 2.5.dp.toPx()), Size(lw, 2.5.dp.toPx()))
            }
            4 -> {
                drawRect(Brush.verticalGradient(listOf(acc.copy(alpha = 0.10f * t), Color.Transparent, acc.copy(alpha = 0.10f * t))))
            }
        }
    }.drawWithContent {
        drawContent()
        if (t <= 0.001f) return@drawWithContent
        val r = CornerRadius(8.dp.toPx())
        when (kind) {
            1 -> drawRoundRect(Color(0xFFFFB35A).copy(alpha = 0.7f * t), cornerRadius = r, style = Stroke(1.dp.toPx()))
            2 -> drawRoundRect(Color(0xFF9DBDFF).copy(alpha = 0.75f * t), cornerRadius = r, style = Stroke(1.dp.toPx()))
            3 -> drawRoundRect(acc.copy(alpha = 0.55f * t), cornerRadius = r, style = Stroke(1.dp.toPx()))
            4 -> {
                drawRoundRect(acc.copy(alpha = 0.10f * t), cornerRadius = r, style = Stroke(9.dp.toPx()))
                drawRoundRect(acc.copy(alpha = 0.22f * t), cornerRadius = r, style = Stroke(5.dp.toPx()))
                drawRoundRect(acc.copy(alpha = 0.95f * t), cornerRadius = r, style = Stroke(1.5.dp.toPx()))
            }
        }
    }
}

/** Ya no mueve ni agranda el botón (eso lo hacía «brincar» al quitar el puntero); se deja por compatibilidad. */
@Composable
fun Modifier.themeHoverLift(p: Palette, hover: Boolean): Modifier = this
