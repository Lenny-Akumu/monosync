package ua.monosync.desktop

import androidx.compose.material3.Icon
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.Currency
import ua.monosync.core.Money
import java.time.YearMonth

@Composable
fun HomeScreen(state: AppState) = when (state.style) {
    Style.BENTO -> BentoHome(state)
    Style.PREMIUM -> CashHome(state)
    Style.GLASS -> GlassHome(state)
    else -> ClassicHome(state)
}

@Composable
private fun RecentPanel(state: AppState, modifier: Modifier, title: String = "Останні операції", count: Int = 8) {
    val p = LocalPal.current
    Panel(modifier) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            T(title, weight = FontWeight.SemiBold, size = 16.sp, modifier = Modifier.weight(1f))
            T("Усі", color = p.link, weight = FontWeight.SemiBold, modifier = Modifier.clickableNoRipple { state.drill(OpsFilter()) })
        }
        val list = state.seenTxs.take(count)
        if (list.isEmpty()) Empty(state)
        list.forEach { TxRow(state, it) }
    }
}

@Composable
private fun SearchHeader(state: AppState, title: String, sub: String) {
    Header(title, sub) {
        SearchPill(state, Modifier.width(240.dp))
        SyncBtn(state)
        Btn("Картки", { state.open(Screen.CARDS) }, icon = Icons.Rounded.Edit)
    }
}

/** One bank or all of them; hidden while there is only one. */
@Composable
internal fun BankPills(state: AppState, modifier: Modifier = Modifier) {
    if (state.banks.isEmpty()) return
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("Усі банки", state.bank == null) { state.bank = null }
        state.banks.forEach { b -> Chip(state.bankName(b), state.bank == b) { state.bank = b } }
    }
}

/** Opens the search of the whole app. */
@Composable
fun SearchPill(state: AppState, modifier: Modifier = Modifier) {
    val p = LocalPal.current
    Row(
        modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(p.panel2).tap { state.search() }.padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.Search, null, tint = p.sub, modifier = Modifier.size(18.dp))
        T("Пошук", color = p.sub, modifier = Modifier.weight(1f))
        T("Ctrl K", color = p.sub, size = 12.sp)
    }
}

fun monthTitle() = java.time.format.DateTimeFormatter.ofPattern("LLLL", I18n.locale).format(YearMonth.now()).replaceFirstChar { it.uppercase() }

/** Whose spending the main page counts: the currency of the chosen card until another one is picked. */
@Composable
internal fun rememberHomeCur(state: AppState): MutableState<Currency> {
    return remember(state) {
        object : MutableState<Currency> {
            override var value by state::homeCur
            override fun component1() = value
            override fun component2(): (Currency) -> Unit = { value = it }
        }
    }
}

@Composable
internal fun HomeCurPills(state: AppState, on: MutableState<Currency>) {
    val list = state.homeCards.map(state::cur).distinct().sortedBy { it.ordinal }
    if (list.size > 1) CurrencyPills(list, on.value) { on.value = it }
}

@Composable
private fun PanelHead(state: AppState, title: String, on: MutableState<Currency>) = Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    T(title, weight = FontWeight.SemiBold, size = 16.sp, modifier = Modifier.weight(1f))
    HomeCurPills(state, on)
}

@Composable
private fun ClassicHome(state: AppState) {
    val cur = rememberHomeCur(state)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SearchHeader(state, "Головна", "${monthTitle()} · ${ua.monosync.core.Plural.uk(state.homeCards.size, "картка", "картки", "карток")}")
        BankPills(state, Modifier.padding(bottom = 16.dp))
        CardsStrip(state, 300.dp, 180.dp)
        Spacer(Modifier.height(18.dp))
        HomeInsights(state, cur.value)
        Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            RecentPanel(state, Modifier.weight(1.5f))
            Panel(Modifier.weight(1f)) {
                PanelHead(state, "Витрати за місяць", cur)
                T(Money.format(rolled(state.spentIn(YearMonth.now(), cur.value.iso)), cur.value), size = 28.sp, weight = FontWeight.Bold, modifier = Modifier.tap("Операції") { state.drill(OpsFilter.month(YearMonth.now(), currency = cur.value.iso)) }.padding(vertical = 8.dp))
                CategoryBars(state, YearMonth.now(), c = cur.value)
            }
        }
    }
}

