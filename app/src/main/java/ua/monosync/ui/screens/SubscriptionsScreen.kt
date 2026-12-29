package ua.monosync.ui.screens

import ua.monosync.common.spot
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CreditScore
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import ua.monosync.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.SubIcon
import ua.monosync.common.SubIconPicker
import ua.monosync.ui.theme.pickerInk
import ua.monosync.ui.components.squarePhoto
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import ua.monosync.core.Plural
import ua.monosync.core.Period
import ua.monosync.data.AppSettings
import ua.monosync.data.db.SubscriptionEntity
import ua.monosync.data.db.TransactionEntity
import ua.monosync.ui.Busy
import ua.monosync.ui.components.Group
import ua.monosync.ui.components.GroupDivider
import ua.monosync.ui.components.SectionLabel
import ua.monosync.ui.components.SelectDialog
import ua.monosync.ui.components.SettingRow
import ua.monosync.ui.components.Uk
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

fun dueText(sub: SubscriptionEntity): String {
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(sub.nextCharge).atZone(zone).toLocalDate()
    val left = ChronoUnit.DAYS.between(LocalDate.now(zone), day)
    val date = DateTimeFormatter.ofPattern("d MMMM", Uk).format(day)
    return when {
        left < 0 && sub.retryDays > 0 ->
            "не списалось, повтор ~${DateTimeFormatter.ofPattern("d MMMM", Uk).format(day.plusDays(sub.retryDays.toLong()))}"
        left < 0 -> "мало списатись $date"
        left == 0L -> "сьогодні"
        left == 1L -> "завтра, $date"
        else -> "через ${Plural.uk(left, "день", "дні", "днів")}, $date"
    }
}

fun monthlyCost(sub: SubscriptionEntity): Long = Period.byName(sub.period).monthly(sub.amount)

