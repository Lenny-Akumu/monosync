package ua.monosync.desktop

import kotlinx.coroutines.delay
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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

/** What an operation repeats as. */
internal class Again(val title: String, val sub: SubRow? = null, val loan: ua.monosync.core.LoanState? = null)

private val services = setOf(4814, 4899, 5734, 5815, 5816, 5817, 5818, 5968, 7372, 7841)

internal fun repeats(db: Db, t: Tx): Again? {
    if (!t.isOut) return null
    val key = SubscriptionDetector.key(t.description)
    loanStates(db).firstOrNull { key in it.loan.match }?.let { return Again(it.loan.name, loan = it) }
    // A shop with one regular sum is still a shop: another sum there does not repeat, unless it is a service or was marked by hand.
    val sure = key in db.subs || t.mcc in services
    return subRows(db).filter { !it.hidden && it.found.key == key && (sure || it.found.currencyIso == t.currency && kotlin.math.abs(it.found.amountMinor + t.amount) <= it.found.amountMinor / 10) }
        .minByOrNull { kotlin.math.abs(it.found.amountMinor + t.amount) + if (it.found.currencyIso == t.currency) 0 else 1_000_000_000L }?.let { Again(it.shown.name, sub = it) }
}

@Composable
internal fun Details(state: AppState, t: Tx, wide: Boolean, onClose: () -> Unit) {
    val p = LocalPal.current
    val cur = state.cur(t)
    val again = remember(state.db, t.id) { repeats(state.db, t) }
    var note by remember(t.id) { mutableStateOf(t.note ?: "") }
    var kept by remember(t.id) { mutableStateOf(note) }
    fun keepNote() { if (note.trim() != kept.trim() && state.db.txs.any { it.id == t.id }) { kept = note; state.setNote(t.id, note) } }
    // A note that came from another device while nothing was typed here.
    LaunchedEffect(t.note) { if (note == kept) note = t.note ?: ""; kept = t.note ?: "" }
    LaunchedEffect(note) { delay(600); keepNote() }
    DisposableEffect(t.id) { onDispose { keepNote() } }
    var edit by remember(t.id) { mutableStateOf("") }
    fun turn(k: String): () -> Unit = { edit = if (edit == k) "" else k }
    val same = remember(state.db, t.id) { spentHere(state, t, 1).last().second }
    val other = state.account(t.transferId).takeIf { t.isTransfer && state.account(t.accountId) != null }
    val here = { state.drill(OpsFilter.month(YearMonth.from(state.day(t)), "out", currency = t.currency, query = t.description)) }

    val facts = buildList {
        // Both cards are drawn above when both are known.
        if (t.isTransfer && other == null) state.account(t.accountId)?.let { a -> add(Fact(if (t.amount > 0) "На картку" else "З картки", a.name) { state.drill(OpsFilter(kind = "transfer"), a.id) }) }
        t.balance?.let { add(Fact("Залишок після", Money.format(it, cur))) }
        if (t.isOut && again == null) add(Fact("Тут за місяць", Money.format(same, cur), here))
        if (t.isOut && t.more.refund > 0) add(Fact("Повернено магазином", Money.format(t.more.refund, cur)))
        if (t.isOut && t.more.shares.isNotEmpty()) add(Fact("Твоя частка", Money.format(t.cost, cur)))
        if (t.opCurrency != null && (again != null || t.isTransfer)) add(Fact("Сума операції", inOther(t)))
        again?.loan?.let { add(Fact("Лишилось сплатити", Money.format(it.left, it.cur)) { state.open(Screen.LOANS) }) }
        if (t.mcc > 0) add(Fact("MCC", "${t.mcc}" + (Mcc.group(t.mcc)?.let { " · " + tr(it.title) } ?: "")))
        t.comment?.let { add(Fact("Коментар", it)) }
        add(Fact("Джерело", if (t.id.startsWith("demo")) "Демо-дані" else if (t.id.startsWith("imp:")) "Виписка з файлу" else if (t.id.startsWith("own:")) "Вручну" else "Monobank API"))
    }
    val acts = buildList {
        if (!t.isTransfer) add(Act("category", Icons.Rounded.Category, Color(0xFF8B7CFF), if (t.tags.isEmpty()) "Категорія" else "Категорії", state.labels(t), false, turn("category")))
        if (t.isOut) {
            add(Act("marks", Icons.Rounded.Sell, Color(0xFFF59E0B), "Мітки", t.more.marks.joinToString(", ").ifEmpty { "Додати" }, t.more.marks.isEmpty(), turn("marks")))
            val owed = t.more.shares.sumOf { it.left }
            add(Act("split", Icons.Rounded.Group, Color(0xFF16A34A), "Розділити", if (t.more.shares.isEmpty()) "Додати" else if (owed > 0) "Винні ${Money.formatShort(owed, cur)}" else "Усе повернуто", t.more.shares.isEmpty(), turn("split")))
            val pick = { pickReceipt()?.let { state.readReceipt(t.id, it) }; Unit }
            add(when {
                state.reading == t.id -> Act("", Icons.Rounded.Sync, Color(0xFF3B82F6), "Чек", "Читаю чек…", false)
                t.receipt != null -> Act("", Icons.Rounded.ReceiptLong, Color(0xFF3B82F6), "Чек", "Додано", false, t.photo?.let { id -> { state.photoOpen = id } })
                t.photo != null -> Act("", Icons.Rounded.ReceiptLong, Color(0xFF3B82F6), "Чек", "Фото", false, { state.photoOpen = t.photo })
                else -> Act("", Icons.Rounded.PhotoCamera, Color(0xFF3B82F6), "Чек", "Додати", true, pick, "Фото чека надсилається у вибраний сервіс ШІ. У застосунку воно лишається, лише якщо його зберегти")
            })
        }
        if (t.isIn) add(Act("back", Icons.Rounded.Undo, Color(0xFF0D9488), "Повернення", t.more.back?.let { b -> b.who?.let { "$it · ${b.title}" } ?: b.title } ?: "Ні", false, turn("back")))
    }

    val editors: @Composable () -> Unit = {
        for (k in listOf("category", "marks", "split", "back")) AnimatedVisibility(edit == k) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.panel).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val look = boardLook()
                when (k) {
                    "category" -> {
                        CategoryPicker(state, state.category(t), t.tags, t.category == null) { c, l -> state.setCategory(t.id, c, l) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Btn("Готово", { edit = "" }, primary = true)
                            if (t.category != null || t.tags.isNotEmpty()) Btn("Як було", { state.setCategory(t.id, null, emptyList()); edit = "" })
                        }
                    }
                    "marks" -> ua.monosync.common.MarksEdit(remember(state.db) { state.markNames }, t.more.marks, look) { l -> state.setExtra(t.id) { it.marked(l) } }
                    "split" -> ua.monosync.common.SplitEdit(-t.amount - t.more.refund, cur, t.more.shares, remember(state.db) { state.people }, look) { l -> state.setExtra(t.id) { it.copy(shares = l) } }
                    else -> ua.monosync.common.BackEdit(t.more.back, cur, look, find = { q -> state.backs(t, q) }) { b -> state.setExtra(t.id) { it.copy(back = b, alone = b == null) } }
                }
            }
        }
    }
    val typing: @Composable (Modifier) -> Unit = { m ->
        Box(m.fillMaxWidth()) {
            if (note.isEmpty()) T("Додай нотатку", color = p.sub)
            BasicTextField(note, { note = it }, textStyle = TextStyle(color = p.ink, fontSize = 14.sp), cursorBrush = SolidColor(p.accent), modifier = Modifier.fillMaxWidth())
        }
    }
    val writing: @Composable (Modifier) -> Unit = { m -> typing(m.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.panel).padding(horizontal = 16.dp, vertical = 13.dp)) }
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = if (again == null && !t.isTransfer) 12.dp else 0.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        state.doubles[t.id]?.let { d ->
            val like = listOfNotNull(tr(d.description), Money.format(d.amount, state.cur(d)), state.account(d.accountId)?.name, hm(d.time)).joinToString(" · ")
            ua.monosync.common.DoubleAsk(like, boardLook()) { state.answerDouble(t.id, it) }
        }
        if (other != null) TransferPair(state, t, other)
        remember(t, state.db.sorting, state.prefs.categories, state.prefs.aiSort) { state.suggest(t) }?.let { SortAsk(state, t, it, named = false) }
        when {
            t.isTransfer -> { Plate(Modifier.fillMaxWidth()) { FactList(facts) }; writing(Modifier); Foot(state, t, again) }
            again != null -> {
                val list: @Composable (Modifier) -> Unit = { m -> Plate(m, 0.dp) { acts.forEachIndexed { i, a -> if (i > 0) Line(); ActRow(a, edit == a.key && a.key != "") }; Line(); typing(Modifier.padding(horizontal = 16.dp, vertical = 15.dp)) } }
                val chart: @Composable (Modifier) -> Unit = { m -> Plate(m) { Months(state, t, here); Spacer(Modifier.height(6.dp)); FactList(facts) } }
                if (wide) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) { list(Modifier.weight(1f).fillMaxHeight()); chart(Modifier.weight(1f).fillMaxHeight()) }
                else { list(Modifier.fillMaxWidth()); chart(Modifier.fillMaxWidth()) }
                editors(); Foot(state, t, again)
            }
            else -> {
                val info: @Composable (Modifier) -> Unit = { m -> Plate(m) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).tap("Згорнути", onClick = onClose), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TxAvatar(state, t, 46.dp)
                        Column(Modifier.weight(1f)) { T(t.description, size = 17.sp, weight = FontWeight.SemiBold, maxLines = 2); T(listOfNotNull(hm(t.time), state.account(t.accountId)?.name).joinToString(" · "), color = p.sub, size = 13.sp) }
                    }
                    T(Money.format(t.amount, cur, signed = true), size = 32.sp, weight = FontWeight.Bold, color = if (t.isIn) p.good else p.ink, modifier = Modifier.padding(top = 14.dp))
                    if (t.opCurrency != null) T(inOther(t), color = p.sub)
                    Spacer(Modifier.height(10.dp)); Spacer(Modifier.weight(1f, fill = false))
                    FactList(facts)
                } }
                val side: @Composable (Modifier, Int) -> Unit = { m, n -> Column(m, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    acts.chunked(n).forEach { l -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { l.forEach { ActTile(it, edit == it.key && it.key != "", Modifier.weight(1f)) } } }
                    writing(if (wide) Modifier.weight(1f) else Modifier.heightIn(min = 64.dp))
                } }
                if (wide) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) { info(Modifier.weight(0.38f).fillMaxHeight()); side(Modifier.weight(0.62f).fillMaxHeight(), if (p.cash) 4 else 2) }
                else { info(Modifier.fillMaxWidth()); side(Modifier.fillMaxWidth(), 2) }
                editors(); Foot(state, t, again)
            }
        }
        if (state.isCashIn(t) && t.photo == null) T("Касовий чек або бланк А4. Фото збережеться в операції, а вибраний сервіс ШІ звірить його з нею.", color = p.sub, size = 11.sp, maxLines = 2)
        state.receiptError?.takeIf { it.first == t.id }?.let { T(it.second, color = p.bad, size = 13.sp, maxLines = 4) }
    }
}

