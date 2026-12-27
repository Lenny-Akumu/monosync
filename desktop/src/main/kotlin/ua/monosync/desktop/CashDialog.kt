package ua.monosync.desktop

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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

/** Starts cash cards, one for each chosen currency, or corrects what is left in [box]. */
@Composable
fun CashDialog(state: AppState, box: Account?) {
    val p = LocalPal.current
    val free = Currency.entries.filter { c -> state.cards.none { it.id == CashBox.id(c) && !it.hidden } }
    val sums = remember {
        mutableStateMapOf<Currency, String>().apply {
            if (box != null) put(state.cur(box), box.balance.takeIf { it > 0 }?.let { Money.toDecimal(it).toPlainString() } ?: "")
            else free.firstOrNull()?.let { put(it, "") }
        }
    }
    val parsed = Currency.entries.filter { it in sums }.associateWith { c -> sums.getValue(c).let { if (it.isBlank()) 0L else Money.parseMinor(it) } }
    val ok = parsed.isNotEmpty() && parsed.values.all { it != null }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null) { state.askCash = null }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(440.dp).clip(RoundedCornerShape(24.dp)).background(p.sheet).clickable(interactionSource = null, indication = null) {}.padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            T(if (box == null) "Додати готівку" else "Скільки готівки зараз?", size = 20.sp, weight = FontWeight.Bold)
            if (box == null) {
                T(if (free.isEmpty()) "Картки для всіх валют уже є" else "Для кожної валюти буде окрема картка. Можна вибрати кілька", color = p.sub, size = 13.sp, maxLines = 2)
                FlowRowCompat { free.forEach { c -> Chip(if (c.symbol == c.code) c.code else "${c.code} ${c.symbol}", c in sums) { if (c in sums) sums.remove(c) else sums[c] = "" } } }
            }
            parsed.keys.forEach { c ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (box == null) Box(Modifier.size(42.dp, 27.dp).clip(RoundedCornerShape(6.dp))) { CardSkin(CashBox.skin(c)) }
                    Input(sums[c].orEmpty(), { v -> sums[c] = v.filter { it.isDigit() || it in ".," }.take(12) }, "0,00", Modifier.weight(1f))
                    T(c.code, size = 15.sp, weight = FontWeight.Bold, modifier = Modifier.width(44.dp))
                }
            }
            T(
                if (box == null) "Зняття в банкоматі саме перейде з картки в готівку тієї ж валюти й не порахується як витрата."
                else "Різниця запишеться як уточнення й не потрапить у витрати.",
                color = p.sub, size = 13.sp, maxLines = 4,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn(if (box == null) "Додати" else "Зберегти", {
                    if (ok) {
                        val ids = parsed.map { (c, v) -> c to state.setCash(c, v!!) }
                        state.draft?.let { if (box == null) state.draft = it.copy(accountId = ids.first().second, currency = ids.first().first.iso) }
                        state.askCash = null
                    }
                }, primary = ok)
                Btn("Скасувати", { state.askCash = null })
            }
        }
    }
}
