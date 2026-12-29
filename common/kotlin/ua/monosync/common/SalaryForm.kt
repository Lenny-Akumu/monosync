package ua.monosync.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import ua.monosync.core.Currency
import ua.monosync.core.Missed
import ua.monosync.core.Money
import ua.monosync.core.PaidBy
import ua.monosync.core.PayPart
import ua.monosync.core.Rate
import ua.monosync.core.Salary
import ua.monosync.core.ai.AiTx

/** A payment being typed: its sums as text and the days of the month. */
private class PartDraft(p: PayPart?) {
    var from by mutableStateOf(p?.let { typed(it.from) }.orEmpty())
    var to by mutableStateOf(p?.let { typed(it.to) }.orEmpty())
    var days by mutableStateOf(p?.days.orEmpty())
    val part: PayPart? get() {
        val a = minor(from); val b = minor(to)
        val x = a ?: b ?: return null
        return PayPart(minOf(x, b ?: x), maxOf(x, b ?: x), days).takeIf { days.isNotEmpty() }
    }
}

private fun minor(s: String) = Money.parseMinor(s)?.takeIf { it > 0 }
private fun hours(s: String) = s.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it <= 24 }

/** How much the salary is and when it comes; [find] shows at once what it would catch. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SalaryForm(now: Salary?, currencies: List<Currency>, look: BoardLook, modifier: Modifier = Modifier, main: Currency = currencies.first(), find: (Salary) -> List<AiTx>, title: @Composable () -> Unit, onClose: () -> Unit, onSave: (Salary?) -> Unit) {
    var cur by remember { mutableStateOf(now?.currency ?: main) }
    var byRate by remember { mutableStateOf(now?.rate != null) }
    var advance by remember { mutableStateOf(now?.advance != null) }
    val rest = remember { PartDraft(now?.main?.takeIf { now.rate == null }) }
    val first = remember { PartDraft(now?.advance) }
    val old = now?.rate
    var sum by remember { mutableStateOf(old?.let { typed(it.sum) }.orEmpty()) }
    var hourly by remember { mutableStateOf(old?.hourly ?: true) }
    var low by remember { mutableStateOf(plain(old?.hoursFrom ?: 8.0)) }
    var high by remember { mutableStateOf(plain(old?.hoursTo ?: 8.0)) }
    var work by remember { mutableStateOf(old?.work ?: setOf(1, 2, 3, 4, 5)) }
    var paid by remember { mutableStateOf(old?.paid ?: PaidBy.SHIFT) }
    var payday by remember { mutableStateOf(old?.payday ?: 5) }
    var dates by remember { mutableStateOf(now?.main?.days?.takeIf { old != null }.orEmpty()) }

    val rate = minor(sum)?.let { v ->
        val x = hours(low) ?: hours(high)
        val y = hours(high) ?: x
        if (work.isEmpty() || hourly && (x == null || y == null)) null
        else Rate(v, hourly, if (hourly) minOf(x!!, y!!) else 8.0, if (hourly) maxOf(x!!, y!!) else 8.0, work, paid, payday)
    }
    val draft = if (byRate) rate?.takeIf { paid != PaidBy.DATES || dates.isNotEmpty() }?.let { Salary(cur.iso, it.shift.copy(days = if (paid == PaidBy.DATES) dates else emptySet()), rate = it) }
    else rest.part?.let { m -> if (advance) first.part?.let { Salary(cur.iso, m, it) } else Salary(cur.iso, m) }

    @Composable fun part(d: PartDraft, sums: String) {
        Sums(sums, d.from, d.to, look, { d.from = it }) { d.to = it }
        Days(d.days, look) { d.days = it }
    }

    Column(modifier) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            title()
            look.say("Застосунок і ШІ самі впізнають зарплату серед надходжень і порахують, скільки можна витратити до наступної", 14, look.sub, lines = 5)
            Choice(listOf(false to "Помісячна", true to "За ставкою"), byRate, look) { byRate = it }
            if (currencies.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                currencies.forEach { c -> look.button(c.symbol, c == cur) { cur = c } }
            }
            if (!byRate) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(look.soft).toggleable(advance, role = Role.Checkbox) { advance = it }.padding(14.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(if (advance) look.accent else look.sub.copy(alpha = 0.25f)), Alignment.Center) {
                        if (advance) Mark(Icons.Rounded.Check, look.onAccent, 18.dp)
                    }
                    Column(Modifier.weight(1f)) {
                        look.say("Є аванс", 15, weight = FontWeight.SemiBold)
                        look.say(if (advance) "Спершу аванс, потім решта зарплати" else "Уся зарплата приходить одразу", 13, look.sub, lines = 2)
                    }
                }
                if (advance) {
                    look.say("Аванс", 16, weight = FontWeight.Bold)
                    part(first, "Сума авансу, ${cur.symbol}")
                    look.say("Решта зарплати", 16, weight = FontWeight.Bold)
                    part(rest, "Сума решти, ${cur.symbol}")
                } else part(rest, "Сума зарплати, ${cur.symbol}")
            } else {
                Choice(listOf(true to "За годину", false to "За день"), hourly, look) { hourly = it }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    look.say(if (hourly) "Ставка за годину, ${cur.symbol}" else "Ставка за день, ${cur.symbol}", 13, look.sub)
                    Sum(sum, "0", look, Modifier.fillMaxWidth()) { sum = it }
                }
                if (hourly) Sums("Скільки годин за зміну", low, high, look, { low = it }) { high = it }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    look.say("Робочі дні", 13, look.sub)
                    Week(work, look, Role.Checkbox) { d -> work = if (d in work) work - d else work + d }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    look.say("Коли платять", 13, look.sub)
                    Choice(listOf(PaidBy.SHIFT to "Після зміни", PaidBy.WEEK to "Щотижня", PaidBy.DATES to "Щомісяця"), paid, look) { paid = it }
                }
                if (paid == PaidBy.WEEK) Week(setOf(payday), look, Role.RadioButton) { payday = it }
                if (paid == PaidBy.DATES) Days(dates, look) { dates = it }
                rate?.let { r ->
                    val s = r.shift
                    val month = PayPart(s.from * work.size * 52 / 12, s.to * work.size * 52 / 12)
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(look.soft).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Виходить за зміну" to s, "Приблизно за місяць" to month).forEach { (n, p) ->
                            Row(verticalAlignment = Alignment.CenterVertically) { look.say(n, 14, look.sub, modifier = Modifier.weight(1f)); look.num(p.sums(cur), 15) }
                        }
                    }
                }
            }
            if (draft != null) {
                val found = remember(draft) { find(draft) }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(look.soft).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    look.say(if (found.isEmpty()) "Поки нічого схожого серед надходжень" else "Схоже на зарплату", 15, weight = FontWeight.SemiBold, lines = 2)
                    found.take(4).forEach { t ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            look.say(t.day(ZoneId.systemDefault()).format(day), 13, look.sub)
                            look.say(t.description, 14, modifier = Modifier.weight(1f))
                            look.num(Money.formatShort(t.amount, t.currency), 14, look.good)
                        }
                    }
                }
            }
        }
        FlowRow(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            look.button("Зберегти", draft != null) { draft?.let(onSave) }
            look.button("Скасувати", false, onClick = onClose)
            if (now != null) look.button("Видалити", false) { onSave(null) }
        }
    }
}

@Composable
private fun Sums(name: String, from: String, to: String, look: BoardLook, onFrom: (String) -> Unit, onTo: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    look.say(name, 13, look.sub)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Sum(from, "від", look, Modifier.weight(1f), onFrom)
        look.say("–", 18, look.sub)
        Sum(to, "до", look, Modifier.weight(1f), onTo)
    }
}

@Composable
private fun <T> Choice(list: List<Pair<T, String>>, on: T, look: BoardLook, pick: (T) -> Unit) = Row(Modifier.fillMaxWidth().clip(CircleShape).background(look.soft).padding(4.dp)) {
    list.forEach { (v, name) ->
        Box(
            Modifier.weight(1f).height(38.dp).clip(CircleShape).background(if (v == on) look.accent else look.accent.copy(alpha = 0f)).clickable(role = Role.Tab) { pick(v) }.semantics { selected = v == on }.padding(horizontal = 4.dp),
            Alignment.Center,
        ) { look.say(name, 14, if (v == on) look.onAccent else look.ink, FontWeight.SemiBold) }
    }
}

@Composable
private fun Dot(name: String, on: Boolean, look: BoardLook, role: Role, modifier: Modifier, onClick: () -> Unit) = Box(
    modifier.height(38.dp).clip(CircleShape).background(if (on) look.accent else look.soft).clickable(role = role, onClick = onClick).semantics { selected = on },
    contentAlignment = Alignment.Center,
) { look.say(name, 14, if (on) look.onAccent else look.ink, FontWeight.SemiBold) }

@Composable
private fun Week(on: Set<Int>, look: BoardLook, role: Role, tap: (Int) -> Unit) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    DayOfWeek.entries.forEach { d -> Dot(d.getDisplayName(TextStyle.SHORT_STANDALONE, look.locale).replaceFirstChar { it.uppercase() }, d.value in on, look, role, Modifier.weight(1f)) { tap(d.value) } }
}

@Composable
private fun Days(days: Set<Int>, look: BoardLook, set: (Set<Int>) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    look.say("Орієнтовні числа місяця", 13, look.sub)
    (1..31).chunked(7).forEach { week ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            week.forEach { d -> Dot("$d", d in days, look, Role.Checkbox, Modifier.weight(1f)) { set(if (d in days) days - d else days + d) } }
            repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    look.say("Сусідні числа рахуються як одна виплата", 13, look.sub, lines = 2)
}

private fun plain(v: Double) = java.math.BigDecimal(v.toString()).stripTrailingZeros().toPlainString()
private val day = DateTimeFormatter.ofPattern("dd.MM.yy")
private fun typed(v: Long) = Money.toDecimal(v).stripTrailingZeros().toPlainString()

@Composable
private fun Sum(value: String, hint: String, look: BoardLook, modifier: Modifier, onValue: (String) -> Unit) =
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(look.soft).padding(horizontal = 14.dp, vertical = 13.dp)) {
        if (value.isEmpty()) look.say(hint, 17, look.sub.copy(alpha = 0.7f))
        BasicTextField(
            value, { v -> onValue(v.filter { it.isDigit() || it == '.' || it == ',' }.take(12)) }, Modifier.fillMaxWidth(), singleLine = true,
            textStyle = look.text.copy(color = look.ink, fontSize = 17.sp), cursorBrush = SolidColor(look.accent), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
    }

/** Where the money could go: an account or a new cash box. */
class PayPlace(val id: String, val name: String, val currency: Currency)

