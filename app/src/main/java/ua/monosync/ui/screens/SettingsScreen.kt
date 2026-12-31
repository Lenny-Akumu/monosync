package ua.monosync.ui.screens

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.material3.TextButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.AlertDialog
import ua.monosync.data.CardStyle
import ua.monosync.i18n.L10n
import androidx.compose.material.icons.rounded.Translate
import ua.monosync.ui.components.UpdateRow

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.ui.graphics.Color
import ua.monosync.core.sync.DriveKey
import ua.monosync.data.PcStatus
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import ua.monosync.data.HomeStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import ua.monosync.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ua.monosync.common.Hush
import ua.monosync.core.Plural
import ua.monosync.guard.Guard
import ua.monosync.guard.NewPassDialog
import ua.monosync.guard.rememberGuardCheck
import ua.monosync.core.Pass
import ua.monosync.data.World
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.Science
import ua.monosync.BuildConfig
import ua.monosync.data.AppSettings
import ua.monosync.ui.components.Group
import ua.monosync.ui.components.GroupDivider
import ua.monosync.ui.components.NotionLogo
import ua.monosync.ui.components.SectionLabel
import ua.monosync.ui.components.SettingRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    listenerEnabled: Boolean,
    monoConnected: Boolean,
    contentPadding: PaddingValues,
    onGrantListener: () -> Unit,
    onMono: () -> Unit,
    onBudgets: () -> Unit,
    onCategories: () -> Unit,
    onNotion: () -> Unit,
    onAi: () -> Unit,
    aiConnected: Boolean,
    onLog: () -> Unit,
    onPc: () -> Unit,
    pcName: String?,
    onErrors: () -> Unit = {},
    onReport: () -> Unit = {},
    onAppearance: () -> Unit = {},
    onDynamicColor: (Boolean) -> Unit,
    onHomeStyle: (String) -> Unit,
    onNotifyOnRecord: (Boolean) -> Unit,
    onSnow: (Boolean) -> Unit = {},
    onWinterIcon: (Boolean) -> Unit = {},
    drive: DriveKey? = null,
    driveStatus: PcStatus = PcStatus(),
    onDrive: () -> Unit = {},
    onAskReceipt: (Boolean) -> Unit = {},
    onBackup: () -> Unit = {},
    onExport: () -> Unit = {},
    onWeekNews: (Boolean) -> Unit = {},
    onOddNews: (Boolean) -> Unit = {},
    salary: ua.monosync.core.Salary? = null,
    onSalary: () -> Unit = {},
) {
    val context = LocalContext.current
    val chevron: @Composable () -> Unit = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) }
    // Re-read on resume: the user changes it in system settings and comes back.
    var ignoring by remember { mutableStateOf(isIgnoringBattery(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) ignoring = isIgnoringBattery(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Налаштування", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp))

        val listener: @Composable () -> Unit = {
            SettingRow(
                Icons.Rounded.NotificationsActive, "Доступ до сповіщень",
                if (listenerEnabled) "Увімкнено, MonoSync бачить пуші Mono" else "Вимкнено. Натисни, щоб надати",
                trailing = mark(listenerEnabled), onClick = onGrantListener, tint = if (listenerEnabled) Tint.Alerts else Tint.Bad,
            )
        }
        val battery: @Composable () -> Unit = {
            SettingRow(
                Icons.Rounded.BatteryAlert, "Оптимізація батареї",
                if (ignoring) "Вимкнена для MonoSync, фонова робота стабільна" else "Увімкнена. Android може приспати слухача сповіщень",
                trailing = mark(ignoring), onClick = { requestIgnoreBattery(context) }, tint = if (ignoring) Tint.Alerts else Tint.Bad,
            )
        }
        if (!listenerEnabled || !ignoring) Section("Потребує уваги", listener.takeIf { !listenerEnabled }, battery.takeIf { !ignoring })

        var newPass by remember { mutableStateOf(false) }
        val toggle = rememberGuardCheck { Guard.set(!Guard.lock) }
        val change = rememberGuardCheck { newPass = true }
        val phoneLock = Guard.possible(context)
        // The fingerprint only comes along with an own code.
        val flip = { if (Guard.lock || Guard.pass != null) toggle() else newPass = true }
        val passRow = { if (Guard.lock) change() else newPass = true }
        if (newPass) NewPassDialog { newPass = false }
        if (World.demo) Section("Демо-режим", { DemoRow() })
        Section("Приватність",
            {
                SettingRow(
                    Icons.Rounded.Lock, "Замок на вхід",
                    if (Guard.pass == null && !Guard.lock) "Спершу постав свій PIN або пароль, тоді запрацюють відбиток і обличчя" else if (phoneLock) "Відбиток, обличчя або код телефона. Просить знову, якщо застосунок був згорнутий понад хвилину" else "Просить код, якщо застосунок був згорнутий понад хвилину",
                    trailing = { Switch(checked = Guard.lock, onCheckedChange = { flip() }) }, onClick = flip, tint = Tint.Bad,
                )
            },
            {
                SettingRow(
                    Icons.Rounded.Pin, "Свій PIN або пароль",
                    Guard.pass?.let { if (Pass.isPin(it)) "Стоїть PIN" else "Стоїть пароль" } ?: "Відкриє застосунок, коли відбиток не спрацює",
                    trailing = chevron, onClick = passRow, tint = Tint.Bad,
                )
            },
            {
                SettingRow(
                    Icons.Rounded.VisibilityOff, "Приховати суми", "Крапки замість цифр у застосунку й віджетах. Те саме робить подвійний дотик до балансу картки на головній",
                    trailing = { Switch(checked = Hush.on, onCheckedChange = Hush::set) }, onClick = Hush::toggle, tint = Tint.Look,
                )
            },
        )

        Section("Гроші",
            {
                SettingRow(
                    Icons.Rounded.AccountBalance, "Мої банки",
                    listOfNotNull(
                        if (settings.monoEnabled) "\uD83C\uDDFA\uD83C\uDDE6 Monobank" + (if (monoConnected) " · API" else "") else null,
                        settings.eb.aspspName.takeIf { it.isNotBlank() && settings.eb.lastSync > 0 }?.let { "${flag(settings.eb.aspspCountry)} $it" },
                    ).joinToString(" · ").ifBlank { "Вибери свій банк" },
                    trailing = chevron, onClick = onMono, tint = Tint.Cash,
                )
            },
        )

        Section("Планування",
            { SettingRow(Icons.Rounded.PieChart, "Бюджети", "Ліміти за категоріями на місяць", trailing = chevron, onClick = onBudgets, tint = Tint.Plan) },
            { SettingRow(Icons.Rounded.Payments, "Зарплата", salary?.brief ?: "Сума й дні, щоб застосунок і ШІ впізнавали її самі", trailing = chevron, onClick = onSalary, tint = Tint.Cash) },
            { SettingRow(Icons.Rounded.Category, "Категорії та правила", "Звідки беруться категорії і чого навчився застосунок", trailing = chevron, onClick = onCategories, tint = Tint.Plan) },
        )

        Section("Копія й синхронізація",
            {
                SettingRow(
                    Icons.Rounded.Cloud, "Google Drive",
                    when {
                        drive == null -> "Увійди, щоб не втратити дані"
                        driveStatus.error != null -> driveStatus.error
                        driveStatus.at > 0 -> "Остання копія: ${whenSynced(driveStatus.at)}"
                        else -> drive.who.ifBlank { "Під'єднано" }
                    },
                    trailing = if (drive == null) chevron else mark(driveStatus.error == null), onClick = onDrive, tint = Tint.Sync,
                )
            },
            { SettingRow(Icons.Rounded.Save, "Резервна копія", "Усі дані одним файлом: зберегти або відновити", trailing = chevron, onClick = onBackup, tint = Tint.Sync) },
            { SettingRow(Icons.Rounded.FileDownload, "Експорт операцій", "Excel або PDF за будь-який період", trailing = chevron, onClick = onExport, tint = Tint.Sync) },
            { SettingRow(Icons.Rounded.Computer, "Синхронізація з ПК", pcName ?: "Спільні дані з monosync на комп'ютері", trailing = chevron, onClick = onPc, tint = Tint.Sync) },
            {
                SettingRow(
                    NotionLogo, "Notion",
                    when {
                        settings.notionConfig == null -> "Не підключено"
                        !settings.notionEnabled -> "Призупинено"
                        settings.notionLastError != null -> "Помилка: ${settings.notionLastError}"
                        else -> "Підключено · ${settings.notionConfig.expenses?.name ?: "база витрат"}"
                    },
                    trailing = chevron, onClick = onNotion, tint = Tint.Sync,
                )
            },
        )

        Section("ШІ",
            { SettingRow(Icons.Rounded.AutoAwesome, "ШІ-помічник", if (aiConnected) "Чат про фінанси й розпізнавання сповіщень" else "Не підключено", trailing = chevron, onClick = onAi, tint = Tint.Mind) },
            {
                SettingRow(
                    Icons.Rounded.PhotoCamera, "Пропонувати фото чека", "Коли додаєш операцію вручну, ШІ може заповнити її з фото",
                    trailing = { Switch(checked = settings.askReceipt, onCheckedChange = onAskReceipt) }, onClick = { onAskReceipt(!settings.askReceipt) }, tint = Tint.Mind,
                )
            },
        )

        Section("Вигляд",
            {
                SettingRow(
                    Icons.Rounded.Palette, "Оформлення",
                    when (settings.homeStyle) {
                        HomeStyle.BENTO -> "Бенто · " + CardStyle.title(settings.cardStyle)
                        HomeStyle.PREMIUM -> "Cash"
                        HomeStyle.GLASS -> "Скло"
                        else -> "Класичний · " + CardStyle.title(settings.cardStyle)
                    },
                    trailing = chevron, onClick = onAppearance, tint = Tint.Look,
                )
            },
            { Language(chevron) },
            { SettingRow(Icons.Rounded.Widgets, "Віджети", "Утримуй палець на головному екрані → Віджети → monosync. Вміст і фон вибираються для кожного віджета", tint = Tint.Look) },
        )

        Section("Сповіщення й робота у фоні",
            listener.takeIf { listenerEnabled },
            {
                SettingRow(
                    Icons.Rounded.TaskAlt, "Підтверджувати записи", "Тихе сповіщення після кожної записаної операції",
                    trailing = { Switch(checked = settings.notifyOnRecord, onCheckedChange = onNotifyOnRecord) },
                    onClick = { onNotifyOnRecord(!settings.notifyOnRecord) }, tint = Tint.Alerts,
                )
            },
            {
                SettingRow(
                    Icons.Rounded.BarChart, "Підсумок тижня", "Коротке сповіщення щонеділі ввечері",
                    trailing = { Switch(checked = settings.weekNews, onCheckedChange = onWeekNews) }, onClick = { onWeekNews(!settings.weekNews) }, tint = Tint.Alerts,
                )
            },
            {
                SettingRow(
                    Icons.Rounded.Visibility, "Попереджати про дивне", "Подвійне списання або стрибок витрат у категорії",
                    trailing = { Switch(checked = settings.oddNews, onCheckedChange = onOddNews) }, onClick = { onOddNews(!settings.oddNews) }, tint = Tint.Alerts,
                )
            },
            battery.takeIf { ignoring },
        )

        Section("Застосунок",
            { UpdateRow(Tint.App) },
            { SettingRow(Icons.AutoMirrored.Rounded.ReceiptLong, "Журнал сповіщень", "Сирі тексти від Mono, щоб перевірити розпізнавання", trailing = chevron, onClick = onLog, tint = Tint.App) },
            { SettingRow(Icons.Rounded.Warning, "Журнал помилок", "Що не дійшло в Notion і збої банків, з повтором", trailing = chevron, onClick = onErrors, tint = Tint.App) },
            { SettingRow(Icons.Rounded.BugReport, "Повідомити про помилку", "Звіт на GitHub без особистих даних", trailing = chevron, onClick = onReport, tint = Tint.App) },
            if (World.demo) null else ({ DemoRow() }),
            { SettingRow(Icons.Rounded.Info, "MonoSync ${BuildConfig.VERSION_NAME}", "Дані лежать на твоїх пристроях і лише там, куди ти їх сам під'єднав", tint = Tint.App) },
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun DemoRow() {
    val activity = LocalContext.current as? android.app.Activity
    var ask by remember { mutableStateOf(false) }
    val tap = { if (World.demo) { activity?.let { World.move(it, false) }; Unit } else ask = true }
    SettingRow(
        Icons.Rounded.Science, "Демо-режим",
        if (World.demo) "Твої дані сховані й цілі. Вимкни, і все повернеться, а зроблене в демо зітреться" else "Застосунок відкриється як уперше, а твої дані сховаються, доки не вимкнеш",
        trailing = { Switch(checked = World.demo, onCheckedChange = { tap() }) }, onClick = tap, tint = Tint.Plan,
    )
    if (ask) androidx.compose.material3.AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text("Увімкнути демо-режим?") },
        text = { Text("Застосунок перезапуститься порожнім, з вітальними екранами. Твої операції, картки й підключення нікуди не дінуться: вимкнеш демо, і все буде як зараз.") },
        confirmButton = { androidx.compose.material3.TextButton({ activity?.let { World.move(it, true) } }) { Text("Увімкнути") } },
        dismissButton = { androidx.compose.material3.TextButton({ ask = false }) { Text("Скасувати") } },
    )
}

private object Tint {
    val Cash = Color(0xFF1E9E5A)
    val Plan = Color(0xFFE07A1F)
    val Sync = Color(0xFF2F74E0)
    val Mind = Color(0xFF8250DF)
    val Look = Color(0xFFD6408A)
    val Alerts = Color(0xFF0E94A0)
    val App = Color(0xFF6B7280)
    val Bad = Color(0xFFD33A3A)
}

private fun mark(ok: Boolean): @Composable () -> Unit = {
    Icon(if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning, null, tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
}

@Composable
private fun Section(title: String, vararg rows: (@Composable () -> Unit)?) {
    SectionLabel(title)
    Group { rows.filterNotNull().forEachIndexed { i, row -> if (i > 0) GroupDivider(); row() } }
}

@Composable
private fun Language(chevron: @Composable () -> Unit) {
    var pickLang by remember { mutableStateOf(false) }
    SettingRow(
        Icons.Rounded.Translate, "Мова",
        when (L10n.choice) { L10n.UK -> "Українська"; L10n.EN -> "English"; else -> "Як у системі" },
        trailing = chevron, onClick = { pickLang = true }, tint = Tint.Look,
    )
    if (pickLang) {
        val activity = LocalContext.current as? android.app.Activity
        AlertDialog(
            onDismissRequest = { pickLang = false },
            title = { Text("Мова") },
            text = {
                Column {
                    listOf(L10n.SYSTEM to "Як у системі", L10n.UK to "Українська", L10n.EN to "English").forEach { (id, label) ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                                pickLang = false
                                if (id != L10n.choice) { L10n.set(id); activity?.window?.decorView?.post { activity.recreate() } }
                            }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = L10n.choice == id, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            androidx.compose.material3.Text(if (id == L10n.SYSTEM) L10n.tr(label) else label)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickLang = false }) { Text("Закрити") } },
        )
    }
}

fun isIgnoringBattery(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

@SuppressLint("BatteryLife")
fun requestIgnoreBattery(context: Context) {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
    runCatching { context.startActivity(direct) }.onFailure {
        runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    }
}
