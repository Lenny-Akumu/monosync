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
import androidx.compose.ui.graphics.graphicsLayer

/** Click with a hand cursor and a soft press; [lift] also raises the item under the pointer. */
@Composable
fun Modifier.tap(label: String? = null, lift: Boolean = false, enabled: Boolean = true, onClick: () -> Unit): Modifier {
    if (!enabled) return this
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val hovered by source.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else if (lift && hovered) 1.015f else 1f, spring(stiffness = Spring.StiffnessMediumLow))
    return this.graphicsLayer { scaleX = scale; scaleY = scale }.pointerHoverIconHand()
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
