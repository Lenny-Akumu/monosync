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
    Style.PREMIUM -> PremiumHome(state)
    Style.GLASS -> GlassHome(state)
    else -> ClassicHome(state)
}

@Composable
private fun RecentPanel(state: AppState, modifier: Modifier, title: String = "Останні операції", count: Int = 8) {
    val p = LocalPal.current
    Panel(modifier) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            T(title, weight = FontWeight.SemiBold, size = 16.sp, modifier = Modifier.weight(1f))
            T("Усі", color = p.accent, weight = FontWeight.SemiBold, modifier = Modifier.clickableNoRipple { state.drill(OpsFilter()) })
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
        IconBtn(Icons.Rounded.Sync, "Синхронізувати", { state.sync() })
        Btn("Картки", { state.open(Screen.CARDS) }, icon = Icons.Rounded.Edit)
    }
}

private fun monthTitle() = java.time.format.DateTimeFormatter.ofPattern("LLLL", I18n.locale).format(YearMonth.now()).replaceFirstChar { it.uppercase() }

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
            Btn("Синхронізувати", { state.sync() }, icon = Icons.Rounded.Sync, primary = true)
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
private fun PremiumHome(state: AppState) {
    val p = LocalPal.current
    val cards = state.homeCards
    val sel = state.account(state.accountFilter)?.takeIf { !it.isJar } ?: cards.firstOrNull()
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1.1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(end = 28.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                cards.forEach { a ->
                    val on = a.id == sel?.id
                    CardMenu(state, a) {
                        Row(
                            Modifier.height(44.dp).clip(RoundedCornerShape(14.dp)).background(if (on) p.ink else p.panel)
                                .clickableNoRipple { state.accountFilter = a.id }.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(Modifier.size(18.dp, 12.dp).clip(RoundedCornerShape(3.dp)).background(cardBrush(a, state.cards.indexOf(a))))
                            T(a.name, color = if (on) p.bg else p.ink, weight = FontWeight.SemiBold, size = 13.sp)
                        }
                    }
                }
            }
            if (sel == null) { Empty(state); return@Column }
            T("Баланс картки" + (sel.maskedPan?.let { " •• " + it.takeLast(4) } ?: ""), color = p.sub, size = 13.sp, modifier = Modifier.padding(top = 28.dp))
            T(Money.format(rolled(sel.available()), state.cur(sel)), size = 80.sp, weight = FontWeight.Black)
            creditSplit(state, sel)?.let { T(it, color = p.sub) }
            Row(Modifier.padding(vertical = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("Операції", { state.drill(OpsFilter(), sel.id) })
                Btn("Редагувати", { state.editing = sel }, icon = Icons.Rounded.Edit)
                Btn("Зробити основною", { state.makePrimary(sel.id) })
            }
            Panel(Modifier.fillMaxWidth()) {
                T("Витрати за місяць", weight = FontWeight.SemiBold)
                T(Money.format(rolled(state.spentIn(YearMonth.now()))), size = 26.sp, weight = FontWeight.Bold, modifier = Modifier.tap("Операції") { state.drill(OpsFilter.month(YearMonth.now(), currency = 980)) }.padding(vertical = 6.dp))
                CategoryBars(state, YearMonth.now(), 4)
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(p.line))
        Column(Modifier.weight(0.9f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 28.dp)) {
            T("Операції", size = 24.sp, weight = FontWeight.Bold, modifier = Modifier.padding(bottom = 10.dp))
            state.txs(account = sel?.id).take(14).forEach { TxRow(state, it) }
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
