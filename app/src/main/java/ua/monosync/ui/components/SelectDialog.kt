package ua.monosync.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ua.monosync.common.groupTint
import ua.monosync.data.db.CategoryEntity

@Composable
fun CategoryTile(c: CategoryEntity) = Box(
    Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(groupTint(c.groupKey, c.name)), contentAlignment = Alignment.Center,
) {
    if (c.art() == null) Text(c.name.trim().take(1).uppercase(), color = Color.White, style = MaterialTheme.typography.titleMedium)
    else Icon(c.image(), null, Modifier.size(20.dp), tint = Color.White)
}

/** One choice from a list, as a sheet from the bottom. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SelectDialog(
    title: String,
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    noneLabel: String? = null,
    onNone: (() -> Unit)? = null,
    icon: (@Composable (T) -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val rows = if (noneLabel != null && onNone != null) listOf<T?>(null) + options else options
    val now = if (selected == null && onNone == null) -1 else rows.indexOf(selected)
    var tapped by remember { mutableIntStateOf(-1) }
    val list = rememberLazyListState((now - 3).coerceAtLeast(0))

    fun pick(i: Int) {
        if (tapped >= 0) return
        tapped = i
        scope.launch { sheet.hide() }.invokeOnCompletion {
            val o = rows[i]
            if (o == null) onNone?.invoke() else onSelect(o)
            onDismiss()
        }
    }

    ModalBottomSheet(onDismissRequest = { if (tapped < 0) onDismiss() }, sheetState = sheet, containerColor = scheme.surfaceContainerLow, contentColor = scheme.onSurface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 18.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 14.dp))
            LazyColumn(Modifier.clip(RoundedCornerShape(22.dp)), state = list, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                itemsIndexed(rows) { i, o ->
                    val on = i == if (tapped >= 0) tapped else now
                    val back by animateColorAsState(if (on) scheme.primary else scheme.surfaceContainerHigh, label = "row")
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(back)
                            .selectable(on, role = Role.RadioButton) { pick(i) }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (o != null) icon?.invoke(o)
                        Text(
                            if (o == null) noneLabel.orEmpty() else label(o), style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, color = if (on) scheme.onPrimary else scheme.onSurface, modifier = Modifier.weight(1f),
                        )
                        if (on) Icon(Icons.Rounded.Check, null, Modifier.size(22.dp), tint = scheme.onPrimary)
                    }
                }
            }
        }
    }
}
