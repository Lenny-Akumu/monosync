package ua.monosync.desktop

import kotlinx.coroutines.delay
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.common.groupTint
import ua.monosync.common.ReceiptAsk
import ua.monosync.common.ReceiptScan
import ua.monosync.core.CashBox
import ua.monosync.core.Currency
import ua.monosync.common.CatIcons
import ua.monosync.core.Mcc
import ua.monosync.core.Money
import ua.monosync.core.SubscriptionDetector
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

fun AppState.catIcon(title: String) = CatIcons.of(db.catIcons[title], Mcc.groups.firstOrNull { it.title == title }?.key, title)
fun AppState.categoryIcon(title: String): ImageVector = catIcon(title)?.image ?: Icons.Rounded.Category

fun categoryTint(title: String): Color = groupTint(Mcc.groups.firstOrNull { it.title == title }?.key, title)

@Composable
fun Avatar(icon: ImageVector, fill: Color, size: Dp, tint: Color = Color.White) =
    Box(Modifier.size(size).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) { Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.5f)) }

@Composable
private fun TxAvatar(state: AppState, t: Tx, size: Dp) {
    val p = LocalPal.current
    val c = state.category(t)
    val face = if (t.isTransfer) null else ua.monosync.common.faceOf(t.description, t.isOut, t.mcc)
    if (face != null) ua.monosync.common.SubCircle(t.description, face, size, font = if (p.cash) Onest else null)
    else if (t.isTransfer) Avatar(if (ua.monosync.core.Limits.isLimit(t.id)) Icons.Rounded.CreditCard else Icons.Rounded.SwapHoriz, p.panel2, size, p.ink)
    else if (t.isIn) Avatar(Icons.Rounded.CallReceived, Color(0xFF0B7A37), size)
    else Avatar(state.categoryIcon(c), categoryTint(c), size)
}

@Composable
private fun Thumb(state: AppState, a: Account, w: Dp = 30.dp) =
    CardThumb(a, state.cards.indexOfFirst { it.id == a.id }.coerceAtLeast(0), Modifier.size(w, w * 0.67f).clip(RoundedCornerShape(6.dp)))

/** Numbers of the month above the list: for the chosen card and category. */
class MonthSums(val ym: YearMonth, val currency: Currency, val days: List<Long>, val income: Long, val own: Long, val categories: List<Pair<String, Long>>) {
    val spent get() = days.sum()
}

fun monthSums(state: AppState): MonthSums {
    val f = state.ops
    val ym = YearMonth.from(f.to ?: ua.monosync.core.Finder(f.query).period?.second?.coerceAtMost(LocalDate.now()) ?: LocalDate.now())
    val iso = state.account(state.accountFilter)?.currency ?: f.currency ?: state.mainCur.iso
    val from = state.monthStart(ym); val to = state.monthStart(ym.plusMonths(1))
    val list = (if (state.accountFilter == null) state.seenTxs else state.db.txs).filter { it.time in from until to && it.currency == iso && (state.accountFilter == null || it.accountId == state.accountFilter) }
    val days = LongArray(ym.lengthOfMonth())
    val cats = HashMap<String, Long>()
    list.forEach { t ->
        if (t.isOut) state.parts(t).forEach { (c, v) ->
            cats.merge(c, v, Long::plus)
            if (f.category == null || f.category == c) days[state.day(t).dayOfMonth - 1] += v
        }
    }
    return MonthSums(ym, Currency.byIso(iso) ?: Currency.UAH, days.toList(), list.filter { it.isIn }.sumOf { it.amount }, list.filter { it.isTransfer && it.amount < 0 && !ua.monosync.core.Limits.isLimit(it.id) }.sumOf { -it.amount }, cats.toList().sortedByDescending { it.second })
}

