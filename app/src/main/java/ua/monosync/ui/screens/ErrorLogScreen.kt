package ua.monosync.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import ua.monosync.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ua.monosync.core.Money
import ua.monosync.data.db.InboxEntity
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.cur
import ua.monosync.ui.components.SectionLabel
import ua.monosync.ui.components.Uk
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val stamp get() = DateTimeFormatter.ofPattern("d MMMM, HH:mm", Uk)

@Composable
fun ErrorLogScreen(
    errors: List<InboxEntity>,
    failed: List<TransactionEntity>,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onClear: () -> Unit,
    onOpenTx: (TransactionEntity) -> Unit,
    onReport: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    SubScreen("Журнал помилок", onBack) {
        FilledTonalButton(onClick = onReport, modifier = Modifier.fillMaxWidth()) { Text("Повідомити про помилку") }
        if (errors.isEmpty() && failed.isEmpty()) {
            Hint("Помилок немає. Тут з'являтиметься все, що не вдалося: записи, які не дійшли в Notion, і збої Monobank чи інших банків.")
            return@SubScreen
        }
        if (failed.isNotEmpty()) {
            SectionLabel("Не дійшли в Notion: ${failed.size}")
            FilledTonalButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Refresh, null)
                Text("  Повторити відправку")
            }
            failed.take(50).forEach { tx ->
                Surface(
                    onClick = { onOpenTx(tx) },
                    shape = RoundedCornerShape(18.dp),
                    color = scheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tx.description, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(Money.format(tx.amount, tx.cur, signed = true), style = MaterialTheme.typography.titleSmall)
                        }
                        Text(tx.syncError ?: "Невідома помилка", style = MaterialTheme.typography.bodySmall, color = scheme.error)
                    }
                }
            }
        }
        if (errors.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { SectionLabel("Історія збоїв") }
                TextButton(onClick = onClear) { Text("Очистити") }
            }
            errors.forEach { e ->
                Surface(shape = RoundedCornerShape(18.dp), color = scheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row {
                            Text(e.title, style = MaterialTheme.typography.labelLarge, color = scheme.primary, modifier = Modifier.weight(1f))
                            Text(stamp.format(Instant.ofEpochMilli(e.time).atZone(ZoneId.systemDefault())), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                        }
                        Text(e.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
