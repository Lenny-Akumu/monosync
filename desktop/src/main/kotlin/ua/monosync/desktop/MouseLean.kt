package ua.monosync.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val REST = Offset(-0.4f, 0.12f)

/** Turns a card after the mouse: -1..1 per axis from the middle of the card. */
class MouseLean(private val scope: CoroutineScope) {
    private val now = Animatable(REST, Offset.VectorConverter)
    private var area: LayoutCoordinates? = null
    private var card: LayoutCoordinates? = null
    val value get() = now.value

    /** The place where the mouse is watched, usually wider than the card. */
    val watch = Modifier.onGloballyPositioned { area = it }.pointerInput(this) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                when (e.type) {
                    PointerEventType.Move, PointerEventType.Enter -> e.changes.firstOrNull()?.let { follow(it.position) }
                    PointerEventType.Exit -> turn(REST, Spring.StiffnessVeryLow)
                }
            }
        }
    }
    val target = Modifier.onGloballyPositioned { card = it }

    private fun follow(at: Offset) {
        val a = area?.takeIf { it.isAttached } ?: return
        val c = card?.takeIf { it.isAttached } ?: return
        val mid = a.localPositionOf(c, Offset(c.size.width / 2f, c.size.height / 2f))
        turn(Offset(((at.x - mid.x) / (c.size.width * 0.6f)).coerceIn(-1f, 1f), ((at.y - mid.y) / (c.size.height * 0.7f)).coerceIn(-1f, 1f)), Spring.StiffnessLow)
    }

    private fun turn(to: Offset, stiffness: Float) { scope.launch { now.animateTo(to, spring(0.8f, stiffness)) } }
}

@Composable
fun rememberMouseLean(): MouseLean {
    val scope = rememberCoroutineScope()
    return remember { MouseLean(scope) }
}

fun Modifier.leaning(lean: MouseLean) = graphicsLayer {
    rotationY = lean.value.x * 14f; rotationX = -lean.value.y * 10f; cameraDistance = 10f * density; compositingStrategy = CompositingStrategy.Offscreen
}
