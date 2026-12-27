package ua.monosync.desktop

import androidx.compose.ui.draw.shadow
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay

@Composable
fun App(state: AppState) {
    val p = palFor(state.style, state.mode.dark(state.style, isSystemInDarkTheme(), state.prefs.cash))
    I18n.lang
    MaterialTheme(colorScheme = if (p.dark) darkColorScheme(primary = p.accent, background = p.bg) else lightColorScheme(primary = p.accent, background = p.bg)) {
        CompositionLocalProvider(LocalPal provides p) {
            Box(Modifier.fillMaxSize().background(p.backdrop)) {
                Row(Modifier.fillMaxSize()) {
                    Sidebar(state)
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .then(if (p.glass) Modifier.padding(top = 16.dp, end = 16.dp, bottom = 16.dp).clip(RoundedCornerShape(28.dp)).background(p.pane) else Modifier)
                            .padding(horizontal = 32.dp, vertical = 26.dp),
                    ) {
                        AnimatedContent(state.screen, transitionSpec = {
                            (fadeIn(tween(240)) + slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 28 }) togetherWith fadeOut(tween(90))
                        }) { screen -> when (screen) {
                            Screen.HOME -> if (state.style == Style.PANES) OpsScreen(state) else HomeScreen(state)
                            Screen.OPS -> OpsScreen(state)
                            Screen.ANALYTICS -> AnalyticsScreen(state)
                            Screen.SUBS -> SubsScreen(state)
                            Screen.CARDS -> CardsScreen(state)
                            Screen.JARS -> JarsScreen(state)
                            Screen.BANKS -> BanksScreen(state)
                            Screen.AI -> AiScreen(state)
                            Screen.SETTINGS -> SettingsScreen(state)
                        } }
                    }
                }
                Column(Modifier.align(Alignment.BottomEnd).padding(24.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    UpdateBar(state, Modifier)
                    AnimatedVisibility(state.aiConfig.ready && state.screen != Screen.AI, enter = fadeIn() + scaleIn(initialScale = 0.7f), exit = fadeOut() + scaleOut(targetScale = 0.7f)) { AiButton(state) }
                }
                state.editing?.let { e -> state.account(e.id)?.let { CardEditor(state, it) } }
                state.editingSub?.let { SubDialog(state, it) }
                if (state.askPeriod) PeriodDialog(state)
                state.pairing?.let { PairDialog(state, it) }
                state.askCash?.let { CashDialog(state, state.account(it)) }
                if (state.prefs.snow) Snowfall(p.dark)
                val msg = state.message
                var last by remember { mutableStateOf("") }
                LaunchedEffect(msg) { if (msg != null) { last = msg; delay(3500); if (state.message == msg) state.message = null } }
                AnimatedVisibility(msg != null, Modifier.align(Alignment.BottomCenter), enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
                    Box(Modifier.padding(24.dp).clip(RoundedCornerShape(16.dp)).background(if (p.dark) Color(0xFFECEEF2) else Color(0xEE16181D)).padding(horizontal = 20.dp, vertical = 12.dp)) {
                        T(msg ?: last, color = if (p.dark) Color(0xFF16181D) else Color.White, weight = FontWeight.Medium, maxLines = 3)
                    }
                }
            }
        }
    }
}

fun main(args: Array<String>) {
    args.indexOf("--shots").takeIf { it >= 0 }?.let { Shots.run(args.getOrElse(it + 1) { "shots" }); return }
    args.indexOf("--ai-check").takeIf { it >= 0 }?.let { aiCheck(args[it + 1]) }
    args.indexOf("--self-update").takeIf { it >= 0 }?.let { selfUpdate(args[it + 1]) }
    val state = AppState()
    state.openLink()
    application {
        Window(
            onCloseRequest = { state.flush(); exitApplication() }, title = "MonoSync",
            state = rememberWindowState(size = DpSize(1360.dp, 860.dp)),
            icon = androidx.compose.ui.res.painterResource(if (state.prefs.winterIcon) "icon-winter.png" else "icon.png"),
        ) {
            LaunchedEffect(Unit) {
                state.quit = { state.flush(); exitApplication() }
                while (true) { state.checkUpdate(quiet = true); delay(6 * 3600_000L) }
            }
            window.minimumSize = java.awt.Dimension(1100, 700)
            LaunchedEffect(Unit) { snapshotFlow { state.spot }.collect(state::track) }
            DisposableEffect(Unit) { val stop = mouseSteps(state::goBack, state::goForward); onDispose(stop) }
            App(state)
        }
    }
}

@Composable
private fun AiButton(state: AppState) {
    val p = LocalPal.current
    Box(Modifier.size(58.dp).shadow(12.dp, CircleShape).clip(CircleShape).background(p.accent).tap("Чат з ШІ", lift = true) { state.open(Screen.AI) }, contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.AutoAwesome, tr("Чат з ШІ"), tint = p.onAccent, modifier = Modifier.size(26.dp))
    }
}
