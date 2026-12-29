package ua.monosync.widget

import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import ua.monosync.i18n.tr
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Wallet
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import ua.monosync.ui.components.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import kotlinx.coroutines.launch
import ua.monosync.app
import ua.monosync.core.Money
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.cur
import ua.monosync.data.db.isJar
import ua.monosync.ui.components.Group
import ua.monosync.ui.components.GroupDivider
import ua.monosync.ui.components.SectionLabel
import ua.monosync.ui.components.SettingRow
import ua.monosync.ui.theme.MonoSyncTheme

class WidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        setResult(RESULT_CANCELED, result)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()

        val glanceId = runCatching { GlanceAppWidgetManager(this).getGlanceIdBy(widgetId) }.getOrNull() ?: return finish()
        setContent {
            val settings by app.repo.settings.flow.collectAsState(initial = null)
            MonoSyncTheme(dynamic = settings?.dynamicColor ?: true) {
                val scope = rememberCoroutineScope()
                var mode by rememberSaveable { mutableStateOf(presetMode(this@WidgetConfigActivity, widgetId)) }
                var account by rememberSaveable { mutableStateOf<String?>(null) }
                var style by rememberSaveable { mutableStateOf(WidgetStyle.COLOR) }
                var color by rememberSaveable { mutableStateOf(WidgetColor.SYSTEM) }
                var own by rememberSaveable { mutableStateOf("") }
                var loaded by rememberSaveable { mutableStateOf(false) }
                var touched by rememberSaveable { mutableStateOf(false) }
                var saving by remember { mutableStateOf(false) }
                var accounts by remember { mutableStateOf(emptyList<AccountEntity>()) }
                LaunchedEffect(Unit) {
                    accounts = app.repo.db.accounts().all().filter { it.confirmed && !it.hidden }
                    if (!loaded) {
                        val p = getAppWidgetState(this@WidgetConfigActivity, PreferencesGlanceStateDefinition, glanceId)
                        if (!touched) {
                            p[BalanceWidget.KEY_MODE]?.let { mode = WidgetMode.of(it) }
                            color = WidgetColor.of(p[BalanceWidget.KEY_COLOR])
                            own = p[BalanceWidget.KEY_OWN]?.toString().orEmpty()
                            account = p[BalanceWidget.KEY_ACCOUNT]
                            style = WidgetStyle.of(p[BalanceWidget.KEY_STYLE])
                        }
                        loaded = true
                    }
                }
                ConfigScreen(
                    mode, account, style, color, own, accounts,
                    onMode = {
                        touched = true
                        if (it != mode) own = ""
                        if (!it.allowsAll && account == ALL_ACCOUNTS || (it == WidgetMode.JAR) != (mode == WidgetMode.JAR)) account = null
                        mode = it
                    },
                    onColor = { touched = true; color = it },
                    onOwn = { touched = true; own = it },
                    onAccount = { touched = true; account = it },
                    onStyle = { touched = true; style = it },
                    onDone = {
                        if (!saving && loaded) {
                            saving = true
                            scope.launch {
                                updateAppWidgetState(this@WidgetConfigActivity, PreferencesGlanceStateDefinition, glanceId) {
                                    it.toMutablePreferences().apply {
                                        this[BalanceWidget.KEY_MODE] = mode.name
                                        this[BalanceWidget.KEY_STYLE] = style.name
                                        this[BalanceWidget.KEY_COLOR] = color.name
                                        val number = own.toLongOrNull()?.takeIf { it > 0 }
                                        if (number == null) remove(BalanceWidget.KEY_OWN) else this[BalanceWidget.KEY_OWN] = number
                                        this[BalanceWidget.KEY_TICK] = System.currentTimeMillis()
                                        if (account == null) remove(BalanceWidget.KEY_ACCOUNT) else this[BalanceWidget.KEY_ACCOUNT] = account!!
                                    }
                                }
                                BalanceWidget().update(this@WidgetConfigActivity, glanceId)
                                setResult(RESULT_OK, result)
                                finish()
                            }
                        }
                    },
                )
            }
        }
    }
}

