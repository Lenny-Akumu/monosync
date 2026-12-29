package ua.monosync.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

private const val DOTS = 48
private const val LAP = 9000
private const val STEPS = 300

/** A quiet light that slowly walks around a pill. Goes before clip: the glow lies outside the shape. */
@Composable
fun Modifier.glowRing(color: Color): Modifier {
    val run = rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(LAP, easing = LinearEasing)))
    val at by remember { derivedStateOf { (run.value * STEPS).toInt() / STEPS.toFloat() } }
    return drawWithCache {
        val angles = pillAngles(size)
        val line = 1.5.dp.toPx()
        val halo = List(5) { line + (it + 1) * 2.4.dp.toPx() }
        onDrawWithContent {
            val light = Brush.sweepGradient(*Array(DOTS + 1) { i ->
                val far = ((i / DOTS.toFloat() - at) * 2 * PI).toFloat()
                angles[i] to color.copy(alpha = color.alpha * (0.14f + 0.86f * ((1 + cos(2 * far)) / 2).pow(3)))
            })
            halo.forEach { ring(light, it, 0.055f) }
            drawContent()
            ring(light, line, 0.65f)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.ring(light: Brush, width: Float, alpha: Float) =
    drawRoundRect(light, Offset.Zero, size, CornerRadius(size.height / 2), alpha, Stroke(width))

/** Directions from the centre to points spread evenly along the edge, so the light moves at one speed. */
private fun pillAngles(size: Size): FloatArray {
    val r = size.height / 2
    val w = (size.width / 2 - r).coerceAtLeast(0f)
    val arc = (PI * r / 2).toFloat()
    val all = 4 * (arc + w)
    return FloatArray(DOTS + 1) { i ->
        if (i == DOTS) return@FloatArray 1f
        val s = all * i / DOTS
        val (x, y) = when {
            s < arc -> (w + r * cos(s / r)) to r * sin(s / r)
            s < arc + 2 * w -> (w - (s - arc)) to r
            s < 3 * arc + 2 * w -> ((s - 2 * w) / r).let { (-w + r * cos(it)) to r * sin(it) }
            s < 3 * arc + 4 * w -> (-w + (s - 3 * arc - 2 * w)) to -r
            else -> ((s - 4 * w) / r).let { (w + r * cos(it)) to r * sin(it) }
        }
        val a = (atan2(y, x) / (2 * PI)).toFloat()
        if (a < 0 || (a == 0f && i > 0)) a + 1 else a
    }
}

/** All the [colors] at once run around any [shape]. Goes before clip, like [glowRing]. */
@Composable
fun Modifier.colorRing(colors: List<Color>, shape: Shape): Modifier {
    val run = rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(LAP, easing = LinearEasing)))
    val at by remember { derivedStateOf { (run.value * STEPS).toInt() / STEPS.toFloat() } }
    return drawWithCache {
        val edge = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
        val spots = edgeAngles(edge, size)
        val line = 2.dp.toPx()
        val halo = List(6) { line + (it + 1) * 2.6.dp.toPx() }
        onDrawWithContent {
            fun tint(s: Float): Color {
                val x = (((s - at) % 1f + 1f) % 1f) * colors.size
                val i = x.toInt() % colors.size
                return lerp(colors[i], colors[(i + 1) % colors.size], x - x.toInt())
            }
            val start = tint(spots.first().second)
            val light = Brush.sweepGradient(0f to start, *Array(spots.size) { spots[it].first to tint(spots[it].second) }, 1f to start)
            halo.forEach { drawPath(edge, light, 0.075f, Stroke(it)) }
            drawContent()
            drawPath(edge, light, 0.95f, Stroke(line))
        }
    }
}

/** Points spread evenly along the edge: the direction from the centre and the way passed, both from 0 to 1. */
private fun edgeAngles(edge: Path, size: Size): List<Pair<Float, Float>> {
    val m = PathMeasure().apply { setPath(edge, true) }
    return List(DOTS * 2) { i ->
        val s = i / (DOTS * 2f)
        val p = m.getPosition(m.length * s)
        val a = (atan2(p.y - size.height / 2, p.x - size.width / 2) / (2 * PI)).toFloat()
        (if (a < 0) a + 1 else a) to s
    }.sortedBy { it.first }
}
