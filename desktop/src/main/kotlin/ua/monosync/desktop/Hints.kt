package ua.monosync.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private class Hint(val text: String, val at: Rect)

private var shown by mutableStateOf<Hint?>(null)

/** Tells what a small button does when the pointer rests on it. Bigger ones have a caption of their own. */
@Composable
fun Modifier.hinted(text: String): Modifier {
    val most = with(LocalDensity.current) { 60.dp.toPx() }
    val box = remember { arrayOf(Rect.Zero) }
    var over by remember { mutableStateOf(false) }
    if (over) LaunchedEffect(text) {
        delay(400)
        val at = box[0]
        if (at.isEmpty || at.width > most || at.height > most) return@LaunchedEffect
        val mine = Hint(text, at)
        shown = mine
        try { awaitCancellation() } finally { if (shown === mine) shown = null }
    }
    return onGloballyPositioned { box[0] = it.boundsInWindow() }.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) when (awaitPointerEvent(PointerEventPass.Initial).type) {
                PointerEventType.Enter -> over = true
                PointerEventType.Exit, PointerEventType.Press, PointerEventType.Scroll -> over = false
            }
        }
    }
}

@Composable
fun HintLayer() {
    val h = shown ?: return
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    Popup(remember(h, gap) { Under(h.at, gap) }) {
        val p = LocalPal.current
        val shape = RoundedCornerShape(10.dp)
        val look = remember(h) { Animatable(0f) }
        LaunchedEffect(h) { look.animateTo(1f, tween(120)) }
        Box(
            Modifier.graphicsLayer { alpha = look.value }.padding(4.dp).shadow(8.dp, shape).clip(shape).background(p.panel2.compositeOver(p.sheet.compositeOver(p.bg))).border(1.dp, p.line, shape)
                .widthIn(max = 280.dp).padding(horizontal = 11.dp, vertical = 7.dp),
        ) { T(h.text, size = 13.sp, weight = FontWeight.Medium, maxLines = 2) }
    }
}

private class Under(private val at: Rect, private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val below = at.bottom.roundToInt() + gap
        return IntOffset(
            (at.center.x.roundToInt() - popupContentSize.width / 2).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            if (below + popupContentSize.height <= windowSize.height) below else at.top.roundToInt() - gap - popupContentSize.height,
        )
    }
}
