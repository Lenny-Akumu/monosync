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
import ua.monosync.common.jarIcon
import ua.monosync.common.jarTint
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
        val w = ((maxWidth - 124.dp) / 2).coerceIn(110.dp, 196.dp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            val a: @Composable () -> Unit = { Mini(state, mine, t.amount, Modifier.size(w, 104.dp)) }
            val b: @Composable () -> Unit = { Mini(state, other, far, Modifier.size(w, 104.dp)) }
            if (out) a() else b()
            Column(Modifier.width(124.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(p.accent), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.ArrowForward, null, tint = p.onAccent, modifier = Modifier.size(20.dp)) }
                far?.let { Exchange.rate(t.amount, state.cur(mine), it, state.cur(other)) }?.let {
                    Box(Modifier.clip(CircleShape).background(p.panel2).padding(horizontal = 10.dp, vertical = 5.dp)) { T(it, size = 12.sp, weight = FontWeight.Medium) }
                }
            }
            if (out) b() else a()
        }
    }
}

@Composable
private fun Mini(state: AppState, a: Account, amount: Long?, modifier: Modifier) {
    val shape = RoundedCornerShape(18.dp)
    val ink = if (a.isJar) Color.White else Skins.ink(a.skin) ?: Color.White
    val open = modifier.shadow(6.dp, shape).clip(shape).tap("Перекази цієї картки", lift = true) { state.drill(if (a.isJar) OpsFilter(query = Jars.title(a.name)) else OpsFilter(kind = "transfer"), a.id.takeIf { !a.isJar }) }
    val text: @Composable BoxScope.() -> Unit = {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(Jars.title(a.name), color = ink, size = 13.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (a.isJar) Icon(jarIcon(a.name), null, tint = ink, modifier = Modifier.size(18.dp))
                else a.maskedPan?.let { T("•• " + it.takeLast(4), color = ink.copy(alpha = 0.75f), size = 11.sp) }
            }
            Spacer(Modifier.weight(1f))
            if (amount != null) {
                T(if (amount < 0) "Списано" else "Зараховано", color = ink.copy(alpha = 0.8f), size = 11.sp)
                T(Money.format(amount, state.cur(a), signed = true), color = ink, size = 18.sp, weight = FontWeight.Bold)
            }
        }
    }
    if (a.isJar) jarTint(state.jars.indexOfFirst { it.id == a.id }).let { c -> Box(open.background(Brush.linearGradient(listOf(c, lerp(c, Color.Black, 0.45f)))), content = text) }
    else CardThumb(a, state.cards.indexOfFirst { it.id == a.id }.coerceAtLeast(0), open, live = true, content = text)
}
