package ua.monosync.ui.screens

import ua.monosync.ui.components.FitText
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import ua.monosync.ui.theme.Bento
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

private class CatStat(val category: CategoryEntity?, val spent: Long, val before: Long, val count: Int, val color: Color) {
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
)

@Composable
private fun palette(): List<Color> {
    val s = MaterialTheme.colorScheme
    return if (LocalLook.current.bento) {
        listOf(Bento.Lime, Bento.Sky, Bento.Coral, Color(0xFFE6C7FF), Color(0xFFFFE08A), Color(0xFF7FE0C9), Color(0xFF8A8F87))
    } else {
        listOf(s.primary, s.tertiary, Color(0xFF8FA35F), Color(0xFFB5835A), Color(0xFF5C7FA3), Color(0xFFA3648A), s.outline)
    }
}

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

private fun spentOf(list: List<TransactionEntity>) = list.filter { it.kind == Kind.EXPENSE }.sumOf { -it.amount }

private fun perDay(month: YearMonth, list: List<TransactionEntity>): LongArray {
    val out = LongArray(month.lengthOfMonth())
    list.forEach { tx ->
        if (tx.kind != Kind.EXPENSE) return@forEach
        val d = dayOf(tx.time)
        if (d.year == month.year && d.monthValue == month.monthValue) out[d.dayOfMonth - 1] += -tx.amount
    }
    return out
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyticsScreen(
    month: YearMonth,
    transactions: List<TransactionEntity>,
    previous: List<TransactionEntity>,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    budgetCurrency: Currency?,
    showSync: Boolean,
    contentPadding: PaddingValues,
    onMonth: (YearMonth) -> Unit,
    onOpenTx: (TransactionEntity) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var pane by rememberSaveable { mutableIntStateOf(0) }
    val accById = remember(accounts) { accounts.associateBy { it.id } }
    val catById = remember(categories) { categories.associateBy { it.id } }
    val visible: (TransactionEntity) -> Boolean = { tx -> accById[tx.accountId]?.let { it.confirmed && !it.hidden } ?: false }
    val txs = remember(transactions, accById) { transactions.filter(visible) }
    val currencies = remember(txs) { txs.map { it.cur }.distinct().sortedBy { it.ordinal } }
    var currency by remember(currencies) { mutableStateOf(currencies.firstOrNull() ?: Currency.UAH) }
    val colors = palette()

    val stats = remember(txs, previous, accById, currency, categories, budgetCurrency, colors) {
        val cur = txs.filter { it.cur == currency }
        val prev = previous.filter { visible(it) && it.cur == currency }
        val expenses = cur.filter { it.kind == Kind.EXPENSE }
        val prevByCat = prev.filter { it.kind == Kind.EXPENSE }.spentByCategory()
        val cats = expenses.spentByCategory()
            .map { (id, v) -> Triple(id, v.first, v.second) }
            .sortedByDescending { it.second }
            .mapIndexed { i, (id, v, n) -> CatStat(id?.let { catById[it] }, v, prevByCat[id]?.first ?: 0, n, colors[i.coerceAtMost(colors.lastIndex)]) }
        val budgetOk = budgetCurrency == null || budgetCurrency == currency
        val merchants = expenses.groupBy { it.description.trim() }
            .map { (name, l) -> Triple(name, l.size, l.sumOf { -it.amount }) }
            .sortedByDescending { it.third }
            .take(5)
        Stats(
            month, currency, cur, spentOf(cur), cur.filter { it.kind == Kind.INCOME }.sumOf { it.amount }, spentOf(prev), cats,
            perDay(month, cur), perDay(month.minusMonths(1), prev),
            if (budgetOk) categories.sumOf { it.budget ?: 0 } else 0, merchants,
        )
    }

    val wide = isWide()
    Box(Modifier.fillMaxSize()) {
        SidePane(Modifier.statusBarsPadding(), width = 250.dp, side = {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = if (wide) 4.dp else 12.dp, top = if (wide) 6.dp else 16.dp, bottom = if (wide) 4.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (wide) "Аналітика" else "Аналітика · ${panes[pane].label}", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                    FitLine(
                        monthTitle(month),
                        TextStyle(fontFamily = LocalLook.current.display, fontWeight = if (LocalLook.current.bento) FontWeight.Bold else FontWeight.Black, fontSize = if (wide) 20.sp else 26.sp),
                    )
                }
                FilledTonalIconButton(onClick = { onMonth(month.minusMonths(1)) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Попередній місяць") }
                Spacer(Modifier.width(4.dp))
                FilledTonalIconButton(onClick = { onMonth(month.plusMonths(1)) }, enabled = month < YearMonth.now()) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Наступний місяць")
                }
            }
            if (currencies.size > 1) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(start = 16.dp, end = if (wide) 4.dp else 16.dp, top = 4.dp, bottom = 4.dp)) {
                    currencies.forEachIndexed { i, c ->
                        SegmentedButton(selected = c == currency, onClick = { currency = c }, shape = SegmentedButtonDefaults.itemShape(i, currencies.size), icon = { if (!wide) SegmentedButtonDefaults.Icon(c == currency) }) { Text(c.code) }
                    }
                }
            }
            if (wide) PaneList(pane, { pane = it }, Modifier.padding(start = 12.dp, top = 4.dp, bottom = contentPadding.calculateBottomPadding() + 8.dp))
        }) {
            AnimatedContent(pane, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "pane") { p ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = contentPadding.calculateBottomPadding() + if (wide) 16.dp else 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (p) {
                        0 -> Overview(stats)
                        1 -> BudgetPane(stats)
                        2 -> Dynamics(stats)
                        3 -> Compare(stats)
                        else -> CalendarPane(stats, accById, catById, showSync, onOpenTx)
                    }
                }
            }
        }
        if (!wide) Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(contentPadding.calculateBottomPadding() + 110.dp)
                .background(Brush.verticalGradient(listOf(scheme.surface.copy(alpha = 0f), scheme.surface))),
        )
        if (!wide) PaneSwitcher(pane, { pane = it }, Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = contentPadding.calculateBottomPadding() + 10.dp))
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
private fun PaneSwitcher(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val bento = LocalLook.current.bento
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = if (bento) scheme.surfaceContainerHigh else scheme.surfaceContainerLowest,
        shadowElevation = 6.dp,
    ) {
        Row(Modifier.padding(5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            panes.forEachIndexed { i, p ->
                val on = i == selected
                val bg = if (!on) Color.Transparent else if (bento) scheme.primary else scheme.secondaryContainer
                val fg = if (!on) scheme.onSurfaceVariant else if (bento) scheme.onPrimary else scheme.onSecondaryContainer
                Column(
                    Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(20.dp)).background(bg)
                        .clickable(role = Role.Tab, onClickLabel = p.label) { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(p.icon, null, tint = fg, modifier = Modifier.size(22.dp))
                    FitText(p.label, TextStyle(color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold), Modifier.padding(horizontal = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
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
private fun Overview(s: Stats) {
    val (bg, fg) = heroColors()
    val money = LocalMoneyColors.current
    Surface(shape = RoundedCornerShape(32.dp), color = bg, contentColor = fg, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text("Витрачено за місяць", style = MaterialTheme.typography.labelLarge, color = fg.copy(alpha = 0.7f))
            FitLine(Money.format(s.spent, s.currency), big(40))
            deltaText(s.spent, s.prevSpent)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.7f)) }
            forecastText(s)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.85f)) }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "Надійшло" to "+" + Money.formatShort(s.earned, s.currency),
                    "Різниця" to (if (s.earned >= s.spent) "+" else "") + Money.formatShort(s.earned - s.spent, s.currency),
                    "Операцій" to "${s.all.size}",
                ).forEach { (l, v) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(fg.copy(alpha = 0.1f)).padding(10.dp)) {
                        Text(l, style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f))
                        FitLine(v, big(15))
                    }
                }
            }
        }
    }
    if (s.cats.isEmpty()) {
        EmptyNote("У цьому місяці витрат ще немає")
        return
    }
    Panel {
        PanelTitle("Куди пішли гроші", Plural.uk(s.cats.size, "категорія", "категорії", "категорій"))
        Row(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            s.cats.forEach { c -> Box(Modifier.weight(c.spent.coerceAtLeast(1).toFloat()).fillMaxSize().background(c.color)) }
        }
        s.cats.forEach { c ->
            val budget = c.category?.budget?.takeIf { s.budget > 0 }
            val over = budget != null && c.spent > budget
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(c.color))
                    Spacer(Modifier.width(10.dp))
                    Text(c.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Money.formatShort(c.spent, s.currency), style = MaterialTheme.typography.titleSmall.merge(TextStyle(fontFeatureSettings = "tnum")))
                }
                Row(Modifier.padding(start = 20.dp)) {
                    Text("${c.spent * 100 / s.spent.coerceAtLeast(1)}% усіх витрат", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Text(
                        when {
                            over -> "+${Money.formatShort(c.spent - budget!!, s.currency)} понад бюджет"
                            budget != null -> "з ${Money.formatShort(budget, s.currency)}"
                            else -> Plural.ops(c.count)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (over) money.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ProgressLine(if (budget != null && budget > 0) c.spent.toFloat() / budget else 1f, if (over) money.warning else c.color, Modifier.padding(start = 20.dp))
            }
        }
    }
}