private class Fact(val title: String, val value: String, val go: (() -> Unit)? = null)
private class Act(val key: String, val icon: ImageVector, val color: Color, val title: String, val value: String, val empty: Boolean, val go: (() -> Unit)? = null, val hint: String? = null)

private fun inOther(t: Tx) = t.opAmount?.let { Money.format(it, Currency.byIso(t.opCurrency), signed = true) } ?: Currency.byIso(t.opCurrency)?.code ?: "—"

/** What went to this shop in each of the last [n] months, up to the month of [t]. */
private fun spentHere(state: AppState, t: Tx, n: Int): List<Pair<YearMonth, Long>> {
    val last = YearMonth.from(state.day(t)); val key = SubscriptionDetector.key(t.description)
    val from = state.monthStart(last.minusMonths(n - 1L)); val to = state.monthStart(last.plusMonths(1))
    val sums = state.db.txs.filter { it.time in from until to && it.isOut && it.currency == t.currency && (it.description == t.description || n > 1 && SubscriptionDetector.key(it.description) == key) }
        .groupBy { YearMonth.from(state.day(it)) }.mapValues { (_, l) -> l.sumOf { it.cost } }
    return (n - 1 downTo 0).map { last.minusMonths(it.toLong()) }.map { it to (sums[it] ?: 0L) }
}

