package ua.monosync.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private const val TINT = "tint:"

/** A jar keeps its colour where a card keeps its skin, so it travels between devices the same way. */
fun jarSkin(color: Color): String = TINT + Accent.hex(color)
fun jarOwnColor(skin: String?): Color? = skin?.takeIf { it.startsWith(TINT) }?.let { Accent.parse(it.removePrefix(TINT)) }
fun jarColor(skin: String?, index: Int): Color = jarOwnColor(skin) ?: jarTint(index)

/** A glass jar with a lid, filled up to [part]; without a goal it shows the jar's sign. The liquid rises and calms down. */
@Composable
fun JarGlass(name: String, part: Float?, tint: Color, dark: Boolean, font: TextStyle, modifier: Modifier = Modifier) {
    val run = remember { Animatable(0f) }
    LaunchedEffect(Unit) { run.animateTo(1f, tween(2600, easing = LinearOutSlowInEasing)) }
    val level = (part ?: 0.5f).coerceIn(0f, 1f)
    val glass = if (dark) Color.White else Color.Black
    val slosh = LocalSlosh.current
    Box(
        modifier.drawWithCache {
            val line = 2.dp.toPx()
            val body = JarBody(size, line)
            onDrawBehind { jar(body, level, run.value, tint, glass, if (dark) 0.22f else 0.3f, line, slosh) }
        },
    ) {
        Box(Modifier.fillMaxSize().padding(top = 8.dp), contentAlignment = Alignment.Center) {
            val under = level > 0.5f
            val ink = if (under) Accent.ink(tint) else if (dark) Color.White else Color(0xFF16181D)
            if (part != null) BasicText("${(part * 100).toInt().coerceAtMost(999)}%", style = font.copy(color = ink, fontWeight = FontWeight.Bold))
            else Image(rememberVectorPainter(jarIcon(name)), null, Modifier.fillMaxHeight(0.34f).fillMaxWidth(0.4f), colorFilter = ColorFilter.tint(if (dark) Color.White else Color(0xFF16181D)))
        }
    }
}

/** Shoulders under the lid, round corners at the bottom. */
private fun jarBody(r: Rect) = Path().apply {
    val w = r.width; val h = r.height; val c = w * 0.2f
    moveTo(r.left + w * 0.2f, r.top); lineTo(r.right - w * 0.2f, r.top)
    cubicTo(r.right - w * 0.06f, r.top + h * 0.04f, r.right, r.top + h * 0.11f, r.right, r.top + h * 0.22f)
    lineTo(r.right, r.bottom - c); quadraticTo(r.right, r.bottom, r.right - c, r.bottom)
    lineTo(r.left + c, r.bottom); quadraticTo(r.left, r.bottom, r.left, r.bottom - c)
    lineTo(r.left, r.top + h * 0.22f)
    cubicTo(r.left, r.top + h * 0.11f, r.left + w * 0.06f, r.top + h * 0.04f, r.left + w * 0.2f, r.top)
    close()
}

internal fun sign(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black)).build()

val jarSign: ImageVector by lazy { sign("jar", "M7.5 2h9A1.5 1.5 0 0 1 16.5 5h-9A1.5 1.5 0 0 1 7.5 2zM7.5 6.5h9Q20 8.5 20 12v6q0 4-4 4H8q-4 0-4-4v-6Q4 8.500 7.500 6.500z") }
val roadSign: ImageVector by lazy { sign("road", "M4.500 4h15a2 2 0 0 1 0 4h-15a2 2 0 0 1 0-4zM4.500 10h8a2 2 0 0 1 0 4h-8a2 2 0 0 1 0-4zM4.500 16h11.500a2 2 0 0 1 0 4h-11.500a2 2 0 0 1 0-4z") }

private class JarBody(size: Size, line: Float) {
    val box = Rect(line / 2, size.height * 0.13f, size.width - line / 2, size.height - line / 2)
    val shape = jarBody(box)
    val pool = Pool(outline(box))
}

/** The edge of [jarBody] as points: x, y, x, y. */
private fun outline(r: Rect): FloatArray {
    val w = r.width; val h = r.height; val c = w * 0.2f
    val out = ArrayList<Float>()
    fun add(x: Float, y: Float) { out += r.left + x; out += r.top + y }
    fun shoulder(t: Float, side: (Float) -> Float) {
        val n = 1 - t
        val x = n * n * n * 0.2f + 3 * n * n * t * 0.06f
        val y = 3 * n * n * t * 0.04f + 3 * n * t * t * 0.11f + t * t * t * 0.22f
        add(side(x * w), y * h)
    }
    for (i in 0..5) shoulder(i / 5f) { w - it }
    for (i in 0..5) { val t = i / 5f; add(w - c * t * t, h - c * (1 - t) * (1 - t)) }
    for (i in 0..5) { val t = i / 5f; add(c * (1 - t) * (1 - t), h - c * t * t) }
    for (i in 5 downTo 0) shoulder(i / 5f) { it }
    return out.toFloatArray()
}

/** [t] runs from 0 to 1 while the liquid rises. */
private fun DrawScope.jar(body: JarBody, level: Float, t: Float, tint: Color, glass: Color, lid: Float, line: Float, slosh: Slosh? = null) {
    val w = size.width; val h = size.height
    val box = body.box
    drawRoundRect(glass.copy(alpha = lid), Offset(w * 0.16f, 0f), Size(w * 0.68f, h * 0.11f), CornerRadius(h * 0.04f))
    drawPath(body.shape, glass.copy(alpha = 0.06f))
    val angle = slosh?.angle ?: 0f
    val roll = slosh?.roll ?: 0f
    val swing = box.height * (0.018f + 0.05f * (1 - t) + (slosh?.swell ?: 0f))
    val top = body.pool.depth(box.bottom - box.height * level * minOf(1f, t * 1.8f), angle)
    val along = Offset(cos(angle), sin(angle)); val down = Offset(-sin(angle), cos(angle))
    val reach = hypot(box.width, box.height) / 2
    val mid = box.center.x * along.x + box.center.y * along.y
    fun wave(shift: Float) = Path().apply {
        for (i in 0..36) {
            val far = reach * (i / 18f - 1)
            val at = along * (mid + far) + down * (top + swing * sin((far / box.width + 0.5f + shift) * 2 * PI).toFloat())
            if (i == 0) moveTo(at.x, at.y) else lineTo(at.x, at.y)
        }
        for (far in listOf(reach, -reach)) { val at = along * (mid + far) + down * (top + reach * 3); lineTo(at.x, at.y) }
        close()
    }
    if (level > 0f) clipPath(body.shape) {
        drawPath(wave(0.45f - t * 1.5f - roll), lerp(tint, Color.Black, 0.18f))
        drawPath(wave(t * 2f + roll), tint)
    }
    drawPath(body.shape, glass.copy(alpha = 0.3f), style = Stroke(line))
}

/** The same jar as a small still sign. */
@Composable
fun JarMark(part: Float?, tint: Color, dark: Boolean, modifier: Modifier = Modifier) = Canvas(modifier) {
    val line = 1.5.dp.toPx()
    jar(JarBody(size, line), (part ?: 0.5f).coerceIn(0f, 1f), 1f, tint, if (dark) Color.White else Color.Black, if (dark) 0.4f else 0.45f, line)
}