private val WidgetMode.icon: ImageVector
    get() = when (this) {
        WidgetMode.BALANCE -> Icons.Rounded.CreditCard
        WidgetMode.TOTAL -> Icons.Rounded.AccountBalanceWallet
        WidgetMode.MONTH -> Icons.Rounded.CalendarMonth
        WidgetMode.TODAY -> Icons.Rounded.Today
        WidgetMode.RECENT -> Icons.AutoMirrored.Rounded.ReceiptLong
        WidgetMode.CATEGORIES -> Icons.Rounded.PieChart
        WidgetMode.JARS -> Icons.Rounded.Savings
        WidgetMode.SUBSCRIPTIONS -> Icons.Rounded.Subscriptions
        WidgetMode.DAY_LIMIT -> Icons.Rounded.DataUsage
        WidgetMode.FREE -> Icons.Rounded.Wallet
        WidgetMode.PAYDAY -> Icons.Rounded.HourglassBottom
        WidgetMode.WEEK -> Icons.Rounded.BarChart
        WidgetMode.HEAT -> Icons.Rounded.GridOn
        WidgetMode.CARD -> Icons.Rounded.Style
        WidgetMode.JAR -> Icons.Rounded.Savings
        WidgetMode.RATES -> Icons.Rounded.CurrencyExchange
        WidgetMode.COMPARE -> Icons.Rounded.ShowChart
        WidgetMode.ACTIONS -> Icons.Rounded.Bolt
        WidgetMode.TIP -> Icons.Rounded.AutoAwesome
        WidgetMode.BUDGETS -> Icons.Rounded.DonutLarge
    }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ConfigScreen(
    mode: WidgetMode,
    account: String?,
    style: WidgetStyle,
    color: WidgetColor,
    own: String,
    accounts: List<AccountEntity>,
    onMode: (WidgetMode) -> Unit,
    onAccount: (String?) -> Unit,
    onStyle: (WidgetStyle) -> Unit,
    onColor: (WidgetColor) -> Unit,
    onOwn: (String) -> Unit,
    onDone: () -> Unit,
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text("Віджет") }) },
        bottomBar = {
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) { Text("Готово") }
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            var choosing by rememberSaveable { mutableStateOf(false) }
            SectionLabel("Що показувати")
            Group {
                if (!choosing) SettingRow(mode.icon, mode.title, mode.hint, trailing = { Icon(Icons.Rounded.ExpandMore, null) }, onClick = { choosing = true })
                else WidgetMode.entries.forEachIndexed { i, m ->
                    if (i > 0) GroupDivider()
                    val pick = { onMode(m); choosing = false }
                    SettingRow(m.icon, m.title, m.hint, trailing = { RadioButton(selected = m == mode, onClick = pick) }, onClick = pick)
                }
            }

            if (mode == WidgetMode.DAY_LIMIT || mode == WidgetMode.PAYDAY) {
                val limit = mode == WidgetMode.DAY_LIMIT
                OutlinedTextField(
                    value = own,
                    onValueChange = { v -> v.filter { it.isDigit() }.take(if (limit) 9 else 2).let { if (limit || it.isEmpty() || it.toInt() <= 31) onOwn(it) } },
                    label = { Text(if (limit) "Свій ліміт на місяць" else "День зарплати") },
                    supportingText = { Text(if (limit) "Порожнє поле — сума бюджетів категорій" else "Число місяця. Порожнє поле — визначиться за надходженнями") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }

            val jar = mode == WidgetMode.JAR
            val choice = accounts.filter { it.isJar == jar }
            if (mode.usesAccount && choice.isNotEmpty()) {
                SectionLabel(if (jar) "Банка" else "Картка")
                Group {
                    val options = buildList {
                        add(null to if (jar) "Найбільша банка" else "Основна картка")
                        if (mode.allowsAll) add(ALL_ACCOUNTS to "Усі картки")
                        choice.forEach { add(it.id to it.name) }
                    }
                    options.forEachIndexed { i, (id, name) ->
                        if (i > 0) GroupDivider()
                        val acc = accounts.firstOrNull { it.id == id }
                        SettingRow(
                            null, name, acc?.balance?.let { Money.format(it + acc.creditLimit, acc.cur) },
                            trailing = { RadioButton(selected = account == id, onClick = { onAccount(id) }) },
                            onClick = { onAccount(id) },
                        )
                    }
                }
            }

            SectionLabel("Фон")
            FlowRow(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WidgetStyle.entries.forEach { s ->
                    FilterChip(selected = s == style, onClick = { onStyle(s) }, label = { Text(s.title) })
                }
            }

            SectionLabel("Колір")
            FlowRow(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                WidgetColor.entries.forEach { c ->
                    val on = c == color
                    val main = if (c == WidgetColor.SYSTEM) MaterialTheme.colorScheme.primary else c.main
                    val name = tr(c.title)
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(main)
                            .then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                            .selectable(on, role = Role.RadioButton) { onColor(c) }
                            .semantics { contentDescription = name },
                        contentAlignment = Alignment.Center,
                    ) {
                        val ink = if (c == WidgetColor.SYSTEM) MaterialTheme.colorScheme.onPrimary else Color.White
                        if (c == WidgetColor.SYSTEM) Icon(Icons.Rounded.Wallpaper, null, tint = ink) else if (on) Icon(Icons.Rounded.Check, null, tint = ink)
                    }
                }
            }
            Text(
                if (color == WidgetColor.SYSTEM) "Як у системи: кольори шпалер, світла й темна тема" else color.title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )

            Spacer(Modifier.height(8.dp))
            Text(
                "Віджет можна розтягнути від 1×1 до всього екрана: що більший розмір, то більше деталей. " +
                    "Щоб змінити вміст пізніше, утримуй віджет і натисни на олівець.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}
