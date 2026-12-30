package ua.monosync.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** What the title shows: [ok] stays null until everything started together is over. */
data class Load(val id: Int = 0, val part: Float = 0f, val exact: Boolean = false, val pc: Boolean = false, val ok: Boolean? = null, val at: Long = 0)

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
    private val _state = MutableStateFlow(Load())
    val state: StateFlow<Load> = _state
    internal var seen = 0

    fun start(pc: Boolean = false, exact: Boolean = false) = Run(exact, pc).also { r -> change { if (runs.isEmpty()) id++; runs += r } }

    private fun change(f: () -> Unit) = synchronized(this) {
        f()
        if (runs.isEmpty()) { if (_state.value.ok == null) _state.value = Load(); return@synchronized }
        val over = runs.all { it.ok != null }
        _state.value = Load(
            id, runs.map { if (it.ok != null) 1f else it.part }.average().toFloat(), runs.all { it.exact }, runs.any { it.pc },
            if (over) runs.all { it.ok == true } else null, System.currentTimeMillis(),
        )
        if (over) runs.clear()
    }
}

private val good = Color(0xFF12C466)
private val bad = Color(0xFFFF3B30)

/** The name of the app that fills with the accent while something loads and blinks twice at the end. */
@Composable
fun LoadTitle(style: TextStyle, accent: Color, modifier: Modifier = Modifier) {
    val load by Loads.state.collectAsState()
    val now by rememberUpdatedState(load)
    var on by remember { mutableStateOf(false) }
    var pc by remember { mutableStateOf(false) }
    var fill by remember { mutableFloatStateOf(0f) }
    var time by remember { mutableFloatStateOf(0f) }
    var blink by remember { mutableFloatStateOf(-1f) }
    LaunchedEffect(load.id) {
        val id = load.id
        blink = -1f
        if (id == 0 || id <= Loads.seen || now.ok != null && System.currentTimeMillis() - now.at > 4000) { on = false; return@LaunchedEffect }
        fill = 0f; time = 0f; on = true
        var last = withFrameNanos { it }
        suspend fun frame(): Float = withFrameNanos { t -> ((t - last) / 1e9f).coerceIn(0f, 0.05f).also { last = t; time += it } }
        while (true) {
            val dt = frame()
            pc = now.pc
            val ok = now.ok
            if (ok == false && time > 0.6f) break
            if (ok == true) { fill = (fill + dt * 1.8f).coerceAtMost(1f); if (fill >= 1f) break; continue }
            val aim = if (now.exact) now.part else now.part + (1 - now.part) * 0.2f * (1 - exp(-time / 8f))
            fill = maxOf(fill, fill + (aim - fill) * (1 - exp(-dt * 5f)))
        }
        blink = 0f
        while (blink < 2f) blink += frame() / 0.5f
        Loads.seen = maxOf(Loads.seen, id)
        on = false
        blink = -1f
    }
    val light = lerp(accent, Color.White, 0.5f)
    val deep = lerp(accent, Color.Black, 0.12f)
    fun flash() = sin((blink % 1f) * PI.toFloat()).let { (it * 1.6f).coerceIn(0f, 1f) }
    fun mark() = if (now.ok == false) bad else good
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        BigSum(
            AnnotatedString("monosync"), style,
            Modifier.weight(1f, fill = false).graphicsLayer { compositingStrategy = if (on) CompositingStrategy.Offscreen else CompositingStrategy.Auto }.drawWithContent {
                drawContent()
                if (!on) return@drawWithContent
                if (blink >= 0f) { drawRect(mark(), alpha = flash(), blendMode = BlendMode.SrcAtop); return@drawWithContent }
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
                .graphicsLayer { alpha = if (blink >= 0f) flash() else 0.6f - 0.4f * cos(time * 2 * PI.toFloat() / 1.1f) },
            tint = if (blink >= 0f) mark() else accent,
        )
    }
}