@Composable
fun OpsScreen(state: AppState) {
    val p = LocalPal.current
    val list = remember(state.db, state.ops, state.accountFilter, state.prefs, state.bank) { state.shown() }
    val sums = remember(state.db, state.ops, state.accountFilter, state.prefs, state.bank) { monthSums(state) }
    val open = state.db.txs.firstOrNull { it.id == state.selectedTx }
    var closed by remember { mutableStateOf<String?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = if (maxWidth >= 1350.dp) 400.dp else if (maxWidth >= 1000.dp) 330.dp else 290.dp
        val main = maxWidth - side - 20.dp
        val low = maxHeight < 720.dp
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(if (low) 12.dp else 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    state.back?.let { b -> IconBtn(Icons.Rounded.ArrowBack, "Назад", { state.open(b) }) }
                    T("Операції", size = 28.sp, weight = FontWeight.Bold)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { SearchBox(state.ops.query, { state.ops = state.ops.copy(query = it) }, Modifier.widthIn(max = 380.dp).fillMaxWidth()) }
                    SyncBtn(state)
                    if (main >= 640.dp) Btn("Додати", { state.newTx() }, icon = Icons.Rounded.Add, primary = true) else IconBtn(Icons.Rounded.Add, "Додати операцію", { state.newTx() })
                }
                BankPills(state)
                MonthPanel(state, sums, low)
                Filters(state)
                remember(state.db, state.prefs.categories, state.prefs.aiSort) { state.questions() }.firstOrNull { it.first.id != state.selectedTx }?.let { (t, c) -> SortAsk(state, t, c, named = true) }
                if (state.ops.query.isNotBlank() && list.isNotEmpty()) Found(state, list)
                if (state.db.txs.isEmpty()) Empty(state)
                else if (list.isEmpty()) T("Нічого не знайдено", color = p.sub, modifier = Modifier.padding(10.dp))
                else OpsList(state, list, main >= 740.dp, main >= 700.dp) { closed = null }
            }
            Side(state, sums, open?.takeIf { it.receipt != null && it.receipt != closed && state.bill(it) != null }, Modifier.width(side).fillMaxHeight()) { closed = open?.receipt }
        }
    }
}

