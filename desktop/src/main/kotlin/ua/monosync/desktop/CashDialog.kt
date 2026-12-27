package ua.monosync.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.CashBox
import ua.monosync.core.Currency
import ua.monosync.core.Money

/** Starts a cash account or corrects what is left in [box]. */
@Composable
fun CashDialog(state: AppState, box: Account?) {
    val p = LocalPal.current
    val free = Currency.entries.filter { c -> state.cards.none { it.id == CashBox.id(c) && !it.hidden } }
    var currency by remember { mutableStateOf(box?.let { state.cur(it) } ?: free.firstOrNull() ?: Currency.UAH) }
    var text by remember { mutableStateOf(box?.balance?.takeIf { it > 0 }?.let { Money.toDecimal(it).toPlainString() } ?: "") }
    val sum = if (text.isBlank()) 0L else Money.parseMinor(text)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null) { state.askCash = null }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(440.dp).clip(RoundedCornerShape(24.dp)).background(p.sheet).clickable(interactionSource = null, indication = null) {}.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            T(if (box == null) "Додати готівку" else "Скільки готівки зараз?", size = 20.sp, weight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Input(text, { v -> text = v.filter { it.isDigit() || it in ".," }.take(12) }, "0,00", Modifier.weight(1f))
                T(currency.symbol, size = 18.sp, weight = FontWeight.Bold)
            }
            if (box == null) FlowRowCompat { free.forEach { c -> Chip(c.code, c == currency) { currency = c } } }
            T(
                if (box == null) "Це окремий рахунок зі своїм залишком. Зняття в банкоматі перейде з картки сюди й не порахується як витрата."
                else "Різниця запишеться як уточнення й не потрапить у витрати.",
                color = p.sub, size = 13.sp, maxLines = 4,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn(if (box == null) "Додати" else "Зберегти", {
                    if (sum != null) {
                        val id = state.setCash(currency, sum)
                        state.draft?.let { if (box == null) state.draft = it.copy(accountId = id, currency = currency.iso) }
                        state.askCash = null
                    }
                }, primary = sum != null)
                Btn("Скасувати", { state.askCash = null })
            }
        }
    }
}
