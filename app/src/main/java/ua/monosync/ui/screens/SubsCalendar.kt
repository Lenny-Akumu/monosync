package ua.monosync.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.common.avatarTint
import ua.monosync.core.Money
import ua.monosync.core.SubscriptionDetector
import ua.monosync.data.db.Kind
import ua.monosync.data.db.SubscriptionEntity
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.cur
import ua.monosync.i18n.L10n
import ua.monosync.ui.components.Text
import ua.monosync.ui.components.Uk
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@Composable
internal fun SubMark(name: String, size: Dp, modifier: Modifier = Modifier) = Box(modifier.size(size).clip(CircleShape).background(avatarTint(name)), contentAlignment = Alignment.Center) {
    Text(name.trim().take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.44f).sp)
}

@Composable
internal fun SubsCalendar(month: YearMonth, marks: Map<LocalDate, List<SubscriptionEntity>>, day: LocalDate?, onMonth: (YearMonth) -> Unit, onDay: (LocalDate) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val today = LocalDate.now()
    val now = YearMonth.now()
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(scheme.surfaceContainerLow).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(DateTimeFormatter.ofPattern("LLLL yyyy", Uk).format(month.atDay(1)).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 8.dp))
            IconButton(onClick = { onMonth(month.minusMonths(1)) }, enabled = month > now) { Icon(Icons.Rounded.ChevronLeft, L10n.tr("Попередній місяць")) }
            IconButton(onClick = { onMonth(month.plusMonths(1)) }, enabled = month < now.plusYears(1)) { Icon(Icons.Rounded.ChevronRight, L10n.tr("Наступний місяць")) }
        }
        Row(Modifier.padding(bottom = 4.dp)) {
            listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Нд").forEach { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(it, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant) } }
        }
        val cells = List(month.atDay(1).dayOfWeek.value - 1) { 0 } + (1..month.lengthOfMonth())
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            cells.chunked(7).forEach { week ->
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    week.forEach { d ->
                        if (d == 0) { Spacer(Modifier.weight(1f)); return@forEach }
                        val date = month.atDay(d)
                        val subs = marks[date].orEmpty()
                        val shape = RoundedCornerShape(15.dp)
                        val edge = when (date) { day -> scheme.onSurface; today -> scheme.primary; else -> null }
                        Box(
                            Modifier.weight(1f).height(50.dp).clip(shape).background(if (subs.isEmpty()) Color.Transparent else scheme.surfaceContainerHighest)
                                .then(if (edge != null) Modifier.border(2.dp, edge, shape) else Modifier)
                                .then(if (subs.isEmpty()) Modifier else Modifier.clickable { onDay(date) }.semantics { contentDescription = subs.joinToString { it.name } }),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (subs.isEmpty()) Text("$d", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                            else Column(Modifier.alpha(if (date < today) 0.6f else 1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$d", fontSize = 10.sp, lineHeight = 13.sp, color = scheme.onSurfaceVariant)
                                Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) { subs.take(2).forEach { SubMark(it.name, 24.dp) } }
                            }
                        }
                    }
                    repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** Marks a merchant as a subscription when it was not found by itself. */
@Composable
internal fun AddSubDialog(transactions: List<TransactionEntity>, known: Set<String>, onPick: (TransactionEntity) -> Unit, onDismiss: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val list = remember(transactions, known, query) {
        transactions.filter { it.kind == Kind.EXPENSE && it.description.contains(query.trim(), ignoreCase = true) }
            .distinctBy { SubscriptionDetector.key(it.description) }.filter { SubscriptionDetector.key(it.description) !in known }.take(60)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Додати підписку") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Вибери витрату, яка повторюється")
                OutlinedTextField(query, { query = it }, singleLine = true, leadingIcon = { Icon(Icons.Rounded.Search, null) }, placeholder = { Text("Пошук за назвою") }, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(list, key = { it.id }) { t ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onPick(t); onDismiss() }.padding(vertical = 9.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            SubMark(t.description, 38.dp)
                            Text(t.description, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(Money.formatShort(-t.amount, t.cur), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Скасувати") } },
    )
}
