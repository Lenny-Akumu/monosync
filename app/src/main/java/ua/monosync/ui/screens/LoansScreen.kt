package ua.monosync.ui.screens

import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import ua.monosync.common.BoardLook
import ua.monosync.common.CardDebt
import ua.monosync.common.LoanActions
import ua.monosync.common.LoanForm
import ua.monosync.common.LoanScan
import ua.monosync.common.LoansBoard
import ua.monosync.common.ReceiptAsk
import ua.monosync.core.Currency
import ua.monosync.common.SalaryForm
import ua.monosync.core.Salary
import ua.monosync.core.ai.AiTx
import ua.monosync.core.Loan
import ua.monosync.core.LoanHint
import ua.monosync.core.LoanShot
import ua.monosync.core.LoanState
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.cur
import ua.monosync.data.db.isCash
import ua.monosync.data.db.isJar
import ua.monosync.i18n.L10n
import ua.monosync.i18n.tr
import ua.monosync.ui.components.Text
import ua.monosync.ui.components.Uk
import ua.monosync.ui.components.isWide
import ua.monosync.ui.theme.LocalMoneyColors

@Composable
fun boardLook(): BoardLook {
    val c = MaterialTheme.colorScheme
    return BoardLook(
        MaterialTheme.typography.bodyMedium, MaterialTheme.typography.titleLarge, c.onSurface, c.onSurfaceVariant, c.surfaceContainerHigh, c.surfaceContainerHighest,
        c.primary, c.onPrimary, c.error, LocalMoneyColors.current.income, 24.dp, Uk, L10n::tr,
    )
}

@Composable
fun LoansScreen(list: List<LoanState>, hints: List<LoanHint>, accounts: List<AccountEntity>, act: LoanActions, onBack: () -> Unit) {
    val debts = accounts.filter { it.confirmed && !it.hidden && !it.isJar && !it.isCash && it.creditLimit > 0 && (it.balance ?: 0) < 0 }
        .map { CardDebt(it.name, -(it.balance ?: 0), it.creditLimit, it.cur) }
    SubScreen("Кредити", onBack) {
        if (list.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Кредити й оплата частинами", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            FilledIconButton(onClick = act.add) { Icon(Icons.Rounded.Add, tr("Додати")) }
        }
        LoansBoard(list, debts, hints, isWide(), boardLook(), act)
    }
}

@Composable
fun LoanScreen(s: LoanState, tint: androidx.compose.ui.graphics.Color, onBack: () -> Unit, onEdit: () -> Unit, onPay: () -> Unit) =
    SubScreenWith({ SubScreenBar("", onBack) { androidx.compose.material3.IconButton(onEdit) { Icon(androidx.compose.material.icons.Icons.Rounded.Edit, tr("Змінити кредит")) } } }) {
        ua.monosync.common.LoanPage(s, tint, isWide(), boardLook(), onPay = onPay)
    }

@Composable
internal fun Sheet(onDismiss: () -> Unit, content: @Composable () -> Unit) =
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().clickable(null, null, onClick = onDismiss).onScreen().imePadding(), contentAlignment = Alignment.Center) {
            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = 460.dp).clickable(null, null) {}) {
                Column(Modifier.padding(20.dp)) { content() }
            }
        }
    }

@Composable
fun LoanDialog(loan: Loan, state: LoanState?, known: Boolean, accounts: List<AccountEntity>, ready: Boolean, read: (Uri, (Result<LoanShot>) -> Unit) -> Unit, onConnect: () -> Unit, onDismiss: () -> Unit, onSave: (Loan) -> Unit) = Sheet(onDismiss) {
    var shot by remember { mutableStateOf<LoanShot?>(null) }
    val photo = rememberPhotoSource(false, false) { uris, done -> read(uris.first()) { r -> r.onSuccess { shot = it }; done(r.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }) } }
    val used = (accounts.filter { !it.hidden }.map { it.cur } + (Currency.byIso(loan.currency) ?: Currency.UAH)).distinct().sortedBy { it.ordinal }
    LoanForm(loan, state, used, boardLook(), scan = LoanScan(photo.busy, photo.error, ready, shot, photo.gallery, onConnect), title = { Text(if (known) "Змінити кредит" else "Новий кредит", style = MaterialTheme.typography.titleLarge) }, onRemove = if (known) ({ onSave(loan.copy(gone = true)); onDismiss() }) else null, onClose = onDismiss) { onSave(it); onDismiss() }
}

