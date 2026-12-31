package ua.monosync.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo

/** The light mode for weak devices: decorations stand still. */
object Lite {
    var on by mutableStateOf(false)
}

/** From zero to [to] again and again; [still] in the light mode and while the window is not in use. */
@Composable
fun decor(ms: Int, to: Float = 1f, still: Float = 0f): State<Float> =
    if (Lite.on || !LocalWindowInfo.current.isWindowFocused) remember(still) { mutableFloatStateOf(still) }
    else rememberInfiniteTransition(label = "decor").animateFloat(0f, to, infiniteRepeatable(tween(ms, easing = LinearEasing)), label = "decor")
