package ua.monosync.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.provider.Settings
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LifecycleResumeEffect
import ua.monosync.common.Lean

/** A fixed lean for screenshots. */
var demoLean: Offset? = null

/** How the phone leans right now, or null when it is off, has no sensor, or animations are disabled. Listens only while on screen. */
@Composable
fun rememberPhoneLean(on: Boolean): State<Offset>? {
    demoLean?.let { fixed -> return remember { mutableStateOf(fixed) } }
    val context = LocalContext.current
    val view = LocalView.current
    val manager = remember { context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }
    val sensor = remember { manager?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) }
    val moving = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
    val lean = remember { mutableStateOf(Offset.Zero) }
    val active = on && moving && sensor != null
    LifecycleResumeEffect(active) {
        val filter = Lean()
        var last = 0L
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val x = e.values[0]; val y = e.values[1]
                val dt = if (last == 0L) 0.02f else (e.timestamp - last) / 1e9f
                last = e.timestamp
                val now = when (view.display?.rotation) {
                    Surface.ROTATION_90 -> filter.next(-y, x, dt)
                    Surface.ROTATION_180 -> filter.next(-x, -y, dt)
                    Surface.ROTATION_270 -> filter.next(y, -x, dt)
                    else -> filter.next(x, y, dt)
                }
                if ((now - lean.value).getDistance() > 0.006f) lean.value = now
            }
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) = Unit
        }
        if (active) manager?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onPauseOrDispose { manager?.unregisterListener(listener); lean.value = Offset.Zero }
    }
    return lean.takeIf { active }
}