/** How much the search has found in all. */
@Composable
private fun Found(state: AppState, list: List<Tx>) {
    val sums = remember(list) { list.filter { !it.isTransfer }.groupBy(state::cur).entries.sortedByDescending { it.value.size }.take(3).map { (c, l) -> Triple(c, l.filter { it.isOut }.sumOf { -it.amount }, l.filter { it.isIn }.sumOf { it.amount }) } }
    Row(Modifier.padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        T(tr("Знайдено: ") + tr(ua.monosync.core.Plural.ops(list.size)), weight = FontWeight.SemiBold)
        sums.forEach { (c, out, got) ->
            if (out > 0) T("−" + Money.format(out, c), weight = FontWeight.SemiBold)
            if (got > 0) T("+" + Money.format(got, c), color = LocalPal.current.good, weight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun MonthPanel(state: AppState, s: MonthSums, low: Boolean) {
    val p = LocalPal.current
    val f = state.ops
    val now = LocalDate.now()
    fun month(ym: YearMonth) { state.ops = f.copy(from = ym.atDay(1), to = ym.atEndOfMonth()) }
    Panel(Modifier.fillMaxWidth(), padding = 0.dp) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 12.dp)) {
            BoxWithConstraints { val bare = maxWidth < 560.dp; Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (bare) 14.dp else 24.dp)) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Step(Icons.Rounded.ChevronLeft, "Попередній місяць") { month(s.ym.minusMonths(1)) }
                        T(DateTimeFormatter.ofPattern("LLLL yyyy", I18n.locale).format(s.ym).replaceFirstChar { it.uppercase() }, color = p.sub, size = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
                        if (s.ym < YearMonth.from(now)) Step(Icons.Rounded.ChevronRight, "Наступний місяць") { month(s.ym.plusMonths(1)) }
                    }
                    BoxWithConstraints { val sum = rolled(-s.spent); T(if (maxWidth < 190.dp) Money.formatShort(sum, s.currency) else Money.format(sum, s.currency), size = if (maxWidth < 150.dp) 22.sp else 28.sp, weight = FontWeight.Bold) }
                }
                Sum(Icons.Rounded.CallReceived, "Надійшло", Money.formatShort(s.income, s.currency), p.good, bare) { state.ops = f.copy(kind = "in", category = null, from = s.ym.atDay(1), to = s.ym.atEndOfMonth()) }
                Sum(Icons.Rounded.SwapHoriz, "Між своїми", Money.formatShort(s.own, s.currency), p.ink, bare) { state.ops = f.copy(kind = "transfer", category = null, from = s.ym.atDay(1), to = s.ym.atEndOfMonth()) }
            } }
            val max = s.days.max().coerceAtLeast(1)
            BoxWithConstraints { val tight = maxWidth < 560.dp; Row(Modifier.padding(top = 6.dp).fillMaxWidth().height(if (low) 58.dp else 92.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                s.days.forEachIndexed { i, v ->
                    val day = s.ym.atDay(i + 1)
                    val picked = f.from == day && f.to == day
                    val on = picked || (f.from != f.to || f.from == null) && day == now
                    val source = remember { MutableInteractionSource() }
                    val hover by source.collectIsHoveredAsState()
                    Column(Modifier.weight(1f).fillMaxHeight().hoverable(source).tap("${day.dayOfMonth}: ${Money.format(v, s.currency)}") { if (picked) month(s.ym) else state.ops = f.copy(from = day, to = day) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        val h = grown((v.toFloat() / max).coerceAtLeast(0.05f), i * 12)
                        Spacer(Modifier.weight((1f - h).coerceAtLeast(0.001f)))
                        Box(Modifier.weight(h.coerceAtLeast(0.001f)).widthIn(max = 24.dp).fillMaxWidth().clip(RoundedCornerShape(7.dp)).background(if (on) p.accent else if (hover) p.sub else if (p.dark) p.panel2 else p.sub.copy(alpha = 0.3f)))
                        T(if (tight && i % 5 != 0 && !on) "" else "${i + 1}", color = if (on || hover) p.ink else p.sub, size = 10.sp, weight = if (on) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.padding(top = 5.dp).wrapContentWidth(unbounded = true))
                    }
                }
            } }
        }
    }
}

@Composable
private fun Step(icon: ImageVector, label: String, go: () -> Unit) =
    Box(Modifier.size(24.dp).clip(CircleShape).tap(label, onClick = go), contentAlignment = Alignment.Center) { Icon(icon, tr(label), tint = LocalPal.current.sub, modifier = Modifier.size(18.dp)) }

@Composable
private fun Sum(icon: ImageVector, title: String, value: String, color: Color, bare: Boolean, go: () -> Unit) {
    val p = LocalPal.current
    Row(Modifier.clip(RoundedCornerShape(20.dp)).tap(onClick = go).padding(4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!bare) Avatar(icon, p.panel2, 36.dp, color)
        Column { T(title, color = p.sub, size = 12.sp); T(value, color = color, size = 17.sp, weight = FontWeight.Bold) }
    }
}

@Composable
private fun Filters(state: AppState) {
    val f = state.ops
    FlowRowCompat {
        listOf("all" to "Усі", "out" to "Витрати", "in" to "Надходження", "transfer" to "Перекази").forEach { (k, l) -> Chip(l, f.kind == k) { state.ops = f.copy(kind = k) } }
        state.account(state.accountFilter)?.let { Chip(it.name + "  ✕", true) { state.accountFilter = null } }
        val list = state.homeCards.map(state::cur).distinct().sortedBy { it.ordinal }
        if (state.accountFilter == null && list.size > 1) CurrencyPills(list, Currency.byIso(f.currency) ?: state.mainCur) { c -> state.ops = f.copy(currency = c.iso.takeIf { c != state.mainCur }) }
        f.category?.let { Chip(tr(it) + "  ✕", true) { state.ops = f.copy(category = null) } }
        Chip("Дата", false) { state.pickDays = true }
        if (f.from != null && f.to != null) Chip(ua.monosync.common.periodName(f.from, f.to, I18n.locale) + "  ✕", true) { state.ops = f.copy(from = null, to = null, currency = null) }
    }
}

