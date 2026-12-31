package ua.monosync.ui.components

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.sin
import kotlin.random.Random

private class Flake(val x: Float, val y: Float, val r: Float, val speed: Float, val sway: Float, val phase: Float, val alpha: Float)

/** Light falling snow drawn over the app; it never takes touches. */
@Composable
fun Snowfall(dark: Boolean, modifier: Modifier = Modifier, count: Int = 34) {
    val flakes = remember {
        val rnd = Random(7)
        List(count) {
            Flake(
                x = rnd.nextFloat(), y = rnd.nextFloat(), r = 1.2f + rnd.nextFloat() * 2.2f,
                speed = 0.025f + rnd.nextFloat() * 0.04f, sway = 0.4f + rnd.nextFloat() * 0.8f,
                phase = rnd.nextFloat() * 6.28f, alpha = 0.35f + rnd.nextFloat() * 0.5f,
            )
        }
    }
    var time by remember { mutableLongStateOf(0L) }
    val on = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(on) {
        if (!on || coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        var last = withFrameNanos { it }
        // Slow flakes look the same at half the frames.
        while (true) { delay(25); withFrameNanos { n -> time += n - last; last = n } }
    }
    val base = if (dark) Color.White else Color(0xFF8FB2DA)
    Canvas(modifier.fillMaxSize()) {
        val t = time / 1_000_000_000f
        flakes.forEach { f ->
            val big = 0.5f + f.r / 3.4f
            val y = ((f.y + t * f.speed * big) % 1.1f - 0.05f) * size.height
            val x = ((f.x + sin(t * f.sway + f.phase) * 0.015f + 1f) % 1f) * size.width
            drawCircle(base.copy(alpha = f.alpha * if (dark) 0.6f else 0.75f), f.r.dp.toPx(), Offset(x, y))
        }
    }
}

object AppIcon {
    private const val DEFAULT = "ua.monosync.ui.LauncherDefault"
    private const val WINTER = "ua.monosync.ui.LauncherWinter"

    fun apply(context: Context, winter: Boolean) {
        val pm = context.packageManager
        fun set(name: String, on: Boolean) {
            val c = ComponentName(context.packageName, name)
            val state = if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            if (pm.getComponentEnabledSetting(c) != state) pm.setComponentEnabledSetting(c, state, PackageManager.DONT_KILL_APP)
        }
        runCatching {
            set(if (winter) WINTER else DEFAULT, true)
            set(if (winter) DEFAULT else WINTER, false)
        }
    }
}