/** The payday has passed, but nothing like the salary has come: how was it paid? */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SalaryAsk(
    m: Missed, alike: List<AiTx>, places: List<PayPlace>, look: BoardLook, modifier: Modifier = Modifier, title: @Composable (String) -> Unit,
    onThis: (AiTx) -> Unit, onAdd: (PayPlace, Long) -> Unit, onLater: () -> Unit, onSkip: () -> Unit,
) {
    var place by remember(m.id) { mutableStateOf(places.first()) }
    var sum by remember(m.id) { mutableStateOf(if (m.part.from == m.part.to) typed(m.part.to) else "") }
    val zone = ZoneId.systemDefault()
    Column(modifier) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            title(if (m.advance) "Чи прийшов аванс?" else "Чи прийшла зарплата?")
            look.say("Чекали ${periodName(m.start, m.end, look.locale)}, ${m.sums}. Серед надходжень нічого схожого немає.", 14, look.sub, lines = 4)
            if (alike.isNotEmpty()) {
                look.say("Може, це одне з цих?", 15, weight = FontWeight.SemiBold)
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(look.soft)) {
                    alike.forEach { t ->
                        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { onThis(t) }.padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                            look.say(t.day(zone).format(day), 13, look.sub)
                            look.say(t.description, 14, modifier = Modifier.weight(1f))
                            look.num(Money.formatShort(t.amount, t.currency), 14, look.good)
                        }
                    }
                }
            }
            look.say("Отримано інакше", 15, weight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                places.forEach { p -> look.button(look.tr(p.name) + " " + p.currency.symbol, p.id == place.id) { place = p } }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                look.say("Скільки отримано, ${place.currency.symbol}", 13, look.sub)
                Sum(sum, "0", look, Modifier.fillMaxWidth()) { sum = it }
            }
            look.say("Сума запишеться як надходження «${look.tr(m.name)}».", 13, look.sub, lines = 2)
        }
        FlowRow(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val v = minor(sum)
            look.button("Записати", v != null) { v?.let { onAdd(place, it) } }
            look.button("Ще ні", false, onClick = onLater)
            look.button("Цього разу не буде", false, onClick = onSkip)
        }
    }
}