@Composable
private fun ColumnScope.OpsList(state: AppState, list: List<Tx>, wide: Boolean, four: Boolean, onOpen: () -> Unit) {
    val p = LocalPal.current
    val days = remember(list) { list.groupBy { state.day(it) } }
    val rows = remember(days) { days.flatMap { (d, l) -> listOf<Any>(d) + l } }
    val scroll = rememberLazyListState()
    // This design has no main page of its own.
    val home = state.style == Style.PANES && state.back == null && state.ops.copy(currency = null) == OpsFilter() && state.accountFilter == null
    LaunchedEffect(state.selectedTx) {
        val i = rows.indexOfFirst { it is Tx && it.id == state.selectedTx }
        if (i >= 0 && scroll.layoutInfo.visibleItemsInfo.none { it.key == state.selectedTx }) scroll.scrollToItem((i - 1).coerceAtLeast(0) + if (home) 1 else 0)
    }
    Panel(Modifier.weight(1f).fillMaxWidth(), padding = 0.dp) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), scroll, contentPadding = PaddingValues(bottom = 8.dp)) {
            if (home) item("home") {
                val cur = Currency.byIso(state.ops.currency) ?: state.mainCur
                CompositionLocalProvider(LocalPal provides p.copy(panel = p.panel2, panel2 = p.panel)) { Box(Modifier.padding(start = 8.dp, end = 8.dp, top = 14.dp)) { HomeInsights(state, cur, 12.dp) } }
            }
            items(rows, key = { if (it is Tx) it.id else "d$it" }) { r ->
                if (r is Tx) OpRow(state, r, r.id == state.selectedTx, wide, four, Modifier.animateItem()) { onOpen(); state.selectedTx = if (state.selectedTx == r.id) null else r.id }
                else if (r is LocalDate) Row(Modifier.animateItem().fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 6.dp)) {
                    T(dayTitle(r), color = p.sub, size = 13.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    val spent = days[r].orEmpty().filter { it.isOut }.groupBy { state.cur(it) }.map { (c, x) -> Money.formatShort(x.sumOf { -it.amount }, c) }
                    if (spent.isNotEmpty()) T("−" + spent.joinToString(" · "), color = p.sub, size = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun OpRow(state: AppState, t: Tx, on: Boolean, wide: Boolean, four: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPal.current
    val a = state.account(t.accountId)
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val fill by androidx.compose.animation.animateColorAsState(p.panel2.copy(alpha = if (on) p.panel2.alpha else if (hover) p.panel2.alpha * 0.45f else 0f))
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(fill)) {
        Row(
            Modifier.fillMaxWidth().hoverable(source).tap(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TxAvatar(state, t, 40.dp)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    T(t.description, size = 15.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
                    if (t.receipt != null || t.photo != null) Icon(Icons.Rounded.ReceiptLong, tr("Чек"), tint = p.link, modifier = Modifier.size(16.dp))
                }
                if (!wide) T("${state.label(t)} · ${a?.name ?: ""} · ${hm(t.time)}", color = p.sub, size = 12.sp)
                else if (!t.note.isNullOrBlank()) T(t.note, color = p.sub, size = 12.sp)
            }
            if (wide) {
                Box(Modifier.width(140.dp)) {
                    Box(Modifier.height(28.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.panel else p.panel2).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) { T(state.label(t), size = 12.sp, weight = FontWeight.Medium) }
                }
                Row(Modifier.width(112.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (a != null) { Thumb(state, a, 28.dp); T(a.name, color = p.sub, size = 13.sp) }
                }
                T(hm(t.time), color = p.sub, size = 13.sp, modifier = Modifier.width(40.dp))
            }
            Box(if (wide) Modifier.width(130.dp) else Modifier, contentAlignment = Alignment.CenterEnd) {
                T(Money.format(t.amount, state.cur(t), signed = true), color = if (t.isIn) p.good else if (t.isTransfer) p.sub else p.ink, size = 15.sp, weight = FontWeight.Bold)
            }
        }
        AnimatedVisibility(on, enter = expandVertically(tween(220)) + fadeIn(tween(220)), exit = shrinkVertically(tween(180)) + fadeOut(tween(120))) { Details(state, t, if (four) 4 else 2) }
    }
}

private class Fact(val title: String, val value: String, val icon: ImageVector? = null, val go: (() -> Unit)? = null)

@Composable
private fun Details(state: AppState, t: Tx, columns: Int) {
    val p = LocalPal.current
    val cur = state.cur(t)
    var note by remember(t.id) { mutableStateOf(t.note ?: "") }
    var kept by remember(t.id) { mutableStateOf(note) }
    fun keepNote() { if (note.trim() != kept.trim() && state.db.txs.any { it.id == t.id }) { kept = note; state.setNote(t.id, note) } }
    // A note that came from another device while nothing was typed here.
    LaunchedEffect(t.note) { if (note == kept) note = t.note ?: ""; kept = t.note ?: "" }
    LaunchedEffect(note) { delay(600); keepNote() }
    DisposableEffect(t.id) { onDispose { keepNote() } }
    var picking by remember(t.id) { mutableStateOf(false) }
    var sure by remember(t.id) { mutableStateOf(false) }
    val same = remember(state.db, t.id) {
        val ym = YearMonth.from(state.day(t)); val from = state.monthStart(ym); val to = state.monthStart(ym.plusMonths(1))
        state.db.txs.filter { it.time in from until to && it.isOut && it.currency == t.currency && it.description == t.description }.sumOf { -it.amount }
    }
    val other = state.account(t.transferId).takeIf { t.isTransfer && state.account(t.accountId) != null }
    val facts = buildList {
        if (t.isTransfer) {
            // Both cards are drawn above when both are known.
            if (other == null) state.account(t.accountId)?.let { a -> add(Fact(if (t.amount > 0) "На картку" else "З картки", a.name, Icons.Rounded.ChevronRight) { state.drill(OpsFilter(kind = "transfer"), a.id) }) }
        } else add(Fact(if (t.tags.isEmpty()) "Категорія" else "Категорії", state.labels(t), if (picking) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore) { picking = !picking })
        if (!t.isTransfer) add(Fact("Картинка", "Змінити", Icons.Rounded.ChevronRight) { state.facing = t.description })
        t.balance?.let { add(Fact("Залишок після", Money.format(it, cur))) }
        if (t.isOut) add(Fact("Тут за місяць", Money.format(same, cur), Icons.Rounded.ChevronRight) { state.drill(OpsFilter.month(YearMonth.from(state.day(t)), "out", currency = t.currency, query = t.description)) })
        if (t.opCurrency != null) add(Fact("Сума операції", t.opAmount?.let { Money.format(it, Currency.byIso(t.opCurrency), signed = true) } ?: Currency.byIso(t.opCurrency)?.code ?: "—"))
        if (t.mcc > 0) add(Fact("MCC", "${t.mcc}" + (Mcc.group(t.mcc)?.let { " · " + tr(it.title) } ?: "")))
        t.comment?.let { add(Fact("Коментар", it)) }
        if (t.receipt == null) t.photo?.let { id -> add(Fact("Чек", "Фото", Icons.Rounded.ChevronRight) { state.photoOpen = id }) }
        add(Fact("Джерело", if (t.id.startsWith("demo")) "Демо-дані" else if (t.id.startsWith("imp:")) "Виписка з файлу" else if (t.id.startsWith("own:")) "Вручну" else "Monobank API"))
    }
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (other != null) TransferPair(state, t, other)
        remember(t, state.db.sorting, state.prefs.categories, state.prefs.aiSort) { state.suggest(t) }?.let { SortAsk(state, t, it, named = false) }
        facts.chunked(columns).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                line.forEach { f ->
                    Row(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(p.panel).tap(enabled = f.go != null) { f.go?.invoke() }.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { T(f.title, color = p.sub, size = 12.sp); T(f.value, weight = FontWeight.SemiBold) }
                        f.icon?.let { Icon(it, null, tint = p.sub, modifier = Modifier.size(18.dp)) }
                    }
                }
                if (line.size < columns && facts.size > columns) repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        AnimatedVisibility(picking) {
            Column(Modifier.clip(RoundedCornerShape(16.dp)).background(p.panel).fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CategoryPicker(state, state.category(t), t.tags, t.category == null) { c, l -> state.setCategory(t.id, c, l) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn("Готово", { picking = false }, primary = true)
                    if (t.category != null || t.tags.isNotEmpty()) Btn("Як було", { state.setCategory(t.id, null, emptyList()); picking = false })
                }
            }
        }
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.panel).padding(horizontal = 16.dp, vertical = 11.dp)) {
            if (note.isEmpty()) T("Додай нотатку", color = p.sub)
            BasicTextField(note, { note = it }, textStyle = TextStyle(color = p.ink, fontSize = 14.sp), cursorBrush = SolidColor(p.accent), modifier = Modifier.fillMaxWidth())
        }
        CompositionLocalProvider(LocalPal provides p.copy(panel2 = p.panel)) {
            FlowRowCompat {
                Btn("Редагувати", { state.draft = t }, icon = Icons.Rounded.Edit)
                if (t.amount > 0 && t.kindNow == "income" && !CashBox.isCash(t.accountId) && state.cashBoxes(t).isNotEmpty()) Btn("Це моя готівка", { state.cashAsked = t }, icon = Icons.Rounded.Payments)
                if (t.isIn && state.salary?.currency == state.cur(t)) (t.id in state.pays).let { on -> Btn(if (on) "Не зарплата" else "Це зарплата", { state.paySay(t, !on) }, icon = Icons.Rounded.Payments) }
                if (t.isOut) {
                    if (state.reading == t.id) Btn("Читаю чек…", {}, icon = Icons.Rounded.Sync, spin = true)
                    else if (t.receipt == null) Btn("Чек", { pickReceipt()?.let { state.readReceipt(t.id, it) } }, icon = Icons.Rounded.AddPhotoAlternate)
                    Btn(if (SubscriptionDetector.key(t.description) in state.db.subs) "Не підписка" else "Це підписка", { state.toggleSub(t) }, icon = Icons.Rounded.EventRepeat)
                    Btn("Це кредит або частини", { state.newLoan(t.description, -t.amount, t.currency, java.time.Instant.ofEpochMilli(t.time).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()) }, icon = Icons.Rounded.Payments)
                }
                if (state.isCashIn(t)) {
                    if (state.slipBusy == t.id) Btn("Читаю чек…", {}, icon = Icons.Rounded.Sync, spin = true)
                    else if (t.photo == null) Btn("Додати чек", { pickReceipt()?.let { state.addPhoto(t.id, it, check = true) } }, icon = Icons.Rounded.AddPhotoAlternate)
                    else Btn("Звірити з чеком", { state.checkSlip(t.id) }, icon = Icons.Rounded.AutoAwesome)
                    if (t.photo != null) Btn("Прибрати чек", { state.setPhoto(t.id, null) }, icon = Icons.Rounded.Close)
                }
                Btn(if (sure) "Точно видалити?" else "Видалити", { if (sure) state.removeTx(t.id) else sure = true }, icon = Icons.Rounded.Delete)
            }
        }
        if (state.isCashIn(t) && t.photo == null) T("Касовий чек або бланк А4. Фото збережеться в операції, а вибраний сервіс ШІ звірить його з нею.", color = p.sub, size = 11.sp, maxLines = 2)
        if (t.isOut && t.receipt == null) T("Фото чека надсилається у вибраний сервіс ШІ. У застосунку воно лишається, лише якщо його зберегти", color = p.sub, size = 11.sp, maxLines = 2)
        state.receiptError?.takeIf { it.first == t.id }?.let { T(it.second, color = p.bad, size = 13.sp, maxLines = 4) }
    }
}

// ---------- right side: receipt, cards, categories ----------

@Composable
private fun Side(state: AppState, s: MonthSums, bill: Tx?, modifier: Modifier, onClose: () -> Unit) {
    val cards = state.cards.filter { !it.hidden || it.id == state.accountFilter }
    BoxWithConstraints(modifier) {
        val h = maxHeight
        val small = bill != null || h < 700.dp
        val cardsMax = if (bill != null) h * 0.32f else h * 0.5f
        val cardsNeed = (if (small) 100.dp + 53.dp * ((cards.size + 1) / 2) else 64.dp + 46.dp * (cards.size + 1)).coerceAtMost(cardsMax)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (bill != null) ReceiptPaper(state, bill, Modifier.fillMaxWidth().heightIn(max = (h - cardsNeed - 28.dp - 150.dp).coerceAtLeast(200.dp)), onClose)
            CardsBox(state, cards, small, Modifier.heightIn(max = cardsMax))
            CategoriesBox(state, s, small, Modifier.weight(1f))
        }
    }
}

