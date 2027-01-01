package ua.monosync.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ua.monosync.common.JarMark
import ua.monosync.common.jarColor
import ua.monosync.core.Jars
import ua.monosync.core.Money
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.available
import ua.monosync.data.db.cur
import ua.monosync.data.db.isJar
import ua.monosync.ui.components.Text
import ua.monosync.ui.components.isWide

/** Picks a card or a jar to show the transactions of; null shows them all. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CardPicker(accounts: List<AccountEntity>, selected: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val (jars, cards) = accounts.partition { it.isJar }
    val order = jars.filter { it.confirmed }.sortedBy { it.sortOrder }.map { it.id }
    val columns = if (isWide()) 4 else 2
    fun pick(id: String?) { onPick(id); scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() } }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = scheme.surfaceContainerLow, contentColor = scheme.onSurface, sheetMaxWidth = if (columns == 4) 900.dp else 640.dp) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Картка", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                FilterChip(selected = selected == null, onClick = { pick(null) }, label = { Text("Усі картки") })
            }
            Grid(cards, columns) { a ->
                val shape = RoundedCornerShape(18.dp)
                CardFace(a, accounts, shape, picked(a.id == selected, shape) { pick(a.id) }.height(84.dp)) {
                    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 11.dp)) {
                        Text(a.name, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.weight(1f))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(a.maskedPan?.let { "•• " + it.takeLast(4) }.orEmpty(), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                            Text(a.available?.let { Money.formatShort(it, a.cur) } ?: "—", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
            }
            if (jars.isNotEmpty()) {
                Row(Modifier.padding(top = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Банки", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                    HorizontalDivider(Modifier.weight(1f))
                }
                Grid(jars, columns) { a ->
                    val shape = RoundedCornerShape(18.dp)
                    Row(
                        picked(a.id == selected, shape) { pick(a.id) }.background(scheme.surfaceContainerHigh).height(64.dp).padding(horizontal = 13.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        JarMark(a.goal?.takeIf { it > 0 }?.let { (a.balance ?: 0).toFloat() / it }, jarColor(a.skin, order.indexOf(a.id)), isDark(), Modifier.size(28.dp, 36.dp))
                        Column(Modifier.weight(1f)) {
                            Text(Jars.title(a.name), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(a.balance?.let { Money.formatShort(it, a.cur) } ?: "—", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.picked(on: Boolean, shape: RoundedCornerShape, onClick: () -> Unit): Modifier =
    (if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(22.dp)).padding(5.dp) else Modifier)
        .weight(1f).clip(shape).selectable(on, role = Role.RadioButton, onClick = onClick)

@Composable
private fun Grid(list: List<AccountEntity>, columns: Int, tile: @Composable RowScope.(AccountEntity) -> Unit) = list.chunked(columns).forEach { line ->
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        line.forEach { tile(it) }
        repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
    }
}
