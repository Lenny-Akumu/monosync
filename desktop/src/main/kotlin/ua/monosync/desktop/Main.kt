package ua.monosync.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
    val p = palFor(state.style)
    I18n.lang
    MaterialTheme(colorScheme = if (p.dark) darkColorScheme(primary = p.accent, background = p.bg) else lightColorScheme(primary = p.accent, background = p.bg)) {
        CompositionLocalProvider(LocalPal provides p) {
            Box(Modifier.fillMaxSize().background(if (p.glass) Brush.linearGradient(listOf(Color(0xFF8CD0FF), Color(0xFFE5C8FF), Color(0xFFFFD9A8))) else androidx.compose.ui.graphics.SolidColor(p.bg))) {
                Row(Modifier.fillMaxSize()) {
                    Sidebar(state)
                    val premiumSide = state.style == Style.PREMIUM
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .then(if (p.glass) Modifier.padding(top = 16.dp, end = 16.dp, bottom = 16.dp).clip(RoundedCornerShape(28.dp)).background(Color(0x59FFFFFF)) else Modifier)
                            .then(if (premiumSide) Modifier.background(Color.White) else Modifier)
                            .padding(horizontal = 32.dp, vertical = 26.dp),
                    ) {
                        when (state.screen) {
                            Screen.HOME -> if (state.style == Style.PANES) OpsScreen(state) else HomeScreen(state)
                            Screen.OPS -> OpsScreen(state)
                            Screen.ANALYTICS -> AnalyticsScreen(state)
                            Screen.SUBS -> SubsScreen(state)
                            Screen.CARDS -> CardsScreen(state)
                            Screen.JARS -> JarsScreen(state)
                            Screen.AI -> AiScreen(state)
                            Screen.SETTINGS -> SettingsScreen(state)
                        }
                    }
                }
                state.editing?.let { e -> state.account(e.id)?.let { CardEditor(state, it) } }
                state.message?.let { msg ->
                    LaunchedEffect(msg) { delay(3500); if (state.message == msg) state.message = null }
                    Box(Modifier.align(Alignment.BottomCenter).padding(24.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xEE16181D)).padding(horizontal = 20.dp, vertical = 12.dp)) {
                        T(msg, color = Color.White, weight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

fun main(args: Array<String>) {
    args.indexOf("--shots").takeIf { it >= 0 }?.let { Shots.run(args.getOrElse(it + 1) { "shots" }); return }
    args.indexOf("--ai-check").takeIf { it >= 0 }?.let { aiCheck(args[it + 1]) }
    val state = AppState()
    application {
        Window(
            onCloseRequest = { state.flush(); exitApplication() }, title = "MonoSync",
            state = rememberWindowState(size = DpSize(1360.dp, 860.dp)),
            icon = androidx.compose.ui.res.painterResource("icon.png"),
        ) {
            window.minimumSize = java.awt.Dimension(1100, 700)
            App(state)
        }
    }
}
