package ua.monosync.ui.screens

import ua.monosync.data.db.gain
import ua.monosync.data.db.cost
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import ua.monosync.common.veiledNumber
import ua.monosync.data.db.tagIds
import ua.monosync.common.groupTint
import ua.monosync.data.db.limit
import ua.monosync.data.db.limitSum
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.BoxWithConstraints
import ua.monosync.ui.components.isWide
import ua.monosync.ui.components.SidePane
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import ua.monosync.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.Plural
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.cur
import ua.monosync.data.db.spentByCategory
import ua.monosync.ui.components.FitLine
import ua.monosync.ui.components.ProgressLine
import ua.monosync.ui.components.TxRow
import ua.monosync.ui.components.dayOf
import ua.monosync.ui.theme.LocalLook
import ua.monosync.ui.theme.LocalMoneyColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt

private data class Pane(val label: String, val icon: ImageVector)

private val panes = listOf(
    Pane("Огляд", Icons.Rounded.PieChart),
    Pane("Бюджет", Icons.Rounded.DonutLarge),
    Pane("Динаміка", Icons.AutoMirrored.Rounded.TrendingUp),
    Pane("Порівняння", Icons.Rounded.BarChart),
    Pane("Календар", Icons.Rounded.CalendarMonth),
)

private class CatStat(val category: CategoryEntity?, val spent: Long, val before: Long, val count: Int, val limit: Long) {
    val color = groupTint(category?.groupKey, category?.name ?: "Без категорії")
    val name get() = category?.name ?: "Без категорії"
}

private class Stats(
    val month: YearMonth,
    val currency: Currency,
    val all: List<TransactionEntity>,
    val spent: Long,
    val earned: Long,
    val prevSpent: Long,
    val cats: List<CatStat>,
    val days: LongArray,
    val prevDays: LongArray,
    val budget: Long,
    val merchants: List<Triple<String, Int, Long>>,
    val categories: List<CategoryEntity>,
    val main: Currency,
)

/** Spending at the current pace by the month's end; null outside the current month or in its first days. */
private fun forecast(s: Stats): Long? {
    val today = LocalDate.now()
    if (s.month != YearMonth.from(today) || today.dayOfMonth < 3 || s.spent <= 0) return null
    return s.spent * s.month.lengthOfMonth() / today.dayOfMonth
}

private fun forecastText(s: Stats): String? {
    val f = forecast(s) ?: return null
    val base = "За такого темпу до кінця місяця ~${Money.formatShort(f, s.currency)}"
    return when {
        s.budget > 0 && f > s.budget -> "$base, це на ${Money.formatShort(f - s.budget, s.currency)} більше за бюджет"
        s.budget > 0 -> "$base, у бюджет вкладаєшся"
        else -> base
    }
}

private fun spentOf(list: List<TransactionEntity>) = list.filter { it.kind == Kind.EXPENSE }.sumOf { it.cost }

private fun perDay(month: YearMonth, list: List<TransactionEntity>): LongArray {
    val out = LongArray(month.lengthOfMonth())
    list.forEach { tx ->
        if (tx.kind != Kind.EXPENSE) return@forEach
        val d = dayOf(tx.time)
        if (d.year == month.year && d.monthValue == month.monthValue) out[d.dayOfMonth - 1] += tx.cost
    }
    return out
}