@Composable
private fun CardsBox(state: AppState, cards: List<Account>, small: Boolean, modifier: Modifier) {
    val p = LocalPal.current
    Panel(modifier.fillMaxWidth(), padding = 0.dp) {
        Column(Modifier.padding(horizontal = if (small) 14.dp else 10.dp, vertical = 14.dp)) {
            T("Картки", size = 16.sp, weight = FontWeight.Bold, modifier = Modifier.padding(start = if (small) 0.dp else 10.dp, bottom = 8.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(if (small) 7.dp else 2.dp)) {
                val all = state.accountFilter == null
                val dark = if (p.dark) Color(0xFF111111) else Color.White
                if (small) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (all) p.ink else p.panel2).tap { state.accountFilter = null }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (all) Icon(Icons.Rounded.Done, null, tint = dark, modifier = Modifier.size(18.dp))
                        T("Усі картки", color = if (all) dark else p.ink, weight = FontWeight.SemiBold)
                    }
                    cards.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            pair.forEach { a ->
                                val on = state.accountFilter == a.id
                                Row(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (on) p.ink else p.panel2).tap(a.name) { state.accountFilter = if (on) null else a.id }.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                    Thumb(state, a)
                                    Column { T(a.name, color = if (on) dark else p.ink, size = 13.sp, weight = FontWeight.Medium); T(Money.formatShort(a.available(), state.cur(a)), color = if (on) dark else p.sub, size = 12.sp) }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                } else {
                    CardLine("Усі картки", null, all, { Box(Modifier.size(34.dp, 23.dp).clip(RoundedCornerShape(6.dp)).background(p.ink), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Done, null, tint = dark, modifier = Modifier.size(16.dp)) } }) { state.accountFilter = null }
                    cards.forEach { a ->
                        CardMenu(state, a) { CardLine(a.name, Money.formatShort(a.available(), state.cur(a)), state.accountFilter == a.id, { Thumb(state, a, 34.dp) }) { state.accountFilter = if (state.accountFilter == a.id) null else a.id } }
                    }
                }
            }
        }
    }
}

