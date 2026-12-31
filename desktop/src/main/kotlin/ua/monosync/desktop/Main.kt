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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay
import androidx.compose.foundation.LocalContextMenuRepresentation
import ua.monosync.common.LocalAccent

/** The smallest window the pages are made for. */
private const val MIN_W = 1100
private const val MIN_H = 700

/** Everything in the chosen size, but never so big that the pages stop fitting. */
@Composable
fun App(state: AppState) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val d = LocalDensity.current
    val most = minOf(maxWidth.value / MIN_W, maxHeight.value / MIN_H).coerceAtLeast(1f)
    val k = (state.prefs.scale / 100f).coerceAtMost(most)
    CompositionLocalProvider(LocalDensity provides Density(d.density * k, d.fontScale)) { Pages(state) }
}

@Composable
fun isDark(state: AppState) = state.systemDark ?: isSystemInDarkTheme()

@Composable
private fun Pages(state: AppState) {
    val p = palFor(state.style, state.mode.dark(state.style, isDark(state), state.prefs.cash), state.accent)
    I18n.lang
    remember(state.categories) { ua.monosync.common.CatTints.learn(state.categories.map { c -> ua.monosync.core.Mcc.groups.firstOrNull { it.title == c }?.key to c }) }
    MaterialTheme(colorScheme = if (p.dark) darkColorScheme(primary = p.accent, background = p.bg) else lightColorScheme(primary = p.accent, background = p.bg)) {
        CompositionLocalProvider(LocalPal provides p, LocalAccent provides state.accent, LocalContextMenuRepresentation provides AppMenu, ua.monosync.common.LocalHint provides { m, text -> m.hinted(text) }, ua.monosync.common.LocalFaces provides remember(state.db.sorting, state.db.subIcons) { ua.monosync.common.allFaces(state.db.subIcons, ua.monosync.core.ai.SortBook(state.db.sorting)) }) {
            if (Lock.closed) LockPage()
            else Box(Modifier.fillMaxSize().background(p.backdrop)) {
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
                            Screen.LOANS -> LoansScreen(state)
                            Screen.MARKS -> MarksScreen(state)
                            Screen.JARS -> JarsScreen(state)
                            Screen.BANKS -> BanksScreen(state)
                            Screen.AI -> AiScreen(state)
                            Screen.SETTINGS -> SettingsScreen(state)
                        } }
                    }
                }
                state.editing?.let { e -> state.account(e.id)?.let { CardEditor(state, it) } }
                state.editingIcon?.let { IconDialog(state, it) }
                state.editingSub?.let { SubDialog(state, it) }
                if (state.addSub) AddSubDialog(state)
                state.editingLoan?.let { l -> key(l.id) { LoanDialog(state, l) } }
                if (state.searching) SearchDialog(state)
                if (state.ratesOpen) RatesDialog(state)
                state.bankGuide?.let { (key, name) -> BankGuideDialog(state, key, name) }
                state.slipFound?.let { SlipDialog(state, it) }
                if (state.salaryOpen) SalaryDialog(state)
                if (state.pickDays) DaysDialog(state)
                state.markDays?.let { MarkDaysDialog(state, it) }
                state.account(state.editingJar)?.let { JarColorDialog(state, it) }
                if (state.askPeriod) PeriodDialog(state)
                state.week?.let { WeekSheet(state, it) }
                if (state.exporting) ExportSheet(state)
                if (state.reporting) ReportSheet(state)
                if (state.passOpen) PassDialog(state)
                if (state.demoAsked) DemoDialog(state)
                state.wrapped?.let { WrappedSheet(state, it) }
                state.pairing?.let { PairDialog(state, it) }
                state.draft?.let { FormSheet(state, it) }
                state.facing?.let { FaceDialog(state, it) }
                val question = remember(state.db, state.cashAsked, state.cashLaterCount) { state.cashQuestion() }
                if (question != null && state.draft == null && state.askCash == null && state.pairing == null) CashInDialog(state, question)
                val late = remember(state.db, state.salary) { state.missedPay() }
                if (late != null && question == null && state.quiet) SalaryAskDialog(state, late.first, late.second)
                state.photoOpen?.let { PhotoView(it, { state.savePhoto(it) }) { state.photoOpen = null } }
                state.askCash?.let { CashDialog(state, state.account(it)) }
                if (state.prefs.snow && !state.lite) Snowfall(p.dark)
                val msg = state.message
                var last by remember { mutableStateOf("") }
                LaunchedEffect(msg) { if (msg != null) { last = msg; delay(3500); if (state.message == msg) state.message = null } }
                Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    AnimatedVisibility(msg != null, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
                    Box(Modifier.padding(horizontal = 24.dp, vertical = 12.dp).clip(RoundedCornerShape(16.dp)).background(if (p.dark) Color(0xFFECEEF2) else Color(0xEE16181D)).padding(horizontal = 20.dp, vertical = 12.dp)) {
                        T(msg ?: last, color = if (p.dark) Color(0xFF16181D) else Color.White, weight = FontWeight.Medium, maxLines = 3)
                    }
                    }
                    UpdateBar(state, Modifier.padding(horizontal = 24.dp))
                }
                if (state.intro) IntroSheet(state)
                HintLayer()
            }
        }
    }
}

