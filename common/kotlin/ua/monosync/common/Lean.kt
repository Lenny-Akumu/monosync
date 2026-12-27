package ua.monosync.common

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/** Turns gravity readings into a lean of -1..1 per axis, counted from the way the phone is usually held. */
class Lean {
    private var restX = 0f
    private var restY = 0f
    private var x = 0f
    private var y = 0f
    private var started = false

    fun next(gx: Float, gy: Float): Offset {
        if (!started) { restX = gx; restY = gy; started = true }
        // The rest position follows slowly, so a new grip becomes level in a few seconds.
        restX += (gx - restX) * 0.006f
        restY += (gy - restY) * 0.006f
        x += (((restX - gx) / REACH).coerceIn(-1f, 1f) - x) * 0.2f
        y += (((gy - restY) / REACH).coerceIn(-1f, 1f) - y) * 0.2f
        return Offset(x, y)
    }

    private companion object { const val REACH = 3.4f }
}

/** A soft strip of light that runs across the card as it leans. */
fun DrawScope.glare(lean: Offset) = drawRect(glareBrush(size, lean))

private fun glareBrush(size: Size, lean: Offset): Brush {
    val at = Offset(size.width * (0.5f + lean.x * 0.56f + lean.y * 0.12f), size.height / 2)
    val half = Offset(0.95f, 0.31f) * (size.width * 0.24f)
    val w = Color.White
    return Brush.linearGradient(
        0f to w.copy(alpha = 0f), 0.22f to w.copy(alpha = 0.1f), 0.52f to w.copy(alpha = 0.66f), 0.8f to w.copy(alpha = 0.1f), 1f to w.copy(alpha = 0f),
        start = at - half, end = at + half,
    )
}
