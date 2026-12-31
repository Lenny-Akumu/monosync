package ua.monosync.desktop

import ua.monosync.common.Hush
import ua.monosync.common.spot
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.common.AccentPicker
import ua.monosync.common.Cash
import ua.monosync.core.Currency
import ua.monosync.core.History

internal object Tint {
    val Cash = Color(0xFF1E9E5A)
    val Plan = Color(0xFFE07A1F)
    val Sync = Color(0xFF2F74E0)
    val Mind = Color(0xFF8250DF)
    val Look = Color(0xFFD6408A)
    val Cold = Color(0xFF0E94A0)
    val App = Color(0xFF6B7280)
}

enum class Part(val title: String, val about: String, val icon: ImageVector, val tint: Color) {
    LINKS("Підключення", "Monobank, телефон, Drive", Icons.Rounded.Sync, Tint.Sync),
    MONEY("Фінанси", "Бюджети, картки, банки", Icons.Rounded.AccountBalanceWallet, Tint.Cash),
    LOOK("Вигляд", "Дизайн, кольори, мова", Icons.Rounded.Palette, Tint.Look),
    APP("Застосунок", "ШІ, оновлення, файли", Icons.Rounded.Tune, Tint.App),
}

@Composable
fun SettingsScreen(state: AppState) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val wide = maxWidth >= 860.dp
    Column(Modifier.fillMaxSize()) {
        Header("Налаштування")
        if (!wide) FlowRowCompat(Modifier.padding(bottom = 16.dp)) { Part.entries.forEach { s -> Chip(s.title, state.part == s) { state.part = s } } }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            if (wide) Panel(Modifier.width(290.dp), padding = 10.dp) { Part.entries.forEach { s -> PartRow(s, state.part == s) { state.part = s } } }
            AnimatedContent(state.part, Modifier.weight(1f).fillMaxHeight(), { fadeIn(tween(180)) togetherWith fadeOut(tween(90)) }) { part ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    when (part) {
                        Part.LINKS -> { MonoPanel(state); PhonePanel(state); DrivePanel(state) }
                        Part.MONEY -> MoneyPart(state)
                        Part.LOOK -> LookPart(state)
                        Part.APP -> AppPart(state)
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun PartRow(s: Part, on: Boolean, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(animateColorAsState(if (on) p.panel2 else p.panel2.copy(alpha = 0f)).value).tap(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Badge(s.icon, s.tint)
        Column(Modifier.weight(1f)) {
            T(s.title, weight = FontWeight.SemiBold)
            T(s.about, color = p.sub, size = 12.sp)
        }
    }
}

@Composable
private fun Badge(icon: ImageVector, tint: Color) = Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(tint), contentAlignment = Alignment.Center) {
    Icon(icon, null, Modifier.size(20.dp), tint = Color.White)
}

/** One setting: a coloured icon, what it is, and the control on the right. */
@Composable
internal fun SetRow(icon: ImageVector, tint: Color, title: String, about: String? = null, modifier: Modifier = Modifier, end: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().spot(title), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Badge(icon, tint)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            T(title, weight = FontWeight.SemiBold, maxLines = 2)
            about?.let { T(it, color = LocalPal.current.sub, size = 13.sp, maxLines = 5) }
        }
        end()
    }
}

/** A setting with details of its own under the row. */
@Composable
internal fun SetPanel(icon: ImageVector, tint: Color, title: String, about: String? = null, end: @Composable RowScope.() -> Unit = {}, body: @Composable ColumnScope.() -> Unit = {}) =
    Panel(Modifier.fillMaxWidth(), padding = 18.dp) { SetRow(icon, tint, title, about, end = end); body() }

@Composable
private fun Rows(content: @Composable ColumnScope.() -> Unit) = Panel(Modifier.fillMaxWidth(), padding = 8.dp, content = content)

@Composable
private fun GoRow(icon: ImageVector, tint: Color, title: String, about: String, onClick: () -> Unit) =
    SetRow(icon, tint, title, about, Modifier.clip(RoundedCornerShape(16.dp)).tap(onClick = onClick).padding(10.dp)) { Icon(Icons.Rounded.ChevronRight, null, tint = LocalPal.current.sub) }

@Composable
private fun OnRow(icon: ImageVector, tint: Color, title: String, about: String, on: Boolean, onClick: () -> Unit) =
    SetRow(icon, tint, title, about, Modifier.clip(RoundedCornerShape(16.dp)).tap(onClick = onClick).padding(10.dp)) { Toggle(on) }