@Composable
fun SalaryDialog(now: Salary?, accounts: List<AccountEntity>, main: Currency, find: (Salary) -> List<AiTx>, onDismiss: () -> Unit, onSave: (Salary?) -> Unit) = Sheet(onDismiss) {
    val used = (listOf(Currency.UAH) + accounts.filter { !it.hidden }.map { it.cur } + listOfNotNull(now?.currency)).distinct().sortedBy { it.ordinal }
    SalaryForm(now, used, boardLook(), main = main, find = find, title = { Text("Зарплата", style = MaterialTheme.typography.titleLarge) }, onClose = onDismiss, onSave = onSave)
}

@Composable
fun SlipDialog(slip: ua.monosync.core.CashSlip, op: ua.monosync.core.SlipOp, check: ua.monosync.core.SlipCheck, name: (String) -> String, onClose: () -> Unit, onApply: (ua.monosync.core.SlipCheck) -> Unit) = Sheet(onClose) {
    ua.monosync.common.SlipAsk(slip, op, check, boardLook(), name, title = { Text(it, style = MaterialTheme.typography.titleLarge) }, onApply = onApply, onClose = onClose)
}

@Composable
fun RatesDialog(
    book: ua.monosync.core.RateBook, mono: Boolean, mine: List<Currency>, busy: Boolean,
    onRefresh: () -> Unit, onPick: (String, String, ua.monosync.core.RateFrom?) -> Unit, onDismiss: () -> Unit,
) = Sheet(onDismiss) {
    ua.monosync.common.Converter(book, mono, mine, busy, boardLook(), title = { Text(it, style = MaterialTheme.typography.titleLarge) }, onRefresh = onRefresh, onPick = onPick, onClose = onDismiss)
}

@Composable
fun SalaryAskDialog(
    m: ua.monosync.core.Missed, alike: List<AiTx>, accounts: List<AccountEntity>,
    onThis: (AiTx) -> Unit, onAdd: (ua.monosync.common.PayPlace, Long) -> Unit, onLater: () -> Unit, onSkip: () -> Unit,
) = Sheet(onLater) {
    // Operations of the bank's own cards come by themselves.
    val own = accounts.filter { !it.hidden && !it.isJar && !it.fromApi }.sortedWith(compareBy({ !it.isCash }, { it.currency != m.currency.iso })).map { ua.monosync.common.PayPlace(it.id, it.name, it.cur) }
    val cash = ua.monosync.core.CashBox.id(m.currency)
    val places = if (own.any { it.id == cash }) own else listOf(ua.monosync.common.PayPlace(cash, "Готівка", m.currency)) + own
    ua.monosync.common.SalaryAsk(m, alike, places, boardLook(), title = { Text(it, style = MaterialTheme.typography.titleLarge) }, onThis = onThis, onAdd = onAdd, onLater = onLater, onSkip = onSkip)
}

/** Epoch days of the period; null for the whole history. */
@Composable
fun PeriodDialog(now: Pair<Long, Long>?, first: java.time.LocalDate?, onDismiss: () -> Unit, onPick: (Pair<Long, Long>?) -> Unit) = Sheet(onDismiss) {
    ua.monosync.common.PeriodPicker(
        now?.first?.let(java.time.LocalDate::ofEpochDay), now?.second?.let(java.time.LocalDate::ofEpochDay), first ?: java.time.LocalDate.now(), boardLook(),
        title = { Text("Період", style = MaterialTheme.typography.titleLarge) }, onClose = onDismiss,
    ) { p -> onPick(p?.let { it.first.toEpochDay() to it.second.toEpochDay() }) }
}

/** [onPhoto] gets true for the camera and false for the gallery. */
@Composable
fun ReceiptDialog(ready: Boolean, onDismiss: () -> Unit, onNever: () -> Unit, onPhoto: (Boolean) -> Unit, onConnect: () -> Unit, onManual: () -> Unit) = Sheet(onDismiss) { Column(Modifier.verticalScroll(rememberScrollState())) {
    ReceiptAsk(
        boardLook(), ready,
        onCamera = { if (it) onNever(); onPhoto(true) },
        onPick = { if (it) onNever(); onPhoto(false) },
        onConnect = { if (it) onNever(); onConnect() },
        onManual = { if (it) onNever(); onManual() },
    )
} }
