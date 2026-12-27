package ua.monosync.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
        val list = state.db.txs.take(count)
        if (list.isEmpty()) Empty(state)
        list.forEach { TxRow(state, it) }
    }
}

@Composable
private fun SearchHeader(state: AppState, title: String, sub: String) {
    var q by remember { mutableStateOf("") }
    Header(title, sub) {
        SearchBox(q, { q = it }, Modifier.width(280.dp).onEnter { if (q.isNotBlank()) state.drill(OpsFilter(query = q)) }, hint = "Пошук операцій")
        if (q.isNotBlank()) IconBtn(Icons.Rounded.ArrowForward, "Знайти", { state.drill(OpsFilter(query = q)) })
        SyncBtn(state)
        Btn("Картки", { state.open(Screen.CARDS) }, icon = Icons.Rounded.Edit)
    }
}

fun monthTitle() = java.time.format.DateTimeFormatter.ofPattern("LLLL", I18n.locale).format(YearMonth.now()).replaceFirstChar { it.uppercase() }

@Composable
private fun ClassicHome(state: AppState) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SearchHeader(state, "Головна", "${monthTitle()} · ${ua.monosync.core.Plural.uk(state.homeCards.size, "картка", "картки", "карток")}")
        CardsStrip(state, 300.dp, 180.dp)
        Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            RecentPanel(state, Modifier.weight(1.5f))
            Panel(Modifier.weight(1f)) {
                T("Витрати за місяць", weight = FontWeight.SemiBold, size = 16.sp)
                T(Money.format(rolled(state.spentIn(YearMonth.now()))), size = 28.sp, weight = FontWeight.Bold, modifier = Modifier.tap("Операції") { state.drill(OpsFilter.month(YearMonth.now(), currency = 980)) }.padding(vertical = 8.dp))
                CategoryBars(state, YearMonth.now())
            }
        }
    }
}

@Composable
private fun CardsStrip(state: AppState, w: androidx.compose.ui.unit.Dp, h: androidx.compose.ui.unit.Dp) {
    val cards = state.homeCards
    if (cards.isEmpty()) { Empty(state); return }
    Box(Modifier.fillMaxWidth().horizontalScrollCompat()) { ReorderRow(state, cards, w, h) }
}

@Composable
private fun BentoHome(state: AppState) {
    val p = LocalPal.current
    val total = state.cards.filter { it.currency == 980 }.sumOf { it.available() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                T(monthTitle() + " ${YearMonth.now().year}", color = p.sub, size = 13.sp)
                T(Money.format(rolled(total)), size = 52.sp, weight = FontWeight.Black)
            }
            Btn("Картки", { state.open(Screen.CARDS) }, icon = Icons.Rounded.Edit)
            Spacer(Modifier.width(10.dp))
            SyncMenu(state) { Btn("Синхронізувати", { state.sync() }, icon = Icons.Rounded.Sync, primary = true) }
        }
        Spacer(Modifier.height(18.dp))
        CardsStrip(state, 320.dp, 190.dp)
        Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Panel(Modifier.weight(1f).height(420.dp)) {
                T("Витрати за рік", weight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 14.dp))
                val months = (11 downTo 0).map { YearMonth.now().minusMonths(it.toLong()) }
                Bars(months.map { monthLabel(it) to state.spentIn(it) }, Modifier.fillMaxSize()) { state.drill(OpsFilter.month(months[it], currency = 980)) }
            }
            RecentPanel(state, Modifier.weight(1f), count = 7)
        }
    }
}

@Composable
private fun GlassHome(state: AppState) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SearchHeader(state, "Огляд", "${monthTitle()} · ${ua.monosync.core.Plural.uk(state.homeCards.size, "картка", "картки", "карток")}")
        CardsStrip(state, 290.dp, 180.dp)
        Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            RecentPanel(state, Modifier.weight(1.4f), title = "Останні операції")
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Panel(Modifier.fillMaxWidth()) { T("Категорії", weight = FontWeight.SemiBold); CategoryBars(state, YearMonth.now(), 4) }
                state.jars.take(2).forEach { j -> Panel(Modifier.fillMaxWidth().tap(lift = true) { state.drill(OpsFilter(query = j.name)) }) { JarBody(state, j) } }
            }
        }
    }
}

@Composable
fun Modifier.clickableNoRipple(onClick: () -> Unit) = this.then(
    Modifier.pointerHoverIconHand().then(Modifier.clickable(interactionSource = null, indication = null, onClick = onClick)),
)

fun Modifier.pointerHoverIconHand() = this.then(Modifier.pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand))

@Composable
fun Modifier.horizontalScrollCompat() = this.then(Modifier.horizontalScroll(rememberScrollState()))

fun Modifier.onEnter(f: () -> Unit) = this.onPreviewKeyEvent { e ->
    (e.key == Key.Enter || e.key == Key.NumPadEnter).also { if (it && e.type == KeyEventType.KeyDown) f() }
}
