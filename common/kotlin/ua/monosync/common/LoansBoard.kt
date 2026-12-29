package ua.monosync.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.Currency
import ua.monosync.core.Loan
import ua.monosync.core.LoanHint
import ua.monosync.core.LoanShot
import ua.monosync.core.LoanState
import ua.monosync.core.Loans
import ua.monosync.core.Money
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Colours and type of the screen the credits are drawn on. */
class BoardLook(
    val text: TextStyle, val number: TextStyle, val ink: Color, val sub: Color, val panel: Color, val soft: Color, val accent: Color, val onAccent: Color,
    val bad: Color, val good: Color, val radius: Dp, val locale: Locale, val tr: (String) -> String,
)

class CardDebt(val name: String, val debt: Long, val limit: Long, val currency: Currency)

class LoanActions(val add: () -> Unit, val edit: (Loan) -> Unit, val pay: (LoanState) -> Unit, val take: (LoanHint) -> Unit, val skip: (LoanHint) -> Unit)

@Composable
internal fun BoardLook.say(s: String, size: Int = 14, color: Color = ink, weight: FontWeight = FontWeight.Normal, modifier: Modifier = Modifier, lines: Int = 1) =
    BasicText(tr(s), modifier, text.copy(color = color, fontSize = size.sp, lineHeight = (size * 1.3f).sp, fontWeight = weight), maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable
internal fun BoardLook.num(s: String, size: Int, color: Color = ink) =
    BasicText(s, style = number.copy(color = color, fontSize = size.sp, lineHeight = (size * 1.2f).sp, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
internal fun BoardLook.button(s: String, main: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.clip(CircleShape).background(if (main) accent else soft).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp), contentAlignment = Alignment.Center,
) { say(s, 14, if (main) onAccent else ink, FontWeight.SemiBold) }

fun loanTint(l: Loan, index: Int): Color = l.color?.let(Accent::parse) ?: jarTint(index + 2)

/** One segment for each payment; long credits get a plain bar. */
@Composable
fun LoanSteps(part: Float, count: Int, tint: Color, back: Color, modifier: Modifier = Modifier) {
    var seen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val run = remember { Animatable(if (seen) part.coerceIn(0f, 1f) else 0f) }
    LaunchedEffect(part) { seen = true; run.animateTo(part.coerceIn(0f, 1f), tween(700)) }
    Box(modifier.drawBehind {
        val n = if (count in 1..36) count else 1
        val gap = if (n > 24) 2.dp.toPx() else 4.dp.toPx()
        val w = (size.width - gap * (n - 1)) / n
        val r = CornerRadius(minOf(size.height / 2, w / 2))
        for (i in 0 until n) {
            val x = i * (w + gap)
            drawRoundRect(back, Offset(x, 0f), Size(w, size.height), r)
            val f = (run.value * n - i).coerceIn(0f, 1f)
            if (f > 0.02f) drawRoundRect(tint, Offset(x, 0f), Size(w * f, size.height), r)
        }
    })
}

@Composable
fun LoansBoard(list: List<LoanState>, debts: List<CardDebt>, hints: List<LoanHint>, wide: Boolean, look: BoardLook, act: LoanActions, modifier: Modifier = Modifier) {
    val gap = if (wide) 16.dp else 10.dp
    val live = list.filter { !it.done }
    val now = YearMonth.now()
    fun by(v: (LoanState) -> Long) = live.groupBy { it.cur }.map { (c, l) -> c to l.sumOf(v) }.sortedBy { it.first.ordinal }
    fun date(d: LocalDate) = DateTimeFormatter.ofPattern(if (d.year == now.year) "d MMMM" else "d MMMM yyyy", look.locale).format(d)
    fun month(d: LocalDate) = DateTimeFormatter.ofPattern("LLL yyyy", look.locale).format(d)

    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        hints.forEach { h ->
            Slab(look, look.soft) {
                val c = Currency.byIso(h.currency) ?: Currency.UAH
                look.say(if (h.parts) "Схоже на оплату частинами" else "Схоже на платіж за кредитом", 13, look.sub)
                look.say(h.title, 17, weight = FontWeight.SemiBold, lines = 2)
                look.say(if (h.seen > 1) "${Money.formatShort(h.payment, c)}, платежів знайдено: ${h.seen}" else Money.formatShort(h.payment, c), 14, look.sub)
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    look.button("Додати", true) { act.take(h) }
                    look.button("Це не кредит", false) { act.skip(h) }
                }
            }
        }

        if (live.isNotEmpty()) {
            val next = live.filter { it.next != null }.minByOrNull { it.next!! }
            val facts = listOf<Triple<String, List<String>, Color?>>(
                Triple("Лишилось сплатити", by { it.left }.map { (c, v) -> Money.formatShort(v, c) }, null),
                Triple("Ще цього місяця", by { it.due(now) }.map { (c, v) -> Money.formatShort(v, c) }, null),
                Triple("Найближчий платіж", listOf(next?.next?.let(::date) ?: "—"), look.bad.takeIf { next?.late == true }),
                Triple("Останній платіж", listOf(live.maxOf { it.last }.let(::month)), null),
            )
            facts.chunked(if (wide) 4 else 2).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { (title, values, color) ->
                        Slab(look, look.panel, Modifier.weight(1f).fillMaxHeight()) {
                            look.say(title, 13, look.sub, lines = 2)
                            values.forEach { look.num(it, if (values.size > 1) 17 else if (wide) 21 else 19, color ?: look.ink) }
                        }
                    }
                }
            }
        }

        list.forEachIndexed { i, s -> LoanPanel(s, loanTint(s.loan, i), wide, look, ::date, act) }

        debts.forEach { d ->
            Slab(look, look.panel) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        look.say(d.name, 17, weight = FontWeight.SemiBold)
                        look.say("Борг за кредитним лімітом", 13, look.sub)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        look.num(Money.formatShort(d.debt, d.currency), 21)
                        look.say("ліміт ${Money.formatShort(d.limit, d.currency)}", 13, look.sub)
                    }
                }
                LoanSteps(d.debt.toFloat() / d.limit.coerceAtLeast(1), 1, look.bad, look.soft, Modifier.padding(top = 12.dp).fillMaxWidth().height(10.dp))
            }
        }

        if (list.isEmpty()) Slab(look, look.panel) {
            look.say(if (debts.isEmpty()) "Кредитів поки немає" else "Додай кредит або оплату частинами", 18, weight = FontWeight.SemiBold, lines = 2)
            look.say("Додай покупку частинами, розстрочку чи кредит: monosync покаже, скільки лишилось, нагадає про платіж і сам відмітить його в операціях.", 14, look.sub, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp), lines = 6)
            look.button("Додати", true, onClick = act.add)
        }
    }
}

