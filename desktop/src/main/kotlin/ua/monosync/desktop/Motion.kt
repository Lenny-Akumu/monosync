package ua.monosync.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.hoverable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.delay

/** Click with a hand cursor and a soft press; [lift] also raises the item under the pointer. */
@Composable
fun Modifier.tap(label: String? = null, lift: Boolean = false, enabled: Boolean = true, onClick: () -> Unit): Modifier {
    if (!enabled) return this
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val hovered by source.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else if (lift && hovered) 1.015f else 1f, spring(stiffness = Spring.StiffnessMediumLow))
    return this.graphicsLayer { scaleX = scale; scaleY = scale }.then(if (label != null) Modifier.hinted(tr(label)) else Modifier).pointerHoverIconHand()
        .clickable(source, LocalIndication.current, onClickLabel = label?.let(::tr), onClick = onClick)
}

/** Grows from zero when shown and moves to every new value. */
@Composable
fun grown(v: Float, delay: Int = 0): Float {
    var target by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(v) { target = v }
    return animateFloatAsState(target, tween(550, delay, FastOutSlowInEasing)).value
}

/** Rolls a sum to its new value. */
@Composable
fun rolled(v: Long): Long {
    var from by remember { mutableLongStateOf(v) }
    var to by remember { mutableLongStateOf(v) }
    val f = remember { Animatable(1f) }
    LaunchedEffect(v) {
        if (v == to) return@LaunchedEffect
        from += ((to - from) * f.value.toDouble()).toLong(); to = v
        f.snapTo(0f); f.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
    }
    return if (f.value >= 1f) to else from + ((to - from) * f.value.toDouble()).toLong()
}

/** Turns the sync arrows while [on]; the last turn is always finished. */
@Composable
fun Modifier.turning(on: Boolean): Modifier {
    val turn = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(on) {
        val step = androidx.compose.animation.core.tween<Float>(900, easing = androidx.compose.animation.core.LinearEasing)
        while (on) { turn.animateTo(-360f, step); turn.snapTo(0f) }
        if (turn.value != 0f) { turn.animateTo(-360f, androidx.compose.animation.core.tween(500)); turn.snapTo(0f) }
    }
    return graphicsLayer { rotationZ = turn.value }
}

/** Slowly flowing colours behind the AI entry; stands still while the window is in the background. */
@Composable
fun Modifier.aiFlow(on: Boolean): Modifier {
    val p = LocalPal.current
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val night = p.sideInk.luminance() > 0.5f
    val alpha by animateFloatAsState((if (night) 0.38f else 0.24f) + (if (on) 0.3f else if (hover) 0.12f else 0f), tween(300))
    val active = LocalWindowInfo.current.isWindowFocused
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active) { while (active) { delay(50); t = (t + 0.05f / 7f) % 1f } }
    val colors = listOf(p.accent, Color(0xFF1F9DFF), Color(0xFF7C4DFF), Color(0xFFE0459B), p.accent)
    return hoverable(source).drawBehind {
        val w = size.width * 1.5f
        drawRect(Brush.linearGradient(colors, Offset(w * t, 0f), Offset(w * (t + 1f), size.height), TileMode.Repeated), alpha = alpha)
    }
}
