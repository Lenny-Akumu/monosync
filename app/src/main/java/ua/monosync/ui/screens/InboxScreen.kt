package ua.monosync.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ua.monosync.data.db.InboxEntity
import ua.monosync.data.db.InboxKind
import ua.monosync.ui.components.Uk
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun iconFor(kind: String): ImageVector = when (kind) {
    InboxKind.FAILED -> Icons.Rounded.ErrorOutline
    InboxKind.MISSED -> Icons.Rounded.EventBusy
    InboxKind.PRICE -> Icons.AutoMirrored.Rounded.TrendingUp
    InboxKind.DUE -> Icons.Rounded.Event
    else -> Icons.Rounded.Info
}

private fun whenText(time: Long): String {
    val zone = ZoneId.systemDefault()
    val t = Instant.ofEpochMilli(time).atZone(zone)
    val today = LocalDate.now(zone)
    return when (t.toLocalDate()) {
        today -> "сьогодні, " + DateTimeFormatter.ofPattern("HH:mm").format(t)
        today.minusDays(1) -> "вчора, " + DateTimeFormatter.ofPattern("HH:mm").format(t)
        else -> DateTimeFormatter.ofPattern("d MMMM, HH:mm", Uk).format(t)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    items: List<InboxEntity>,
    onBack: () -> Unit,
    onOpen: (InboxEntity) -> Unit,
    onReadAll: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Сповіщення") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") } },
            actions = { if (items.any { !it.read }) TextButton(onClick = onReadAll) { Text("Прочитати всі") } },
        )
        if (items.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Rounded.NotificationsNone, null, Modifier.size(48.dp), tint = scheme.onSurfaceVariant)
                Spacer(Modifier.padding(6.dp))
                Text(
                    "Тут з'являтимуться важливі події: платіж не пройшов, підписка не списалась вчасно чи подорожчала.",
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            return
        }
        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items, key = { it.id }) { item ->
                val alert = item.kind == InboxKind.FAILED || item.kind == InboxKind.MISSED
                Surface(
                    onClick = { onOpen(item) },
                    shape = RoundedCornerShape(22.dp),
                    color = if (item.read) scheme.surfaceContainerLow else scheme.secondaryContainer,
                    contentColor = if (item.read) scheme.onSurface else scheme.onSecondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                        Box(
                            Modifier.size(40.dp).background(
                                if (alert && !item.read) scheme.errorContainer else scheme.surfaceContainerHighest, CircleShape,
                            ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(iconFor(item.kind), null, Modifier.size(22.dp), tint = if (alert && !item.read) scheme.onErrorContainer else scheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                item.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (item.read) FontWeight.Medium else FontWeight.Bold,
                            )
                            Text(item.text, style = MaterialTheme.typography.bodyMedium)
                            Text(whenText(item.time), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                        }
                        if (!item.read) {
                            Box(Modifier.padding(start = 8.dp, top = 6.dp).size(9.dp).background(scheme.primary, CircleShape))
                        }
                    }
                }
            }
        }
    }
}