@Composable
fun AnalyticsScreen(
    month: YearMonth,
    transactions: List<TransactionEntity>,
    previous: List<TransactionEntity>,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    budgetCurrency: Currency,
    main: Currency,
    halfYear: List<TransactionEntity>,
    showSync: Boolean,
    contentPadding: PaddingValues,
    onBudgets: (Currency, Boolean) -> Unit,
    onMonth: (YearMonth) -> Unit,
    onOpenTx: (TransactionEntity) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var pane by rememberSaveable { mutableIntStateOf(0) }
    val accById = remember(accounts) { accounts.associateBy { it.id } }
    val catById = remember(categories) { categories.associateBy { it.id } }
    val visible: (TransactionEntity) -> Boolean = { tx -> accById[tx.accountId]?.let { it.confirmed && !it.hidden } ?: false }
    val txs = remember(transactions, accById) { transactions.filter(visible) }
    val currencies = remember(txs, accounts, categories, budgetCurrency) { (txs.map { it.cur } + budgetCurrencies(accounts, categories, budgetCurrency)).distinct().sortedBy { it.ordinal } }
    var picked by rememberSaveable(main) { mutableIntStateOf(main.iso) }
    val currency = currencies.firstOrNull { it.iso == picked } ?: currencies.firstOrNull { c -> txs.any { it.cur == c } } ?: currencies.firstOrNull() ?: Currency.UAH

    val banks = LocalBanks.current
    fun count(bank: BankPick?): Stats {
        val cur = txs.filter { it.cur == currency && bank?.has(it.accountId) != false }
        val prev = previous.filter { visible(it) && it.cur == currency && bank?.has(it.accountId) != false }
        val expenses = cur.filter { it.kind == Kind.EXPENSE }
        val prevByCat = prev.filter { it.kind == Kind.EXPENSE }.spentByCategory()
        val cats = expenses.spentByCategory()
            .map { (id, v) -> Triple(id, v.first, v.second) }
            .sortedByDescending { it.second }
            .map { (id, v, n) -> id?.let { catById[it] }.let { c -> CatStat(c, v, prevByCat[id]?.first ?: 0, n, c?.takeIf { bank == null }?.limit(currency, budgetCurrency) ?: 0) } }
        val merchants = expenses.groupBy { it.description.trim() }
            .map { (name, l) -> Triple(name, l.size, l.sumOf { it.cost }) }
            .sortedByDescending { it.third }
            .take(6)
        return Stats(
            month, currency, cur, spentOf(cur), cur.filter { it.kind == Kind.INCOME }.sumOf { it.gain }, spentOf(prev), cats,
            perDay(month, cur), perDay(month.minusMonths(1), prev),
            if (bank == null) categories.limitSum(currency, budgetCurrency) else 0, merchants, categories, budgetCurrency,
        )
    }
    // Budgets are common to all banks.
    val whole = remember(txs, previous, accById, currency, categories, budgetCurrency) { count(null) }
    val stats = if (banks.on == null) whole else remember(whole, banks.on) { count(banks) }

    val months = remember(halfYear, accById, currency, banks.on) {
        val by = halfYear.filter { banks.has(it.accountId) && visible(it) && it.cur == currency }.groupBy { YearMonth.from(dayOf(it.time)) }
        (5L downTo 0L).map { YearMonth.now().minusMonths(it) }.map { it to spentOf(by[it].orEmpty()) }
    }
    val wide = isWide()
    BackHandler(pane != 0) { pane = 0 }
    SidePane(Modifier.statusBarsPadding(), width = 250.dp, side = {
        Row(Modifier.fillMaxWidth().padding(start = if (pane != 0 && !wide) 8.dp else 20.dp, end = if (wide) 4.dp else 16.dp, top = if (wide) 6.dp else 12.dp, bottom = 6.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (pane != 0 && !wide) IconButton(onClick = { pane = 0 }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, ua.monosync.i18n.tr("Назад")) }
            Box(Modifier.weight(1f)) {
                FitLine(ua.monosync.i18n.tr(if (pane == 0 || wide) "Аналітика" else panes[pane].label), TextStyle(fontFamily = LocalLook.current.display, fontWeight = if (LocalLook.current.bento) FontWeight.Bold else FontWeight.Black, fontSize = if (wide) 21.sp else 28.sp))
            }
            if (currencies.size > 1) CurrencySwitch(currencies, currency) { picked = it.iso }
        }
        if (wide || pane != 0) MonthRow(month, onMonth, Modifier.padding(start = 16.dp, end = if (wide) 4.dp else 16.dp))
        if (wide) PaneList(pane, { pane = it }, Modifier.padding(start = 12.dp, top = 6.dp, bottom = contentPadding.calculateBottomPadding() + 8.dp))
    }) {
        AnimatedContent(pane, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "pane") { p ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = contentPadding.calculateBottomPadding() + 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (p != 1) BankRow()
                when (p) {
                    0 -> {
                        YearBanner()
                        Board(stats, whole, months, wide, onMonth, { pane = it }) { onBudgets(currency, false) }
                        MoreInsights()
                    }
                    1 -> BudgetPane(whole) { fill -> onBudgets(currency, fill) }
                    2 -> Dynamics(stats)
                    3 -> Compare(stats)
                    else -> CalendarPane(stats, accById, catById, showSync, onOpenTx)
                }
            }
        }
    }
}

@Composable
internal fun CurrencySwitch(list: List<Currency>, on: Currency, pick: (Currency) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.clip(CircleShape).background(scheme.surfaceContainerHigh).padding(4.dp)) {
        list.forEach { c ->
            Box(Modifier.height(36.dp).widthIn(min = 40.dp).clip(CircleShape).background(if (c == on) scheme.inverseSurface else Color.Transparent).clickable(role = Role.Tab, onClickLabel = c.title) { pick(c) }.padding(horizontal = 9.dp), contentAlignment = Alignment.Center) {
                Text(c.symbol, color = if (c == on) scheme.inverseOnSurface else scheme.onSurface, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

@Composable
private fun MonthRow(month: YearMonth, onMonth: (YearMonth) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().clip(CircleShape).background(scheme.surfaceContainerLow), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onMonth(month.minusMonths(1)) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, ua.monosync.i18n.tr("Попередній місяць")) }
        FitLine(monthTitle(month), MaterialTheme.typography.titleSmall.copy(textAlign = TextAlign.Center), Modifier.weight(1f))
        IconButton(onClick = { onMonth(month.plusMonths(1)) }, enabled = month < YearMonth.now()) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, ua.monosync.i18n.tr("Наступний місяць")) }
    }
}

