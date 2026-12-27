package ua.monosync.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.sin
import kotlin.random.Random

private class Flake(val x: Float, val y: Float, val r: Float, val speed: Float, val sway: Float, val phase: Float, val alpha: Float)

/** Light snow over the app; stands still while the window is in the background. */
@Composable
fun Snowfall(dark: Boolean, count: Int = 70) {
    val flakes = remember {
        val rnd = Random(7)
        List(count) {
            Flake(rnd.nextFloat(), rnd.nextFloat(), 1.2f + rnd.nextFloat() * 2.2f, 0.025f + rnd.nextFloat() * 0.04f, 0.4f + rnd.nextFloat() * 0.8f, rnd.nextFloat() * 6.28f, 0.35f + rnd.nextFloat() * 0.5f)
        }
    }
    val active = LocalWindowInfo.current.isWindowFocused
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active) { while (active) { delay(33); t += 0.033f } }
    val base = if (dark) Color.White else Color(0xFF8FB2DA)
    Canvas(Modifier.fillMaxSize()) {
        flakes.forEach { f ->
            val y = ((f.y + t * f.speed * (0.5f + f.r / 3.4f)) % 1.1f - 0.05f) * size.height
            val x = ((f.x + sin(t * f.sway + f.phase) * 0.015f + 1f) % 1f) * size.width
            drawCircle(base.copy(alpha = f.alpha * if (dark) 0.6f else 0.75f), f.r.dp.toPx(), Offset(x, y))
        }
    }
}
