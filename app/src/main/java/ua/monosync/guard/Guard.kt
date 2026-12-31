package ua.monosync.guard

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.SharedPreferences
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import ua.monosync.app
import ua.monosync.common.Hush
import ua.monosync.core.Pass
import ua.monosync.i18n.tr
import ua.monosync.widget.BalanceWidget

/** The lock of the app and hidden sums. */
object Guard {
    private const val AWAY_MS = 60_000L
    private lateinit var prefs: SharedPreferences
    private var leftAt = 0L

    var lock by mutableStateOf(false)
        private set
    var open by mutableStateOf(false)
        private set

    /** The hash of the user's own PIN or password. */
    var pass by mutableStateOf<String?>(null)
        private set
    var misses by mutableStateOf(0)
        private set
    private var until = 0L

    fun init(context: Context) {
        val app = context.applicationContext
        prefs = app.getSharedPreferences("guard", Context.MODE_PRIVATE)
        lock = prefs.getBoolean("lock", false)
        pass = prefs.getString("pass", null)
        misses = prefs.getInt("misses", 0)
        until = prefs.getLong("until", 0)
        Hush.on = prefs.getBoolean("hush", false)
        Hush.keep = { v ->
            prefs.edit().putBoolean("hush", v).apply()
            app.app.scope.launch { runCatching { BalanceWidget.refresh(app) } }
        }
    }

    fun set(v: Boolean) {
        lock = v; open = true
        prefs.edit().putBoolean("lock", v).commit()
    }

    fun keepPass(hash: String?) {
        pass = hash
        prefs.edit().putString("pass", hash).commit()
        clean()
    }

    fun waitMs(): Long = Pass.pause(misses).let { max -> if (max == 0L) 0 else (until - System.currentTimeMillis()).coerceIn(0, max) }

    /** Slow on purpose: call it off the main thread. */
    fun matches(secret: String): Boolean {
        val p = pass ?: return false
        if (waitMs() > 0) return false
        if (Pass.check(p, secret)) { clean(); return true }
        misses++
        until = System.currentTimeMillis() + Pass.pause(misses)
        prefs.edit().putInt("misses", misses).putLong("until", until).commit()
        return false
    }

    private fun clean() { misses = 0; until = 0; prefs.edit().remove("misses").remove("until").apply() }

    /** The phone itself can check the owner. */
    fun possible(context: Context) = context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    fun left() { leftAt = SystemClock.elapsedRealtime() }

    fun back(context: Context) {
        if (!lock || pass == null && !possible(context)) open = true
        else if (open && leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > AWAY_MS) open = false
        leftAt = 0
    }

    fun unlock() { clean(); open = true }

    /** The list of recent apps does not show what is inside. */
    fun cover(activity: Activity) {
        if (Build.VERSION.SDK_INT >= 33) activity.setRecentsScreenshotEnabled(!lock)
        else if (lock) activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    /** Fingerprint, face or the code of the phone. False: the system cannot show it here, use [codeIntent]. */
    fun ask(activity: Activity, onOk: () -> Unit): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        return runCatching {
            BiometricPrompt.Builder(activity).setTitle(tr("Вхід у monosync"))
                .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
                .setConfirmationRequired(false).build()
                .authenticate(CancellationSignal(), activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
                })
        }.isSuccess
    }

    @Suppress("DEPRECATION")
    fun codeIntent(context: Context) = context.getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent(tr("Вхід у monosync"), null)
}