@Composable
private fun MonoPanel(state: AppState) {
    val has = state.prefs.token != null
    var edit by remember { mutableStateOf(false) }
    var token by remember { mutableStateOf("") }
    SetPanel(
        Icons.Rounded.CreditCard, Tint.Cash, "Monobank",
        if (has) "Підключено. Токен зберігається тільки на цьому комп'ютері" else "Особистий токен з api.monobank.ua. Зберігається тільки на цьому комп'ютері.",
        end = { if (has) Btn("Синхронізувати", { state.sync() }, icon = Icons.Rounded.Sync, spin = state.syncStatus != null) },
    ) {
        AnimatedVisibility(!has || edit) {
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Input(token, { token = it.trim() }, "Встав токен", Modifier.weight(1f), hidden = true)
                Btn("Підключити", { if (token.isNotEmpty()) { state.saveToken(token); state.sync(); token = ""; edit = false } }, primary = true)
            }
        }
        if (has) {
            T("Завантажити історію", weight = FontWeight.Medium, size = 13.sp, modifier = Modifier.padding(top = 18.dp, bottom = 10.dp))
            FlowRowCompat {
                periods.forEach { (n, label) -> Chip(label, false) { state.sync(History.days(n, true) ?: 0) } }
                Chip("Свій період…", false) { state.askPeriod = true }
            }
            Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn(if (edit) "Скасувати" else "Замінити токен", { edit = !edit; token = "" })
                SureBtn("Видалити токен", "Точно видалити?") { edit = false; state.saveToken("") }
            }
        }
    }
}

@Composable
private fun MoneyPart(state: AppState) = Rows {
    val budgets = { state.open(Screen.ANALYTICS); state.budgetSetup = state.mainCur }
    GoRow(Icons.Rounded.PieChart, Tint.Plan, "Бюджети й категорії", "Ліміти на місяць, власні категорії та їхні іконки", budgets)
    GoRow(Icons.Rounded.Payments, Tint.Cash, "Зарплата", state.salary?.brief ?: "Сума й дні, щоб застосунок і ШІ впізнавали її самі") { state.salaryOpen = true }
    GoRow(Icons.Rounded.AccountBalance, Tint.Cash, "Мої банки", "Виписки інших банків") { state.open(Screen.BANKS) }
    GoRow(Icons.Rounded.CreditCard, Tint.Sync, "Картки", "Порядок, назви, вигляд і готівка") { state.open(Screen.CARDS) }
}

@Composable
private fun LookPart(state: AppState) {
    val p = LocalPal.current
    val system = isDark(state)
    SetPanel(Icons.Rounded.Dashboard, Tint.Look, "Дизайн", state.style.title) {
        FlowRowCompat(Modifier.padding(top = 16.dp)) { Style.entries.forEach { s -> StyleTile(s, state.style == s, state.mode.dark(s, system, state.prefs.cash), state.accent) { state.setStyle(s) } } }
        AnimatedVisibility(state.style == Style.PREMIUM) {
            Column {
                T("Вигляд Cash", weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp, bottom = 12.dp))
                FlowRowCompat {
                    listOf(Cash.TILES to "Світлі плитки", Cash.CARD to "Чорний з карткою").forEach { (id, title) ->
                        CashTile(id, title, state.prefs.cash == id, state.mode.dark(Style.PREMIUM, system, id)) { state.updatePrefs { it.copy(cash = id) } }
                    }
                }
            }
        }
    }
    SetPanel(Icons.Rounded.DarkMode, Tint.Mind, "Тема") {
        FlowRowCompat(Modifier.padding(top = 14.dp)) { Mode.entries.forEach { m -> Chip(m.title, state.mode == m) { state.setMode(m) } } }
    }
    SetPanel(Icons.Rounded.ZoomIn, Tint.App, "Масштаб інтерфейсу", "Також Ctrl і + або −, а Ctrl+0 повертає 100%. Якщо у вікні замало місця, масштаб сам трохи зменшиться") {
        FlowRowCompat(Modifier.padding(top = 14.dp)) { SCALES.forEach { n -> Chip("$n%", state.prefs.scale == n) { state.setScale(n) } } }
    }
    SetPanel(Icons.Rounded.Palette, Tint.Plan, "Акцентний колір") {
        AccentPicker(state.prefs.accent, palFor(state.style, p.dark).accent, state.systemAccent, pickerInk(), Modifier.padding(top = 14.dp).widthIn(max = 1100.dp)) { c -> state.updatePrefs { it.copy(accent = c) } }
    }
    SetPanel(Icons.Rounded.Translate, Tint.Sync, "Мова") {
        FlowRowCompat(Modifier.padding(top = 14.dp)) {
            listOf("system" to "Як у системі", "uk" to "Українська", "en" to "English").forEach { (id, title) -> Chip(title, state.prefs.lang == id) { state.setLang(id) } }
        }
    }
    Rows {
        OnRow(Icons.Rounded.Storefront, Tint.Sync, "Логотипи магазинів", "Для всіх операцій, і старих теж. Передається лише адреса сайту магазину, а невідомий підкаже ШІ", state.prefs.logos) { state.updatePrefs { it.copy(logos = !it.logos) } }
        OnRow(Icons.Rounded.Speed, Tint.Sync, "Легкий режим", "Менше анімацій і пам'яті, щоб слабкий комп'ютер не гальмував. На таких вмикається сам", state.lite) { state.updatePrefs { it.copy(lite = !state.lite) } }
        OnRow(Icons.Rounded.AcUnit, Tint.Cold, "Сніг", "Легкий снігопад у вікні", state.prefs.snow) { state.updatePrefs { it.copy(snow = !it.snow) } }
        OnRow(Icons.Rounded.CardGiftcard, Tint.Cold, "Зимова іконка", "Святковий знак monosync", state.prefs.winterIcon) { state.updatePrefs { it.copy(winterIcon = !it.winterIcon) } }
    }
}

