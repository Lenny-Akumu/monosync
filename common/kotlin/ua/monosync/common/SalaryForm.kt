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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.Salary
import ua.monosync.core.ai.AiTx
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** How much the salary is and when it comes; [find] shows at once what it would catch. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SalaryForm(now: Salary?, currencies: List<Currency>, look: BoardLook, modifier: Modifier = Modifier, find: (Salary) -> List<AiTx>, title: @Composable () -> Unit, onClose: () -> Unit, onSave: (Salary?) -> Unit) {
    var cur by remember { mutableStateOf(now?.currency ?: currencies.first()) }
    var from by remember { mutableStateOf(now?.let { typed(it.from) }.orEmpty()) }
    var to by remember { mutableStateOf(now?.let { typed(it.to) }.orEmpty()) }
    var days by remember { mutableStateOf(now?.days.orEmpty()) }
    val a = Money.parseMinor(from)?.takeIf { it > 0 }
    val b = Money.parseMinor(to)?.takeIf { it > 0 }
    val draft = (a ?: b)?.takeIf { days.isNotEmpty() }?.let { x -> Salary(minOf(x, b ?: x), maxOf(x, b ?: x), cur, days) }

    Column(modifier) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            title()
            look.say("Застосунок і ШІ самі впізнають зарплату серед надходжень і порахують, скільки можна витратити до наступної", 14, look.sub, lines = 5)
            if (currencies.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                currencies.forEach { c -> look.button(c.symbol, c == cur) { cur = c } }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                look.say("Сума однієї виплати, ${cur.symbol}", 13, look.sub)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Sum(from, "від", look, Modifier.weight(1f)) { from = it }
                    look.say("–", 18, look.sub)
                    Sum(to, "до", look, Modifier.weight(1f)) { to = it }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                look.say("Орієнтовні числа місяця", 13, look.sub)
                (1..31).chunked(7).forEach { week ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        week.forEach { d ->
                            val on = d in days
                            Box(
                                Modifier.weight(1f).height(38.dp).clip(CircleShape).background(if (on) look.accent else look.soft)
                                    .clickable(role = Role.Checkbox) { days = if (on) days - d else days + d }.semantics { selected = on },
                                contentAlignment = Alignment.Center,
                            ) { look.say("$d", 14, if (on) look.onAccent else look.ink, FontWeight.SemiBold) }
                        }
                        repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                look.say("Сусідні числа рахуються як одна виплата. Якщо є аванс, познач і його дні", 13, look.sub, lines = 3)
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
