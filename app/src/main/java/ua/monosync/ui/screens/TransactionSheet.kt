package ua.monosync.ui.screens

import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import ua.monosync.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.common.ReceiptScan
import ua.monosync.core.Payer
import ua.monosync.core.Receipt
import android.net.Uri
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.Source
import ua.monosync.data.db.SyncState
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.cur
import ua.monosync.data.db.isCash
import ua.monosync.data.db.isJar
import ua.monosync.ui.components.Group
import ua.monosync.ui.components.GroupDivider
import ua.monosync.ui.components.IconBadge
import ua.monosync.ui.components.SelectDialog
import ua.monosync.ui.components.SettingRow
import ua.monosync.ui.components.dateTimeOf
import ua.monosync.ui.components.iconFor
import ua.monosync.ui.components.iconForGroup
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TransactionSheet(
    initial: TransactionEntity,
    isNew: Boolean,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    notionEnabled: Boolean,
    onSave: (TransactionEntity, categoryChanged: Boolean) -> Unit,
    onDelete: (TransactionEntity) -> Unit,
    onResend: (TransactionEntity) -> Unit,
    onDismiss: () -> Unit,
    budgetCurrency: Currency = Currency.UAH,
    notionCategories: Boolean = false,
    onCreateCategory: (String, Long?, String?, (String) -> Unit) -> Unit = { _, _, _, _ -> },
    onMarkSubscription: ((TransactionEntity) -> Unit)? = null,
    onReceipt: (Uri, (Result<Receipt>) -> Unit) -> Unit = { _, _ -> },
    scan: Boolean = false,
    pick: Boolean = false,
    twin: suspend (Receipt) -> TransactionEntity? = { null },
    onTwin: (TransactionEntity, Receipt) -> Unit = { _, _ -> },
    onLoan: ((TransactionEntity) -> Unit)? = null,
    onAddCash: (Map<Currency, Long>, (String) -> Unit) -> Unit = { _, _ -> },
    otherAmount: Long? = null,
    onOwnCash: ((TransactionEntity) -> Unit)? = null,
) {
    var addCash by rememberSaveable { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var same by remember { mutableStateOf<TransactionEntity?>(null) }
    var receipt by rememberSaveable { mutableStateOf(initial.receipt) }
    var newCategory by rememberSaveable { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val usable = accounts.filter { !it.hidden }
    var description by rememberSaveable { mutableStateOf(initial.description) }
    var amountText by rememberSaveable { mutableStateOf(if (initial.amount == 0L) "" else Money.toDecimal(abs(initial.amount)).toPlainString()) }
    var kind by rememberSaveable { mutableStateOf(initial.kind) }
    var accountId by rememberSaveable { mutableStateOf(initial.accountId) }
    var transferId by rememberSaveable { mutableStateOf(initial.transferAccountId) }
    var incoming by rememberSaveable { mutableStateOf(initial.amount > 0) }
    var categoryId by rememberSaveable { mutableStateOf(initial.categoryId) }
    var comment by rememberSaveable { mutableStateOf(initial.comment ?: "") }
    var time by rememberSaveable { mutableStateOf(initial.time) }
    var pickAccount by rememberSaveable { mutableStateOf(false) }
    var pickTransfer by rememberSaveable { mutableStateOf(false) }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    val account = accounts.firstOrNull { it.id == accountId }
    val currency = account?.cur ?: initial.cur
    val amountMinor = Money.parseMinor(amountText)
    val category = categories.firstOrNull { it.id == categoryId }
    val scheme = MaterialTheme.colorScheme

    fun build(): TransactionEntity? {
        val a = amountMinor ?: return null
        if (a <= 0) return null
        val signed = when (kind) {
            Kind.INCOME -> a
            Kind.TRANSFER -> if (incoming) a else -a
            else -> -a
        }
        return initial.copy(
            description = description.trim().ifBlank { if (kind == Kind.INCOME) "Поповнення" else "Витрата" },
            genericDescription = initial.genericDescription && description == initial.description,
            amount = signed,
            currency = (account?.cur ?: initial.cur).iso,
            kind = kind,
            accountId = accountId,
            transferAccountId = if (kind == Kind.TRANSFER) transferId else null,
            categoryId = if (kind == Kind.EXPENSE) categoryId else null,
            comment = comment.trim().ifBlank { null },
            time = time,
            receipt = if (kind == Kind.EXPENSE) receipt else null,
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = scheme.surfaceContainerLow) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val other = accounts.firstOrNull { it.id == transferId }
            if (kind == Kind.TRANSFER && !isNew && account != null && other != null) {
                val mine = amountMinor?.let { if (incoming) it else -it }
                val far = when {
                    mine == initial.amount && other.id == initial.transferAccountId && account.id == initial.accountId -> otherAmount
                    other.currency == account.currency -> mine?.unaryMinus()
                    else -> null
                }
                if (incoming) TransferCards(accounts, other, account, far, mine, { pickTransfer = true }, { pickAccount = true })
                else TransferCards(accounts, account, other, mine, far, { pickAccount = true }, { pickTransfer = true })
            } else if (reading && isNew) {
                ReceiptScan(boardLook(), Modifier.fillMaxWidth().height(170.dp))
                Text("ШІ читає чек…", style = MaterialTheme.typography.titleMedium)
            } else IconBadge(
                iconFor(initial.copy(kind = kind), category),
                if (kind == Kind.INCOME) scheme.tertiaryContainer else scheme.secondaryContainer,
                if (kind == Kind.INCOME) scheme.onTertiaryContainer else scheme.onSecondaryContainer,
                size = 56.dp, corner = 18.dp,
            )
            OutlinedTextField(
                value = amountText,
                onValueChange = { v -> amountText = v.filter { it.isDigit() || it == '.' || it == ',' }.take(12) },
                placeholder = { Text("0,00", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                suffix = { Text(currency.symbol) },
                textStyle = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, fontFeatureSettings = "tnum"),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Назва") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            val kinds = listOf(Kind.EXPENSE to "Витрата", Kind.INCOME to "Надходження", Kind.TRANSFER to "Переказ")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                kinds.forEachIndexed { i, (k, label) ->
                    SegmentedButton(
                        selected = kind == k,
                        onClick = {
                            kind = k
                            if (k == Kind.INCOME) incoming = true
                            if (k == Kind.EXPENSE) incoming = false
                        },
                        shape = SegmentedButtonDefaults.itemShape(i, kinds.size),
                    ) { Text(label, maxLines = 1) }
                }
            }

            if (isNew && kind != Kind.TRANSFER) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                usable.filter { !it.isJar }.sortedBy { it.sortOrder }.forEach { a ->
                    val place = remember { BringIntoViewRequester() }
                    if (a.id == initial.accountId) LaunchedEffect(Unit) { place.bringIntoView() }
                    FilterChip(
                        modifier = Modifier.bringIntoViewRequester(place),
                        selected = a.id == accountId,
                        onClick = { accountId = a.id },
                        label = { Text(a.name) },
                        leadingIcon = { Icon(if (a.isCash) Icons.Rounded.Payments else Icons.Rounded.CreditCard, null, Modifier.size(FilterChipDefaults.IconSize)) },
                    )
                }
                if (usable.none { it.isCash }) FilterChip(
                    selected = false,
                    onClick = { addCash = true },
                    label = { Text("Готівка") },
                    leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(FilterChipDefaults.IconSize)) },
                )
            }

            if (kind == Kind.EXPENSE) {
                val chosen = categories.firstOrNull { it.id == categoryId }
                var catOpen by rememberSaveable { mutableStateOf(false) }
                val turn by animateFloatAsState(if (catOpen) 180f else 0f, label = "cat")
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, if (catOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().animateContentSize(),
                ) {
                    Column {
                        Row(
                            Modifier.fillMaxWidth().clickable { catOpen = !catOpen }.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(iconForGroup(chosen?.groupKey), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Категорія", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(chosen?.name ?: "Без категорії", style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(Icons.Rounded.KeyboardArrowDown, if (catOpen) "Згорнути" else "Вибрати", Modifier.rotate(turn))
                        }
                        if (catOpen) {
                            FlowRow(
                                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(0.dp),
                            ) {
                                categories.forEach { c ->
                                    FilterChip(
                                        selected = c.id == categoryId,
                                        onClick = {
                                            categoryId = if (categoryId == c.id) null else c.id
                                            catOpen = false
                                        },
                                        label = { Text(c.name) },
                                        leadingIcon = {
                                            Icon(if (c.id == categoryId) Icons.Rounded.Check else iconForGroup(c.groupKey), null, Modifier.size(FilterChipDefaults.IconSize))
                                        },
                                    )
                                }
                                FilterChip(
                                    selected = false,
                                    onClick = { newCategory = true },
                                    label = { Text("Нова") },
                                    leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(FilterChipDefaults.IconSize)) },
                                )
                            }
                        }
                    }
                }
            }

            if (kind == Kind.EXPENSE) ReceiptBlock(
                receipt = remember(receipt) { Receipt.fromJson(receipt) },
                spent = amountMinor ?: 0,
                currency = currency,
                categories = categories,
                mainCategory = categoryId,
                read = { uri, done -> reading = true; onReceipt(uri) { reading = false; done(it) } },
                scan = scan,
                pick = pick,
                onChange = { r ->
                    // A new operation is filled from the receipt, an existing one keeps what the bank said.
                    if (r != null && isNew) {
                        if (amountText.isBlank()) amountText = Money.toDecimal(r.total).toPlainString()
                        if (description.isBlank()) description = r.store.orEmpty()
                        r.bought(java.time.LocalDateTime.now())?.let { time = it.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }
                        r.payer(usable.filter { !it.isJar }.map { Payer(it.id, it.currency, it.maskedPan?.takeLast(4), it.isCash) }, accountId)?.let { accountId = it }
                    }
                    if (r != null && categoryId == null) categoryId = r.split(r.total, null, currency).maxByOrNull { it.value }?.key
                    receipt = r?.toJson()
                },
            )
            LaunchedEffect(receipt) { same = if (isNew) Receipt.fromJson(receipt)?.let { twin(it) } else null }
            same?.let { t ->
                Surface(shape = RoundedCornerShape(20.dp), color = scheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Ця покупка вже є в операціях: ${t.description}, ${Money.format(-t.amount, t.cur)}. Додай чек до неї, щоб не було двох однакових.", style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = { Receipt.fromJson(receipt)?.let { onTwin(t, it) }; onDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Додати чек до неї") }
                    }
                }
            }

            Group {
                SettingRow(
                    if (account?.isCash == true) Icons.Rounded.Payments else Icons.Rounded.CreditCard,
                    if (kind == Kind.TRANSFER && incoming) "На рахунок" else if (kind == Kind.TRANSFER) "З рахунку" else if (account?.isCash == true) "Рахунок" else "Картка",
                    account?.let { "${it.name} · ${it.cur.code}" } ?: "Не вибрано",
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    onClick = { pickAccount = true },
                )
                if (kind == Kind.TRANSFER) {
                    GroupDivider()
                    SettingRow(
                        Icons.Rounded.SwapHoriz,
                        if (incoming) "З рахунку" else "На рахунок",
                        accounts.firstOrNull { it.id == transferId }?.name ?: "Не вибрано",
                        trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                        onClick = { pickTransfer = true },
                    )
                    GroupDivider()
                    SettingRow(
                        null, "Напрямок", if (incoming) "Гроші прийшли на цей рахунок" else "Гроші пішли з цього рахунку",
                        trailing = { TextButton(onClick = { incoming = !incoming }) { Text("Змінити") } },
                    )
                }
                GroupDivider()
                SettingRow(
                    Icons.Rounded.CalendarMonth, "Дата", dateTimeOf(time),
                    trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    onClick = { pickDate = true },
                )
            }

            OutlinedTextField(
                value = comment,
                onValueChange = { comment = it },
                label = { Text("Коментар") },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            if (!isNew) {
                Surface(shape = RoundedCornerShape(20.dp), color = scheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        InfoLine("Джерело", when (initial.source) {
                            Source.NOTIFICATION -> when {
                                initial.monoId?.startsWith("imp:") == true -> "Сповіщення, звірено з випискою"
                                initial.monoId != null -> "Сповіщення, звірено з API"
                                else -> "Сповіщення"
                            }
                            Source.API -> "Monobank API"
                            Source.IMPORT -> "Виписка з файлу"
                            else -> "Вручну"
                        })
                        initial.mcc?.let { InfoLine("MCC", it.toString()) }
                        if (initial.operationAmount != null && initial.operationCurrency != null) {
                            InfoLine("Сума операції", Money.format(initial.operationAmount, Currency.byIso(initial.operationCurrency), signed = true))
                        }
                        initial.balanceAfter?.let { InfoLine("Баланс після", Money.format(it, initial.cur)) }
                        if (notionEnabled) {
                            InfoLine("Notion", when (initial.syncState) {
                                SyncState.SYNCED -> "Відправлено"
                                SyncState.PENDING -> "У черзі"
                                SyncState.ERROR -> "Помилка: ${initial.syncError ?: "невідома"}"
                                else -> "Не відправляється"
                            })
                        }
                    }
                }
                if (notionEnabled && initial.syncState != SyncState.SYNCED && account?.confirmed == true) {
                    TextButton(onClick = { onResend(initial); onDismiss() }) { Text("Надіслати в Notion") }
                }
                if (onOwnCash != null && initial.kind == Kind.INCOME && account?.isCash != true) {
                    TextButton(onClick = { onOwnCash(initial); onDismiss() }) { Text("Це моя готівка") }
                }
                if (onMarkSubscription != null && initial.kind == Kind.EXPENSE) {
                    TextButton(onClick = { onMarkSubscription(initial); onDismiss() }) { Text("Це підписка") }
                }
                if (onLoan != null && initial.kind == Kind.EXPENSE) {
                    TextButton(onClick = { onLoan(initial); onDismiss() }) { Text("Це кредит або частини") }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!isNew) {
                    OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Видалити")
                    }
                }
                Button(
                    onClick = {
                        build()?.let { onSave(it, it.categoryId != initial.categoryId && it.receipt == initial.receipt); onDismiss() }
                    },
                    enabled = (amountMinor ?: 0) > 0 && account != null && (kind != Kind.TRANSFER || transferId != null || (!isNew && account.isCash && initial.transferAccountId == null)),
                    modifier = Modifier.weight(1f),
                ) { Text(if (isNew) "Додати" else "Зберегти") }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (addCash) CashDialog(null, accounts, { sums -> onAddCash(sums) { accountId = it } }, { addCash = false })
    if (newCategory) {
        CategoryDialog(
            initial = null,
            currency = budgetCurrency,
            toNotion = notionCategories,
            onSave = { name, budget, group -> onCreateCategory(name, budget, group) { id -> categoryId = id } },
            onDelete = null,
            onDismiss = { newCategory = false },
        )
    }
    if (pickAccount) {
        SelectDialog("Рахунок", usable, account, { "${it.name} · ${it.cur.code}" }, { accountId = it.id }, { pickAccount = false })
    }
    if (pickTransfer) {
        SelectDialog(
            if (incoming) "З рахунку" else "На рахунок",
            usable.filter { it.id != accountId },
            accounts.firstOrNull { it.id == transferId },
            { "${it.name} · ${it.cur.code}" },
            { transferId = it.id },
            { pickTransfer = false },
        )
    }
    if (pickDate) {
        val zone = ZoneId.systemDefault()
        val local = Instant.ofEpochMilli(time).atZone(zone)
        val state = rememberDatePickerState(initialSelectedDateMillis = local.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val day = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        val t: LocalTime = local.toLocalTime()
                        time = day.atTime(t).atZone(zone).toInstant().toEpochMilli()
                    }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Скасувати") } },
        ) { DatePicker(state = state) }
    }
    if (confirmDelete) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Видалити операцію?") },
            text = { Text(if (initial.notionPageId != null) "Рядок у Notion теж буде видалено." else "Це не вплине на Monobank.") },
            confirmButton = { TextButton(onClick = { onDelete(initial); confirmDelete = false; onDismiss() }) { Text("Видалити") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Скасувати") } },
        )
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End, modifier = Modifier.weight(1.4f))
    }
}
