package ua.monosync.desktop

import ua.monosync.common.Skins
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ua.monosync.common.*
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.Period
import java.time.YearMonth

@Composable
private fun Big(text: AnnotatedString, max: Int, modifier: Modifier = Modifier) = BigSum(
    text, TextStyle(color = LocalPal.current.ink, fontFamily = Onest, fontWeight = FontWeight.SemiBold, fontSize = max.sp, letterSpacing = (-0.05).em), modifier,
)

@Composable
private fun Big(text: String, max: Int, modifier: Modifier = Modifier) = Big(AnnotatedString(text), max, modifier)

@Composable
private fun Pill(text: String, modifier: Modifier = Modifier, primary: Boolean = false, onClick: () -> Unit) {
    val p = LocalPal.current
    Box(
        modifier.height(54.dp).clip(RoundedCornerShape(27.dp)).background(if (primary) p.accent else p.panel2).tap(onClick = onClick).padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) { T(text, color = if (primary) p.onAccent else p.ink, size = 16.sp, weight = FontWeight.SemiBold) }
}

@Composable
fun CashHome(state: AppState) {
    val cards = state.homeCards
    val sel = state.account(state.accountFilter)?.takeIf { !it.isJar } ?: cards.firstOrNull()
    if (sel == null) { Empty(state); return }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 940.dp
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (state.prefs.cash == Cash.CARD) CardTop(state, sel, cards) else TilesTop(state, sel, cards)
                if (!wide) Panel(Modifier.fillMaxWidth()) { Ops(state, sel, 8) }
            }
            if (wide) Column(Modifier.padding(start = 22.dp).width(370.dp).fillMaxHeight().clip(RoundedCornerShape(28.dp)).background(LocalPal.current.panel).verticalScroll(rememberScrollState()).padding(18.dp)) {
                Ops(state, sel, 16)
            }
        }
    }
}

@Composable
private fun Ops(state: AppState, sel: Account, count: Int) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        T("Операції", size = 26.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        T("Усі", color = p.link, weight = FontWeight.SemiBold, modifier = Modifier.clickableNoRipple { state.drill(OpsFilter()) })
    }
    val list = state.txs(account = sel.id).take(count)
    if (list.isEmpty()) T("Операцій поки немає", color = p.sub, modifier = Modifier.padding(10.dp))
    list.groupBy { state.day(it) }.forEach { (day, txs) ->
        T(dayTitle(day), color = p.sub, size = 13.sp, weight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp, top = 16.dp, bottom = 4.dp))
        txs.forEach { TxRow(state, it) }
    }
}

private fun pan(a: Account) = a.maskedPan?.let { " •• " + it.takeLast(4) }.orEmpty()

private fun tintOf(state: AppState, a: Account): CardTint {
    val chosen = cardLooks.getOrNull(a.color)?.second
    return if (chosen != null) CardTint(chosen[0], chosen[0], chosen[1], Color.White)
    else cardTints[state.cards.indexOfFirst { it.id == a.id }.coerceAtLeast(0) % cardTints.size]
}

private fun subsMonthly(state: AppState): Long = subscriptions(state.db).filter { it.currencyIso == 980 }.fold(0L) { sum, s ->
    val cost = kotlin.math.abs(s.amountMinor)
    sum + when (s.period) { Period.WEEKLY -> cost * 52 / 12; Period.MONTHLY -> cost; Period.YEARLY -> cost / 12 }
}

