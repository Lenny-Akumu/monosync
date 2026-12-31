package ua.monosync.ui.screens

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ua.monosync.core.UaBanks
import ua.monosync.data.AppSettings
import ua.monosync.data.World
import ua.monosync.ui.components.Group
import ua.monosync.ui.components.GroupDivider
import ua.monosync.ui.components.SettingRow
import ua.monosync.ui.components.Text

/** Shown once, on an empty app. */
object Intro {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("intro", Context.MODE_PRIVATE)
    fun done(c: Context) = prefs(c).getBoolean("done", false)
    fun finish(c: Context) = prefs(c).edit().putBoolean("done", true).apply()
}

private const val PAGES = 4

@Composable
fun IntroScreen(
    settings: AppSettings,
    listenerOn: Boolean,
    onMono: (Boolean) -> Unit,
    onBank: (String, Boolean) -> Unit,
    onStyle: (String) -> Unit,
    onRestore: () -> Unit,
    onPc: () -> Unit,
    onDone: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var page by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(page > 0) { page-- }
    val activity = LocalContext.current as? android.app.Activity
    Surface(Modifier.fillMaxSize(), color = scheme.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxSize()) {
                Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(PAGES) { i ->
                        val w by animateDpAsState(if (i == page) 28.dp else 8.dp, label = "dot")
                        val c by animateColorAsState(if (i <= page) scheme.primary else scheme.outlineVariant, label = "dot")
                        Box(Modifier.size(w, 8.dp).clip(CircleShape).background(c))
                    }
                    Spacer(Modifier.weight(1f))
                    if (World.demo) TextButton(onClick = { activity?.let { World.move(it, false) } }) { Text("Вийти з демо") }
                    TextButton(onClick = onDone) { Text("Пропустити") }
                }
                AnimatedContent(
                    page, Modifier.weight(1f).fillMaxWidth(), label = "page",
                    transitionSpec = { (fadeIn() + slideInHorizontally { if (targetState > initialState) it / 6 else -it / 6 }) togetherWith fadeOut() },
                ) { p ->
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        when (p) {
                            0 -> Hello()
                            1 -> Access(listenerOn)
                            2 -> Banks(settings, onMono, onBank)
                            else -> {
                                Head(Icons.Rounded.Palette, "Обери дизайн", "Змінити його, кольори й вигляд карток можна будь-коли: Налаштування → Оформлення.")
                                Column { StyleChoice(settings, onStyle) }
                            }
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    if (page == 0) TextButton(onClick = onRestore, modifier = Modifier.fillMaxWidth()) { Text("У мене є копія на Google Drive") }
                    if (page == 0) TextButton(onClick = onPc, modifier = Modifier.fillMaxWidth()) { Text("monosync уже є на ПК") }
                    Button(onClick = { if (page == PAGES - 1) onDone() else page++ }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                        Text(if (page == PAGES - 1) "Готово" else if (page == 1 && !listenerOn) "Пізніше" else "Далі", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun Head(icon: ImageVector, title: String, text: String) {
    val s = MaterialTheme.colorScheme
    Box(Modifier.size(72.dp).clip(RoundedCornerShape(24.dp)).background(s.primaryContainer), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = s.onPrimaryContainer, modifier = Modifier.size(36.dp))
    }
    Text(title, style = MaterialTheme.typography.headlineMedium, color = s.onBackground)
    Text(text, style = MaterialTheme.typography.bodyLarge, color = s.onSurfaceVariant)
}

@Composable
private fun Hello() {
    Head(Icons.Rounded.Savings, "Привіт! Це monosync", "Він сам веде облік твоїх грошей. Налаштування займе хвилину.")
    Group {
        SettingRow(Icons.Rounded.NotificationsActive, "Записує сам", "Кожна покупка з'являється, щойно банк надішле сповіщення")
        GroupDivider()
        SettingRow(Icons.Rounded.PieChart, "Показує, куди йдуть гроші", "Категорії, бюджети, підписки, аналітика й віджети")
        GroupDivider()
        SettingRow(Icons.Rounded.Lock, "Дані лишаються в тебе", "Усе зберігається на телефоні, без реєстрації")
    }
}

@Composable
private fun Access(on: Boolean) {
    val context = LocalContext.current
    Head(Icons.Rounded.NotificationsActive, "Дай доступ до сповіщень", "Так monosync дізнається про покупки. Він читає лише сповіщення банків, які ти ввімкнеш на наступному кроці.")
    if (on) Group { SettingRow(Icons.Rounded.CheckCircle, "Доступ є", "Можна йти далі") }
    else {
        FilledTonalButton(onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Відкрити налаштування") }
        Hint("Якщо перемикач сірий: Налаштування → Додатки → MonoSync → ⋮ → «Дозволити обмежені налаштування», і спробуй ще раз.")
    }
}

@Composable
private fun Banks(settings: AppSettings, onMono: (Boolean) -> Unit, onBank: (String, Boolean) -> Unit) {
    Head(Icons.Rounded.AccountBalance, "Які в тебе банки?", "Іншу картку, API Monobank чи виписку за минулі місяці можна додати потім: Налаштування → Мої банки.")
    Group {
        SettingRow(null, "🇺🇦  Monobank", trailing = { Switch(settings.monoEnabled, onMono) }, onClick = { onMono(!settings.monoEnabled) })
        UaBanks.all.forEach { b ->
            val on = b.key in settings.uaBanks
            GroupDivider()
            SettingRow(null, "🇺🇦  ${b.name}", trailing = { Switch(on, { onBank(b.key, it) }) }, onClick = { onBank(b.key, !on) })
        }
    }
}
