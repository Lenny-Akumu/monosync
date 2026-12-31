package ua.monosync.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.provider.Settings
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LifecycleResumeEffect
import ua.monosync.common.Lean
import ua.monosync.common.Slosh

/** A fixed lean for screenshots. */
var demoLean: Offset? = null

/** How the phone leans right now, or null when it is off, has no sensor, or animations are disabled. Listens only while on screen. */
@Composable
fun rememberPhoneLean(on: Boolean): State<Offset>? {
    demoLean?.let { fixed -> return remember { mutableStateOf(fixed) } }
    val lean = remember { mutableStateOf(Offset.Zero) }
    val filter = remember { arrayOf(Lean()) }
    val active = gravity(on, { filter[0] = Lean(); lean.value = Offset.Zero }) { x, y, dt ->
        val now = filter[0].next(x, y, dt)
        if ((now - lean.value).getDistance() > 0.006f) lean.value = now
    }
    return lean.takeIf { active }
}

/** Liquid that flows to the side the phone is turned to; null under the same conditions as [rememberPhoneLean]. */
@Composable
fun rememberSlosh(on: Boolean): Slosh? {
    val slosh = remember { Slosh() }
    val active = gravity(on, {}) { x, y, _ -> slosh.pull(x, y) }
    LaunchedEffect(active) { if (active) slosh.run() }
    return slosh.takeIf { active }
}

/** Gravity along the screen as it is turned now. */
@Composable
private fun gravity(on: Boolean, onStop: () -> Unit, onRead: (Float, Float, Float) -> Unit): Boolean {
    val context = LocalContext.current
    val view = LocalView.current
    val manager = remember { context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }
    val sensor = remember { manager?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }
    val moving = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
    val active = on && moving && sensor != null
    LifecycleResumeEffect(active) {
        var last = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val x = e.values[0]; val y = e.values[1]
                val dt = if (last == 0L) 0.02f else (e.timestamp - last) / 1e9f
                last = e.timestamp
                when (view.display?.rotation) {
                    Surface.ROTATION_90 -> onRead(-y, x, dt)
                    Surface.ROTATION_180 -> onRead(-x, -y, dt)
                    Surface.ROTATION_270 -> onRead(y, -x, dt)
                    else -> onRead(x, y, dt)
                }
            }
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) = Unit
        }
        if (active) manager?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onPauseOrDispose { manager?.unregisterListener(listener); onStop() }
    }
    return active
}