@Composable
private fun TilesTop(state: AppState, sel: Account, cards: List<Account>) {
    val p = LocalPal.current
    Panel(Modifier.fillMaxWidth(), padding = 28.dp) {
        T(sel.name + pan(sel), size = 17.sp, weight = FontWeight.SemiBold)
        Big(Money.format(rolled(sel.available()), state.cur(sel)), 100, Modifier.fillMaxWidth().padding(top = 8.dp))
        creditSplit(state, sel)?.let { T(it, color = p.sub, size = 15.sp, modifier = Modifier.padding(top = 4.dp)) }
        Row(Modifier.padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Додати", Modifier.weight(1f), primary = true) { state.accountFilter = sel.id; state.newTx() }
            Pill("Операції", Modifier.weight(1f)) { state.drill(OpsFilter(), sel.id) }
            Pill("Редагувати", Modifier.weight(1f)) { state.editing = sel }
        }
    }
    val hasJars = state.jars.isNotEmpty()
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        SpendPanel(state, Modifier.weight(1.35f).height(286.dp))
        if (hasJars) Panel(Modifier.weight(1f).height(286.dp).tap(lift = true) { state.open(Screen.JARS) }, padding = 22.dp) {
            TileHead("Банки", state.jars.filter { it.currency == 980 }.sumOf { it.balance }, Art.JAR)
            Spacer(Modifier.weight(1f))
            state.jars.take(2).forEach { j ->
                Column(Modifier.padding(top = 12.dp)) {
                    Row { T(j.name, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); T(Money.formatShort(j.balance, state.cur(j)), weight = FontWeight.SemiBold) }
                    j.goal?.takeIf { it > 0 }?.let { g -> Line((j.balance.toFloat() / g).coerceIn(0f, 1f), Modifier.padding(top = 8.dp)) }
                }
            }
        }
    }
    if (cards.size > 1) Row(Modifier.fillMaxWidth().horizontalScrollCompat(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        cards.forEach { a ->
            val t = tintOf(state, a)
            val shape = RoundedCornerShape(28.dp)
            CardMenu(state, a) {
                val ink = Skins.ink(a.skin) ?: t.ink
                Box(
                    Modifier.size(236.dp, 148.dp).border(3.dp, animateColorAsState(if (a.id == sel.id) p.ink else Color.Transparent).value, shape).padding(5.dp)
                        .clip(RoundedCornerShape(23.dp)).background(t.main).tap(a.name, lift = true) { state.accountFilter = a.id },
                ) {
                    CardSkin(a.skin)
                    Column(Modifier.fillMaxSize().padding(16.dp)) {
                        Row { T(a.name, color = ink, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); a.maskedPan?.let { T(it.takeLast(4), color = ink, weight = FontWeight.Medium) } }
                        Spacer(Modifier.weight(1f))
                        T(Money.format(a.available(), state.cur(a)), color = ink, size = 23.sp, weight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun TileHead(title: String, sum: Long, art: Art, sub: String? = null) {
    val p = LocalPal.current
    Row {
        Column(Modifier.weight(1f)) {
            T(title, weight = FontWeight.SemiBold, size = 15.sp)
            Big(Money.formatShort(rolled(sum)), 34, Modifier.fillMaxWidth().padding(top = 6.dp))
            sub?.let { T(it, color = p.sub, size = 13.sp, modifier = Modifier.padding(top = 2.dp)) }
        }
        CashArt(art, Modifier.size(60.dp))
    }
}

@Composable
private fun Line(part: Float, modifier: Modifier = Modifier) {
    val p = LocalPal.current
    Box(modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(5.dp)).background(p.panel2)) {
        Box(Modifier.fillMaxWidth(grown(part)).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(p.accent))
    }
}

@Composable
private fun SpendPanel(state: AppState, modifier: Modifier, head: Boolean = true) {
    val now = YearMonth.now()
    val budget = state.prefs.budgets.values.sum()
    Panel(modifier, padding = 22.dp) {
        if (head) Box(Modifier.tap("Аналітика") { state.open(Screen.ANALYTICS) }) {
            TileHead("Витрати за місяць", state.spentIn(now), Art.BARS, if (budget > 0) "з ${Money.formatShort(budget)} бюджету" else null)
        } else T("Витрати за пів року", weight = FontWeight.SemiBold, size = 16.sp)
        val months = (5 downTo 0).map { now.minusMonths(it.toLong()) }
        Bars(months.map { monthLabel(it) to state.spentIn(it) }, Modifier.fillMaxWidth().weight(1f).padding(top = 10.dp)) { state.drill(OpsFilter.month(months[it], currency = 980)) }
    }
}

@Composable
private fun CardTop(state: AppState, sel: Account, cards: List<Account>) {
    val p = LocalPal.current
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(p.panel)) {
        val card: Dp = (maxWidth * 0.42f).coerceIn(200.dp, 330.dp)
        Row(Modifier.padding(horizontal = 32.dp, vertical = 34.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 28.dp)) {
                T("Баланс", color = p.sub, size = 16.sp, weight = FontWeight.SemiBold)
                Big(quietCents(Money.format(rolled(sel.available()), state.cur(sel)), p.sub), 68, Modifier.fillMaxWidth().padding(vertical = 6.dp))
                creditSplit(state, sel)?.split(" | ")?.forEach { T(it, color = p.sub, size = 15.sp, modifier = Modifier.padding(top = 3.dp)) }
                Row(Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("Додати", primary = true) { state.accountFilter = sel.id; state.newTx() }
                    Pill("Операції") { state.drill(OpsFilter(), sel.id) }
                }
                if (cards.size > 1) Row(Modifier.padding(top = 22.dp).horizontalScrollCompat(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    cards.forEach { a ->
                        CardMenu(state, a) {
                            Box(
                                Modifier.border(2.dp, animateColorAsState(if (a.id == sel.id) p.ink else Color.Transparent).value, RoundedCornerShape(10.dp)).padding(4.dp)
                                    .size(46.dp, 29.dp).clip(RoundedCornerShape(6.dp)).background(tintOf(state, a).brush).tap(a.name) { state.accountFilter = a.id },
                            ) { CardSkin(a.skin, live = false) }
                        }
                    }
                }
            }
            val source = remember { MutableInteractionSource() }
            val hovered by source.collectIsHoveredAsState()
            val tilt by animateFloatAsState(if (hovered) 0f else -6f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow))
            val tint = tintOf(state, sel)
            val ink = Skins.ink(sel.skin) ?: tint.ink
            CardMenu(state, sel) {
                TiltedCard(tint, Modifier.width(card).cardGlow(tint.main).hoverable(source).tap("Редагувати картку") { state.editing = sel }, tilt, skin = sel.skin?.let { s -> { CardSkin(s) } }) {
                    Row(Modifier.fillMaxWidth().padding(20.dp)) {
                        T(sel.name, color = ink, size = 18.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        T(pan(sel).trim(), color = ink, size = 18.sp, weight = FontWeight.SemiBold)
                    }
                    CardChip(Modifier.align(Alignment.CenterStart).padding(start = 20.dp).width(card * 0.13f))
                    T(state.cur(sel).code, color = ink, weight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.BottomStart).padding(20.dp))
                }
            }
        }
    }
    val budget = state.prefs.budgets.values.sum()
    val spent = state.spentIn(YearMonth.now())
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        SmallTile(Modifier.weight(1f), Art.BARS, "Витрати", spent) { state.drill(OpsFilter.month(YearMonth.now(), currency = 980)) }
        if (budget > 0) SmallTile(Modifier.weight(1f), Art.COIN, if (budget >= spent) "Лишилось" else "Понад бюджет", kotlin.math.abs(budget - spent)) { state.analyticsTab = 1; state.open(Screen.ANALYTICS) }
        if (state.jars.isNotEmpty()) SmallTile(Modifier.weight(1f), Art.JAR, "Банки", state.jars.filter { it.currency == 980 }.sumOf { it.balance }) { state.open(Screen.JARS) }
        SmallTile(Modifier.weight(1f), Art.CALENDAR, "Підписки", remember(state.db) { subsMonthly(state) }) { state.open(Screen.SUBS) }
    }
    SpendPanel(state, Modifier.fillMaxWidth().height(230.dp), head = false)
}

@Composable
private fun SmallTile(modifier: Modifier, art: Art, title: String, sum: Long, onClick: () -> Unit) {
    val p = LocalPal.current
    Panel(modifier.tap(title, lift = true, onClick = onClick), padding = 18.dp) {
        CashArt(art, Modifier.size(54.dp))
        T(title, color = p.sub, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp))
        Big(Money.formatShort(rolled(sum), Currency.UAH), 27, Modifier.fillMaxWidth().padding(top = 3.dp))
    }
}
