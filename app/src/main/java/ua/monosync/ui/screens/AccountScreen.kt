package ua.monosync.ui.screens

import androidx.compose.foundation.layout.fillMaxHeight
import ua.monosync.ui.components.isWide
import androidx.compose.foundation.lazy.LazyListScope
import ua.monosync.data.db.available
import ua.monosync.ui.components.CardSkin
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import ua.monosync.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.Money
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.cur
import ua.monosync.data.db.isLimit
import ua.monosync.data.db.isCash
import ua.monosync.data.db.parts
import ua.monosync.ui.components.FitLine
import ua.monosync.ui.components.ProgressLine
import ua.monosync.ui.components.SectionLabel
import ua.monosync.ui.components.SelectDialog
import ua.monosync.ui.components.TxRow
import ua.monosync.ui.components.Uk
import ua.monosync.data.db.tagIds
import ua.monosync.ui.components.dayOf
import ua.monosync.ui.components.dayTitle
import ua.monosync.ui.theme.LocalLook
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle as DateStyle
import kotlin.math.abs

object Tabs {
    const val ALL = "all"
    const val OUT = "out"
    const val IN = "in"
}

private enum class Period { MONTH, LAST, QUARTER, YEAR, ALL }

private enum class Range(val label: String, val from: Long, val to: Long) {
    ANY("Будь-яка сума", 0, Long.MAX_VALUE),
    SMALL("До 100", 0, 10_000),
    MID("100–500", 10_000, 50_000),
    BIG("500–2 000", 50_000, 200_000),
    HUGE("Понад 2 000", 200_000, Long.MAX_VALUE),
}

fun monthTitle(ym: YearMonth, withYear: Boolean = true): String {
    val name = ym.month.getDisplayName(DateStyle.FULL_STANDALONE, Uk).replaceFirstChar { it.titlecase(Uk) }
    return if (withYear) "$name ${ym.year}" else name
}

fun monthLower(ym: YearMonth): String = monthTitle(ym, false).let { if (ua.monosync.i18n.L10n.en) it else it.lowercase(Uk) }

private fun Period.label(): String = when (this) {
    Period.MONTH -> monthTitle(YearMonth.now())
    Period.LAST -> monthTitle(YearMonth.now().minusMonths(1))
    Period.QUARTER -> "Останні 3 місяці"
    Period.YEAR -> "${LocalDate.now().year} рік"
    Period.ALL -> "Увесь час"
}

private fun Period.summary(): String = when (this) {
    Period.MONTH -> "за " + monthLower(YearMonth.now())
    Period.LAST -> "за " + monthLower(YearMonth.now().minusMonths(1))
    Period.QUARTER -> "за 3 місяці"
    Period.YEAR -> "за рік"
    Period.ALL -> "за весь час"
}

private fun Period.bounds(): Pair<Long, Long> {
    val zone = ZoneId.systemDefault()
    fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    val now = YearMonth.now()
    return when (this) {
        Period.MONTH -> ms(now.atDay(1)) to Long.MAX_VALUE
        Period.LAST -> ms(now.minusMonths(1).atDay(1)) to ms(now.atDay(1))
        Period.QUARTER -> ms(now.minusMonths(2).atDay(1)) to Long.MAX_VALUE
        Period.YEAR -> ms(LocalDate.now().withDayOfYear(1)) to Long.MAX_VALUE
        Period.ALL -> Long.MIN_VALUE to Long.MAX_VALUE
    }
}

/** Transfers into this card are stored on the sender: flip them to this card's side. */
fun TransactionEntity.forAccount(acc: AccountEntity): TransactionEntity {
    if (accountId == acc.id) return this
    val op = operationAmount
    val sameCurrency = currency == acc.currency || op == null || operationCurrency != acc.currency
    return copy(
        accountId = acc.id,
        transferAccountId = accountId,
        amount = if (sameCurrency) -amount else if (amount < 0) abs(op!!) else -abs(op!!),
        currency = if (sameCurrency) currency else acc.currency,
        operationAmount = null,
        operationCurrency = null,
    )
}

