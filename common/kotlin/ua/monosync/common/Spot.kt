package ua.monosync.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import kotlinx.coroutines.delay

/** The row to scroll to and light up on the page that opens next. */
object Spot {
    internal var at by mutableStateOf<Pair<String, Long>?>(null)

    fun set(title: String?) { at = title?.let { it to System.currentTimeMillis() } }
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.spot(title: String): Modifier = composed {
    val asked = Spot.at?.takeIf { it.first == title }
    val view = remember { BringIntoViewRequester() }
    val light = remember { Animatable(0f) }
    val color = LocalAccent.current ?: androidx.compose.ui.graphics.Color.Gray
    LaunchedEffect(asked) {
        if (asked == null || System.currentTimeMillis() - asked.second > 3000) return@LaunchedEffect
        delay(350)
        view.bringIntoView()
        light.animateTo(0.28f, tween(250)); delay(700); light.animateTo(0f, tween(900))
        if (Spot.at == asked) Spot.set(null)
    }
    bringIntoViewRequester(view).drawBehind { if (light.value > 0f) drawRect(color.copy(alpha = light.value)) }
}
