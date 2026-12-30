package ua.monosync.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.common.Skins
import ua.monosync.common.JarGlass
import ua.monosync.common.jarColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import ua.monosync.core.Exchange
import ua.monosync.core.Jars
import ua.monosync.core.Money

/** Where the money went: two small cards with an arrow between them. */
@Composable
fun TransferPair(state: AppState, t: Tx, other: Account) {
    val p = LocalPal.current
    val mine = state.account(t.accountId) ?: return
    val far = remember(state.db, t) { state.otherSide(t) }
    val out = t.amount < 0
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.panel).padding(horizontal = 16.dp, vertical = 14.dp)) {
        val mid = if (maxWidth < 344.dp) 92.dp else 124.dp
        val w = ((maxWidth - mid) / 2).coerceIn(84.dp, 196.dp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            val a: @Composable () -> Unit = { if (mine.isJar) JarSide(state, mine, t.amount, w) else Mini(state, mine, t.amount, Modifier.size(w, 104.dp), w < 120.dp) }
            val b: @Composable () -> Unit = { if (other.isJar) JarSide(state, other, far, w) else Mini(state, other, far, Modifier.size(w, 104.dp), w < 120.dp) }
            if (out) a() else b()
            Column(Modifier.width(mid), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(p.accent), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.ArrowForward, null, tint = p.onAccent, modifier = Modifier.size(20.dp)) }
                far?.let { Exchange.rate(t.amount, state.cur(mine), it, state.cur(other)) }?.let {
                    Box(Modifier.clip(CircleShape).background(p.panel2).padding(horizontal = if (w < 120.dp) 4.dp else 10.dp, vertical = 5.dp)) { T(it, size = if (w < 120.dp) 11.sp else 12.sp, weight = FontWeight.Medium) }
                }
            }
            if (out) b() else a()
        }
    }
}

@Composable
private fun Mini(state: AppState, a: Account, amount: Long?, modifier: Modifier, small: Boolean) {
    val shape = RoundedCornerShape(18.dp)
    val ink = Skins.ink(a.skin) ?: Color.White
    val open = modifier.shadow(6.dp, shape).clip(shape).tap("Перекази цієї картки", lift = true) { state.drill(OpsFilter(kind = "transfer"), a.id) }
    val text: @Composable BoxScope.() -> Unit = {
        Column(Modifier.fillMaxSize().padding(horizontal = if (small) 9.dp else 14.dp, vertical = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(Jars.title(a.name), color = ink, size = 13.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                a.maskedPan?.let { T("•• " + it.takeLast(4), color = ink.copy(alpha = 0.75f), size = 11.sp) }
            }
            Spacer(Modifier.weight(1f))
            if (amount != null) {
                T(if (amount < 0) "Списано" else "Зараховано", color = ink.copy(alpha = 0.8f), size = 11.sp)
                T((if (amount > 0) "+" else "") + Money.formatShort(amount, state.cur(a)), color = ink, size = if (small) 14.sp else 18.sp, weight = FontWeight.Bold)
            }
        }
    }
    CardThumb(a, state.cards.indexOfFirst { it.id == a.id }.coerceAtLeast(0), open, live = true, content = text)
}

/** A jar next to what came into it. */
@Composable
private fun JarSide(state: AppState, a: Account, amount: Long?, w: Dp) {
    val p = LocalPal.current
    val name = Jars.title(a.name)
    val beside = w >= 180.dp
    val glass = @Composable {
        JarGlass(name, a.goal?.takeIf { it > 0 }?.let { a.balance.toFloat() / it }, jarColor(a.skin, state.jars.indexOfFirst { it.id == a.id }), p.dark, TextStyle(fontFamily = if (p.cash) Onest else null, fontSize = 20.sp), Modifier.size(92.dp, 106.dp))
    }
    val text = @Composable { side: Alignment.Horizontal ->
        Column(horizontalAlignment = side) {
            T(name, weight = FontWeight.SemiBold)
            if (amount != null) {
                T(if (amount < 0) "Знято" else "Поповнено", color = p.sub, size = 11.sp, modifier = Modifier.padding(top = 6.dp))
                T((if (amount > 0) "+" else "") + Money.formatShort(amount, state.cur(a)), size = 17.sp, weight = FontWeight.Bold)
            }
        }
    }
    val open = Modifier.tap("Операції цієї банки", lift = true) { state.drill(OpsFilter(query = name)) }
    if (beside) Row(open.width(w + 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { glass(); text(Alignment.Start) }
    else Column(open.width(w), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) { glass(); text(Alignment.CenterHorizontally) }
}
