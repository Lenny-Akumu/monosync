package ua.monosync.desktop

import ua.monosync.common.spot
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CreditScore
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.common.SubCircle
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.Plural
import ua.monosync.core.SubscriptionDetector
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

val SubRow.cur get() = Currency.byIso(shown.currencyIso) ?: Currency.UAH
internal val SubRow.due: LocalDate get() = Instant.ofEpochMilli(shown.nextCharge).atZone(ZoneId.systemDefault()).toLocalDate()

private fun totals(rows: List<SubRow>, main: Currency, v: (SubRow) -> Long) = rows.groupBy { it.cur }.map { (c, l) -> c to l.sumOf(v) }.sortedWith(compareBy({ it.first != main }, { it.first.ordinal }))

@Composable
fun SubsScreen(state: AppState) {
    val p = LocalPal.current
    val rows = remember(state.db) { subRows(state.db) }
    val hidden = rows.filter { it.hidden }
    val active = rows.filter { !it.hidden }.sortedBy { it.shown.nextCharge }
    var showHidden by remember { mutableStateOf(false) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    var day by remember(month) { mutableStateOf<LocalDate?>(null) }
    val marks = remember(rows, month) {
        active.flatMap { r -> r.shown.period.days(r.shown.lastCharge, r.shown.nextCharge, month, ZoneId.systemDefault()).map { it to r } }.groupBy({ it.first }, { it.second })
    }
    Column(Modifier.fillMaxSize()) {
        Header("Підписки", if (active.isEmpty()) null else Plural.uk(active.size, "підписка", "підписки", "підписок")) {
            if (hidden.isNotEmpty()) Chip("Приховані: ${hidden.size}", showHidden) { showHidden = !showHidden }
            Btn("Додати", { state.addSub = true }, icon = Icons.Rounded.Add, primary = true)
        }
        val calendar: @Composable (Modifier, Boolean) -> Unit = { m, fill -> Calendar(state, month, marks, day, m, fill, { month = it }) { day = if (day == it) null else it } }
        val list = day?.let { marks[it].orEmpty() } ?: (active + if (showHidden) hidden else emptyList())
        val title = day?.let { DateTimeFormatter.ofPattern("d MMMM", I18n.locale).format(it) } ?: "Найближчі"
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth >= 900.dp && maxHeight >= 520.dp) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                calendar(Modifier.weight(1f).fillMaxHeight(), true)
                Column(Modifier.width((this@BoxWithConstraints.maxWidth * 0.27f).coerceIn(290.dp, 420.dp)), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Cost(state, active)
                    Panel(Modifier.weight(1f).fillMaxWidth(), padding = 16.dp) {
                        T(title, weight = FontWeight.SemiBold, size = 18.sp, modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 8.dp))
                        if (list.isEmpty()) None()
                        LazyColumn { items(list, key = { it.found.key }) { SubItem(state, it) } }
                    }
                }
            } else Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Cost(state, active)
                calendar(Modifier.fillMaxWidth(), false)
                Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
                    T(title, weight = FontWeight.SemiBold, size = 18.sp, modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 8.dp))
                    if (list.isEmpty()) None()
                    list.forEach { key(it.found.key) { SubItem(state, it) } }
                }
            }
        }
    }
}

@Composable
private fun None() = T("Підписок поки не знайдено. Вони з'являться, коли накопичаться регулярні списання, або додай сам", color = LocalPal.current.sub, maxLines = 5, modifier = Modifier.padding(8.dp))

