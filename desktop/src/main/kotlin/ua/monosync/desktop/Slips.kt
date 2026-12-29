package ua.monosync.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.time.LocalDate
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ua.monosync.common.SlipAsk
import ua.monosync.core.CashBox
import ua.monosync.core.CashIn
import ua.monosync.core.CashSlip
import ua.monosync.core.SlipCheck
import ua.monosync.core.SlipOp
import ua.monosync.core.ai.AiException
import ua.monosync.core.ai.readSlip

/** The receipt of a cash top-up read by the AI, with what it proposes to change. */
class SlipFound(val txId: String, val slip: CashSlip, val op: SlipOp, val check: SlipCheck)

suspend fun AppState.slipOf(photos: List<File>): CashSlip {
    val config = aiConfig
    if (!config.ready) throw AiException("Підключи ШІ на його вкладці, і він сам звірить чек з операцією")
    return withContext(Dispatchers.IO) {
        val jpegs = photos.map { photoJpeg(it.readBytes()) }
        config.open().run { try { readSlip(jpegs, LocalDate.now()) } finally { close() } }
    }
}

private fun AppState.feeRow(t: Tx) = db.txs.firstOrNull { it.isOut && CashBox.isCash(it.accountId) && CashIn.isFee(it.description, it.time, t.description, t.time + 1000) }

fun AppState.slipOp(t: Tx): SlipOp {
    val into = t.amount > 0
    val card = account(if (into) t.accountId else t.transferId); val box = account(if (into) t.transferId else t.accountId)
    return SlipOp(
        abs(t.amount), cur(t), box?.let(::cur) ?: cur(t), abs(t.opAmount ?: 0), feeRow(t)?.let { -it.amount } ?: 0, t.time,
        card?.maskedPan?.takeLast(4), t.id.startsWith("own:"), cards.filter { !it.isCash && it.maskedPan != null }.associate { it.maskedPan!!.takeLast(4) to it.id },
    )
}

fun AppState.applySlip(id: String, c: SlipCheck) {
    val t = db.txs.firstOrNull { it.id == id } ?: return
    val into = t.amount > 0; val sign = if (into) 1 else -1
    val n = t.copy(
        amount = c.sum?.times(sign) ?: t.amount, opAmount = c.given ?: t.opAmount, time = c.time ?: t.time, edited = true,
        accountId = if (into) c.card ?: t.accountId else t.accountId, transferId = if (into) t.transferId else c.card ?: t.transferId,
    )
    val box = account(if (into) n.transferId else n.accountId)
    val old = feeRow(t)
    val fee = (c.fee ?: old?.let { -it.amount })?.takeIf { box != null }?.let {
        (old ?: Tx("own:" + java.util.UUID.randomUUID(), box!!.id, 0, CashIn.feeTitle(t.description), amount = 0, currency = box.currency, category = "Готівка", kind = "expense", edited = true)).copy(amount = -it, time = n.time + 1000)
    }
    updateDb { d -> d.copy(txs = (d.txs.filter { it.id != id && it.id != fee?.id } + listOfNotNull(n, fee)).sortedByDescending { it.time }) }
}

@Composable
fun SlipDialog(state: AppState, f: SlipFound) = Window(480.dp, { state.slipFound = null }) {
    SlipAsk(
        f.slip, f.op, f.check, boardLook(), { state.account(it)?.name.orEmpty() }, title = { T(it, size = 20.sp, weight = FontWeight.Bold) },
        onApply = { state.applySlip(f.txId, it); state.slipFound = null }, onClose = { state.slipFound = null },
    )
}
