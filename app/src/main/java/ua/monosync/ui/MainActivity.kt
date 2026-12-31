package ua.monosync.ui

import ua.monosync.ui.components.Snowfall
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import ua.monosync.data.HomeStyle
import ua.monosync.data.Settings
import ua.monosync.BuildConfig
import ua.monosync.data.Theme
import ua.monosync.data.shownTheme
import kotlinx.coroutines.runBlocking
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.app.NotificationManagerCompat
import ua.monosync.ui.theme.MonoSyncTheme
import ua.monosync.update.UpdateWorker
import ua.monosync.guard.Guard
import ua.monosync.ui.screens.Intro
import ua.monosync.ui.screens.IntroScreen
import ua.monosync.update.Updater

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val deepLink = mutableStateOf<DeepLink?>(null)

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        ua.monosync.ui.components.UiScale.attach(this, base)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Shortcuts.update(this)
        if (savedInstanceState == null) Updater.launchAutoCheck(this, start = true)
        if (BuildConfig.DEBUG) {
            // Debug: glass is selectable; emulator tests force a style via an extra.
            HomeStyle.glassReady = true
            intent?.getStringExtra("monosync.style")?.let { style ->
                runBlocking { Settings(applicationContext).setHomeStyle(style) }
                Intro.finish(this)
            }
        }
        if (savedInstanceState == null) handle(intent)
        if (savedInstanceState == null && Intro.done(this)) askToNotify()
        setContent {
            val settings by vm.settings.collectAsStateWithLifecycle()
            val bento = settings.homeStyle == HomeStyle.BENTO
            val cash = settings.homeStyle == HomeStyle.PREMIUM
            val dark = when (settings.shownTheme) { Theme.DARK -> true; Theme.LIGHT -> false; else -> isSystemInDarkTheme() }
            androidx.compose.runtime.LaunchedEffect(Guard.lock) { Guard.cover(this@MainActivity) }
            DisposableEffect(dark) {
                val style = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }
                enableEdgeToEdge(style, style)
                onDispose { }
            }
            MonoSyncTheme(dynamic = settings.dynamicColor, bento = bento, premium = cash, glass = settings.homeStyle == HomeStyle.GLASS, dark = dark, accent = settings.accent) {
                Box(Modifier.fillMaxSize()) {
                    val faces by vm.faces.collectAsStateWithLifecycle()
                    androidx.compose.runtime.CompositionLocalProvider(ua.monosync.common.LocalFaces provides faces) {
                        val intro = remember { mutableStateOf(false) }
                        fun finish() { intro.value = false; Intro.finish(this@MainActivity); askToNotify() }
                        LaunchedEffect(deepLink.value) {
                            if (Intro.done(this@MainActivity)) return@LaunchedEffect
                            if (deepLink.value == null && vm.isEmpty()) intro.value = true else finish()
                        }
                        ua.monosync.guard.LockGate {
                            if (intro.value) IntroScreen(
                                settings, vm.listenerEnabled.collectAsStateWithLifecycle().value, vm::setMonoEnabled, vm::setUaBank, vm::setHomeStyle,
                                onRestore = { deepLink.value = DeepLink.Open("drive") }, onPc = { deepLink.value = DeepLink.Open("pc") }, onDone = ::finish,
                            ) else AppRoot(vm, deepLink.value, onDeepLinkHandled = { deepLink.value = null })
                        }
                    }
                    if (settings.snow) Snowfall(dark)
                }
            }
        }
    }

    private fun askToNotify() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onStart() {
        Guard.back(this)
        super.onStart()
    }

    override fun onStop() {
        super.onStop()
        Guard.left()
    }

    override fun onResume() {
        super.onResume()
        vm.refreshPermissions()
        Updater.launchAutoCheck(this)
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        // Reopened from recents: the old intent is redelivered, its deep link is stale.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.getStringExtra("confirm_account")?.let { deepLink.value = DeepLink.Account(it) }
        intent.getStringExtra("transaction")?.toLongOrNull()?.let { deepLink.value = DeepLink.Transaction(it) }
        intent.getStringExtra("subscriptions")?.let { deepLink.value = DeepLink.Subscriptions }
        intent.getStringExtra("open")?.let { deepLink.value = DeepLink.Open(it) }
        if (BuildConfig.SMOKE) intent.getStringExtra("monosync.ai")?.let { deepLink.value = DeepLink.Ask(it) }
        intent.getStringExtra("inbox")?.toLongOrNull()?.let { deepLink.value = DeepLink.Inbox(it) }
        if (intent.getStringExtra(UpdateWorker.EXTRA)?.let { it == UpdateWorker.pass(this) } == true) {
            intent.removeExtra(UpdateWorker.EXTRA)
            NotificationManagerCompat.from(this).cancel("update".hashCode())
            Updater.launchUpdate(applicationContext) { Updater.canInstall(this) }
        }
    }
}

sealed interface DeepLink {
    data class Account(val id: String) : DeepLink
    data class Transaction(val id: Long) : DeepLink
    data object Subscriptions : DeepLink
    /** A button of a widget: "add", "receipt" or a page. */
    data class Open(val what: String) : DeepLink
    data class Ask(val question: String) : DeepLink
    data class Inbox(val id: Long) : DeepLink
}
