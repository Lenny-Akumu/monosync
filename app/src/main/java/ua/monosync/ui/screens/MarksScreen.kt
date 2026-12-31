package ua.monosync.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import ua.monosync.common.ExtraActions
import ua.monosync.common.ExtraBoard
import ua.monosync.common.PeriodPicker
import ua.monosync.core.Debt
import ua.monosync.core.MarkDays
import ua.monosync.core.MarkSum
import ua.monosync.core.Owed
import ua.monosync.core.ai.AiTx
import ua.monosync.ui.components.Text
import ua.monosync.ui.components.isWide
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun MarksScreen(
    txs: List<AiTx>, kept: Map<String, String>, loose: Map<String, String>, open: String?, onOpen: (String?) -> Unit, debts: Boolean, onDebts: (Boolean) -> Unit, act: ExtraActions,
    onDays: (String, MarkDays?) -> Unit, onBack: () -> Unit,
) {
    val marks = remember(txs, kept) { MarkSum.all(txs, kept) }
    val owed = remember(txs, loose) { Debt.all(txs, loose) }
    var days by rememberSaveable { mutableStateOf<String?>(null) }
    val at = open.takeIf { o -> marks.any { it.name == o } }
    BackHandler(at != null) { onOpen(null) }
    SubScreen("Мітки й борги", { if (at != null) onOpen(null) else onBack() }) {
        ExtraBoard(marks, owed, debts, at, isWide(), boardLook(), ExtraActions(act.tx, act.ops, { days = it }, act.add, act.rename, act.remove, act.paid, act.owe), loose = remember(loose) { Owed.all(loose) }, people = owed.map { it.who }, onTab = onDebts, onOpen = onOpen)
    }
    days?.let { name ->
        val now = MarkDays.of(kept[name])
        Sheet({ days = null }) {
            PeriodPicker(
                now?.from, now?.to, txs.minOfOrNull { it.time }?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() } ?: LocalDate.now(), boardLook(), ahead = true, done = "Зберегти", none = "Без днів",
                title = { Text(name, style = MaterialTheme.typography.titleLarge) }, onClose = { days = null },
            ) { p -> onDays(name, p?.let { MarkDays(it.first, it.second) }); days = null }
        }
    }
}