@Composable
fun AccountScreen(
    account: AccountEntity,
    accent: Pair<Color, Color>,
    transactions: List<TransactionEntity>,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    showSync: Boolean,
    initialTab: String,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenTx: (TransactionEntity) -> Unit,
    onAdd: (String) -> Unit,
    onCash: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val look = LocalLook.current
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    var period by rememberSaveable { mutableStateOf(Period.MONTH) }
    var range by rememberSaveable { mutableStateOf(Range.ANY) }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var noTransfers by rememberSaveable { mutableStateOf(false) }
    var pick by rememberSaveable { mutableStateOf<String?>(null) }
    val accById = remember(accounts) { accounts.associateBy { it.id } }
    val catById = remember(categories) { categories.associateBy { it.id } }

    val own = remember(transactions, account.id, account.currency) { transactions.map { it.forAccount(account) } }
    val scoped = remember(own, period, range, categoryId, noTransfers) {
        val (from, to) = period.bounds()
        own.filter { tx ->
            tx.time in from until to &&
                abs(tx.amount) >= range.from && abs(tx.amount) < range.to &&
                (categoryId == null || categoryId in tx.parts || categoryId in tx.tagIds) &&
                (!noTransfers || tx.kind != Kind.TRANSFER)
        }
    }
    val spent = remember(scoped) { scoped.filter { it.amount < 0 && !it.isLimit && it.currency == account.currency }.sumOf { -it.amount } }
    val earned = remember(scoped) { scoped.filter { it.amount > 0 && !it.isLimit && it.currency == account.currency }.sumOf { it.amount } }
    val shown = remember(scoped, tab) {
        when (tab) {
            Tabs.OUT -> scoped.filter { it.amount < 0 }
            Tabs.IN -> scoped.filter { it.amount > 0 }
            else -> scoped
        }
    }
    val grouped = remember(shown) { shown.groupBy { dayOf(it.time) } }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") }
            Text(account.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton(onClick = onEdit) { Icon(Icons.Rounded.Settings, "Налаштування картки") }
        }
        val top: LazyListScope.() -> Unit = {
            item(key = "head") {
                val headFg = ua.monosync.common.Skins.ink(account.skin) ?: accent.second
                Surface(shape = RoundedCornerShape(32.dp), color = accent.first, contentColor = headFg, modifier = Modifier.fillMaxWidth()) {
                    Box {
                    Box(Modifier.matchParentSize()) { CardSkin(account.skin) }
                    Column(Modifier.padding(22.dp)) {
                        Row {
                            Text("Баланс", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                            account.maskedPan?.let { Text("•• " + it.takeLast(4), style = MaterialTheme.typography.labelLarge) }
                        }
                        FitLine(
                            account.available?.let { Money.format(it, account.cur) } ?: "—",
                            TextStyle(fontFamily = look.display, fontWeight = if (look.bento) FontWeight.Bold else FontWeight.Black, fontSize = 34.sp, letterSpacing = (-0.5).sp, fontFeatureSettings = "tnum"),
                            Modifier.padding(top = 6.dp),
                        )
                        creditSplit(account)?.let { Text(it, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 2.dp)) }
                        val goal = account.goal
                        if (goal != null && goal > 0) {
                            Spacer(Modifier.height(10.dp))
                            ProgressLine((account.balance ?: 0).toFloat() / goal, headFg)
                            Text("ціль ${Money.formatShort(goal, account.cur)}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            MiniStat(Modifier.weight(1f), "Витрачено", Money.formatShort(spent, account.cur), headFg)
                            MiniStat(Modifier.weight(1f), "Надійшло", Money.formatShort(earned, account.cur), headFg)
                        }
                    }
                    }
                }
                if (account.isCash) Row(Modifier.fillMaxWidth().padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { onAdd(Kind.EXPENSE) }, label = { Text("Витрата") }, leadingIcon = { Icon(Icons.Rounded.ArrowUpward, null, Modifier.size(18.dp)) })
                    AssistChip(onClick = { onAdd(Kind.INCOME) }, label = { Text("Надходження") }, leadingIcon = { Icon(Icons.Rounded.ArrowDownward, null, Modifier.size(18.dp)) })
                    AssistChip(onClick = { onAdd(Kind.TRANSFER) }, label = { Text("Переказ") }, leadingIcon = { Icon(Icons.Rounded.SwapHoriz, null, Modifier.size(18.dp)) })
                    AssistChip(onClick = onCash, label = { Text("Уточнити залишок") }, leadingIcon = { Icon(Icons.Rounded.Payments, null, Modifier.size(18.dp)) })
                }
                Spacer(Modifier.height(14.dp))
            }
        }
        val ops: LazyListScope.() -> Unit = {
            item(key = "tabs") {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(scheme.surfaceContainerHigh).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(Tabs.ALL to "Усі", Tabs.OUT to "Витрати", Tabs.IN to "Надходження").forEach { (id, label) ->
                        val on = tab == id
                        val bg = if (!on) Color.Transparent else if (look.bento) scheme.primary else scheme.secondaryContainer
                        val fg = if (!on) scheme.onSurfaceVariant else if (look.bento) scheme.onPrimary else scheme.onSecondaryContainer
                        Box(
                            Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(22.dp)).background(bg)
                                .clickable(role = Role.Tab) { tab = id },
                            contentAlignment = Alignment.Center,
                        ) { Text(label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
                    }
                }
            }
            item(key = "chips") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
                    item { DropChip(period.label(), period != Period.MONTH) { pick = "period" } }
                    item { DropChip(categoryId?.let { catById[it]?.name } ?: "Категорія", categoryId != null) { pick = "category" } }
                    item { DropChip(if (range == Range.ANY) "Сума" else range.label, range != Range.ANY) { pick = "range" } }
                    item { FilterChip(selected = noTransfers, onClick = { noTransfers = !noTransfers }, label = { Text("Без переказів") }) }
                }
            }
            item(key = "sum") {
                val (label, value) = when (tab) {
                    Tabs.OUT -> "Витрачено ${period.summary()}" to Money.formatShort(-spent, account.cur)
                    Tabs.IN -> "Надійшло ${period.summary()}" to "+" + Money.formatShort(earned, account.cur)
                    else -> "Різниця ${period.summary()}" to (if (earned >= spent) "+" else "") + Money.formatShort(earned - spent, account.cur)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Text(value, style = TextStyle(fontFamily = look.display, fontSize = 18.sp, fontFeatureSettings = "tnum"))
                }
            }
            if (shown.isEmpty()) {
                item(key = "empty") {
                    Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                        Text("Операцій немає", color = scheme.onSurfaceVariant)
                    }
                }
            }
            grouped.forEach { (day, list) ->
                item(key = "h_$day") { SectionLabel(dayTitle(day)) }
                items(list, key = { it.id }) { tx ->
                    Box(Modifier.clip(groupShape(tx == list.first(), tx == list.last()))) {
                        TxRow(tx, account, catById[tx.categoryId], accById[tx.transferAccountId], showSync, tx.tagIds.mapNotNull { catById[it]?.name }) { onOpenTx(tx) }
                    }
                }
            }
        }
        val pad = PaddingValues(start = 16.dp, end = 16.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp)
        val gap = Arrangement.spacedBy(2.dp)
        if (isWide()) Row(Modifier.weight(1f)) {
            LazyColumn(Modifier.weight(0.8f).fillMaxHeight(), contentPadding = pad, verticalArrangement = gap, content = top)
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = pad, verticalArrangement = gap, content = ops)
        } else LazyColumn(contentPadding = pad, verticalArrangement = gap) {
            top()
            ops()
        }
    }

    when (pick) {
        "period" -> SelectDialog(
            title = "Період",
            options = Period.entries,
            selected = period,
            label = { it.label() },
            onSelect = { period = it },
            onDismiss = { pick = null },
        )
        "category" -> SelectDialog(
            title = "Категорія",
            options = categories,
            selected = categories.firstOrNull { it.id == categoryId },
            label = { it.name },
            onSelect = { categoryId = it.id },
            onDismiss = { pick = null },
            noneLabel = "Усі категорії",
            onNone = { categoryId = null },
            icon = { ua.monosync.ui.components.CategoryTile(it) },
        )
        "range" -> SelectDialog(
            title = "Сума, ${account.cur.code}",
            options = Range.entries,
            selected = range,
            label = { it.label },
            onSelect = { range = it },
            onDismiss = { pick = null },
        )
    }
}

@Composable
private fun MiniStat(modifier: Modifier, label: String, value: String, content: Color) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(content.copy(alpha = 0.08f)).padding(12.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.titleMedium.merge(TextStyle(fontFeatureSettings = "tnum")), fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun DropChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null, Modifier.width(18.dp)) },
    )
}
