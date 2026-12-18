package com.anonymous.flick.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonymous.flick.R

@OptIn(ExperimentalTextApi::class)
private fun family(id: Int) = FontFamily(listOf(400, 500, 600).map {
    Font(id, weight = FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
})

private val space = family(R.font.spacegrotesk)
private val sora = family(R.font.sora)
private fun face(size: Int, height: Int, display: Boolean = false, weight: Int = 400) =
    TextStyle(fontFamily = if (display) space else sora, fontWeight = FontWeight(weight),
        fontSize = size.sp, lineHeight = height.sp, fontFeatureSettings = "tnum")

internal val meterType = Typography(
    displayLarge = face(52, 56, true, 600), displayMedium = face(44, 48, true, 600),
    displaySmall = face(36, 40, true, 600), headlineLarge = face(32, 36, true, 600),
    headlineMedium = face(28, 32, true, 600), headlineSmall = face(24, 28, true, 600),
    titleLarge = face(22, 28, true, 600), titleMedium = face(18, 24, true, 600),
    titleSmall = face(16, 20, true, 500), bodyLarge = face(16, 24),
    bodyMedium = face(14, 20), bodySmall = face(12, 16),
    labelLarge = face(14, 20, weight = 500), labelMedium = face(12, 16, weight = 500),
    labelSmall = face(11, 16, weight = 500),
)

internal enum class Mark { Home, Stats, Friends, World, Settings, Pause, Play, Arrow, Ruler, Apps, Calendar, Lock, Check, Target, Appearance, Download, Widget }

@Composable
internal fun Glyph(mark: Mark, color: Color = LocalContentColor.current, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier) {
        scale(size.minDimension / 24f, pivot = Offset.Zero) {
            val stroke = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun line(x: Int, y: Int, u: Int, v: Int) = drawLine(color,
                Offset(x.toFloat(), y.toFloat()), Offset(u.toFloat(), v.toFloat()), 1.8f, StrokeCap.Round)
            fun ring(radius: Float) = drawCircle(color, radius, Offset(12f,12f), style = stroke)
            fun path(block: Path.() -> Unit) = drawPath(Path().apply(block), color, style = stroke)
            when (mark) {
                Mark.World -> {
                    ring(9f)
                    line(3, 12, 21, 12)
                    drawOval(color, Offset(8f, 3f), androidx.compose.ui.geometry.Size(8f, 18f), style = stroke)
                }
                Mark.Friends -> for (x in listOf(7f, 17f)) {
                    drawCircle(color, 3f, Offset(x, 8f), style = stroke)
                    path { moveTo(x-5, 19f); cubicTo(x-5, 12f, x+5, 12f, x+5, 19f) }
                }
                Mark.Appearance -> {
                    ring(9f)
                    drawArc(color, 90f, 180f, true, Offset(3f, 3f), androidx.compose.ui.geometry.Size(18f, 18f))
                }
                Mark.Download -> {
                    line(12,3,12,15); line(7,10,12,15); line(17,10,12,15)
                    line(4,16,4,20); line(4,20,20,20); line(20,20,20,16)
                }
                Mark.Widget -> {
                    path { moveTo(3f,5f); lineTo(21f,5f); lineTo(21f,19f); lineTo(3f,19f); close() }
                    drawRoundRect(color, Offset(11f,10f), androidx.compose.ui.geometry.Size(8f,6f),
                        androidx.compose.ui.geometry.CornerRadius(2f))
                }
                Mark.Home -> path {
                    moveTo(3f,10f); lineTo(12f,3f); lineTo(21f,10f); lineTo(21f,21f)
                    lineTo(15f,21f); lineTo(15f,14f); lineTo(9f,14f); lineTo(9f,21f); lineTo(3f,21f); close()
                }
                Mark.Stats -> { line(4,20,20,20); line(5,15,5,10); line(12,15,12,3); line(19,15,19,7) }
                Mark.Settings -> {
                    line(3,7,6,7); line(12,7,21,7); line(3,17,12,17); line(18,17,21,17)
                    drawCircle(color,3f,Offset(9f,7f),style=stroke)
                    drawCircle(color,3f,Offset(15f,17f),style=stroke)
                }
                Mark.Pause -> { line(8,5,8,19); line(16,5,16,19) }
                Mark.Play -> path { moveTo(6f,4f); lineTo(20f,12f); lineTo(6f,20f); close() }
                Mark.Arrow -> { line(9,6,15,12); line(15,12,9,18) }
                Mark.Ruler -> rotate(-45f, Offset(12f,12f)) {
                    drawRect(color, Offset(2f,8f), androidx.compose.ui.geometry.Size(20f,8f),style=stroke)
                    for (x in 6..18 step 4) line(x,8,x,11)
                }
                Mark.Apps -> for (x in listOf(3f,14f)) for (y in listOf(3f,14f))
                    drawRoundRect(color, Offset(x,y), androidx.compose.ui.geometry.Size(7f,7f),
                        androidx.compose.ui.geometry.CornerRadius(2f), style=stroke)
                Mark.Calendar -> {
                    drawRoundRect(color,Offset(3f,5f),androidx.compose.ui.geometry.Size(18f,16f),
                        androidx.compose.ui.geometry.CornerRadius(3f),style=stroke)
                    line(7,3,7,7); line(17,3,17,7); line(3,10,21,10)
                }
                Mark.Lock -> {
                    drawRoundRect(color,Offset(5f,10f),androidx.compose.ui.geometry.Size(14f,11f),
                        androidx.compose.ui.geometry.CornerRadius(2f),style=stroke)
                    path { moveTo(8f,10f); lineTo(8f,7f); cubicTo(8f,1f,16f,1f,16f,7f); lineTo(16f,10f) }
                }
                Mark.Check -> { ring(9f); line(8,12,11,15); line(11,15,16,9) }
                Mark.Target -> { ring(9f); ring(5f); ring(1f) }
            }
        }
    }
}