@Composable
private fun CardLine(name: String, sum: String?, on: Boolean, thumb: @Composable () -> Unit, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(15.dp)).background(if (on) p.panel2 else Color.Transparent).tap(onClick = onClick).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        thumb()
        T(name, weight = if (on) FontWeight.SemiBold else FontWeight.Medium, modifier = Modifier.weight(1f))
        sum?.let { T(it, color = p.sub, size = 13.sp) }
    }
}

@Composable
private fun CategoriesBox(state: AppState, s: MonthSums, small: Boolean, modifier: Modifier) {
    val p = LocalPal.current
    val f = state.ops
    Panel(modifier.fillMaxWidth(), padding = 0.dp) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 14.dp)) {
            T("Куди пішли гроші", size = 16.sp, weight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
            if (s.categories.isEmpty()) T("Витрат за цей місяць ще немає", color = p.sub, modifier = Modifier.padding(start = 6.dp))
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val least = if (small) 32.dp else 48.dp
                val list = s.categories.take((maxHeight / least).toInt().coerceAtLeast(1))
                val tall = if (list.isEmpty()) least else (maxHeight / list.size).coerceIn(least, if (small) 48.dp else 76.dp)
                val max = (list.maxOfOrNull { it.second } ?: 1L).coerceAtLeast(1)
                Column {
                    list.forEach { (c, v) ->
                        val on = f.category == c
                        @Composable fun line(m: Modifier) = Box(m.height(6.dp).clip(CircleShape).background(p.panel2)) { Box(Modifier.fillMaxWidth(grown(v.toFloat() / max)).fillMaxHeight().clip(CircleShape).background(categoryTint(c))) }
                        ContextMenuArea(items = { listOf(MenuItem(tr("Змінити іконку"), Icons.Rounded.Edit) { state.editingIcon = c }) }) { Row(
                            Modifier.fillMaxWidth().height(tall).clip(RoundedCornerShape(14.dp)).background(if (on) p.panel2 else Color.Transparent)
                                .tap { state.ops = f.copy(kind = "all", category = if (on) null else c, from = f.from ?: s.ym.atDay(1), to = f.to ?: s.ym.atEndOfMonth()) }.padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (small) 9.dp else 12.dp),
                        ) {
                            Avatar(state.categoryIcon(c), categoryTint(c), if (small) 24.dp else 34.dp)
                            if (small) {
                                T(c, size = 13.sp, modifier = Modifier.width(92.dp)); line(Modifier.weight(1f))
                                T(Money.formatShort(v, s.currency), size = 13.sp, weight = FontWeight.SemiBold)
                            } else Column(Modifier.weight(1f)) {
                                Row { T(c, modifier = Modifier.weight(1f)); T(Money.formatShort(v, s.currency), weight = FontWeight.SemiBold) }
                                line(Modifier.padding(top = 7.dp).fillMaxWidth())
                            }
                        } }
                    }
                }
            }
        }
    }
}