@Composable
private fun Plate(modifier: Modifier, pad: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(LocalPal.current.panel).padding(pad), content = content)

@Composable
private fun Line() = Box(Modifier.fillMaxWidth().height(1.dp).background(LocalPal.current.panel2))

@Composable
private fun FactList(facts: List<Fact>) {
    val p = LocalPal.current
    facts.forEach { f ->
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).tap(enabled = f.go != null) { f.go?.invoke() }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            T(f.title, color = p.sub, size = 13.sp)
            Box(Modifier.weight(1f).padding(start = 14.dp), contentAlignment = Alignment.CenterEnd) { T(f.value, size = 13.sp, weight = FontWeight.SemiBold) }
            if (f.go != null) Icon(Icons.Rounded.ChevronRight, null, tint = p.sub, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun ActRow(a: Act, open: Boolean) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().tap(a.hint, enabled = a.go != null) { a.go?.invoke() }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(a.color), contentAlignment = Alignment.Center) { Icon(a.icon, null, tint = Color.White, modifier = Modifier.size(19.dp)) }
        T(a.title, weight = FontWeight.SemiBold)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { T(a.value, color = if (a.empty) p.link else p.sub, weight = if (a.empty) FontWeight.SemiBold else FontWeight.Normal) }
        if (a.go != null) Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ChevronRight, null, tint = p.sub, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun ActTile(a: Act, open: Boolean, modifier: Modifier) {
    val p = LocalPal.current
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(p.panel).tap(a.hint, enabled = a.go != null) { a.go?.invoke() }.padding(horizontal = 14.dp, vertical = 13.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(a.icon, null, tint = a.color, modifier = Modifier.size(24.dp)); Spacer(Modifier.weight(1f))
            if (a.go != null) Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ChevronRight, null, tint = p.sub, modifier = Modifier.size(18.dp))
        }
        T(a.title, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
        T(a.value, color = if (a.empty) p.link else p.sub, size = 12.sp)
    }
}