@Composable
private fun PaneList(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val bento = LocalLook.current.bento
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        panes.forEachIndexed { i, p ->
            val on = i == selected
            val fg = if (!on) scheme.onSurfaceVariant else if (bento) scheme.onPrimary else scheme.onSecondaryContainer
            Row(
                Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(22.dp))
                    .background(if (!on) Color.Transparent else if (bento) scheme.primary else scheme.secondaryContainer)
                    .clickable(role = Role.Tab) { onSelect(i) }.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(p.icon, null, tint = fg, modifier = Modifier.size(20.dp))
                Text(p.label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier.fillMaxWidth().clip(shape).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
private fun PanelTitle(text: String, hint: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        hint?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun big(size: Int) = TextStyle(
    fontFamily = LocalLook.current.display,
    fontWeight = if (LocalLook.current.bento) FontWeight.Bold else FontWeight.Black,
    fontSize = size.sp,
    letterSpacing = (-0.5).sp,
    fontFeatureSettings = "tnum",
)

@Composable
private fun heroColors(): Pair<Color, Color> {
    val s = MaterialTheme.colorScheme
    return if (LocalLook.current.bento) s.primary to s.onPrimary else s.inverseSurface to s.inverseOnSurface
}

private fun deltaText(now: Long, before: Long): String? {
    if (before <= 0) return null
    val d = ((now - before) * 100.0 / before).roundToInt()
    return when {
        d < 0 -> "на ${-d}% менше, ніж минулого місяця"
        d > 0 -> "на $d% більше, ніж минулого місяця"
        else -> "стільки ж, як минулого місяця"
    }
}

@Composable
private fun EmptyNote(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp))
}

@Composable
private fun Board(s: Stats, whole: Stats, months: List<Pair<YearMonth, Long>>, wide: Boolean, onMonth: (YearMonth) -> Unit, open: (Int) -> Unit, onBudget: () -> Unit) {
    val left: @Composable () -> Unit = {
        MonthPanel(s, wide, onMonth) { open(2) }
        Totals(s) { open(3) }
        if (wide) HalfYear(s, months, onMonth) else Shares(s) { open(3) }
    }
    val right: @Composable () -> Unit = {
        LimitPanel(whole) { if (whole.budget > 0) open(1) else onBudget() }
        if (wide) Shares(s) { open(3) }
        Heat(s) { open(4) }
        if (!wide) HalfYear(s, months, onMonth)
        Shops(s) { open(3) }
    }
    if (!wide) { left(); right() } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { left() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { right() }
    }
}

@Composable
private fun OpenTitle(text: String, hint: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        hint?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun MonthPanel(s: Stats, wide: Boolean, onMonth: (YearMonth) -> Unit, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val money = LocalMoneyColors.current
    val now = LocalDate.now()
    val elapsed = if (s.month == YearMonth.from(now)) now.dayOfMonth else s.month.lengthOfMonth()
    Panel(onClick = onClick) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Витрачено, ${monthTitle(s.month, s.month.year != now.year).let { if (ua.monosync.i18n.L10n.en) it else it.lowercase() }}", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!wide) {
                    IconButton(onClick = { onMonth(s.month.minusMonths(1)) }, modifier = Modifier.size(36.dp)) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, ua.monosync.i18n.tr("Попередній місяць")) }
                    IconButton(onClick = { onMonth(s.month.plusMonths(1)) }, enabled = s.month < YearMonth.now(), modifier = Modifier.size(36.dp)) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, ua.monosync.i18n.tr("Наступний місяць")) }
                }
            }
            FitLine(Money.formatShort(s.spent, s.currency), big(42))
        }
        if (s.prevSpent > 0) {
            val d = ((s.spent - s.prevSpent) * 100.0 / s.prevSpent).roundToInt()
            val c = if (d > 0) money.warning else money.income
            Row(Modifier.clip(CircleShape).background(c.copy(alpha = 0.16f)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(if (d > 0) Icons.AutoMirrored.Rounded.TrendingUp else Icons.AutoMirrored.Rounded.TrendingDown, null, tint = c, modifier = Modifier.size(17.dp))
                Text("${if (d > 0) "+" else if (d < 0) "−" else ""}${abs(d)}% до минулого місяця", color = c, style = MaterialTheme.typography.labelLarge)
            }
        }
        Cumulative(s, elapsed, 150)
        forecastText(s)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant) }
    }
}

