package ua.monosync.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.CashIn
import ua.monosync.core.Money

/** Asks whether a top-up was the user's own cash, from which box it went and what the fee was. */
@Composable
fun CashInDialog(state: AppState, t: Tx) {
    val p = LocalPal.current
    val boxes = remember(t.id) { state.cashBoxes(t) }
    var box by remember(t.id) { mutableStateOf(boxes.firstOrNull { it.currency == t.currency } ?: boxes.first()) }
    val same = box.currency == t.currency
    fun text(v: Long) = Money.toDecimal(v).toPlainString()
    var given by remember(t.id, box.id) { mutableStateOf(if (same) text(t.amount) else "") }
    var fee by remember(t.id, box.id) { mutableStateOf("") }
    val g = Money.parseMinor(given); val f = if (fee.isBlank()) 0L else Money.parseMinor(fee)
    val ok = g != null && f != null && if (same) f >= 0 && g == t.amount + f else CashIn.paid(g, f) != null
    var photos by remember(t.id) { mutableStateOf(emptyList<java.io.File>()) }
    // The receipt fills in what was given and the fee.
    var slip by remember(t.id) { mutableStateOf<ua.monosync.core.CashSlip?>(null) }
    var checking by remember(t.id) { mutableStateOf(false) }
    var says by remember(t.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(photos) {
        slip = null; says = null; checking = photos.isNotEmpty()
        if (photos.isNotEmpty()) try { slip = state.slipOf(photos) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { says = e.message ?: e.javaClass.simpleName }
        checking = false
    }
    LaunchedEffect(slip, box.id) {
        val s = slip ?: return@LaunchedEffect
        if (s.currency != null && s.currency != state.cur(t) && s.currency != state.cur(box)) boxes.firstOrNull { state.cur(it) == s.currency }?.let { box = it; return@LaunchedEffect }
        val c = s.check(ua.monosync.core.SlipOp(t.amount, state.cur(t), state.cur(box), time = t.time, card = state.account(t.accountId)?.maskedPan?.takeLast(4)))
        c.fee?.let { fee = text(it) }
        if (same) c.fee?.let { given = text(t.amount + it) } else c.given?.let { given = text(it + (c.fee ?: 0)) }
        says = when {
            ua.monosync.core.SlipNote.CURRENCY in c.notes -> "У чеку інша валюта: ${s.currency?.code}. Перевір, з якої готівки списано."
            c.notes.isNotEmpty() -> "Чек не схожий на це поповнення: інша сума, дата або картка. Перевір, чи це той чек."
            c.fee != null || c.given != null -> "ШІ заповнив суми з чека"
            else -> "Чек збігається з операцією"
        }
    }
    fun clean(v: String) = v.filter { it.isDigit() || it in ".," }.take(12)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null) { state.cashLater(t) }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(480.dp).clip(RoundedCornerShape(24.dp)).background(p.sheet).clickable(interactionSource = null, indication = null) {}.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            T("Це поповнення з твоєї готівки?", size = 20.sp, weight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.panel).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(t.description, weight = FontWeight.SemiBold)
                    T(listOfNotNull(state.account(t.accountId)?.name, timeOf(t.time)).joinToString(" · "), color = p.sub, size = 13.sp)
                }
                T(Money.format(t.amount, state.cur(t), signed = true), color = p.good, size = 18.sp, weight = FontWeight.Bold)
            }
            T("З якої готівки списати", color = p.sub, size = 13.sp)
            FlowRowCompat { boxes.forEach { b -> Chip("${b.name} · ${Money.format(b.balance, state.cur(b))}", b.id == box.id) { box = b } } }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    T("Усього віддано, ${state.cur(box).symbol}", color = p.sub, size = 13.sp)
                    Input(given, { v -> given = clean(v); if (same) fee = Money.parseMinor(given)?.minus(t.amount)?.takeIf { it > 0 }?.let(::text) ?: "" }, "0,00", Modifier.fillMaxWidth())
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    T("З них комісія, ${state.cur(box).symbol}", color = p.sub, size = 13.sp)
                    Input(fee, { v -> fee = clean(v); if (same) given = text(t.amount + (Money.parseMinor(fee) ?: 0)) }, "0,00", Modifier.fillMaxWidth())
                }
            }
            T("Поповнення стане переказом з готівки, а не доходом. Комісія запишеться окремою витратою.", color = p.sub, size = 13.sp, maxLines = 3)
            Btn(if (photos.isEmpty()) "Додати чек" else "Чек додано", { if (photos.isEmpty()) pickReceipt()?.let { photos = it } else photos = emptyList() }, icon = if (photos.isEmpty()) Icons.Rounded.AddPhotoAlternate else Icons.Rounded.Close)
            if (checking) T("ШІ читає чек…", color = p.link, size = 13.sp)
            says?.let { T(it, color = p.sub, size = 13.sp, maxLines = 3) }
            FlowRowCompat {
                Btn("Списати з готівки", { if (ok) state.fromCash(t, box, g!!, f!!, photos) }, primary = ok)
                Btn("Ні, це від когось", { state.notCash(t) })
                Btn("Пізніше", { state.cashLater(t) })
            }
        }
    }
}