/** Bars of the last months for something that repeats. */
@Composable
private fun ColumnScope.Months(state: AppState, t: Tx, go: () -> Unit) {
    val p = LocalPal.current
    val cur = state.cur(t)
    val list = remember(state.db, t.id) { spentHere(state, t, 6) }
    val max = list.maxOf { it.second }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).tap(onClick = go), verticalAlignment = Alignment.CenterVertically) {
        T("Тут за місяць", weight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); T(Money.format(list.last().second, cur), weight = FontWeight.Bold)
        Icon(Icons.Rounded.ChevronRight, null, tint = p.sub, modifier = Modifier.size(18.dp))
    }
    Row(Modifier.padding(top = 10.dp).fillMaxWidth().height(118.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        list.forEachIndexed { i, (ym, v) ->
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                val h = grown((v.toFloat() / max).coerceAtLeast(0.03f), i * 40); val now = i == list.lastIndex
                Spacer(Modifier.weight((1f - h).coerceAtLeast(0.001f)))
                T(if (v == 0L) "" else Money.formatShort(v, cur), color = if (now) p.ink else p.sub, size = 11.sp, weight = if (now) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.wrapContentWidth(unbounded = true))
                Box(Modifier.padding(top = 4.dp).weight(h.coerceAtLeast(0.001f)).widthIn(max = 40.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (now) p.accent else if (p.dark) p.panel2 else p.sub.copy(alpha = 0.3f)))
                T(DateTimeFormatter.ofPattern("LLL", I18n.locale).format(ym).trimEnd('.'), color = p.sub, size = 11.sp, modifier = Modifier.padding(top = 5.dp))
            }
        }
    }
}

