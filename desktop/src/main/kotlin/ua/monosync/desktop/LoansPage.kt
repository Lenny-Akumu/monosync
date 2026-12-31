package ua.monosync.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.common.CardDebt
import ua.monosync.common.LoanActions
import ua.monosync.common.LoanForm
import ua.monosync.common.BoardLook
import ua.monosync.common.LoanScan
import ua.monosync.common.LoanPage
import ua.monosync.common.LoansBoard
import ua.monosync.common.loanTint
import ua.monosync.core.Currency
import ua.monosync.core.Loan
import ua.monosync.core.LoanOp
import ua.monosync.core.LoanState
import ua.monosync.core.Loans
import ua.monosync.core.Plural
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal fun loanOps(db: Db): List<LoanOp> = ZoneId.systemDefault().let { z -> db.txs.filter { it.isOut }.map { LoanOp(Instant.ofEpochMilli(it.time).atZone(z).toLocalDate().toEpochDay(), it.description, -it.amount, it.currency) } }

fun loanStates(db: Db): List<LoanState> = if (db.loans.isEmpty()) emptyList() else Loans.all(db.loans.values, loanOps(db), LocalDate.now())

@Composable
fun boardLook(): BoardLook {
    val p = LocalPal.current
    val font = TextStyle(fontFamily = if (p.cash) Onest else null)
    return BoardLook(font, font, p.ink, p.sub, p.panel, p.panel2, p.accent, p.onAccent, p.bad, p.good, p.radius.dp, I18n.locale, ::tr)
}

@Composable
fun LoansScreen(state: AppState) {
    val list = remember(state.db) { loanStates(state.db) }
    list.withIndex().firstOrNull { it.value.loan.id == state.loanOpen }?.let { (i, s) -> return LoanDetail(state, s, loanTint(s.loan, i)) }
    val hints = remember(state.db) { Loans.hints(state.db.loans.values, loanOps(state.db), LocalDate.now()) }
    val debts = state.cards.filter { it.creditLimit > 0 && it.balance < 0 }.map { CardDebt(it.name, -it.balance, it.creditLimit, state.cur(it)) }
    Column(Modifier.fillMaxSize()) {
        Header("Кредити", list.count { !it.done }.takeIf { it > 0 }?.let { Plural.uk(it, "кредит", "кредити", "кредитів") }) {
            Btn("Додати", { state.newLoan() }, icon = Icons.Rounded.Add, primary = true)
        }
        LoansBoard(
            list, debts, hints, true, boardLook(),
            LoanActions({ state.newLoan() }, { state.loanOpen = it.id }, { state.payLoan(it) }, { h -> state.newLoan(h.title, h.payment, h.currency, h.first, h.parts) }, { state.saveLoan(Loans.skip(it)) }),
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
        )
    }
}

@Composable
private fun LoanDetail(state: AppState, s: LoanState, tint: Color) = Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBtn(Icons.Rounded.ArrowBack, "Назад", { state.loanOpen = null })
        Spacer(Modifier.weight(1f))
        IconBtn(Icons.Rounded.Edit, "Змінити кредит", { state.editingLoan = s.loan })
    }
    BoxWithConstraints(Modifier.weight(1f)) {
        LoanPage(s, tint, maxWidth >= 720.dp, boardLook(), Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) { state.payLoan(s) }
    }
}

@Composable
fun SalaryDialog(state: AppState) {
    val p = LocalPal.current
    val close = { state.salaryOpen = false }
    val used = (listOf(Currency.UAH) + state.cards.map { state.cur(it) } + listOfNotNull(state.salary?.currency)).distinct().sortedBy { it.ordinal }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null) { close() }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(vertical = 16.dp).width(500.dp).clip(RoundedCornerShape(24.dp)).background(p.sheet).clickable(interactionSource = null, indication = null) {}.padding(24.dp),
        ) {
            ua.monosync.common.SalaryForm(state.salary, used, boardLook(), main = state.mainCur, find = { s ->
                val all = state.incomes(); val ids = ua.monosync.core.Salary.find(all, s, ua.monosync.core.ai.SortBook(state.db.sorting)); all.filter { it.id in ids }.sortedByDescending { it.time }
            }, title = { T("Зарплата", size = 20.sp, weight = FontWeight.Bold) }, onClose = close) { state.setSalary(it); close() }
        }
    }
}

@Composable
fun LoanDialog(state: AppState, loan: Loan) {
    val p = LocalPal.current
    val close = { state.closeLoan() }
    val scan = LoanScan(
        state.loanBusy, state.loanError, state.aiConfig.ready, state.loanShot,
        { pickFile("Скріншот", "png", "jpg", "jpeg", "webp")?.let { f -> state.readLoan { photoJpeg(f.readBytes()) } } }, { close(); state.open(Screen.AI); state.aiSetup = true },
    ) { state.readLoan { pasted()?.invoke()?.firstOrNull()?.photos?.firstOrNull() } }
    val now = remember(loan.id) { loanStates(state.db).firstOrNull { it.loan.id == loan.id } }
    val used = (state.cards.map { state.cur(it) } + (Currency.byIso(loan.currency) ?: Currency.UAH)).distinct().sortedBy { it.ordinal }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null) { close() }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(vertical = 16.dp).width(540.dp).clip(RoundedCornerShape(24.dp)).background(p.sheet).clickable(interactionSource = null, indication = null) {}.padding(24.dp),
        ) {
            LoanForm(loan, now, used, boardLook(), scan = scan, title = { T(if (loan.id in state.db.loans) "Змінити кредит" else "Новий кредит", size = 20.sp, weight = FontWeight.Bold) }, onRemove = if (loan.id in state.db.loans) ({ state.saveLoan(loan.copy(gone = true)); close() }) else null, onClose = close) { state.saveLoan(it); close() }
        }
    }
}