fun main(args: Array<String>) {
    args.indexOf("--shots").takeIf { it >= 0 }?.let { Shots.run(args.getOrElse(it + 1) { "shots" }); return }
    args.indexOf("--ai-check").takeIf { it >= 0 }?.let { aiCheck(args[it + 1]) }
    args.indexOf("--self-update").takeIf { it >= 0 }?.let { selfUpdate(args[it + 1]) }
    Store.begin()
    if (!Store.claim()) {
        I18n.apply(Store.loadPrefs().lang)
        javax.swing.JOptionPane.showMessageDialog(null, tr("MonoSync уже відкрито"), "MonoSync", javax.swing.JOptionPane.INFORMATION_MESSAGE)
        return
    }
    Crash.watch()
    Lock.load()
    val state = AppState()
    state.shelve()
    state.openLink()
    state.followAccent()
    state.readSystemDark()
    state.followChanges()
    state.followSorting()
    state.followLogos()
    state.drive.follow()
    application(exitProcessOnExit = false) {
        Window(
            onCloseRequest = { state.flush(); exitApplication() }, title = "MonoSync",
            state = rememberWindowState(size = DpSize(1360.dp, 860.dp)),
            icon = androidx.compose.ui.res.painterResource(if (state.prefs.winterIcon) "icon-winter.png" else "icon.png"),
            onPreviewKeyEvent = { e ->
                if (e.type != KeyEventType.KeyDown || Lock.closed) false
                else if (e.key == Key.Escape) state.closeTop()
                else if (e.key in setOf(Key.K, Key.F) && (e.isCtrlPressed || e.isMetaPressed)) { state.search(); true }
                else if (e.isCtrlPressed || e.isMetaPressed) when (e.key) {
                    Key.L -> { Lock.close(); true }
                    Key.Equals, Key.Plus, Key.NumPadAdd -> { state.zoom(1); true }
                    Key.Minus, Key.NumPadSubtract -> { state.zoom(-1); true }
                    Key.Zero, Key.NumPad0 -> { state.setScale(100); true }
                    else -> false
                } else false
            },
        ) {
            LaunchedEffect(Unit) {
                state.quit = { state.flush(); exitApplication() }
                while (true) { state.checkUpdate(quiet = true); delay(30 * 60_000L) }
            }
            LaunchedEffect(Unit) { while (true) { state.freshRates(); delay(5 * 60_000L) } }
            LaunchedEffect(state.prefs.scale) {
                val room = window.graphicsConfiguration.let { g -> val i = window.toolkit.getScreenInsets(g); java.awt.Dimension(g.bounds.width - i.left - i.right, g.bounds.height - i.top - i.bottom) }
                val k = maxOf(state.prefs.scale / 100f, 1f)
                window.minimumSize = java.awt.Dimension(maxOf(MIN_W, minOf((MIN_W * k).toInt(), room.width)), maxOf(MIN_H, minOf((MIN_H * k).toInt() + window.insets.top, room.height)))
            }
            LaunchedEffect(Unit) { snapshotFlow { state.spot }.collect(state::track) }
            val active = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
            LaunchedEffect(active) { if (active) state.readSystemDark() else { delay(Lock.AWAY_MS); Lock.close() } }
            DisposableEffect(Unit) { val stop = mouseSteps({ if (!Lock.closed) state.goBack() }, { if (!Lock.closed) state.goForward() }); onDispose(stop) }
            App(state)
        }
    }
    // A note typed right before closing.
    state.flush()
    kotlin.system.exitProcess(0)
}