@Composable
internal fun Slab(look: BoardLook, back: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, body: @Composable () -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(look.radius)).background(back).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(18.dp)) { body() }

@Composable
private fun LoanPanel(s: LoanState, tint: Color, wide: Boolean, look: BoardLook, date: (LocalDate) -> String, act: LoanActions) {
    val l = s.loan
    Slab(look, look.panel, Modifier.spot(l.name), onClick = { act.edit(l) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                look.say(l.name, if (wide) 20 else 17, weight = FontWeight.SemiBold)
                look.say((if (l.parts) "Частинами" else "Кредит"), 13, look.sub)
            }
            Column(horizontalAlignment = Alignment.End) {
                look.num(if (s.done) Money.formatShort(s.total, s.cur) else Money.formatShort(s.left, s.cur), if (wide) 28 else 22, if (s.done) look.good else look.ink)
                look.say(if (s.done) "Сплачено повністю" else "з ${Money.formatShort(s.total, s.cur)}", 13, if (s.done) look.good else look.sub)
            }
        }
        LoanSteps(if (s.done) 1f else s.paid.toFloat() / s.total.coerceAtLeast(1), l.count, tint, look.soft, Modifier.padding(vertical = 14.dp).fillMaxWidth().height(if (wide) 14.dp else 11.dp))
        if (!s.done) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                look.say((if (s.late) look.tr("Прострочено з ${date(s.next!!)}") else date(s.next!!)) + " · " + Money.formatShort(s.nextSum, s.cur), 15, if (s.late) look.bad else look.ink, FontWeight.SemiBold, lines = 2)
                look.say("${s.paidCount} з ${l.count} платежів", 13, look.sub)
                if (s.overpay > 0) look.say("Переплата ${Money.formatShort(s.overpay, s.cur)}", 13, look.sub)
            }
            look.button("Сплачено", false) { act.pay(s) }
        }
    }
}

private val dates = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private fun parse(s: String): LocalDate? = s.trim().replace('/', '.').split('.').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 3 }
    ?.let { (d, m, y) -> runCatching { LocalDate.of(if (y < 100) 2000 + y else y, m, d) }.getOrNull() }

