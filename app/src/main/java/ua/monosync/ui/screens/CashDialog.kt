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

/** Starts cash cards, one for each chosen currency, or corrects what is left in [box]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CashDialog(box: AccountEntity?, accounts: List<AccountEntity>, onSave: (Map<Currency, Long>) -> Unit, onDismiss: () -> Unit) {
    val free = Currency.entries.filter { c -> accounts.none { it.id == CashBox.id(c) && !it.hidden } }
    var sums by rememberSaveable {
        mutableStateOf(
            if (box != null) mapOf(box.cur to (box.balance?.takeIf { it > 0 }?.let { Money.toDecimal(it).toPlainString() } ?: ""))
            else free.take(1).associateWith { "" }
        )
    }
    val parsed = Currency.entries.filter { it in sums }.associateWith { c -> sums.getValue(c).let { if (it.isBlank()) 0L else Money.parseMinor(it) } }
    val ok = parsed.isNotEmpty() && parsed.values.all { it != null }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (box == null) "Додати готівку" else "Скільки готівки зараз?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (box == null) {
                    Text(if (free.isEmpty()) "Картки для всіх валют уже є" else "Для кожної валюти буде окрема картка. Можна вибрати кілька", style = MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        free.forEach { c -> FilterChip(selected = c in sums, onClick = { sums = if (c in sums) sums - c else sums + (c to "") }, label = { Text(c.code) }) }
                    }
                }
                parsed.keys.forEach { c ->
                    OutlinedTextField(
                        value = sums[c].orEmpty(),
                        onValueChange = { v -> sums = sums + (c to v.filter { it.isDigit() || it == '.' || it == ',' }.take(12)) },
                        label = { Text("Готівка ${c.code}") },
                        placeholder = { Text("0,00") },
                        suffix = { Text(c.symbol) },
                        textStyle = TextStyle(fontSize = 20.sp, fontFeatureSettings = "tnum"),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    if (box == null) "Зняття в банкоматі саме перейде з картки в готівку тієї ж валюти й не порахується як витрата."
                    else "Різниця запишеться як уточнення й не потрапить у витрати.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(parsed.mapValues { it.value!! }); onDismiss() }, enabled = ok) { Text(if (box == null) "Додати" else "Зберегти") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Скасувати") } },
    )
}
