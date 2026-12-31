package ua.monosync.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.common.ExtraActions
import ua.monosync.common.ExtraBoard
import ua.monosync.common.PeriodPicker
import ua.monosync.core.Debt
import ua.monosync.core.MarkDays
import ua.monosync.core.MarkSum
import ua.monosync.core.Owed
import java.time.LocalDate

@Composable
fun MarksScreen(state: AppState) {
    val txs = remember(state.db, state.prefs.categories) { aiTxs(state) { t -> t.more.marks.isNotEmpty() || t.more.shares.isNotEmpty() } }
    val marks = remember(txs, state.db.marks) { MarkSum.all(txs, state.db.marks) }
    val debts = remember(txs, state.db.debts) { Debt.all(txs, state.db.debts) }
    val open = state.markOpen.takeIf { o -> marks.any { it.name == o } }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (open != null) Box(Modifier.padding(bottom = 18.dp)) { IconBtn(Icons.Rounded.ArrowBack, "Назад", { state.markOpen = null }) }
            Box(Modifier.weight(1f)) { Header("Мітки й борги") }
        }
        ExtraBoard(
            marks, debts, state.debtsOpen, open, true, boardLook(),
            ExtraActions(
                tx = { id -> state.db.txs.firstOrNull { it.id == id }?.let(state::openTx) }, ops = { state.drill(OpsFilter(mark = it)) }, days = { state.markDays = it }, add = state::addMark,
                rename = { a, b -> state.renameMark(a, b) }, remove = { state.removeMark(it) },
                paid = { id, who, on -> state.paidShare(id, who, on) }, owe = { id, d -> state.owe(id, d) },
            ),
            Modifier.weight(1f).verticalScroll(rememberScrollState()), remember(state.db.debts) { Owed.all(state.db.debts) }, remember(state.db) { state.people }, onTab = { state.debtsOpen = it },
        ) { state.markOpen = it }
    }
}

@Composable
fun MarkDaysDialog(state: AppState, name: String) {
    val close = { state.markDays = null }
    val now = MarkDays.of(state.db.marks[name])
    Window(480.dp, close) {
        PeriodPicker(
            now?.from, now?.to, state.db.txs.minByOrNull { it.time }?.let(state::day) ?: LocalDate.now(), boardLook(), ahead = true, done = "Зберегти", none = "Без днів",
            title = { T(name, size = 20.sp, weight = FontWeight.Bold) }, onClose = close,
        ) { p -> state.setMarkDays(name, p?.let { MarkDays(it.first, it.second) }); close() }
    }
}
