package ua.monosync.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** The user's accent colour: "style" keeps the design's own one, "system" follows the device, otherwise "#RRGGBB". */
object Accent {
    const val STYLE = "style"
    const val SYSTEM = "system"
    val ready = listOf(
        "#00D64F" to "Зелений", "#0A9396" to "Бірюзовий", "#1F6FFF" to "Синій", "#7C4DFF" to "Фіолетовий", "#E040A0" to "Рожевий",
        "#E5383B" to "Червоний", "#FF7A00" to "Помаранчевий", "#F5B700" to "Жовтий", "#C8F169" to "Лаймовий", "#7A8794" to "Сірий",
    )

    fun color(v: String?, system: Color?): Color? = when (v) {
        null, STYLE -> null
        SYSTEM -> system
        else -> parse(v)
    }

    fun parse(v: String): Color? = v.removePrefix("#").takeIf { it.length == 6 }?.toLongOrNull(16)?.let { Color(0xFF000000 or it) }

    fun hex(c: Color) = "#%02X%02X%02X".format((c.red * 255).roundToInt(), (c.green * 255).roundToInt(), (c.blue * 255).roundToInt())

    /** Text on top of [c]. */
    fun ink(c: Color): Color = if (contrast(c, Color.White) >= 3.2f) Color.White else Color(0xFF0A0A0A)

    /** The same hue, moved until it reads as text on a light or a dark panel. */
    fun readable(c: Color, dark: Boolean): Color {
        val on = if (dark) Color(0xFF2D3431) else Color.White
        val to = if (dark) Color.White else Color.Black
        return (0..18).map { lerp(c, to, it * 0.05f) }.first { contrast(it, on) >= 4.5f || it == lerp(c, to, 0.9f) }
    }

    fun contrast(a: Color, b: Color): Float {
        val x = a.luminance() + 0.05f; val y = b.luminance() + 0.05f
        return if (x > y) x / y else y / x
    }
}

val LocalAccent = staticCompositionLocalOf<Color?> { null }

fun tintOf(c: Color) = CardTint(lerp(c, Color.White, 0.25f), c, lerp(c, Color.Black, 0.25f), Accent.ink(c))

/** Any colour: a square of shades and a strip of hues. */
@Composable
fun ColorField(color: Color, modifier: Modifier = Modifier, onColor: (Color) -> Unit) {
    var hsv by remember { mutableStateOf(hsvOf(color)) }
    if (Accent.hex(Color.hsv(hsv[0], hsv[1], hsv[2])) != Accent.hex(color)) hsv = hsvOf(color)
    val send by rememberUpdatedState(onColor)
    fun put(h: Float = hsv[0], s: Float = hsv[1], v: Float = hsv[2]) { hsv = floatArrayOf(h, s, v); send(Color.hsv(h, s, v)) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Canvas(Modifier.fillMaxWidth().height(130.dp).clip(RoundedCornerShape(16.dp)).slide { x, y -> put(s = x, v = 1 - y) }) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hsv[0], 1f, 1f))))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val r = 10.dp.toPx()
            val at = Offset((hsv[1] * size.width).coerceIn(r, size.width - r), ((1 - hsv[2]) * size.height).coerceIn(r, size.height - r))
            drawCircle(Color.hsv(hsv[0], hsv[1], hsv[2]), r, at)
            drawCircle(Color.White, r, at, style = Stroke(3.dp.toPx()))
        }
        Canvas(Modifier.fillMaxWidth().height(24.dp).clip(RoundedCornerShape(12.dp)).slide { x, _ -> put(h = (x * 360f).coerceAtMost(359f), s = hsv[1].coerceAtLeast(0.15f), v = hsv[2].coerceAtLeast(0.15f)) }) {
            drawRect(Brush.horizontalGradient(List(7) { Color.hsv((it * 60f).coerceAtMost(359.9f), 1f, 1f) }))
            val r = size.height / 2
            val at = Offset((hsv[0] / 360f * size.width).coerceIn(r, size.width - r), r)
            drawCircle(Color.hsv(hsv[0], 1f, 1f), r - 2.dp.toPx(), at)
            drawCircle(Color.White, r - 2.dp.toPx(), at, style = Stroke(3.dp.toPx()))
        }
    }
}

private fun Modifier.slide(onAt: (Float, Float) -> Unit) = pointerInput(Unit) {
    fun at(p: Offset) = onAt((p.x / size.width).coerceIn(0f, 1f), (p.y / size.height).coerceIn(0f, 1f))
    awaitEachGesture {
        val down = awaitFirstDown()
        down.consume(); at(down.position)
        while (true) {
            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            if (!c.pressed) break
            c.consume(); at(c.position)
        }
    }
}

private fun hsvOf(c: Color): FloatArray {
    val max = maxOf(c.red, c.green, c.blue); val d = max - minOf(c.red, c.green, c.blue)
    val h = when {
        d == 0f -> 0f
        max == c.red -> 60 * ((c.green - c.blue) / d)
        max == c.green -> 60 * ((c.blue - c.red) / d + 2)
        else -> 60 * ((c.red - c.green) / d + 4)
    }
    return floatArrayOf((h + 360) % 360, if (max == 0f) 0f else d / max, max)
}