@Composable
private fun AppPart(state: AppState) {
    Rows {
        GoRow(Icons.Rounded.AutoAwesome, Tint.Mind, "ШІ-помічник", "Сервіс, ключ і модель для чату та чеків") { state.open(Screen.AI); state.aiSetup = true }
        OnRow(Icons.Rounded.PhotoCamera, Tint.Mind, "Пропонувати фото чека", "Коли додаєш операцію вручну", state.prefs.askReceipt) { state.updatePrefs { it.copy(askReceipt = !it.askReceipt) } }
        GoRow(Icons.Rounded.Lock, Tint.Mind, "PIN або пароль", Lock.pass?.let { if (ua.monosync.core.Pass.isPin(it)) "Стоїть PIN. Замикається, коли вікно неактивне 5 хвилин, і клавішами Ctrl+L" else "Стоїть пароль. Замикається, коли вікно неактивне 5 хвилин, і клавішами Ctrl+L" } ?: "Щоб застосунок відкривав лише ти") { state.passOpen = true }
        OnRow(Icons.Rounded.VisibilityOff, Tint.App, "Приховати суми", "Крапки замість цифр. Те саме робить подвійний клік по балансу картки на головній", Hush.on, Hush::toggle)
    }
    UpdatePanel(state)
    SetPanel(Icons.Rounded.Save, Tint.Sync, "Резервна копія", "Операції, картки, категорії, бюджети, кредити й картинки одним файлом. Паролів і ключів у ньому немає. Відновлення додає лише те, чого бракує", end = {
        Btn("Зберегти", { state.saveCopy() }, primary = true, spin = state.fileBusy)
        Btn("Відновити", { state.openCopy() })
    })
    Rows { GoRow(Icons.Rounded.FileDownload, Tint.Cash, "Експорт операцій", "Excel або PDF за будь-який період") { state.exporting = true } }
    Rows {
        OnRow(Icons.Rounded.Science, Tint.Plan, "Демо-режим", if (Store.demo) "Твої дані сховані й цілі. Вимкни, і все повернеться, а зроблене в демо зітреться" else "Застосунок відкриється як уперше, а твої дані сховаються, доки не вимкнеш", Store.demo) { if (Store.demo) state.moveDemo(false) else state.demoAsked = true }
    }
    Rows { GoRow(Icons.Rounded.BugReport, Tint.App, "Повідомити про помилку", "Звіт на GitHub без особистих даних") { state.reporting = true } }
    SetPanel(Icons.Rounded.Folder, Tint.App, "Файли застосунку", Store.dir.absolutePath, end = {
        Btn("Відкрити папку", { runCatching { java.awt.Desktop.getDesktop().open(Store.dir) } })
    })
    if (state.prefs.demo) SetPanel(Icons.Rounded.Science, Tint.Plan, "Демо-дані", "Зараз показано приклад, а не твої операції", end = { Btn("Прибрати", { state.leaveDemo() }) })
}