@Composable
private fun BudgetPane(s: Stats) {
    val scheme = MaterialTheme.colorScheme
    val money = LocalMoneyColors.current
    if (s.budget <= 0) {
        Panel {
            PanelTitle("Бюджети не задані")
            Text("Додай бюджети категоріям у Налаштуваннях → Категорії та правила, і тут з'явиться, скільки лишилось до кінця місяця.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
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
    Text("Бюджети категорій", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
    val tiles = s.cats.filter { (it.category?.budget ?: 0) > 0 } + s.cats.filter { (it.category?.budget ?: 0) <= 0 }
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
    val budget = c.category?.budget?.takeIf { it > 0 }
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
        val line = scheme.primary
        val ghost = scheme.onSurfaceVariant
        val grid = scheme.outlineVariant
        val holder = scheme.surfaceContainerLow
        Canvas(Modifier.fillMaxWidth().height(160.dp)) {
            val cum = s.days.take(elapsed).runningFold(0L) { a, v -> a + v }.drop(1)
            val prev = s.prevDays.toList().runningFold(0L) { a, v -> a + v }.drop(1)
            val max = maxOf(cum.lastOrNull() ?: 0, prev.lastOrNull() ?: 0, 1)
            val n = maxOf(s.days.size, s.prevDays.size, 2) - 1
            fun pt(i: Int, v: Long) = Offset(size.width * i / n, size.height - size.height * v / max)
            drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            drawLine(grid, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 10f)))
            if (prev.isNotEmpty()) {
                val p = Path().apply { prev.forEachIndexed { i, v -> pt(i, v).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
                drawPath(p, ghost, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f))))
            }
            if (cum.isNotEmpty()) {
                val p = Path().apply { cum.forEachIndexed { i, v -> pt(i, v).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
                val area = Path().apply { addPath(p); lineTo(pt(cum.lastIndex, 0).x, size.height); lineTo(0f, size.height); close() }
                drawPath(area, line.copy(alpha = 0.16f))
                drawPath(p, line, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                val end = pt(cum.lastIndex, cum.last())
                drawCircle(holder, 8.dp.toPx(), end)
                drawCircle(line, 5.dp.toPx(), end)
            }
        }
        Row {
            Text("1", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("${s.month.lengthOfMonth()}", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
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
        s.cats.firstOrNull { c -> c.category?.budget?.let { it > 0 && c.spent > it } == true }?.let { c ->
            add(c.name to "уже на ${Money.formatShort(c.spent - (c.category?.budget ?: 0), s.currency)} понад бюджет")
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
                    Row {
                        Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Text(" · " + Plural.uk(n, "раз", "рази", "разів"), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Text(Money.formatShort(v, s.currency), style = MaterialTheme.typography.titleSmall.merge(TextStyle(fontFeatureSettings = "tnum")))
                    }
                    ProgressLine(v.toFloat() / top, palette()[1])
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
            val spent = list.filter { it.kind == Kind.EXPENSE }.sumOf { -it.amount }
            if (spent > 0) Text("−" + Money.formatShort(spent, s.currency), style = big(16))
        }
        if (list.isEmpty()) {
            Text("Цього дня операцій не було", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        } else {
            Column(Modifier.clip(RoundedCornerShape(18.dp)), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                list.forEach { tx -> TxRow(tx, accById[tx.accountId], catById[tx.categoryId], accById[tx.transferAccountId], showSync) { onOpenTx(tx) } }
            }
        }
    }
}