@Composable
private fun CardsStrip(state: AppState, w: androidx.compose.ui.unit.Dp, h: androidx.compose.ui.unit.Dp) {
    val cards = state.homeCards
    if (cards.isEmpty()) { Empty(state); return }
    Rail(w, 16.dp, Modifier.fillMaxWidth(), drag = false) { ReorderRow(state, cards, w, h) }
}

@Composable
private fun BentoHome(state: AppState) {
    val cur = rememberHomeCur(state)
    val p = LocalPal.current
    val total = state.homeCards.filter { it.currency == cur.value.iso }.sumOf { it.available() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                T(monthTitle() + " ${YearMonth.now().year}", color = p.sub, size = 13.sp)
                T(Money.format(rolled(total), cur.value), size = 52.sp, weight = FontWeight.Black)
            }
            Btn("Картки", { state.open(Screen.CARDS) }, icon = Icons.Rounded.Edit)
            Spacer(Modifier.width(10.dp))
            SyncMenu(state) { Btn("Синхронізувати", { state.sync() }, icon = Icons.Rounded.Sync, primary = true, spin = state.syncStatus != null) }
        }
        Spacer(Modifier.height(18.dp))
        BankPills(state, Modifier.padding(bottom = 16.dp))
        CardsStrip(state, 320.dp, 190.dp)
        Spacer(Modifier.height(18.dp))
        HomeInsights(state, cur.value)
        Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Panel(Modifier.weight(1f).height(420.dp)) {
                PanelHead(state, "Витрати за рік", cur)
                val months = (11 downTo 0).map { YearMonth.now().minusMonths(it.toLong()) }
                Bars(months.map { monthLabel(it) to state.spentIn(it, cur.value.iso) }, Modifier.fillMaxSize(), cur.value) { state.drill(OpsFilter.month(months[it], currency = cur.value.iso)) }
            }
            RecentPanel(state, Modifier.weight(1f), count = 7)
        }
    }
}

@Composable
private fun GlassHome(state: AppState) {
    val cur = rememberHomeCur(state)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SearchHeader(state, "Огляд", "${monthTitle()} · ${ua.monosync.core.Plural.uk(state.homeCards.size, "картка", "картки", "карток")}")
        BankPills(state, Modifier.padding(bottom = 16.dp))
        CardsStrip(state, 290.dp, 180.dp)
        Spacer(Modifier.height(18.dp))
        HomeInsights(state, cur.value)
        Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            RecentPanel(state, Modifier.weight(1.4f), title = "Останні операції")
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Panel(Modifier.fillMaxWidth()) { PanelHead(state, "Категорії", cur); CategoryBars(state, YearMonth.now(), 4, cur.value) }
                state.homeJars.take(2).forEach { j -> Panel(Modifier.fillMaxWidth().tap(lift = true) { state.drill(OpsFilter(query = j.name)) }) { JarBody(state, j) } }
            }
        }
    }
}

@Composable
fun Modifier.clickableNoRipple(onClick: () -> Unit) = this.then(
    Modifier.pointerHoverIconHand().then(Modifier.clickable(interactionSource = null, indication = null, onClick = onClick)),
)

fun Modifier.pointerHoverIconHand() = this.then(Modifier.pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand))

fun Modifier.onEnter(f: () -> Unit) = this.onPreviewKeyEvent { e ->
    (e.key == Key.Enter || e.key == Key.NumPadEnter).also { if (it && e.type == KeyEventType.KeyDown) f() }
}
