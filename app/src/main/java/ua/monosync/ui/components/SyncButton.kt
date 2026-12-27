package ua.monosync.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ua.monosync.core.History
import ua.monosync.i18n.tr

/** Tap: new operations. Long press: how far back to load. [onSync] gets days, 0 for only new ones. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SyncButton(running: Boolean, queued: Boolean, shape: Shape, color: Color, modifier: Modifier = Modifier, size: Dp = 40.dp, onSync: (Int) -> Unit) {
    var menu by rememberSaveable { mutableStateOf(false) }
    var custom by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    Box(modifier) {
        Box(
            Modifier.size(size).clip(shape).background(color).combinedClickable(
                role = Role.Button,
                onLongClickLabel = tr("Період синхронізації"),
                onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
                onClick = { onSync(0) },
            ),
            contentAlignment = Alignment.Center,
        ) {
            when {
                running -> {
                    val t = rememberInfiniteTransition(label = "sync")
                    val turn by t.animateFloat(0f, -360f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "r")
                    Icon(Icons.Rounded.Sync, tr("Синхронізація триває"), Modifier.rotate(turn))
                }
                queued -> Icon(Icons.Rounded.Schedule, tr("Синхронізація в черзі, чекає на мережу"))
                else -> Icon(Icons.Rounded.Sync, tr("Синхронізувати"))
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            Item("Лише нове", Icons.Rounded.Sync) { menu = false; onSync(0) }
            HorizontalDivider()
            listOf(1 to "За місяць", 3 to "За 3 місяці", 6 to "За 6 місяців").forEach { (n, label) ->
                Item(label, Icons.Rounded.History) { menu = false; History.days(n, true)?.let(onSync) }
            }
            Item("Свій період…", Icons.Rounded.DateRange) { menu = false; custom = true }
        }
    }
    if (custom) PeriodDialog(onDismiss = { custom = false }) { custom = false; onSync(it) }
}

@Composable
private fun Item(label: String, icon: ImageVector, onClick: () -> Unit) =
    DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, onClick = onClick)

@Composable
private fun PeriodDialog(onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var months by rememberSaveable { mutableStateOf(false) }
    val days = History.days(text.toIntOrNull(), months)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Свій період") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    text, { v -> text = v.filter(Char::isDigit).take(3) }, singleLine = true, label = { Text("Скільки") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!months, { months = false }, { Text("Днів") })
                    FilterChip(months, { months = true }, { Text("Місяців") })
                }
                Text(
                    "Не більше року. Monobank віддає місяць за хвилину на кожну картку",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { days?.let(onPick) }, enabled = days != null) { Text("Завантажити") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Скасувати") } },
    )
}