@Composable
private fun Cumulative(s: Stats, elapsed: Int, height: Int) {
    val scheme = MaterialTheme.colorScheme
    val line = scheme.primary
    val ghost = scheme.onSurfaceVariant
    val warn = LocalMoneyColors.current.warning
    val holder = scheme.surfaceContainerLow
    val plan = forecast(s)
    val cum = remember(s) { s.days.take(elapsed).runningFold(0L) { a, v -> a + v }.drop(1) }
    val prev = remember(s) { s.prevDays.toList().runningFold(0L) { a, v -> a + v }.drop(1) }
    val top = maxOf(cum.lastOrNull() ?: 0, prev.lastOrNull() ?: 0, plan ?: 0)
    // A limit far above the spending would flatten the chart.
    val limit = s.budget.takeIf { it > 0 && it < top * 3 }
    val max = maxOf(top, (limit ?: 0) * 21 / 20, 1)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        limit?.let { Text("бюджет ${Money.formatShort(it, s.currency)}", style = MaterialTheme.typography.labelMedium, color = warn) }
        Canvas(Modifier.fillMaxWidth().height(height.dp)) {
            val n = maxOf(s.days.size, s.prevDays.size, 2) - 1
            val pad = 8.dp.toPx()
            fun pt(i: Int, v: Long) = Offset((size.width - pad) * i / n, size.height - (size.height - pad) * v / max)
            fun path(l: List<Long>) = Path().apply { l.forEachIndexed { i, v -> pt(i, v).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
            limit?.let { drawLine(warn, pt(0, it), pt(n, it), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 6.dp.toPx()))) }
            if (prev.isNotEmpty()) drawPath(path(prev), ghost.copy(alpha = 0.6f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 6.dp.toPx()))))
            if (cum.isNotEmpty()) {
                val p = path(cum)
                val area = Path().apply { addPath(p); lineTo(pt(cum.lastIndex, 0).x, size.height); lineTo(0f, size.height); close() }
                drawPath(area, Brush.verticalGradient(listOf(line.copy(alpha = 0.42f), line.copy(alpha = 0.03f))))
                drawPath(p, line, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                val end = pt(cum.lastIndex, cum.last())
                plan?.let { drawLine(line, end, pt(n, it), 3.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 7.dp.toPx()))) }
                drawCircle(holder, 9.dp.toPx(), end)
                drawCircle(line, 6.dp.toPx(), end)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(1, 8, 15, 22, s.month.lengthOfMonth()).forEach { Text("$it", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun Totals(s: Stats, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val money = LocalMoneyColors.current
    val left = s.earned - s.spent
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(
            Triple("Надійшло", "+" + Money.formatShort(s.earned, s.currency), money.income),
            Triple(if (left >= 0) "Лишилось" else "Більше, ніж надійшло", Money.formatShort(abs(left), s.currency), if (left >= 0) scheme.onSurface else money.warning),
        ).forEach { (l, v, c) ->
            Column(Modifier.weight(1f).clip(RoundedCornerShape(26.dp)).background(scheme.surfaceContainerLow).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp)) {
                Text(l, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                FitLine(v, big(24).copy(color = c))
            }
        }
    }
}

@Composable
private fun Shares(s: Stats, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Panel(onClick = onClick) {
        OpenTitle("Куди пішли гроші")
        if (s.cats.isEmpty()) { EmptyNote("У цьому місяці витрат ще немає"); return@Panel }
        val sum = s.cats.sumOf { it.spent }.coerceAtLeast(1)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(Modifier.size(128.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val w = 17.dp.toPx(); val box = Size(size.width - w, size.height - w)
                    var from = -90f
                    s.cats.forEach { c ->
                        val turn = 360f * c.spent / sum
                        drawArc(c.color, from, (turn - if (s.cats.size > 1) 2f else 0f).coerceAtLeast(0.5f), false, Offset(w / 2, w / 2), box, style = Stroke(w))
                        from += turn
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${s.cats.size}", style = big(24))
                    Text(Plural.form(s.cats.size.toLong(), "категорія", "категорії", "категорій"), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                s.cats.take(5).forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(c.color))
                        Text(c.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                        Text(Money.formatShort(c.spent, s.currency), style = MaterialTheme.typography.titleSmall.merge(TextStyle(fontFeatureSettings = "tnum")), maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun Heat(s: Stats, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val today = LocalDate.now()
    val max = (s.days.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val top = s.days.indices.maxByOrNull { s.days[it] } ?: 0
    Panel(onClick = onClick) {
        OpenTitle("Календар", if (s.days[top] > 0) "${top + 1}-го найбільше" else null)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Нд").forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
            }
            (List(s.month.atDay(1).dayOfWeek.value - 1) { 0 } + (1..s.month.lengthOfMonth())).chunked(7).forEach { week ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    week.forEach { d ->
                        if (d == 0) { Spacer(Modifier.weight(1f)); return@forEach }
                        val v = s.days[d - 1]
                        val a = if (v <= 0) 0f else 0.25f + 0.75f * v / max
                        val shape = RoundedCornerShape(11.dp)
                        Box(
                            Modifier.weight(1f).height(36.dp).clip(shape).background(if (a > 0) scheme.primary.copy(alpha = a) else scheme.surfaceContainerHigh.copy(alpha = if (s.month.atDay(d) > today) 0.4f else 1f))
                                .then(if (s.month.atDay(d) == today) Modifier.border(2.dp, scheme.onSurface, shape) else Modifier),
                            contentAlignment = Alignment.Center,
                        ) { Text("$d", style = MaterialTheme.typography.labelMedium, color = if (a > 0.6f) scheme.onPrimary else if (v > 0) scheme.onSurface else scheme.onSurfaceVariant) }
                    }
                    repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun HalfYear(s: Stats, months: List<Pair<YearMonth, Long>>, onMonth: (YearMonth) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val known = months.dropLast(1).map { it.second }.filter { it > 0 }
    val max = months.maxOf { it.second }.coerceAtLeast(1)
    Panel {
        PanelTitle("Пів року", if (known.isEmpty()) null else "у середньому ${Money.formatShort(known.sum() / known.size, s.currency)}")
        Row(Modifier.height(150.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
            months.forEach { (ym, v) ->
                val on = ym == s.month
                Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { onMonth(ym) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    if (v > 0) FitLine(Money.formatShort(v, null).veiledNumber(), MaterialTheme.typography.labelSmall.copy(textAlign = TextAlign.Center, color = if (on) scheme.onSurface else scheme.onSurfaceVariant), Modifier.fillMaxWidth())
                    Box(Modifier.padding(vertical = 5.dp).fillMaxWidth().height((100f * v / max).coerceAtLeast(5f).dp).clip(RoundedCornerShape(12.dp)).background(if (on) scheme.primary else scheme.surfaceContainerHighest))
                    Text(java.time.format.DateTimeFormatter.ofPattern("LLL", ua.monosync.i18n.L10n.locale).format(ym), style = MaterialTheme.typography.labelSmall, color = if (on) scheme.onSurface else scheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ShopMark(name: String, size: androidx.compose.ui.unit.Dp) {
    val scheme = MaterialTheme.colorScheme
    val face = ua.monosync.common.faceOf(name, true, null)
    if (face != null) ua.monosync.common.SubCircle(name, face, size, font = MaterialTheme.typography.bodyMedium.fontFamily)
    else Box(Modifier.size(size).clip(CircleShape).background(scheme.surfaceContainerHighest), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Storefront, null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(size * 0.5f)) }
}

@Composable
private fun Shops(s: Stats, onClick: () -> Unit) {
    if (s.merchants.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    Panel(onClick = onClick) {
        OpenTitle("Де найбільше")
        s.merchants.take(4).forEach { (name, n, v) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ShopMark(name, 40.dp)
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Plural.uk(n, "раз", "рази", "разів"), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                }
                Text(Money.formatShort(v, s.currency), style = MaterialTheme.typography.titleSmall.merge(TextStyle(fontFeatureSettings = "tnum")))
            }
        }
    }
}

@Composable
private fun LimitPanel(s: Stats, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val warn = LocalMoneyColors.current.warning
    val now = LocalDate.now()
    val left = s.budget - s.spent
    val days = if (s.month == YearMonth.from(now)) now.lengthOfMonth() - now.dayOfMonth + 1 else 0
    Panel(onClick = onClick) {
        OpenTitle("Бюджет", if (s.budget > 0) "${s.spent * 100 / s.budget}%" else null)
        if (s.budget <= 0) { Text("Ще не заданий: ${ua.monosync.i18n.tr(s.currency.title)}. Натисни, щоб налаштувати", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant); return@Panel }
        Column {
            FitLine(Money.formatShort(abs(left), s.currency), big(30).copy(color = if (left < 0) warn else scheme.onSurface))
            Text(if (left < 0) "понад бюджет" else if (days > 0) "лишилось, по ${Money.formatShort(left / days, s.currency)} на день" else "лишилось", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        ProgressLine(s.spent.toFloat() / s.budget, if (left < 0) warn else scheme.primary)
    }
}

@Composable
private fun BudgetPane(s: Stats, onSetup: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val money = LocalMoneyColors.current
    if (s.budget <= 0) {
        Panel {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val dash = scheme.surfaceContainerHighest
                Box(Modifier.padding(vertical = 8.dp).size(150.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val w = 14.dp.toPx()
                        drawArc(dash, 0f, 360f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(16.dp.toPx(), 19.dp.toPx()))))
                    }
                    Icon(Icons.Rounded.Savings, null, tint = scheme.primary, modifier = Modifier.size(54.dp))
                }
                Text("Бюджету ще немає: ${ua.monosync.i18n.tr(s.currency.title)}", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text(if (s.spent > 0) "Цього місяця вже пішло ${Money.formatShort(s.spent, s.currency)}. Постав ліміти, і тут буде видно, скільки лишилось на день" else "Постав ліміти, і тут буде видно, скільки лишилось на день", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Button(onClick = { onSetup(false) }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Налаштувати бюджет") }
                TextButton(onClick = { onSetup(true) }) { Text("Підібрати за витратами") }
            }
        }
        return
    }
    val left = s.budget - s.spent
    val now = YearMonth.now()
    val daysLeft = when {
        s.month == now -> now.lengthOfMonth() - LocalDate.now().dayOfMonth + 1
        s.month > now -> s.month.lengthOfMonth()
        else -> 0
    }
    val ring = if (left < 0) money.warning else scheme.primary
    val track = scheme.surfaceContainerHighest
    val wide = isWide()
    Panel {
        val ringBox: @Composable (Modifier) -> Unit = { modifier ->
            Box(modifier.height(if (wide) 190.dp else 230.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(if (wide) 184.dp else 220.dp)) {
                    val w = 24.dp.toPx()
                    val box = Size(size.width - w, size.height - w)
                    drawArc(track, 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
                    drawArc(ring, -90f, 360f * (s.spent.toFloat() / s.budget).coerceIn(0f, 1f), false, Offset(w / 2, w / 2), box, style = Stroke(w, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (left >= 0) "лишилось" else "перевищено на", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                    FitLine(Money.formatShort(abs(left), s.currency), big(28).copy(color = if (left < 0) money.warning else scheme.onSurface, textAlign = TextAlign.Center), Modifier.width(if (wide) 124.dp else 150.dp))
                    Text("з ${Money.formatShort(s.budget, s.currency)}", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                }
            }
        }
        val facts = listOfNotNull(
            "${s.spent * 100 / s.budget}%" to "бюджету",
            if (daysLeft > 0 && left > 0) Money.formatShort(left / daysLeft, s.currency) to "на день" else null,
            if (daysLeft > 0) "ще $daysLeft" to Plural.form(daysLeft.toLong(), "день", "дні", "днів") else null,
            forecast(s)?.let { Money.formatShort(it, s.currency) to "прогноз" },
        )
        val fact: @Composable (Pair<String, String>, Modifier) -> Unit = { (v, l), modifier ->
            Column(
                modifier.heightIn(min = 62.dp).clip(RoundedCornerShape(16.dp)).background(scheme.surfaceContainerHigh).padding(horizontal = 4.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                FitLine(v, big(15).copy(textAlign = TextAlign.Center), Modifier.fillMaxWidth())
                FitLine(l, MaterialTheme.typography.labelSmall.copy(color = scheme.onSurfaceVariant, textAlign = TextAlign.Center), Modifier.fillMaxWidth())
            }
        }
        val gap = Arrangement.spacedBy(8.dp)
        BoxWithConstraints { if (wide && maxWidth >= 360.dp) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ringBox(Modifier.width(190.dp))
            Column(Modifier.weight(1f), verticalArrangement = gap) {
                facts.chunked(2).forEach { pair -> Row(horizontalArrangement = gap) { pair.forEach { fact(it, Modifier.weight(1f)) } } }
            }
        } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ringBox(Modifier.fillMaxWidth())
            Row(horizontalArrangement = gap) { facts.forEach { fact(it, Modifier.weight(1f)) } }
        } }
    }
    Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Бюджети категорій", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = { onSetup(false) }) { Text("Налаштувати") }
    }
    val spentIds = s.cats.mapNotNull { it.category?.id }.toSet()
    val untouched = s.categories.filter { it.id !in spentIds }.mapNotNull { c -> c.limit(s.currency, s.main).takeIf { it > 0 }?.let { CatStat(c, 0, 0, 0, it) } }
    val tiles = s.cats.filter { it.limit > 0 } + untouched + s.cats.filter { it.limit <= 0 }
    val inRow = if (wide) 3 else 2
    tiles.chunked(inRow).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { c -> BudgetTile(c, s.currency, Modifier.weight(1f)) }
            repeat(inRow - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun BudgetTile(c: CatStat, currency: Currency, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val warn = LocalMoneyColors.current.warning
    val budget = c.limit.takeIf { it > 0 }
    val over = budget != null && c.spent > budget
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = scheme.surfaceContainerLow,
        border = if (over) androidx.compose.foundation.BorderStroke(2.dp, warn) else null,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(c.color))
                Spacer(Modifier.width(8.dp))
                Text(c.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FitLine(Money.formatShort(c.spent, currency), big(20))
            Text(
                when {
                    over -> "понад на ${Money.formatShort(c.spent - budget!!, currency)}"
                    budget != null -> "лишилось ${Money.formatShort(budget - c.spent, currency)}"
                    else -> "без бюджету"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (over) warn else scheme.onSurfaceVariant,
                maxLines = 1,
            )
            ProgressLine(if (budget != null) c.spent.toFloat() / budget else 0f, if (over) warn else c.color)
        }
    }
}

@Composable
private fun Dynamics(s: Stats) {
    val scheme = MaterialTheme.colorScheme
    val (hbg, hfg) = heroColors()
    val now = LocalDate.now()
    val elapsed = if (s.month == YearMonth.now()) now.dayOfMonth else s.month.lengthOfMonth()
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile(Modifier.weight(1f), "Витрачено", Money.formatShort(s.spent, s.currency), hbg, hfg)
        StatTile(Modifier.weight(1f), "У середньому за день", Money.formatShort(s.spent / elapsed.coerceAtLeast(1), s.currency), scheme.surfaceContainerLow, scheme.onSurface)
    }
    Panel {
        PanelTitle("Накопичено за місяць")
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Legend(scheme.primary, "цей місяць", false)
            Legend(scheme.onSurfaceVariant, "минулий", true)
        }
        Cumulative(s, elapsed, 170)
    }
    val maxIdx = s.days.indices.maxByOrNull { s.days[it] } ?: 0
    Panel {
        PanelTitle("По днях", if (s.days[maxIdx] > 0) "макс. ${maxIdx + 1}-го · ${Money.formatShort(s.days[maxIdx], s.currency)}" else null)
        val bar = scheme.primary
        val peak = LocalMoneyColors.current.warning
        val track = scheme.surfaceContainerHighest
        Canvas(Modifier.fillMaxWidth().height(100.dp)) {
            val max = (s.days.maxOrNull() ?: 0L).coerceAtLeast(1L)
            val slot = size.width / s.days.size
            val w = (slot * 0.62f).coerceAtLeast(2f)
            s.days.forEachIndexed { i, v ->
                val x = i * slot + (slot - w) / 2
                if (v <= 0) {
                    drawRoundRect(track, Offset(x, size.height - 4.dp.toPx()), Size(w, 4.dp.toPx()), CornerRadius(w / 2))
                } else {
                    val h = (size.height * v / max).coerceAtLeast(4.dp.toPx())
                    drawRoundRect(if (i == maxIdx) peak else bar, Offset(x, size.height - h), Size(w, h), CornerRadius(w / 2))
                }
            }
        }
    }
    val tips = buildList {
        s.merchants.maxByOrNull { it.second }?.takeIf { it.second > 1 }?.let { (name, n, v) ->
            add("Найчастіше" to "$name · ${Plural.uk(n, "раз", "рази", "разів")}, ${Money.formatShort(v, s.currency)}")
        }
        if (s.spent > 0) {
            val weekend = s.days.indices.filter { s.month.atDay(it + 1).dayOfWeek.let { d -> d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY } }.sumOf { s.days[it] }
            add("Вихідні" to "${weekend * 100 / s.spent}% витрат припадає на суботу й неділю")
        }
        s.cats.firstOrNull { it.limit > 0 && it.spent > it.limit }?.let { c ->
            add(c.name to "уже на ${Money.formatShort(c.spent - c.limit, s.currency)} понад бюджет")
        }
    }
    tips.forEach { (a, b) ->
        Surface(shape = RoundedCornerShape(20.dp), color = scheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(a, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                Text(b, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun Legend(color: Color, text: String, dashed: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.width(16.dp).height(4.dp)) {
            drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 3.dp.toPx(),
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6f, 5f)) else null, cap = StrokeCap.Round)
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StatTile(modifier: Modifier, label: String, value: String, bg: Color, fg: Color) {
    Surface(modifier = modifier, shape = RoundedCornerShape(22.dp), color = bg, contentColor = fg) {
        Column(Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = fg.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            FitLine(value, big(22))
        }
    }
}

@Composable
private fun DeltaChip(now: Long, before: Long) {
    val money = LocalMoneyColors.current
    val scheme = MaterialTheme.colorScheme
    val (text, color) = when {
        before <= 0 && now > 0 -> "нове" to scheme.onSurfaceVariant
        before <= 0 -> "—" to scheme.onSurfaceVariant
        else -> {
            val d = ((now - before) * 100.0 / before).roundToInt()
            when {
                d > 0 -> "▲ +$d%" to money.warning
                d < 0 -> "▼ −${-d}%" to money.income
                else -> "= 0%" to scheme.onSurfaceVariant
            }
        }
    }
    Text(
        text,
        color = color,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(64.dp).clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.14f)).padding(vertical = 4.dp),
    )
}

@Composable
private fun Compare(s: Stats) {
    val scheme = MaterialTheme.colorScheme
    val money = LocalMoneyColors.current
    val prevName = monthTitle(s.month.minusMonths(1), false)
    val curName = monthTitle(s.month, false)
    Panel {
        PanelTitle("Проти минулого місяця")
        val top = maxOf(s.spent, s.prevSpent, 1)
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Bottom) {
            listOf(Triple(prevName, s.prevSpent, scheme.surfaceContainerHighest), Triple(curName, s.spent, scheme.primary)).forEach { (n, v, c) ->
                Column(Modifier.weight(1f)) {
                    Text(n, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                    FitLine(Money.formatShort(v, s.currency), big(18))
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.fillMaxWidth().height((48f * v / top).coerceAtLeast(4f).dp).clip(RoundedCornerShape(10.dp)).background(c))
                }
            }
        }
        if (s.prevSpent > 0) {
            val diff = s.spent - s.prevSpent
            val color = if (diff > 0) money.warning else money.income
            Text(
                if (diff > 0) "▲ на ${Money.formatShort(diff, s.currency)} більше" else "▼ на ${Money.formatShort(-diff, s.currency)} менше",
                color = color,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.14f)).padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
    if (s.cats.isEmpty()) {
        EmptyNote("У цьому місяці витрат ще немає")
        return
    }
    Panel {
        PanelTitle("Категорії", "зміна")
        s.cats.forEach { c ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(c.color))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(c.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("було ${Money.formatShort(c.before, s.currency)}", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                }
                Text(Money.formatShort(c.spent, s.currency), style = MaterialTheme.typography.titleSmall.merge(TextStyle(fontFeatureSettings = "tnum")))
                Spacer(Modifier.width(10.dp))
                DeltaChip(c.spent, c.before)
            }
        }
    }
    if (s.merchants.isNotEmpty()) {
        Panel {
            PanelTitle("Де витрачаєш найбільше")
            val top = s.merchants.first().third.coerceAtLeast(1)
            s.merchants.forEach { (name, n, v) ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ShopMark(name, 28.dp)
                        Text(name, Modifier.padding(start = 10.dp).weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(" · " + Plural.uk(n, "раз", "рази", "разів"), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Text(Money.formatShort(v, s.currency), style = MaterialTheme.typography.titleSmall.merge(TextStyle(fontFeatureSettings = "tnum")))
                    }
                    ProgressLine(v.toFloat() / top, scheme.tertiary)
                }
            }
        }
    }
}

@Composable
private fun CalendarPane(
    s: Stats,
    accById: Map<String, AccountEntity>,
    catById: Map<String, CategoryEntity>,
    showSync: Boolean,
    onOpenTx: (TransactionEntity) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val today = LocalDate.now()
    val defaultDay = if (s.month == YearMonth.from(today)) today.dayOfMonth else (s.days.indices.maxByOrNull { s.days[it] } ?: 0) + 1
    var day by rememberSaveable(s.month) { mutableIntStateOf(defaultDay) }
    val max = (s.days.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val heat = scheme.primary
    val wide = isWide()
    val lead = s.month.atDay(1).dayOfWeek.value - 1
    Panel {
        PanelTitle("Календар витрат", "тапни день")
        Row {
            listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Нд").forEach {
                Text(it, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        val cells = List(lead) { 0 } + (1..s.month.lengthOfMonth()).toList()
        cells.chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                week.forEach { d ->
                    if (d == 0) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        val future = s.month.atDay(d).isAfter(today)
                        val v = s.days[d - 1]
                        val a = if (future || v == 0L) 0f else 0.18f + 0.82f * v / max
                        val fg = if (a > 0.55f) scheme.onPrimary else scheme.onSurface
                        Box(
                            Modifier.weight(1f).aspectRatio(if (wide) 1.7f else 1f).clip(RoundedCornerShape(12.dp))
                                .background(if (a > 0) heat.copy(alpha = a) else scheme.surfaceContainerHigh.copy(alpha = if (future) 0.4f else 1f))
                                .clickable(enabled = !future, role = Role.Button) { day = d },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "$d",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (future) scheme.onSurfaceVariant.copy(alpha = 0.5f) else fg,
                                fontWeight = if (d == day) FontWeight.Black else FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                            )
                            if (d == day) {
                                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).size(width = 14.dp, height = 3.dp).clip(CircleShape).background(fg))
                            }
                        }
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("менше", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            Box(Modifier.weight(1f).height(8.dp).clip(CircleShape).background(Brush.horizontalGradient(listOf(heat.copy(alpha = 0.18f), heat))))
            Text("більше", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
    }
    val date = s.month.atDay(day.coerceIn(1, s.month.lengthOfMonth()))
    val list = s.all.filter { dayOf(it.time) == date }
    Panel {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "${date.dayOfMonth} " + date.month.getDisplayName(java.time.format.TextStyle.FULL, ua.monosync.ui.components.Uk) +
                    ", " + date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, ua.monosync.ui.components.Uk),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            val spent = list.filter { it.kind == Kind.EXPENSE }.sumOf { it.cost }
            if (spent > 0) Text("−" + Money.formatShort(spent, s.currency), style = big(16))
        }
        if (list.isEmpty()) {
            Text("Цього дня операцій не було", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        } else {
            Column(Modifier.clip(RoundedCornerShape(18.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                list.forEach { tx -> TxRow(tx, accById[tx.accountId], catById[tx.categoryId], accById[tx.transferAccountId], showSync, tx.tagIds.mapNotNull { catById[it]?.name }) { onOpenTx(tx) } }
            }
        }
    }
}
