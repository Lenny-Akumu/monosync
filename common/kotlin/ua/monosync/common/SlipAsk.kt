package ua.monosync.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import ua.monosync.core.CashSlip
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.SlipCheck
import ua.monosync.core.SlipNote
import ua.monosync.core.SlipOp

private val moment = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
private val date = DateTimeFormatter.ofPattern("dd.MM.yyyy")

/** Shows where the receipt and the operation differ; the user picks what to change. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SlipAsk(slip: CashSlip, op: SlipOp, check: SlipCheck, look: BoardLook, cardName: (String) -> String, modifier: Modifier = Modifier, title: @Composable (String) -> Unit, onApply: (SlipCheck) -> Unit, onClose: () -> Unit) {
    var pick by remember(check) { mutableStateOf(check) }
    fun money(v: Long, c: Currency) = Money.format(v, c)
    fun at(v: Long) = Instant.ofEpochMilli(v).atZone(ZoneId.systemDefault()).format(moment)
    Column(modifier) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            title("Чек не збігається з операцією")
            if (check.changes) look.say("ШІ прочитав чек і пропонує зміни. Зніми позначку з того, що міняти не треба.", 14, look.sub, lines = 4)
            check.sum?.let { v -> Fix("Сума на картку", money(op.sum, op.currency), money(v, op.currency), pick.sum != null, look) { pick = pick.copy(sum = v.takeIf { _ -> it }) } }
            check.given?.let { v -> Fix("Списано з готівки", money(op.given, op.cash), money(v, op.cash), pick.given != null, look) { pick = pick.copy(given = v.takeIf { _ -> it }) } }
            check.fee?.let { v -> Fix("Комісія", if (op.fee > 0) money(op.fee, op.cash) else look.tr("Не записана"), money(v, op.cash), pick.fee != null, look) { pick = pick.copy(fee = v.takeIf { _ -> it }) } }
            check.time?.let { v -> Fix("Дата й час", at(op.time), at(v), pick.time != null, look) { pick = pick.copy(time = v.takeIf { _ -> it }) } }
            check.card?.let { v -> Fix("Картка", "•• ${op.card}", cardName(v), pick.card != null, look) { pick = pick.copy(card = v.takeIf { _ -> it }) } }
            check.notes.forEach { n ->
                val cur = slip.currency ?: op.cash
                look.say(
                    when (n) {
                        SlipNote.SUM -> "У чеку ${money(slip.sum ?: slip.total ?: 0, cur)}, а банк зарахував ${money(op.sum, op.currency)}. Перевір, чи це той чек."
                        SlipNote.DATE -> "Чек від ${slip.day?.format(date)}, а гроші прийшли ${Instant.ofEpochMilli(op.time).atZone(ZoneId.systemDefault()).format(date)}. Перевір, чи це той чек."
                        SlipNote.CARD -> "У чеку картка •• ${slip.last4}, а в операції •• ${op.card}."
                        SlipNote.CURRENCY -> "У чеку інша валюта: ${cur.code}. Перевір, з якої готівки списано."
                    }, 14, look.bad, lines = 4,
                )
            }
        }
        FlowRow(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (check.changes) {
                look.button("Змінити вибране", pick.changes) { if (pick.changes) onApply(pick) }
                look.button("Лишити як є", false, onClick = onClose)
            } else look.button("Зрозуміло", true, onClick = onClose)
        }
    }
}

@Composable
private fun Fix(name: String, was: String, now: String, on: Boolean, look: BoardLook, onToggle: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(look.soft).toggleable(on, role = Role.Checkbox, onValueChange = onToggle).padding(horizontal = 14.dp, vertical = 11.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Box(Modifier.size(24.dp).clip(RoundedCornerShape(8.dp)).background(if (on) look.accent else look.ink.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) { if (on) Mark(Icons.Rounded.Check, look.onAccent, 18.dp) }
    Column(Modifier.weight(1f)) {
        look.say(name, 13, look.sub)
        look.say("$was → $now", 15, weight = FontWeight.SemiBold, lines = 2)
    }
}
