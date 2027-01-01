package ua.monosync.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ua.monosync.core.Plural
import ua.monosync.core.Remind
import ua.monosync.ui.components.Text

internal fun remindText(days: Int) = if (days == 0) "У день списання" else "За ${Plural.days(days)}"

/** The days to remind on; closing it any way keeps the choice. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RemindPicker(now: Set<Int>, onSave: (Set<Int>) -> Unit, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf(now) }
    fun close() { if (picked.isNotEmpty() && picked != now) onSave(picked); onDismiss() }

    ModalBottomSheet(onDismissRequest = ::close, sheetState = sheet, containerColor = scheme.surfaceContainerLow, contentColor = scheme.onSurface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 18.dp)) {
            Text("Коли нагадати", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Можна вибрати кілька", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp, bottom = 14.dp))
            Column(Modifier.clip(RoundedCornerShape(22.dp)), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Remind.choices.forEach { d ->
                    val on = d in picked
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(if (on) scheme.secondaryContainer else scheme.surfaceContainerHigh)
                            .toggleable(on, role = Role.Checkbox) { picked = if (it) picked + d else picked - d }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            remindText(d), style = MaterialTheme.typography.bodyLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (on) scheme.onSecondaryContainer else scheme.onSurface, modifier = Modifier.weight(1f),
                        )
                        val box = RoundedCornerShape(10.dp)
                        Box(Modifier.size(28.dp).then(if (on) Modifier.background(scheme.primary, box) else Modifier.border(2.dp, scheme.outline, box)), contentAlignment = Alignment.Center) {
                            if (on) Icon(Icons.Rounded.Check, null, tint = scheme.onPrimary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
            Button({ scope.launch { sheet.hide() }.invokeOnCompletion { close() } }, enabled = picked.isNotEmpty(), modifier = Modifier.padding(top = 16.dp).fillMaxWidth().height(54.dp)) { Text("Готово") }
        }
    }
}