/** New or edited operation over the page. */
@Composable
fun FormSheet(state: AppState, d: Tx) {
    val p = LocalPal.current
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null) { state.draft = null }, contentAlignment = Alignment.Center) {
        val narrow = state.db.txs.none { it.id == d.id } && (state.asksReceipt || state.scanning)
        Box(Modifier.padding(24.dp).width(if (narrow) 460.dp else 660.dp).clip(RoundedCornerShape(28.dp)).background(p.sheet).clickable(interactionSource = null, indication = null) {}.padding(horizontal = 28.dp, vertical = 24.dp)) {
            val fresh = state.db.txs.none { it.id == d.id }
            fun later(never: Boolean) { if (never) state.updatePrefs { it.copy(askReceipt = false) } }
            when {
                fresh && state.asksReceipt -> ReceiptAsk(
                    boardLook(), state.aiConfig.ready, onCamera = null,
                    onPick = { never -> pickReceipt()?.let { later(never); state.scan(it) } },
                    onConnect = { never -> later(never); state.draft = null; state.open(Screen.AI) },
                    onManual = { never -> later(never); state.asksReceipt = false },
                )
                fresh && state.scanning -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    ReceiptScan(boardLook(), Modifier.fillMaxWidth().height(230.dp))
                    T("ШІ читає чек…", size = 18.sp, weight = FontWeight.Bold)
                    Btn("Заповнити вручну", { state.stopScan() })
                }
                else -> TxForm(state, d, fresh) { state.draft = null }
            }
        }
    }
}
