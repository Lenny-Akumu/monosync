package ua.monosync.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ua.monosync.core.CashIn
import ua.monosync.core.Money
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.cur
import ua.monosync.ui.components.Text
import ua.monosync.ui.theme.LocalMoneyColors

/** Asks whether a top-up was the user's own cash, from which box it went and what the fee was. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CashInDialog(tx: TransactionEntity, boxes: List<AccountEntity>, card: String?, onTake: (AccountEntity, Long, Long) -> Unit, onForeign: () -> Unit, onLater: () -> Unit) {
    var boxId by rememberSaveable { mutableStateOf((boxes.firstOrNull { it.currency == tx.currency } ?: boxes.first()).id) }
    val box = boxes.firstOrNull { it.id == boxId } ?: boxes.first()
    val same = box.currency == tx.currency
    fun text(v: Long) = Money.toDecimal(v).toPlainString()
    var given by rememberSaveable(boxId) { mutableStateOf(if (same) text(tx.amount) else "") }
    var fee by rememberSaveable(boxId) { mutableStateOf("") }
    val g = Money.parseMinor(given)
    val f = if (fee.isBlank()) 0L else Money.parseMinor(fee)
    val ok = g != null && f != null && if (same) f >= 0 && g == tx.amount + f else CashIn.paid(g, f) != null
    fun clean(v: String) = v.filter { it.isDigit() || it == '.' || it == ',' }.take(12)
    AlertDialog(
        onDismissRequest = onLater,
        title = { Text("Це поповнення з твоєї готівки?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column {
                    Text(Money.format(tx.amount, tx.cur, signed = true), style = MaterialTheme.typography.headlineSmall, color = LocalMoneyColors.current.income)
                    Text(listOfNotNull(tx.description, card).joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
                }
                Text("З якої готівки списати", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    boxes.forEach { b -> FilterChip(selected = b.id == box.id, onClick = { boxId = b.id }, label = { Text(b.name + " · " + Money.formatShort(b.balance ?: 0, b.cur)) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Sum("Усього віддано", given, box.cur.symbol, Modifier.weight(1f)) { v ->
                        given = clean(v)
                        if (same) fee = Money.parseMinor(given)?.minus(tx.amount)?.takeIf { it > 0 }?.let(::text) ?: ""
                    }
                    Sum("Комісія", fee, box.cur.symbol, Modifier.weight(1f)) { v ->
                        fee = clean(v)
                        if (same) given = text(tx.amount + (Money.parseMinor(fee) ?: 0))
                    }
                }
                Text("Поповнення стане переказом з готівки, а не доходом. Комісія запишеться окремою витратою.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onForeign) { Text("Ні, це від когось") }
            }
        },
        confirmButton = { TextButton(onClick = { onTake(box, g!!, f!!) }, enabled = ok) { Text("Списати з готівки") } },
        dismissButton = { TextButton(onClick = onLater) { Text("Пізніше") } },
    )
}

@Composable
private fun Sum(label: String, value: String, symbol: String, modifier: Modifier, onValue: (String) -> Unit) = OutlinedTextField(
    value, onValue, label = { Text(label) }, placeholder = { Text("0,00") }, suffix = { Text(symbol) }, singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(16.dp), modifier = modifier.fillMaxWidth(),
)
