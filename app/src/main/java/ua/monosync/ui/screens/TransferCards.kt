package ua.monosync.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ua.monosync.common.JarGlass
import ua.monosync.common.jarColor
import ua.monosync.core.Exchange
import ua.monosync.core.Jars
import ua.monosync.core.Money
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.cur
import ua.monosync.data.db.isJar
import ua.monosync.ui.components.FitLine
import ua.monosync.ui.components.Text
import kotlin.math.abs

/** What the other side of a move between own cards got or gave, in its own currency. */
fun otherSide(t: TransactionEntity, accounts: List<AccountEntity>, all: List<TransactionEntity>): Long? {
    val o = accounts.firstOrNull { it.id == t.transferAccountId } ?: return null
    all.filter { it.accountId == o.id && it.transferAccountId == t.accountId && it.kind == Kind.TRANSFER && (it.amount > 0) != (t.amount > 0) && abs(it.time - t.time) <= 10 * 60_000L }
        .minByOrNull { abs(it.time - t.time) }?.let { return it.amount }
    if (o.currency == t.currency) return -t.amount
    return t.operationAmount?.takeIf { t.operationCurrency == o.currency }?.let { if (t.amount > 0) -abs(it) else abs(it) }
}

/** Where the money went: two small cards with an arrow between them. */
@Composable
internal fun TransferCards(accounts: List<AccountEntity>, from: AccountEntity, to: AccountEntity, out: Long?, into: Long?, onFrom: () -> Unit, onTo: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val rate = if (out != null && into != null) Exchange.rate(out, from.cur, into, to.cur) else null
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Mini(accounts, from, out, Modifier.weight(1f), onFrom)
                Mini(accounts, to, into, Modifier.weight(1f), onTo)
            }
            Box(Modifier.size(42.dp).clip(CircleShape).background(scheme.surfaceContainerLow).padding(4.dp).clip(CircleShape).background(scheme.primary), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = scheme.onPrimary, modifier = Modifier.size(19.dp))
            }
        }
        rate?.let { Box(Modifier.clip(CircleShape).background(scheme.surfaceContainerHighest).padding(horizontal = 12.dp, vertical = 5.dp)) { Text(it, style = MaterialTheme.typography.labelMedium) } }
    }
}

@Composable
private fun Mini(accounts: List<AccountEntity>, a: AccountEntity, amount: Long?, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val open = modifier.height(108.dp).clip(shape).clickable(onClick = onClick)
    val body: @Composable (Color) -> Unit = { ink ->
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Jars.title(a.name), style = MaterialTheme.typography.titleSmall, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                a.maskedPan?.let { Text("•• " + it.takeLast(4), style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.75f)) }
            }
            Spacer(Modifier.weight(1f))
            if (amount != null) {
                Text(if (amount < 0) "Списано" else "Зараховано", style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.8f))
                FitLine(Money.format(amount, a.cur, signed = true), bigNumber(18, ink))
            }
        }
    }
    if (a.isJar) {
        val i = accounts.filter { it.isJar && it.confirmed && !it.hidden }.sortedBy { it.sortOrder }.indexOfFirst { it.id == a.id }
        Column(modifier.clip(shape).clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.runtime.CompositionLocalProvider(ua.monosync.common.LocalSlosh provides ua.monosync.ui.components.rememberSlosh(true)) {
                JarGlass(Jars.title(a.name), a.goal?.takeIf { it > 0 }?.let { (a.balance ?: 0).toFloat() / it }, jarColor(a.skin, i), isDark(), bigNumber(18), Modifier.size(84.dp, 96.dp))
            }
            Text(Jars.title(a.name), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            if (amount != null) {
                Text(if (amount < 0) "Знято" else "Поповнено", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FitLine(Money.format(amount, a.cur, signed = true), bigNumber(18))
            }
        }
    } else CardFace(a, homeCards(accounts, null), shape, open) { body(it) }
}
