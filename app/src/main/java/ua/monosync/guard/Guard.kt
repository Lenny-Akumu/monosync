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

    fun init(context: Context) {
        val app = context.applicationContext
        prefs = app.getSharedPreferences("guard", Context.MODE_PRIVATE)
        lock = prefs.getBoolean("lock", false)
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

    /** Without a screen lock on the phone there is nothing to ask for. */
    fun possible(context: Context) = context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    fun left() { leftAt = SystemClock.elapsedRealtime() }

    fun back(context: Context) {
        if (!lock || !possible(context)) open = true
        else if (open && leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > AWAY_MS) open = false
        leftAt = 0
    }

    fun unlock() { open = true }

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
