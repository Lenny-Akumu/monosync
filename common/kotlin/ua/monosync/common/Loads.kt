package ua.monosync.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** What the title shows: how far the running jobs are and which groups of them are over but not shown yet. */
data class Load(val id: Int = 0, val busy: Boolean = false, val part: Float = 0f, val exact: Boolean = false, val pc: Boolean = false, val ends: List<LoadEnd> = emptyList())

data class LoadEnd(val n: Int, val ok: Boolean, val pc: Boolean, val at: Long)

object Loads {
    class Run internal constructor(internal val exact: Boolean, internal val pc: Boolean) {
        internal var part = 0f
        internal var ok: Boolean? = null
        fun part(p: Float) = change { if (ok == null) part = p.coerceIn(part, 1f) }
        fun end(good: Boolean) = change { if (ok == null) ok = good }
        fun drop() = change { if (ok == null) runs.remove(this) }
    }

    private val runs = ArrayList<Run>()
    private var id = 0
    private var count = 0
    private val _state = MutableStateFlow(Load())
    val state: StateFlow<Load> = _state

    // Two titles may be on the screen, so what was already shown is kept here.
    internal var seen = 0
    internal var shown = 0 to 0f

    fun start(pc: Boolean = false, exact: Boolean = false) = Run(exact, pc).also { r -> change { if (runs.none { it.ok == null }) id++; runs += r } }

    /** The exchange with the PC blinks on its own and does not wait for a long bank sync. */
    private fun change(f: () -> Unit) = synchronized(this) {
        f()
        var ends = _state.value.ends
        for (pc in listOf(false, true)) {
            val group = runs.filter { it.pc == pc }
            if (group.isEmpty() || group.any { it.ok == null }) continue
            ends = (ends + LoadEnd(++count, group.all { it.ok == true }, pc, System.currentTimeMillis())).takeLast(4)
            runs.removeAll(group.toSet())
        }
        val live = runs.filter { it.ok == null }
        _state.value = Load(id, live.isNotEmpty(), live.minOfOrNull { it.part } ?: 0f, live.all { it.exact }, live.any { it.pc }, ends)
    }

    internal fun next(): LoadEnd? = _state.value.ends.firstOrNull { it.n > seen && System.currentTimeMillis() - it.at < 4000 }
}

private val good = Color(0xFF12C466)
private val bad = Color(0xFFFF3B30)

/** The name of the app that fills with the accent while something loads and blinks twice at the end. */
@Composable
fun LoadTitle(style: TextStyle, accent: Color, modifier: Modifier = Modifier) {
    var on by remember { mutableStateOf(false) }
    var pc by remember { mutableStateOf(false) }
    var over by remember { mutableStateOf<Boolean?>(null) }
    var fill by remember { mutableFloatStateOf(0f) }
    var time by remember { mutableFloatStateOf(0f) }
    var blink by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            Loads.state.first { it.busy || Loads.next() != null }
            var id = 0
            over = null; time = 0f; on = true
            var last = withFrameNanos { it }
            suspend fun frame(): Float = withFrameNanos { t -> ((t - last) / 1e9f).coerceIn(0f, 0.1f).also { last = t; time += it } }
            while (true) {
                val now = Loads.state.value
                if (now.id != id) { id = now.id; fill = if (Loads.shown.first == id) Loads.shown.second else 0f }
                val end = Loads.next()
                if (end == null && !now.busy) break
                val dt = frame()
                pc = end?.pc ?: now.pc
                if (end != null && time > 0.6f && (!end.ok || now.busy || fill >= 1f)) {
                    Loads.seen = maxOf(Loads.seen, end.n)
                    over = end.ok; blink = 0f
                    while (blink < 2f) blink += frame() / 0.5f
                    over = null
                    continue
                }
                if (end?.ok == true && !now.busy) fill = (fill + dt * 1.8f).coerceAtMost(1f)
                else if (now.busy) {
                    val aim = if (now.exact) now.part else now.part + (1 - now.part) * 0.2f * (1 - exp(-time / 8f))
                    fill = maxOf(fill, fill + (aim - fill) * (1 - exp(-dt * 5f)))
                }
                Loads.shown = id to fill
                delay(24)
            }
            on = false
        }
    }
    val light = lerp(accent, Color.White, 0.5f)
    val deep = lerp(accent, Color.Black, 0.12f)
    fun flash() = sin((blink % 1f) * PI.toFloat()).let { (it * 1.6f).coerceIn(0f, 1f) }
    fun mark() = if (over == false) bad else good
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        BigSum(
            AnnotatedString("monosync"), style,
            Modifier.weight(1f, fill = false).graphicsLayer { compositingStrategy = if (on) CompositingStrategy.Offscreen else CompositingStrategy.Auto }.drawWithContent {
                drawContent()
                if (!on) return@drawWithContent
                if (over != null) { drawRect(mark(), alpha = flash(), blendMode = BlendMode.SrcAtop); return@drawWithContent }
                val x = size.width * fill
                val lap = size.width * 0.9f
                val from = Offset(time / 1.5f % 1f * lap, 0f)
                drawRect(Color.Black, Offset(x, 0f), Size(size.width - x, size.height), alpha = 0.5f, blendMode = BlendMode.DstOut)
                drawRect(Brush.linearGradient(listOf(accent, light, accent, deep, accent), from, from + Offset(lap, 0f), TileMode.Repeated), Offset.Zero, Size(x, size.height), blendMode = BlendMode.SrcAtop)
            },
        )
        if (on && pc) Icon(
            Icons.Rounded.Computer, null,
            Modifier.padding(start = 6.dp).size((style.fontSize.value * 0.68f).dp)
                .graphicsLayer { alpha = if (over != null) flash() else 0.6f - 0.4f * cos(time * 2 * PI.toFloat() / 1.1f) },
            tint = if (over != null) mark() else accent,
        )
    }
}
