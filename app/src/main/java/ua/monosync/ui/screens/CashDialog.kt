package ua.monosync.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.CashBox
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.cur
import ua.monosync.ui.components.Text

/** Starts a cash account or corrects what is left in [box]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CashDialog(box: AccountEntity?, accounts: List<AccountEntity>, onSave: (Currency, Long) -> Unit, onDismiss: () -> Unit) {
    val free = Currency.entries.filter { c -> accounts.none { it.id == CashBox.id(c) && !it.hidden } }
    var currency by rememberSaveable { mutableStateOf(box?.cur ?: free.firstOrNull { it == Currency.UAH } ?: free.firstOrNull() ?: Currency.UAH) }
    var text by rememberSaveable { mutableStateOf(box?.balance?.takeIf { it > 0 }?.let { Money.toDecimal(it).toPlainString() } ?: "") }
    val sum = if (text.isBlank()) 0L else Money.parseMinor(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (box == null) "Додати готівку" else "Скільки готівки зараз?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { it.isDigit() || it == '.' || it == ',' }.take(12) },
                    label = { Text("Готівки на руках") },
                    placeholder = { Text("0,00") },
                    suffix = { Text(currency.symbol) },
                    textStyle = TextStyle(fontSize = 24.sp, fontFeatureSettings = "tnum"),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (box == null && free.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    free.forEach { c -> FilterChip(selected = c == currency, onClick = { currency = c }, label = { Text(c.code) }) }
                }
                Text(
                    if (box == null) "Це окремий рахунок зі своїм залишком. Зняття в банкоматі перейде з картки сюди й не порахується як витрата."
                    else "Різниця запишеться як уточнення й не потрапить у витрати.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { sum?.let { onSave(currency, it) }; onDismiss() }, enabled = sum != null) { Text(if (box == null) "Додати" else "Зберегти") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Скасувати") } },
    )
}
