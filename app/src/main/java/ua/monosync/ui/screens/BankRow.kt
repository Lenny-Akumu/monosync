package ua.monosync.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ua.monosync.core.BankOf
import ua.monosync.ui.components.Text
import ua.monosync.ui.theme.LocalLook

/** The bank whose numbers the pages show; null is all of them. */
class BankPick(val list: List<Pair<String, String>> = emptyList(), val on: String? = null, val pick: (String?) -> Unit = {}) {
    fun has(accountId: String) = on == null || BankOf.key(accountId) == on
}

val LocalBanks = compositionLocalOf { BankPick() }

@Composable
internal fun BankRow(pad: PaddingValues = PaddingValues()) {
    val banks = LocalBanks.current
    if (banks.list.isEmpty()) return
    val s = MaterialTheme.colorScheme
    val glass = LocalLook.current.glass
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(pad), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (listOf(null to "Усі банки") + banks.list).forEach { (key, name) ->
            val on = key == banks.on
            Box(
                Modifier.height(40.dp).clip(CircleShape)
                    .background(if (on) s.inverseSurface else s.surfaceContainerHigh.copy(alpha = if (glass) 0.7f else 1f))
                    .selectable(on, role = Role.Tab) { banks.pick(key) }.padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) { Text(name, color = if (on) s.inverseOnSurface else s.onSurface, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
        }
    }
}
