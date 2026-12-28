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
import androidx.compose.material.icons.rounded.Dashboard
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
import ua.monosync.core.Plural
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
    accountsCount: Int,
    contentPadding: PaddingValues,
    onGrantListener: () -> Unit,
    onMono: () -> Unit,
    onNotion: () -> Unit,
    onAi: () -> Unit,
    aiConnected: Boolean,
    onAccounts: () -> Unit,
    onJars: () -> Unit,
    onLoans: () -> Unit = {},
    jarsCount: Int,
    onCategories: () -> Unit,
    onLog: () -> Unit,
    onPc: () -> Unit,
    pcName: String?,
    onErrors: () -> Unit = {},
    onAppearance: () -> Unit = {},
    onSubscriptions: () -> Unit,
    subscriptionsCount: Int,
    onDynamicColor: (Boolean) -> Unit,
    onHomeStyle: (String) -> Unit,
    onNotifyOnRecord: (Boolean) -> Unit,
    onSnow: (Boolean) -> Unit = {},
    onWinterIcon: (Boolean) -> Unit = {},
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

        SectionLabel("Джерела")
        Group {
            SettingRow(
                Icons.Rounded.NotificationsActive,
                "Доступ до сповіщень",
                if (listenerEnabled) "Увімкнено, MonoSync бачить пуші Mono" else "Вимкнено. Натисни, щоб надати",
                trailing = {
                    Icon(
                        if (listenerEnabled) Icons.Rounded.CheckCircle else Icons.Rounded.Warning, null,
                        tint = if (listenerEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                },
                onClick = onGrantListener,
            )
            GroupDivider()
            SettingRow(
                Icons.Rounded.AccountBalance,
                "Мої банки",
                listOfNotNull(
                    if (settings.monoEnabled) "\uD83C\uDDFA\uD83C\uDDE6 Monobank" + (if (monoConnected) " · API" else "") else null,
                    settings.eb.aspspName.takeIf { it.isNotBlank() && settings.eb.lastSync > 0 }?.let { "${flag(settings.eb.aspspCountry)} $it" },
                ).joinToString(" · ").ifBlank { "Вибери свій банк" },
                trailing = chevron,
                onClick = onMono,
            )
            GroupDivider()
            SettingRow(
                NotionLogo,
                "Notion",
                when {
                    settings.notionConfig == null -> "Не підключено"
                    !settings.notionEnabled -> "Призупинено"
                    settings.notionLastError != null -> "Помилка: ${settings.notionLastError}"
                    else -> "Підключено · ${settings.notionConfig.expenses?.name ?: "база витрат"}"
                },
                trailing = chevron,
                onClick = onNotion,
            )
            GroupDivider()
            SettingRow(Icons.Rounded.Computer, "Синхронізація з ПК", pcName ?: "Спільні дані з monosync на комп'ютері", trailing = chevron, onClick = onPc)
            GroupDivider()
            SettingRow(Icons.Rounded.AutoAwesome, "ШІ-помічник", if (aiConnected) "Чат про фінанси й розпізнавання сповіщень" else "Не підключено", trailing = chevron, onClick = onAi)
        }

        SectionLabel("Облік")
        Group {
            SettingRow(Icons.Rounded.CreditCard, "Картки", "Знайдено: $accountsCount", trailing = chevron, onClick = onAccounts)
            GroupDivider()
            SettingRow(Icons.Rounded.Savings, "Банки", if (jarsCount == 0) "Накопичення й цілі" else "Знайдено: $jarsCount", trailing = chevron, onClick = onJars)
            GroupDivider()
            SettingRow(Icons.Rounded.Payments, "Кредити", "Кредити й оплата частинами", trailing = chevron, onClick = onLoans)
            GroupDivider()
            SettingRow(Icons.Rounded.Category, "Категорії та правила", "Звідки беруться категорії і чого навчився застосунок", trailing = chevron, onClick = onCategories)
            GroupDivider()
            SettingRow(
                Icons.Rounded.Subscriptions, "Підписки",
                if (subscriptionsCount == 0) "Регулярні списання й нагадування" else "Знайдено: $subscriptionsCount · нагадування " +
                    if (!settings.subRemindersOn) "вимкнені"
                    else if (settings.subRemindDays == 0) "у день списання"
                    else "за ${Plural.days(settings.subRemindDays)}",
                trailing = chevron, onClick = onSubscriptions,
            )
            GroupDivider()
            SettingRow(Icons.AutoMirrored.Rounded.ReceiptLong, "Журнал сповіщень", "Сирі тексти від Mono, щоб перевірити розпізнавання", trailing = chevron, onClick = onLog)
            GroupDivider()
            SettingRow(Icons.Rounded.Warning, "Журнал помилок", "Що не дійшло в Notion і збої банків, з повтором", trailing = chevron, onClick = onErrors)
        }

        SectionLabel("Вигляд і сповіщення")
        Group {
            SettingRow(
                Icons.Rounded.Dashboard, "Оформлення",
                when (settings.homeStyle) {
                    HomeStyle.BENTO -> "Бенто · " + CardStyle.title(settings.cardStyle)
                    HomeStyle.PREMIUM -> "Cash"
                    HomeStyle.GLASS -> "Скло"
                    else -> "Класичний · " + CardStyle.title(settings.cardStyle)
                },
                trailing = chevron, onClick = onAppearance,
            )
            GroupDivider()
            var pickLang by remember { mutableStateOf(false) }
            SettingRow(
                Icons.Rounded.Translate, "Мова",
                when (L10n.choice) { L10n.UK -> "Українська"; L10n.EN -> "English"; else -> "Як у системі" },
                trailing = chevron, onClick = { pickLang = true },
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
            GroupDivider()
            SettingRow(
                Icons.Rounded.NotificationsActive, "Підтверджувати записи", "Тихе сповіщення після кожної записаної операції",
                trailing = { Switch(checked = settings.notifyOnRecord, onCheckedChange = onNotifyOnRecord) },
                onClick = { onNotifyOnRecord(!settings.notifyOnRecord) },
            )
            GroupDivider()
            SettingRow(Icons.Rounded.Widgets, "Віджети", "Утримуй палець на головному екрані → Віджети → monosync. Вміст і фон вибираються для кожного віджета")
        }

        SectionLabel("Надійність")
        Group {
            SettingRow(
                Icons.Rounded.BatteryAlert,
                "Оптимізація батареї",
                if (ignoring) "Вимкнена для MonoSync, фонова робота стабільна" else "Увімкнена. Android може приспати слухача сповіщень",
                trailing = {
                    if (ignoring) Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                    else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
                },
                onClick = { requestIgnoreBattery(context) },
            )
        }

        SectionLabel("Про застосунок")
        Group {
            UpdateRow()
            GroupDivider()
            SettingRow(Icons.Rounded.Info, "MonoSync ${BuildConfig.VERSION_NAME}", "Дані зберігаються лише на телефоні та у твоєму Notion")
        }
        Spacer(Modifier.height(12.dp))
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