@Composable
fun SubscriptionsScreen(
    settings: AppSettings,
    main: Currency,
    subscriptions: List<SubscriptionEntity>,
    busy: Busy,
    onBack: () -> Unit,
    onRemindersOn: (Boolean) -> Unit,
    onRemindDays: (Int) -> Unit,
    onRefresh: () -> Unit,
    onUpdate: (SubscriptionEntity) -> Unit,
    onDismiss: (SubscriptionEntity) -> Unit,
    onLoan: (SubscriptionEntity) -> Unit,
    transactions: List<TransactionEntity> = emptyList(),
    onAdd: (TransactionEntity) -> Unit = {},
) {
    var pickDays by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val scheme = MaterialTheme.colorScheme

    var adding by rememberSaveable { mutableStateOf(false) }
    var shift by rememberSaveable { mutableStateOf(0) }
    val month = YearMonth.now().plusMonths(shift.toLong())
    var day by remember(shift) { mutableStateOf<LocalDate?>(null) }
    val marks = remember(subscriptions, month) {
        subscriptions.flatMap { s -> Period.byName(s.period).days(s.lastCharge, s.nextCharge, month, ZoneId.systemDefault()).map { it to s } }.groupBy({ it.first }, { it.second })
    }

    val context = androidx.compose.ui.platform.LocalContext.current
    val shown = remember { mutableStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { shown.value++; onPauseOrDispose {} }
    val useful = remember(subscriptions, shown.value) { ua.monosync.data.Usage.known(context, subscriptions) }
    val access = remember(shown.value) { ua.monosync.data.Usage.allowed(context) }
    val idle by androidx.compose.runtime.produceState(emptyMap<Long, Int>(), useful, access) {
        value = if (access) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ua.monosync.data.Usage.idle(context, useful) } else emptyMap()
    }

    SubScreenWith({ BarWithAdd("Підписки", "Додати підписку", onBack, { adding = true }) }) {
        if (busy is Busy.Working) LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 8.dp))
        fun by(v: (SubscriptionEntity) -> Long) = subscriptions.groupBy { Currency.byIso(it.currency) ?: Currency.UAH }.map { (c, l) -> c to l.sumOf(v) }.sortedWith(compareBy({ it.first != main }, { it.first.ordinal }))
            .map { (c, v) -> Money.formatShort(v, c) }.ifEmpty { listOf(Money.formatShort(0, main)) }
        TwoPanes({
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile("На місяць", by { monthlyCost(it) })
                    Tile("За рік", by { Period.byName(it.period).yearly(it.amount) })
                }
                SubsCalendar(month, marks, day, { m -> shift = ChronoUnit.MONTHS.between(YearMonth.now(), m).toInt() }) { day = if (day == it) null else it }
            }
        }) {
            if (!access && useful.isNotEmpty()) UnusedAsk { ua.monosync.data.Usage.ask(context) }
            if (idle.isNotEmpty()) Unused(subscriptions.filter { it.id in idle }, idle) { editingId = it.id }
            SectionLabel(day?.let { DateTimeFormatter.ofPattern("d MMMM", Uk).format(it) } ?: "Найближчі")
            val list = day?.let { marks[it] } ?: subscriptions.sortedBy { it.nextCharge }
            if (list.isEmpty()) Text(
                "Поки нічого не знайдено. Підписки з'являться, коли накопичаться регулярні списання. Або додай сам кнопкою зверху.",
                color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 8.dp),
            ) else Group {
                list.forEachIndexed { i, sub ->
                    if (i > 0) GroupDivider()
                    Row(Modifier.fillMaxWidth().spot(sub.name).clickable { editingId = sub.id }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        SubMark(sub.name, 44.dp, sub.icon)
                        Column(Modifier.weight(1f)) {
                            Text(sub.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(dueText(sub) + if (!sub.remind) " · без нагадування" else "", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 2)
                        }
                        Text(Money.formatShort(sub.amount, Currency.byIso(sub.currency)), style = bigNumber(18), maxLines = 1)
                    }
                }
            }
        }

        SectionLabel("Нагадування")
        Group {
            SettingRow(
                Icons.Rounded.NotificationsActive, "Нагадувати про списання",
                "Сповіщення перед кожним платежем",
                trailing = { Switch(checked = settings.subRemindersOn, onCheckedChange = onRemindersOn) },
                onClick = { onRemindersOn(!settings.subRemindersOn) },
            )
            GroupDivider()
            SettingRow(
                null, "За скільки днів",
                when (settings.subRemindDays) {
                    0 -> "У день списання"
                    else -> "За ${Plural.days(settings.subRemindDays)}"
                },
                trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                onClick = { pickDays = true },
            )
        }

        Spacer(Modifier.height(12.dp))
        Group {
            SettingRow(Icons.Rounded.Refresh, "Шукати підписки зараз", "Переглянути операції за останній рік", onClick = onRefresh)
        }
    }

    if (adding) AddSubDialog(transactions, subscriptions.map { it.key }.toSet(), onAdd) { adding = false }
    if (pickDays) {
        SelectDialog(
            title = "Нагадувати за",
            options = listOf(0, 1, 2, 3, 5, 7),
            selected = settings.subRemindDays,
            label = { if (it == 0) "У день списання" else "За ${Plural.days(it)} до списання" },
            onSelect = onRemindDays,
            onDismiss = { pickDays = false },
        )
    }
    editingId?.let { id -> subscriptions.firstOrNull { it.id == id } }?.let { sub ->
        SubscriptionDialog(sub, onSave = onUpdate, onNotSubscription = { onDismiss(sub) }, onLoan = { onLoan(sub) }, onClose = { editingId = null })
    }
}

