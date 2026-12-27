package ua.monosync.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Where a row dragged by [dy] lands: it takes a place once it covers half of the row standing there. */
fun dropIndex(heights: List<Float>, gap: Float, from: Int, dy: Float): Int {
    var to = from
    var passed = 0f
    if (dy > 0) while (to < heights.lastIndex && dy > passed + heights[to + 1] / 2) passed += heights[++to] + gap
    else while (to > 0 && -dy > passed + heights[to - 1] / 2) passed += heights[--to] + gap
    return to
}

/** Rows are dragged by whatever gets the handle modifier, the others make room under way. */
@Composable
fun <T> DragColumn(
    items: List<T>, id: (T) -> String, onMove: (item: T, to: Int) -> Unit, modifier: Modifier = Modifier, gap: Dp = 0.dp,
    row: @Composable (index: Int, item: T, lifted: Boolean, handle: Modifier) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val space = with(LocalDensity.current) { gap.toPx() }
    val heights = remember { mutableStateMapOf<String, Float>() }
    var dragged by remember { mutableStateOf<String?>(null) }
    var landing by remember { mutableStateOf(false) }
    var dy by remember { mutableFloatStateOf(0f) }
    val now by rememberUpdatedState(items)
    val move by rememberUpdatedState(onMove)

    fun sizes() = now.map { heights[id(it)] ?: 0f }
    val from = items.indexOfFirst { id(it) == dragged }
    val to = if (from >= 0) dropIndex(sizes(), space, from, dy) else -1

    fun drop() {
        val i = now.indexOfFirst { id(it) == dragged }
        if (i < 0) { dragged = null; return }
        val h = sizes()
        val target = dropIndex(h, space, i, dy)
        val place = if (target > i) (i + 1..target).sumOf { (h[it] + space).toDouble() } else -(target until i).sumOf { (h[it] + space).toDouble() }
        landing = true
        scope.launch {
            try {
                Animatable(dy).animateTo(place.toFloat(), spring(stiffness = Spring.StiffnessMedium)) { dy = value }
            } finally {
                now.getOrNull(i)?.let { if (target != i) move(it, target) }
                dragged = null; dy = 0f; landing = false
            }
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        items.forEachIndexed { i, item ->
            val me = id(item)
            key(me) {
                val lifted = i == from
                val room = if (from < 0 || lifted) 0f else ((heights[id(items[from])] ?: 0f) + space).let { if (i in (from + 1)..to) -it else if (i in to until from) it else 0f }
                val slide by animateFloatAsState(room, label = "slide")
                val handle = Modifier.pointerInput(me) {
                    detectVerticalDragGestures(
                        onDragStart = { if (!landing) { dragged = me; dy = 0f } },
                        onDragEnd = { if (dragged == me && !landing) drop() },
                        onDragCancel = { if (dragged == me && !landing) drop() },
                    ) { change, d -> change.consume(); if (dragged == me && !landing) dy += d }
                }
                Box(
                    Modifier.zIndex(if (lifted) 1f else 0f).onSizeChanged { heights[me] = it.height.toFloat() }
                        // After the drop the rows already stand in new places, so the slide is over at once.
                        .offset { IntOffset(0, (if (lifted) dy else if (from < 0) 0f else slide).roundToInt()) }
                        .graphicsLayer { val k = if (lifted) 1.02f else 1f; scaleX = k; scaleY = k },
                ) { row(i, item, lifted, handle) }
            }
        }
    }
}
