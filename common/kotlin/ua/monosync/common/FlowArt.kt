package ua.monosync.common

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** How the colours of a live skin move. */
enum class Motion { BLOBS, WAVES, SILK, STARS, SPARKS, SNOW, RINGS, SHINE, GRID }

private const val TURN = (2 * PI).toFloat()

/** A steady "random" number from 0 to 1. */
private fun rnd(i: Int, salt: Int): Float = sin(i * 127.1f + salt * 311.7f).let { v -> (v * 43758.547f).let { it - kotlin.math.floor(it) } }

/** One frame of a live skin; [t] goes from 0 to 2π and every motion closes into a loop. */
fun DrawScope.flowArt(f: Skins.Flow, t: Float) {
    if (size.minDimension <= 0f) return
    drawRect(f.base)
    when (f.motion) {
        Motion.BLOBS -> blobs(f.blobs, t)
        Motion.WAVES -> waves(f.blobs, t)
        Motion.SILK -> silk(f.blobs, t)
        Motion.STARS -> stars(f.blobs, t)
        Motion.SPARKS -> sparks(f.blobs, t)
        Motion.SNOW -> snow(f.blobs, t)
        Motion.RINGS -> rings(f.blobs, t)
        Motion.SHINE -> shine(f.blobs, t)
        Motion.GRID -> grid(f.blobs, t)
    }
}

private fun DrawScope.glow(c: Color, at: Offset, r: Float, alpha: Float = 1f) =
    drawCircle(Brush.radialGradient(listOf(c, c.copy(alpha = 0.55f), c.copy(alpha = 0f)), center = at, radius = r), radius = r, center = at, alpha = alpha)

private fun DrawScope.blobs(colors: List<Color>, t: Float) {
    val w = size.width; val h = size.height
    val r = maxOf(w, h) * 0.62f
    colors.forEachIndexed { i, c ->
        val k = i + 1
        glow(c, Offset(w * (0.5f + 0.48f * sin(t * (1 + i % 3) + k * 1.7f)), h * (0.5f + 0.55f * cos(t * (1 + (i + 1) % 2) + k * 2.3f))), r)
    }
}

private fun DrawScope.waves(colors: List<Color>, t: Float) {
    val w = size.width; val h = size.height
    colors.forEachIndexed { i, c ->
        val top = h * (0.3f + 0.62f * i / colors.size)
        val dir = if (i % 2 == 0) 2 else -1
        val path = Path().apply {
            moveTo(0f, h)
            for (s in 0..28) {
                val x = s / 28f
                lineTo(w * x, top + h * 0.07f * sin(x * (5.2f + i) + t * dir + i * 1.9f) + h * 0.035f * sin(x * 11f - t * 2 + i))
            }
            lineTo(w, h); close()
        }
        drawPath(path, Brush.verticalGradient(listOf(c, c.copy(alpha = 0.55f)), startY = top - h * 0.1f, endY = h))
    }
}

private fun DrawScope.silk(colors: List<Color>, t: Float) {
    val w = size.width; val h = size.height
    val n = colors.size
    for (i in 0 until n * 2) {
        val c = colors[i % n]
        val y0 = h * (-0.25f + 1.3f * i / (n * 2))
        fun edge(x: Float, k: Float) = y0 + h * (0.2f * sin(x * 3.4f + t + i * 0.8f + k) + 0.1f * sin(x * 6.5f - t * 2 + i * 1.7f))
        val path = Path().apply {
            for (s in 0..24) { val x = s / 24f; if (s == 0) moveTo(0f, edge(0f, 0f)) else lineTo(w * x, edge(x, 0f)) }
            for (s in 24 downTo 0) { val x = s / 24f; lineTo(w * x, edge(x, 0.7f) + h * 0.42f) }
            close()
        }
        val m = 0.5f + 0.35f * sin(t + i)
        drawPath(path, Brush.linearGradient(0f to c.copy(alpha = 0.08f), m to c.copy(alpha = 0.75f), 1f to c.copy(alpha = 0.05f), start = Offset(0f, y0), end = Offset(w, y0 + h * 0.5f)))
    }
}

private fun DrawScope.stars(colors: List<Color>, t: Float) {
    val w = size.width; val h = size.height
    colors.forEachIndexed { i, c -> glow(c, Offset(w * (0.2f + 0.6f * rnd(i, 1) + 0.12f * sin(t + i * 2)), h * (0.2f + 0.6f * rnd(i, 2) + 0.15f * cos(t + i))), w * 0.45f, 0.6f) }
    for (i in 0 until 46) {
        val near = i % 4 == 0
        val x = (rnd(i, 3) + if (near) t / TURN else 0f) % 1f
        val light = 0.25f + 0.7f * abs(sin(t * (1 + i % 3) + i))
        drawCircle(Color.White.copy(alpha = light), h * (if (near) 0.011f else 0.006f), Offset(w * x, h * rnd(i, 4)))
    }
    val p = (t / TURN * 2) % 1f / 0.14f
    if (p < 1f) {
        val head = Offset(w * (0.15f + 0.75f * p), h * (0.08f + 0.5f * p))
        val tail = head - Offset(w * 0.2f, h * 0.2f)
        drawLine(Brush.linearGradient(listOf(Color.Transparent, Color.White), tail, head), tail, head, h * 0.012f, StrokeCap.Round, alpha = sin(p * PI.toFloat()))
    }
}

