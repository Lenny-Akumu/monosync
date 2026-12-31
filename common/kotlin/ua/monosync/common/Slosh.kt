package ua.monosync.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** How the liquid in the jars moves when the phone turns; null keeps it still. */
val LocalSlosh = staticCompositionLocalOf<Slosh?> { null }

/** The liquid's surface follows the ground, overshoots a little and calms down. */
class Slosh {
    var angle by mutableFloatStateOf(0f); private set
    var swell by mutableFloatStateOf(0f); private set
    var roll = 0f; private set
    private var goal by mutableFloatStateOf(0f)
    private var speed = 0f

    /** Gravity along the screen, m/s²; a phone lying flat brings the liquid back to level. */
    fun pull(x: Float, y: Float) {
        val to = atan2(x, y + (FLAT - hypot(x, y)).coerceAtLeast(0f))
        val way = turn(to - goal)
        if (abs(way) > 0.01f) goal += way
    }

    val calm get() = abs(goal - angle) < 0.004f && abs(speed) < 0.02f && swell < 0.001f

    fun step(dt: Float) {
        var left = dt.coerceIn(0f, 0.1f)
        while (left > 0f) {
            val d = minOf(left, 0.008f); left -= d
            speed += ((goal - angle) * 62f - speed * 3.6f) * d
            angle += speed * d
            swell += ((abs(speed) * 0.018f).coerceAtMost(0.05f) - swell) * d * 5f
            roll += swell * 14f * d
        }
    }

    suspend fun run() {
        while (true) {
            snapshotFlow { calm }.first { !it }
            var last = withFrameNanos { it }
            while (!calm) withFrameNanos { step((it - last) / 1e9f); last = it }
        }
    }

    private fun turn(a: Float): Float { val full = (2 * PI).toFloat(); val r = a % full; return if (r > PI) r - full else if (r < -PI) r + full else r }

    private companion object { const val FLAT = 2.5f }
}

/** Keeps the amount of liquid the same at any angle. [edge] is the vessel: x, y, x, y. */
internal class Pool(private val edge: FloatArray) {
    private val n = edge.size / 2

    /** Where the surface lies along the "down" axis so that as much is under it as under [top] in a standing jar. */
    fun depth(top: Float, angle: Float): Float {
        if (abs(angle) < 0.0005f) return top
        val want = under(top, 0f, 1f)
        val dx = -sin(angle); val dy = cos(angle)
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
        for (i in 0 until n) { val d = edge[i * 2] * dx + edge[i * 2 + 1] * dy; lo = minOf(lo, d); hi = maxOf(hi, d) }
        repeat(14) { val m = (lo + hi) / 2; if (under(m, dx, dy) > want) lo = m else hi = m }
        return (lo + hi) / 2
    }

    /** The area of the part lying deeper than [line]. */
    fun under(line: Float, dx: Float, dy: Float): Float {
        var sum = 0f; var fx = 0f; var fy = 0f; var px = 0f; var py = 0f; var any = false
        fun put(x: Float, y: Float) { if (any) sum += px * y - x * py else { fx = x; fy = y; any = true }; px = x; py = y }
        for (i in 0 until n) {
            val k = (i + 1) % n
            val ax = edge[i * 2]; val ay = edge[i * 2 + 1]; val bx = edge[k * 2]; val by = edge[k * 2 + 1]
            val a = ax * dx + ay * dy - line; val b = bx * dx + by * dy - line
            if (a >= 0) put(ax, ay)
            if ((a >= 0) != (b >= 0)) { val t = a / (a - b); put(ax + (bx - ax) * t, ay + (by - ay) * t) }
        }
        return if (any) abs(sum + px * fy - fx * py) / 2 else 0f
    }
}