@Composable
private fun Cost(state: AppState, rows: List<SubRow>) {
    val p = LocalPal.current
    val month = totals(rows, state.mainCur) { it.shown.period.monthly(it.shown.amountMinor) }
    val year = totals(rows, state.mainCur) { it.shown.period.yearly(it.shown.amountMinor) }
    Panel(Modifier.fillMaxWidth(), padding = 22.dp) {
        T("На місяць", color = p.sub)
        if (month.isEmpty()) T(Money.formatShort(0, state.mainCur), size = 40.sp, weight = FontWeight.Black)
        month.forEachIndexed { i, (c, v) -> T(Money.formatShort(v, c), size = if (i == 0) 40.sp else 24.sp, weight = if (i == 0) FontWeight.Black else FontWeight.Bold) }
        if (year.isNotEmpty()) T("за рік вийде ${sums(year)}", color = p.sub, size = 13.sp, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun SubMark(name: String, size: Dp, icon: String? = null) = SubCircle(name, icon, size, font = if (LocalPal.current.cash) Onest else null)

@Composable
private fun Calendar(state: AppState, month: YearMonth, marks: Map<LocalDate, List<SubRow>>, day: LocalDate?, modifier: Modifier, fill: Boolean, onMonth: (YearMonth) -> Unit, onDay: (LocalDate) -> Unit) {
    val p = LocalPal.current
    val today = LocalDate.now()
    Panel(modifier, padding = 24.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            T(monthName(month, "LLLL yyyy"), size = 21.sp, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
            val first = month <= YearMonth.now()
            IconBtn(Icons.Rounded.ChevronLeft, "Попередній місяць", { if (!first) onMonth(month.minusMonths(1)) }, tint = if (first) p.sub else p.ink)
            IconBtn(Icons.Rounded.ChevronRight, "Наступний місяць", { if (month < YearMonth.now().plusYears(1)) onMonth(month.plusMonths(1)) })
        }
        Row(Modifier.padding(top = 14.dp, bottom = 8.dp)) { listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Нд").forEach { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { T(it, color = p.sub, size = 12.sp) } } }
        val cells = List(month.atDay(1).dayOfWeek.value - 1) { 0 } + (1..month.lengthOfMonth())
        Column(if (fill) Modifier.weight(1f) else Modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            cells.chunked(7).forEach { week ->
                Row(if (fill) Modifier.weight(1f) else Modifier.height(76.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    week.forEach { d -> if (d == 0) Spacer(Modifier.weight(1f)) else Day(state.db.subIcons, month.atDay(d), marks[month.atDay(d)].orEmpty(), today, day, onDay) }
                    repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun RowScope.Day(icons: Map<String, String>, d: LocalDate, subs: List<SubRow>, today: LocalDate, on: LocalDate?, onDay: (LocalDate) -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(18.dp)
    val edge = when (d) { on -> p.ink; today -> p.accent; else -> null }
    Column(
        Modifier.weight(1f).fillMaxHeight().clip(shape).background(if (subs.isEmpty()) p.panel2.copy(alpha = p.panel2.alpha * 0.4f) else p.panel2)
            .then(if (edge != null) Modifier.border(2.dp, edge, shape) else Modifier)
            .tap(subs.joinToString { it.shown.name }.ifEmpty { null }, lift = true, enabled = subs.isNotEmpty()) { onDay(d) }.padding(10.dp),
    ) {
        T("${d.dayOfMonth}", color = if (subs.isEmpty()) p.sub else p.ink, size = 13.sp, weight = if (subs.isEmpty()) FontWeight.Normal else FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        if (subs.isNotEmpty()) BoxWithConstraints(Modifier.alpha(if (d < today) 0.6f else 1f)) {
            val room = maxWidth
            Row(verticalAlignment = Alignment.CenterVertically) {
                val mark = 30.dp
                val fit = ((room - mark) / 20.dp).toInt().coerceIn(0, 2) + 1
                Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) { subs.take(if (subs.size == 1) 1 else fit).forEach { SubMark(it.shown.name, mark, icons[it.found.key]) } }
                val sum = totals(subs, subs.first().cur) { it.shown.amountMinor }
                if (sum.size == 1 && room > mark + 20.dp * (subs.size - 1) + 62.dp) T(Money.formatShort(sum[0].second, sum[0].first), size = 14.sp, weight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
                else if (subs.size > fit) T("+${subs.size - fit}", color = p.sub, size = 12.sp, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}

@Composable
private fun SubItem(state: AppState, r: SubRow) {
    val p = LocalPal.current
    val s = r.shown
    val ops = { state.drill(OpsFilter("out", query = r.found.name)) }
    ContextMenuArea(items = {
        if (r.hidden) listOf(MenuItem(tr("Повернути"), Icons.Rounded.Undo) { state.saveSub(r) }, MenuItem(tr("Показати операції"), Icons.Rounded.ReceiptLong, onClick = ops))
        else listOf(
            MenuItem(tr("Редагувати"), Icons.Rounded.Edit) { state.editingSub = r },
            MenuItem(tr("Показати операції"), Icons.Rounded.ReceiptLong, onClick = ops),
            MenuItem(tr("Це кредит/ОЧ"), Icons.Rounded.CreditScore) { state.subToLoan(r) },
            MenuItem(tr("Це не підписка"), Icons.Rounded.Block, bad = true) { state.hideSub(r) },
        )
    }) {
        Row(Modifier.fillMaxWidth().alpha(if (r.hidden) 0.5f else 1f).clip(RoundedCornerShape(18.dp)).spot(s.name).tap("Права кнопка миші — редагувати", onClick = ops).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SubMark(s.name, 44.dp, state.db.subIcons[r.found.key])
            Column(Modifier.weight(1f)) {
                T(s.name, weight = FontWeight.SemiBold, size = 15.sp)
                val left = ChronoUnit.DAYS.between(LocalDate.now(), r.due)
                val date = DateTimeFormatter.ofPattern("d MMMM", I18n.locale).format(r.due)
                T(if (left < 0) "мало списатись $date" else if (left == 0L) "сьогодні" else if (left == 1L) "завтра, $date" else "через ${Plural.uk(left, "день", "дні", "днів")}, $date", color = p.sub, size = 13.sp)
            }
            T(Money.formatShort(s.amountMinor, r.cur), weight = FontWeight.Bold, size = 15.sp)
        }
    }
}

/** Marks a merchant as a subscription when it was not found by itself. */
@Composable
fun AddSubDialog(state: AppState) {
    val p = LocalPal.current
    var query by remember { mutableStateOf("") }
    val known = remember(state.db) { subRows(state.db).filter { !it.hidden }.map { it.found.key }.toSet() }
    val list = remember(state.db, query) {
        state.db.txs.filter { it.isOut && query.trim().lowercase() in it.description.lowercase() }.distinctBy { SubscriptionDetector.key(it.description) }.filter { SubscriptionDetector.key(it.description) !in known }.take(60)
    }
    val close = { state.addSub = false }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null) { close() }, contentAlignment = Alignment.Center) {
        Column(Modifier.padding(vertical = 24.dp).size(500.dp, 600.dp).clip(RoundedCornerShape(24.dp)).background(p.sheet).clickable(interactionSource = null, indication = null) {}.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            T("Додати підписку", size = 20.sp, weight = FontWeight.Bold)
            T("Вибери витрату, яка повторюється", color = p.sub, size = 13.sp)
            SearchBox(query, { query = it }, Modifier.fillMaxWidth(), "Пошук за назвою")
            LazyColumn(Modifier.weight(1f)) {
                items(list, key = { it.id }) { t ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).tap { state.markSub(t); close() }.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SubMark(t.description, 40.dp)
                        T(t.description, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        T(Money.formatShort(-t.amount, state.cur(t)), weight = FontWeight.Bold)
                    }
                }
            }
            Btn("Скасувати", close)
        }
    }
}