private fun DrawScope.sparks(colors: List<Color>, t: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, colors.first().copy(alpha = 0.75f)), startY = h * 0.25f, endY = h * 1.1f))
    for (i in 0 until 34) {
        val go = (rnd(i, 1) + t / TURN * (1 + i % 3)) % 1f
        val at = Offset(w * (rnd(i, 2) + 0.04f * sin(t * 2 + i)), h * (1.1f - 1.2f * go))
        val c = colors[i % colors.size]
        val r = h * (0.012f + 0.03f * rnd(i, 3))
        val a = sin(go * PI.toFloat())
        glow(c, at, r * 3.4f, a * 0.55f)
        drawCircle(c, r, at, alpha = a * 0.9f)
    }
}

private fun DrawScope.snow(colors: List<Color>, t: Float) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(colors[0], colors[1])))
    drawPath(Path().apply {
        moveTo(0f, h)
        for (s in 0..20) { val x = s / 20f; lineTo(w * x, h * (0.86f + 0.05f * sin(x * 5f + 0.6f))) }
        lineTo(w, h); close()
    }, Color.White, alpha = 0.35f)
    for (i in 0 until 44) {
        val go = (rnd(i, 1) + t / TURN * (1 + i % 2)) % 1f
        drawCircle(Color.White, h * (0.008f + 0.016f * rnd(i, 3)), Offset(w * (rnd(i, 2) + 0.03f * sin(t * (1 + i % 2) + i)), h * (-0.05f + 1.1f * go)), alpha = 0.35f + 0.5f * rnd(i, 4))
    }
}

private fun DrawScope.rings(colors: List<Color>, t: Float) {
    val w = size.width; val h = size.height
    listOf(Offset(0.18f, 0.2f), Offset(0.85f, 0.35f), Offset(0.5f, 1f)).forEachIndexed { n, c ->
        val at = Offset(w * c.x, h * c.y)
        val color = colors[n % colors.size]
        glow(color, at, w * 0.3f, 0.35f)
        for (j in 0 until 4) {
            val go = (j / 4f + n * 0.09f + t / TURN * 2) % 1f
            val a = (1f - go) * minOf(1f, go * 6)
            drawCircle(color, w * 0.55f * go, at, alpha = a * 0.25f, style = Stroke(h * 0.045f))
            drawCircle(color, w * 0.55f * go, at, alpha = a, style = Stroke(h * 0.012f))
        }
    }
}

private fun DrawScope.shine(colors: List<Color>, t: Float) {
    val w = size.width; val h = size.height
    val p = t / TURN
    val loop = colors + colors.first()
    val span = w * 1.3f
    drawRect(Brush.linearGradient(loop, Offset(span * p, 0f), Offset(span * (p + 1), h * 0.8f), TileMode.Repeated))
    drawRect(Brush.linearGradient(loop.reversed(), Offset(-span * p, h), Offset(span * (1 - p), 0f), TileMode.Repeated), alpha = 0.45f)
    val x = w * (-0.4f + 1.8f * ((p * 2) % 1f))
    drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.5f), Color.Transparent), Offset(x, 0f), Offset(x + w * 0.22f, h * 0.35f)))
}

private fun DrawScope.grid(colors: List<Color>, t: Float) {
    val w = size.width; val h = size.height
    val line = h * 0.6f
    drawRect(Brush.verticalGradient(listOf(colors[0], colors[1]), endY = line), size = Size(w, line))
    val sun = Offset(w * 0.68f, line * 0.72f)
    val r = h * 0.27f
    glow(colors[2], sun, r * 2.2f, 0.5f + 0.15f * sin(t * 2))
    clipPath(Path().apply { addRect(androidx.compose.ui.geometry.Rect(0f, 0f, w, line)) }) {
        drawCircle(Brush.verticalGradient(listOf(colors[3], colors[2]), sun.y - r, sun.y + r), r, sun)
        for (i in 0 until 5) drawRect(colors[1], Offset(sun.x - r, sun.y + r * (-0.1f + 0.22f * i)), Size(r * 2, h * (0.008f + 0.006f * i)))
    }
    val thin = h * 0.007f
    for (i in -9..9) drawLine(colors[4], Offset(w * (0.5f + i * 0.075f), line), Offset(w * (0.5f + i * 0.32f), h), thin, alpha = 0.7f)
    for (i in 0 until 8) {
        val go = ((i + t / TURN * 16) % 8f) / 8f
        val y = line + (h - line) * go * go
        drawLine(colors[4], Offset(0f, y), Offset(w, y), thin * (0.6f + go), alpha = 0.25f + 0.65f * go)
    }
    drawLine(colors[4], Offset(0f, line), Offset(w, line), thin * 1.6f)
}