private fun digits(v: String) = v.filter { it.isDigit() || it == '.' || it == ',' }.take(12)
private fun plain(v: Long) = if (v <= 0) "" else Money.toDecimal(v).stripTrailingZeros().toPlainString()

/** Fills the form from a screenshot; [paste] is there when the clipboard can hold one. */
class LoanScan(val busy: Boolean, val error: String?, val ready: Boolean, val shot: LoanShot?, val pick: () -> Unit, val connect: () -> Unit, val paste: (() -> Unit)? = null)

/** Adds or changes a credit; [state] is how it goes now. The fields scroll, the buttons stay in sight. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoanForm(loan: Loan, state: LoanState?, currencies: List<Currency>, look: BoardLook, modifier: Modifier = Modifier, scan: LoanScan? = null, title: @Composable () -> Unit = {}, onRemove: (() -> Unit)?, onClose: () -> Unit, onSave: (Loan) -> Unit) {
    var base by remember { mutableStateOf(loan) }
    var filled by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf(false) }
    var tints by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(loan.name) }
    var parts by remember { mutableStateOf(loan.parts) }
    var cur by remember { mutableStateOf(loan.currency) }
    var sum by remember { mutableStateOf(plain(loan.sum)) }
    var count by remember { mutableStateOf(if (loan.count > 0) "${loan.count}" else "") }
    var payment by remember { mutableStateOf(plain(loan.payment)) }
    var own by remember { mutableStateOf(loan.payment > 0) }
    var rate by remember { mutableStateOf("") }
    var first by remember { mutableStateOf(LocalDate.ofEpochDay(loan.first).format(dates)) }
    var was by remember { mutableStateOf(state?.paidCount?.takeIf { it > 0 }?.toString() ?: "") }
    var paid by remember { mutableStateOf(was) }
    var color by remember { mutableStateOf(loan.color?.let(Accent::parse)) }

    val n = count.toIntOrNull()?.takeIf { it in 1..600 }
    val s = Money.parseMinor(sum)?.takeIf { it > 0 }
    val r = rate.replace(',', '.').toDoubleOrNull() ?: 0.0
    val worked = if (n != null && s != null) (if (parts) Loans.withFee(s, n, r) else Loans.annuity(s, n, r)) else null
    val pay = if (own) Money.parseMinor(payment)?.takeIf { it > 0 } else worked
    val day = parse(first)
    val ok = name.isNotBlank() && n != null && pay != null && day != null
    val symbol = (Currency.byIso(cur) ?: Currency.UAH).symbol

    fun draft(): Loan {
        val l = base.copy(name = name.trim(), parts = parts, currency = cur, sum = s ?: ((pay ?: 0) * (n ?: 0)), count = n ?: 0, payment = pay ?: 0, first = day?.toEpochDay() ?: base.first, color = color?.let(Accent::hex))
        return if (paid == was) l else Loans.withPaid(l, paid.toIntOrNull(), LocalDate.now())
    }
    fun stateOf(l: Loan) = LoanState(l, state?.ops.orEmpty().filter { l.since == 0L || it.day > l.since }, LocalDate.now())
    LaunchedEffect(scan?.shot) {
        val l = scan?.shot?.over(draft(), LocalDate.now()) ?: return@LaunchedEffect
        base = l
        name = l.name; parts = l.parts; cur = l.currency; sum = plain(l.sum); count = if (l.count > 0) "${l.count}" else ""; payment = plain(l.payment); own = l.payment > 0; rate = ""
        first = LocalDate.ofEpochDay(l.first).format(dates)
        was = if (l.count > 0) "${stateOf(l).paidCount}" else ""; paid = was
        filled = true
    }

    @Composable
    fun field(title: String, value: String, hint: String, modifier: Modifier = Modifier, onValue: (String) -> Unit) = Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        look.say(title, 13, look.sub)
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(look.soft).padding(horizontal = 14.dp, vertical = 12.dp)) {
            if (value.isEmpty()) look.say(hint, 16, look.sub.copy(alpha = 0.6f))
            BasicTextField(value, onValue, Modifier.fillMaxWidth(), singleLine = true, textStyle = look.text.copy(color = look.ink, fontSize = 16.sp), cursorBrush = SolidColor(look.accent))
        }
    }
    Column(modifier) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            title()
            if (scan != null) ScanRow(scan, filled, look)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    look.button("Частинами", parts) { parts = true }
                    look.button("Кредит", !parts) { parts = false }
                }
                if (currencies.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    currencies.forEach { c -> look.button(c.symbol, c.iso == cur) { cur = c.iso } }
                }
            }
            field("Назва", name, if (parts) "Наприклад, ноутбук" else "Наприклад, авто") { name = it.take(40) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                field(if (parts) "Ціна, $symbol" else "Сума кредиту, $symbol", sum, "0", Modifier.weight(1f)) { sum = digits(it) }
                field("Платежів усього", count, "10", Modifier.weight(1f)) { count = it.filter(Char::isDigit).take(3) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                field(if (parts) "Комісія на місяць, %" else "Ставка на рік, %", rate, "0", Modifier.weight(1f)) { rate = digits(it).take(5); own = false }
                field("Платіж, $symbol", if (own) payment else worked?.let(::plain) ?: "", "0", Modifier.weight(1f)) { payment = digits(it); own = payment.isNotEmpty() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                field("Перший платіж", first, "15.01.2027", Modifier.weight(1f)) { v -> first = v.filter { it.isDigit() || it in "./" }.take(10) }
                field("Уже сплачено платежів", paid, if (loan.match.isEmpty()) "0" else look.tr("Порахує сам"), Modifier.weight(1f)) { paid = it.filter(Char::isDigit).take(3) }
            }
            if (pay != null && n != null) {
                val total = Loans.total(Loan("", "", cur, s ?: pay * n, pay, n, 0))
                val over = total - (s ?: total)
                look.say(look.tr("Усього ${Money.formatShort(total, Currency.byIso(cur) ?: Currency.UAH)}") + if (over > 0) ", " + look.tr("переплата ${Money.formatShort(over, Currency.byIso(cur) ?: Currency.UAH)}") else "", 14, if (over > 0) look.bad else look.good, FontWeight.SemiBold)
            }
            if (ok) Schedule(remember(base, count, payment, sum, first, paid, cur) { stateOf(draft()) }, opened, look) { opened = !opened }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(look.soft).clickable { tints = !tints }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                look.say("Колір", 15, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Box(Modifier.size(18.dp).clip(CircleShape).background(color ?: jarTint(2)))
                look.say(if (tints) "  ▴" else "  ▾", 13, look.sub)
            }
            if (tints) TintPicker(color, jarTint(2), PickerInk(look.text, look.ink, look.sub, look.soft, look.tr)) { color = it }
        }
        FlowRow(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            look.button("Зберегти", ok) {
                if (ok) onSave(draft())
            }
            look.button("Скасувати", false, onClick = onClose)
            if (onRemove != null) look.button("Видалити", false, onClick = onRemove)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScanRow(scan: LoanScan, filled: Boolean, look: BoardLook) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(look.accent.copy(alpha = 0.12f)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val text = when {
            scan.busy -> "ШІ читає скріншот…"
            scan.error != null -> scan.error
            filled -> "Дані зі скріншота внесено. Перевір і збережи"
            else -> "Зніми екран із деталями кредиту в банку, а ШІ сам заповнить дані та історію платежів"
        }
        look.say(text, 14, if (scan.error != null && !scan.busy) look.bad else look.ink, lines = 5)
        if (!scan.busy) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (scan.ready) {
                look.button(if (filled) "Ще один скріншот" else "Вибрати скріншот", !filled, onClick = scan.pick)
                scan.paste?.let { look.button("Вставити", false, onClick = it) }
            } else look.button("Підключити ШІ", true, onClick = scan.connect)
        }
    }

/** Every payment of a credit, past and planned. */
@Composable
private fun Schedule(s: LoanState, opened: Boolean, look: BoardLook, onToggle: () -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(look.soft).clickable(onClick = onToggle).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            look.say("Платежі", 15, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            look.say("${s.paidCount} з ${s.loan.count}", 13, look.sub)
            look.say(if (opened) "  ▴" else "  ▾", 13, look.sub)
        }
        if (opened) s.schedule.forEachIndexed { i, p ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(if (p.paid) look.good else look.sub.copy(alpha = 0.35f)))
                look.say(p.day.format(dates), 14, if (p.paid || i == s.paidCount) look.ink else look.sub, modifier = Modifier.weight(1f))
                if (i == s.paidCount) look.say(if (s.late) "Прострочено" else "Наступний", 12, if (s.late) look.bad else look.accent, FontWeight.SemiBold)
                look.say(Money.format(p.sum, s.cur), 14, if (p.paid || i == s.paidCount) look.ink else look.sub, FontWeight.Medium)
            }
        }
    }