@Composable
private fun SubscriptionDialog(
    sub: SubscriptionEntity,
    onSave: (SubscriptionEntity) -> Unit,
    onNotSubscription: () -> Unit,
    onLoan: () -> Unit,
    onClose: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(sub.name) }
    var amount by rememberSaveable { mutableStateOf(Money.toDecimal(sub.amount).toPlainString()) }
    var period by rememberSaveable { mutableStateOf(Period.byName(sub.period)) }
    var remind by rememberSaveable { mutableStateOf(sub.remind) }
    var icon by rememberSaveable { mutableStateOf(sub.icon) }
    val context = LocalContext.current
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) squarePhoto(context, uri)?.let { icon = SubIcon(picture = SubIcon.PHOTO + it).text() } }
    var pickPeriod by rememberSaveable { mutableStateOf(false) }
    val currency = Currency.byIso(sub.currency)

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Підписка") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, label = { Text("Назва") }, singleLine = true,
                    shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { v -> amount = v.filter { it.isDigit() || it == '.' || it == ',' }.take(10) },
                    label = { Text("Сума") },
                    suffix = { Text(currency?.symbol ?: "") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                SubIconPicker(name, icon, pickerInk(), Modifier.padding(vertical = 8.dp), onPhoto = { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { icon = it }
                SettingRow(
                    Icons.Rounded.Autorenew, "Як часто", period.title,
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    onClick = { pickPeriod = true },
                )
                SettingRow(
                    Icons.Rounded.NotificationsActive, "Нагадувати", "Наступне списання ${dueText(sub)}",
                    trailing = { Switch(checked = remind, onCheckedChange = { remind = it }) },
                    onClick = { remind = !remind },
                )
                SettingRow(
                    Icons.Rounded.CreditScore, "Це кредит/ОЧ", "Перенести в кредити та оплату частинами",
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    onClick = { onClose(); onLoan() },
                )
                TextButton(onClick = { onNotSubscription(); onClose() }) {
                    Text("Це не підписка", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && (Money.parseMinor(amount) ?: 0) > 0,
                onClick = {
                    val zone = ZoneId.systemDefault()
                    val next = if (period.name != sub.period) {
                        var n = period.next(sub.lastCharge, zone)
                        while (n < System.currentTimeMillis() - 5 * 24 * 3600_000L) n = period.next(n, zone)
                        n
                    } else sub.nextCharge
                    onSave(sub.copy(name = name.trim(), amount = Money.parseMinor(amount) ?: sub.amount, period = period.name, nextCharge = next, remind = remind, icon = icon))
                    onClose()
                },
            ) { Text("Зберегти") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Скасувати") } },
    )
    if (pickPeriod) {
        SelectDialog("Як часто", Period.entries.toList(), period, { it.title }, { period = it }, { pickPeriod = false })
    }
}

@Composable
private fun UnusedAsk(onAllow: () -> Unit) = Column(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(18.dp)) {
    Text("Якими підписками ти не користуєшся?", style = MaterialTheme.typography.titleMedium)
    Text(
        "monosync подивиться, коли ти востаннє відкривав застосунки цих сервісів, і підкаже, що можна скасувати. Знайди monosync у списку й дозволь доступ. Дані лишаються на телефоні",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
    )
    androidx.compose.material3.FilledTonalButton(onClick = onAllow, modifier = Modifier.padding(top = 10.dp)) { Text("Дозволити") }
}

/** Paid every month but not opened for a long time. */
@Composable
private fun Unused(list: List<SubscriptionEntity>, idle: Map<Long, Int>, onOpen: (SubscriptionEntity) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(scheme.errorContainer.copy(alpha = 0.45f)).padding(vertical = 12.dp)) {
        Text("Схоже, цим ти не користуєшся", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 18.dp))
        val year = list.groupBy { Currency.byIso(it.currency) ?: Currency.UAH }.map { (c, l) -> Money.formatShort(l.sumOf { Period.byName(it.period).yearly(it.amount) }, c) }
        Text("Скасуй і зекономиш за рік ${year.joinToString(" + ")}", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 18.dp).padding(bottom = 6.dp))
        list.sortedByDescending { idle[it.id] }.forEach { s ->
            Row(Modifier.fillMaxWidth().clickable { onOpen(s) }.padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                SubMark(s.name, 38.dp, s.icon)
                Column(Modifier.weight(1f)) {
                    Text(s.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Не відкривалась ${Plural.days(idle[s.id] ?: 0)}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
                Text(Money.formatShort(s.amount, Currency.byIso(s.currency)), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}
