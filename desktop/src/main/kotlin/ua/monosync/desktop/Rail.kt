package ua.monosync.desktop

import androidx.compose.material.icons.rounded.Add
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ua.monosync.core.Money
import kotlin.math.abs
import kotlin.math.roundToInt

/** A row that scrolls with the wheel, arrows and mouse drag; its [selected] item is always in view. */
@Composable
fun Rail(item: Dp, gap: Dp, modifier: Modifier = Modifier, selected: Int = -1, drag: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { (item + gap).toPx() }
    val itemPx = with(LocalDensity.current) { item.toPx() }
    var job by remember { mutableStateOf<Job?>(null) }
    var goal by remember { mutableStateOf(0f) }
    fun by(d: Float) {
        goal = ((if (job?.isActive == true) goal else scroll.value.toFloat()) + d).coerceIn(0f, scroll.maxValue.toFloat())
        job?.cancel()
        job = scope.launch { scroll.animateScrollTo(goal.roundToInt()) }
    }
    LaunchedEffect(selected, scroll.maxValue) {
        if (selected >= 0 && scroll.maxValue in 1 until Int.MAX_VALUE) scroll.animateScrollTo((selected * step - (scroll.viewportSize - itemPx) / 2).roundToInt().coerceIn(0, scroll.maxValue))
    }
    val left by animateFloatAsState(if (scroll.canScrollBackward) 0f else 1f)
    val right by animateFloatAsState(if (scroll.canScrollForward) 0f else 1f)
    Box(
        modifier.pointerInput(step) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent()
                    val c = e.changes.firstOrNull() ?: continue
                    if (e.type != PointerEventType.Scroll || c.isConsumed) continue
                    val d = c.scrollDelta
                    if (abs(d.y) <= abs(d.x)) continue
                    // At the end of the row the wheel goes on scrolling the page.
                    if (if (d.y > 0) scroll.canScrollForward else scroll.canScrollBackward) { by(d.y * step * 0.5f); c.consume() }
                }
            }
        },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val w = 56.dp.toPx().coerceAtMost(size.width / 4)
                    if (left < 1f) drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = left), Color.Black), endX = w), blendMode = BlendMode.DstIn)
                    if (right < 1f) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Black.copy(alpha = right)), startX = size.width - w, endX = size.width), blendMode = BlendMode.DstIn)
                }
                .draggable(rememberDraggableState { scroll.dispatchRawDelta(-it) }, Orientation.Horizontal, enabled = drag, onDragStopped = { v -> by(-v * 0.15f) })
                .horizontalScroll(scroll),
            horizontalArrangement = Arrangement.spacedBy(gap), content = content,
        )
        Arrow(scroll.canScrollBackward, Icons.Rounded.ChevronLeft, "Назад", Modifier.align(Alignment.CenterStart)) { by(-step * 2) }
        Arrow(scroll.canScrollForward, Icons.Rounded.ChevronRight, "Далі", Modifier.align(Alignment.CenterEnd)) { by(step * 2) }
    }
}

@Composable
private fun Arrow(on: Boolean, icon: ImageVector, label: String, modifier: Modifier, go: () -> Unit) {
    val p = LocalPal.current
    AnimatedVisibility(on, modifier.padding(horizontal = 4.dp), enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.size(36.dp).shadow(6.dp, CircleShape).background(p.ink, CircleShape).tap(label) { go() }, contentAlignment = Alignment.Center) {
            Icon(icon, tr(label), tint = p.sheet, modifier = Modifier.size(24.dp))
        }
    }
}

/** Choice of the account: a small card with its name, number and balance. */
@Composable
fun CardChoice(state: AppState, cards: List<Account>, sel: Account, modifier: Modifier = Modifier) {
    val p = LocalPal.current
    Rail(212.dp, 10.dp, modifier.fillMaxWidth(), cards.indexOfFirst { it.id == sel.id }) {
        cards.forEach { a ->
            val on = a.id == sel.id
            val shape = RoundedCornerShape(20.dp)
            CardMenu(state, a) {
                Row(
                    Modifier.width(212.dp).clip(shape).background(animateColorAsState(if (on) p.panel2 else p.panel).value)
                        .border(2.dp, animateColorAsState(if (on) p.accent else p.line).value, shape).tap(a.name) { state.accountFilter = a.id }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CardThumb(a, state.cards.indexOfFirst { it.id == a.id }, Modifier.size(54.dp, 35.dp).clip(RoundedCornerShape(7.dp)))
                    Column(Modifier.weight(1f)) {
                        T(a.name + (a.maskedPan?.let { " •• " + it.takeLast(4) } ?: ""), color = if (on) p.ink else p.sub, size = 13.sp, weight = FontWeight.SemiBold)
                        T(Money.formatShort(a.available(), state.cur(a)), size = 16.sp, weight = FontWeight.Bold)
                    }
                }
            }
        }
        AddCash(state, Modifier.size(72.dp, 63.dp), 20.dp)
    }
}

@Composable
fun AddCash(state: AppState, modifier: Modifier, round: Dp) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(round)
    Column(modifier.clip(shape).border(2.dp, p.line, shape).tap("Додати готівку", lift = true) { state.askCash = "" }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Rounded.Add, tr("Додати готівку"), tint = p.sub, modifier = Modifier.size(20.dp))
        T("Готівка", color = p.sub, size = 11.sp)
    }
}
