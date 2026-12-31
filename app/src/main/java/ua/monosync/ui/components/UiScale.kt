package ua.monosync.ui.components

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

/** The size of everything on the screen, on top of the system's own. */
object UiScale {
    val steps = listOf(80, 90, 100, 110, 120)
    var now = 100
        private set

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("look", Context.MODE_PRIVATE)
    fun save(c: Context, percent: Int) = prefs(c).edit().putInt("scale", percent).commit()

    /** For attachBaseContext: dialogs and menus follow the density of the activity. */
    fun attach(a: Activity, base: Context) {
        now = prefs(base).getInt("scale", 100).coerceIn(steps.first(), steps.last())
        if (now != 100) a.applyOverrideConfiguration(Configuration().apply { fontScale = 0f; densityDpi = base.resources.configuration.densityDpi * now / 100 })
    }

    fun set(a: Activity, percent: Int) {
        if (percent == now) return
        save(a, percent)
        a.recreate()
    }
}

/** Screen size in the dp of the app; the system counts them without [UiScale]. */
@Composable
fun screenWidth() = LocalConfiguration.current.screenWidthDp * 100 / UiScale.now

@Composable
fun screenHeight() = LocalConfiguration.current.screenHeightDp * 100 / UiScale.now