/** One bar: on the left what the operation may be, on the right the main buttons. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Foot(state: AppState, t: Tx, again: Again?) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    var about by remember(t.id) { mutableStateOf(state.aboutOp) }
    Bar(state, t, again, about) { about = if (about == it) "" else it }
    if (t.isOut && about != "") {
        val see = remember { BringIntoViewRequester() }
        LaunchedEffect(about) { delay(60); see.bringIntoView() }
        Box(Modifier.bringIntoViewRequester(see)) { if (about == "sub") AboutSub(state, t, again?.sub) else AboutLoan(state, again?.loan) }
    }
}

private fun dated(d: LocalDate) = DateTimeFormatter.ofPattern("d MMMM yyyy", I18n.locale).format(d)

/** What is known about the subscription. */
@Composable
private fun AboutSub(state: AppState, t: Tx, r: SubRow?) = Plate(Modifier.fillMaxWidth()) {
    val p = LocalPal.current
    if (r == null) { T("Для витрат, що повторюються: Netflix, хмара, зв'язок. Застосунок порахує, скільки вони коштують за рік, і нагадає про списання.", color = p.sub, size = 13.sp, maxLines = 4); return@Plate }
    val s = r.shown; val cur = Currency.byIso(s.currencyIso)
    val paid = remember(state.db, r) { state.db.txs.filter { it.isOut && it.currency == s.currencyIso && SubscriptionDetector.key(it.description) == r.found.key }.sumOf { -it.amount } }
    val times = when (s.period) { ua.monosync.core.Period.WEEKLY -> 52; ua.monosync.core.Period.MONTHLY -> 12; else -> 1 }
    FactList(listOf(
        Fact("Сума", Money.format(s.amountMinor, cur) + " " + tr(s.period.title)),
        Fact("Наступне списання", dated(r.due)),
        Fact("Виходить за рік", Money.format(s.amountMinor * times, cur)),
        Fact("Сплачено за весь час", Money.format(paid, cur)),
    ))
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Soft("Змінити", Icons.Rounded.Edit) { state.editingSub = r }
        Soft("Усі підписки", Icons.Rounded.EventRepeat) { state.open(Screen.SUBS) }
    }
}

/** How much of the credit is paid and what comes next. */
@Composable
private fun AboutLoan(state: AppState, l: ua.monosync.core.LoanState?) = Plate(Modifier.fillMaxWidth()) {
    val p = LocalPal.current
    if (l == null) { T("Для кредиту чи оплати частинами. Застосунок покаже, скільки вже сплачено, скільки лишилось і коли наступний платіж.", color = p.sub, size = 13.sp, maxLines = 4); return@Plate }
    Row(verticalAlignment = Alignment.CenterVertically) {
        T(l.loan.name, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); T("${Money.format(l.paid, l.cur)} / ${Money.format(l.total, l.cur)}", color = p.sub, size = 13.sp)
    }
    Box(Modifier.padding(vertical = 10.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(p.panel2)) {
        Box(Modifier.fillMaxWidth(grown((l.paid.toFloat() / l.total.coerceAtLeast(1)).coerceIn(0f, 1f))).fillMaxHeight().clip(CircleShape).background(p.accent))
    }
    FactList(listOfNotNull(
        l.next?.let { Fact("Наступний платіж", dated(it) + " · " + Money.format(l.nextSum, l.cur)) },
        Fact("Платежів", "${l.paidCount} / ${l.loan.count}"),
        Fact("Лишилось сплатити", Money.format(l.left, l.cur)),
        if (l.overpay > 0) Fact("Переплата", Money.format(l.overpay, l.cur)) else null,
        Fact("Останній платіж", dated(l.last)),
    ))
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Soft("Змінити", Icons.Rounded.Edit) { state.editingLoan = l.loan }
        Soft("Усі кредити", Icons.Rounded.Payments) { state.open(Screen.LOANS) }
    }
}

@Composable
private fun Bar(state: AppState, t: Tx, again: Again?, about: String, onAbout: (String) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val p = LocalPal.current
    var sure by remember(t.id) { mutableStateOf(false) }
    val salary = t.isIn && state.salary?.currency == state.cur(t)
    val more: @Composable () -> Unit = {
        FlowRowCompat {
            if (t.amount > 0 && t.kindNow == "income" && !CashBox.isCash(t.accountId) && state.cashBoxes(t).isNotEmpty()) Soft("Це моя готівка", Icons.Rounded.Payments) { state.cashAsked = t }
            if (state.isCashIn(t)) {
                if (state.slipBusy == t.id) Soft("Читаю чек…", Icons.Rounded.Sync)
                else if (t.photo == null) Soft("Додати чек", Icons.Rounded.AddPhotoAlternate) { pickReceipt()?.let { state.addPhoto(t.id, it, check = true) } }
                else Soft("Звірити з чеком", Icons.Rounded.AutoAwesome) { state.checkSlip(t.id) }
                if (t.photo != null) { Soft("Чек", Icons.Rounded.ReceiptLong) { state.photoOpen = t.photo }; Soft("Прибрати чек", Icons.Rounded.Close) { state.setPhoto(t.id, null) } }
            }
            if (salary) (t.id in state.pays).let { on -> Soft(if (on) "Не зарплата" else "Це зарплата", Icons.Rounded.Payments) { state.paySay(t, !on) } }
            if (t.isOut) {
                YesNo("Підписка", again?.sub != null, about == "sub", { onAbout("sub") }) { state.saySub(t, it) }
                YesNo("Кредит/ОЧ", again?.loan != null, about == "loan", { onAbout("loan") }) { state.sayLoan(t, it) }
            }
        }
    }
    val main: @Composable (Modifier, Modifier) -> Unit = { m, each ->
        Row(m, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(each.height(40.dp).clip(RoundedCornerShape(20.dp)).background(if (sure) p.bad else p.panel).tap { if (sure) state.removeTx(t.id) else sure = true }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                val ink = if (sure) Color.White else p.bad
                Icon(Icons.Rounded.DeleteOutline, null, tint = ink, modifier = Modifier.size(18.dp)); T(if (sure) "Точно видалити?" else "Видалити", color = ink, weight = FontWeight.SemiBold)
            }
            Row(each.height(40.dp).clip(RoundedCornerShape(20.dp)).background(p.accent).tap { state.draft = t }.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                Icon(Icons.Rounded.Edit, null, tint = p.onAccent, modifier = Modifier.size(18.dp)); T("Редагувати", color = p.onAccent, weight = FontWeight.SemiBold)
            }
        }
    }
    if (maxWidth >= if (p.cash) 620.dp else 700.dp) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Box(Modifier.weight(1f)) { more() }; main(Modifier, Modifier) }
    else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { more(); main(Modifier.fillMaxWidth(), Modifier.weight(1f)) }
}

/** A cross and a tick like the currency switch; the title shows what is known about it. */
@Composable
private fun YesNo(title: String, on: Boolean, open: Boolean, onTitle: () -> Unit, say: (Boolean) -> Unit) {
    val p = LocalPal.current
    Row(Modifier.height(40.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.clip(CircleShape).background(p.panel).padding(4.dp)) {
            listOf(false, true).forEach { yes ->
                val here = yes == on
                Box(Modifier.height(32.dp).width(38.dp).clip(CircleShape).background(animateColorAsState(if (!here) p.ink.copy(alpha = 0f) else if (yes) p.accent else p.ink.copy(alpha = 0.16f)).value).tap(if (yes) "Так" else "Ні") { if (!here) say(yes) }, contentAlignment = Alignment.Center) {
                    Icon(if (yes) Icons.Rounded.Check else Icons.Rounded.Close, null, tint = if (here && yes) p.onAccent else if (here) p.ink else p.sub, modifier = Modifier.size(18.dp))
                }
            }
        }
        Row(Modifier.clip(RoundedCornerShape(10.dp)).tap("Детальніше", onClick = onTitle).padding(start = 9.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            T(title, size = 13.sp, weight = FontWeight.SemiBold)
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = p.sub, modifier = Modifier.size(16.dp))
        }
    }
}

/** A quiet button with only an outline. */
@Composable
private fun Soft(text: String, icon: ImageVector, go: (() -> Unit)? = null) {
    val p = LocalPal.current
    Row(
        Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).border(1.dp, p.sub.copy(alpha = 0.35f), RoundedCornerShape(20.dp)).tap(enabled = go != null) { go?.invoke() }.padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) { Icon(icon, null, tint = p.sub, modifier = Modifier.size(17.dp)); T(text, size = 13.sp, weight = FontWeight.Medium) }
}
