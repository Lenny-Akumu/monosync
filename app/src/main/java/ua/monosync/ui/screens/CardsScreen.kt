package ua.monosync.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.common.DragColumn
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.data.AppSettings
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.available
import ua.monosync.data.db.cur
import ua.monosync.data.db.isCash
import ua.monosync.data.db.isJar
import ua.monosync.i18n.L10n
import ua.monosync.ui.components.FitLine
import ua.monosync.ui.components.Group
import ua.monosync.ui.components.GroupDivider
import ua.monosync.ui.components.SectionLabel
import ua.monosync.ui.components.SettingRow
import ua.monosync.ui.components.Text
import ua.monosync.ui.components.isWide
import ua.monosync.ui.theme.LocalLook

@Composable
internal fun bigNumber(size: Int, color: Color = Color.Unspecified) = TextStyle(
    fontFamily = LocalLook.current.display, fontWeight = if (LocalLook.current.bento) FontWeight.Bold else FontWeight.Black, fontSize = size.sp, color = color, fontFeatureSettings = "tnum",
)

/** Title with a round button on the right. */
@Composable
internal fun BarWithAdd(title: String, label: String, onBack: () -> Unit, onAdd: () -> Unit, menu: @Composable () -> Unit = {}) = Box {
    SubScreenBar(title, onBack)
    Box(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 8.dp)) {
        FilledIconButton(onClick = onAdd) { Icon(Icons.Rounded.Add, L10n.tr(label)) }
        menu()
    }
}

/** Panels side by side on a wide screen, one under another otherwise. */
@Composable
internal fun TwoPanes(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    if (isWide()) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) { first() }
        Column(Modifier.weight(1f)) { second() }
    } else { first(); second() }
}

@Composable
fun AccountsScreen(
    settings: AppSettings,
    accounts: List<AccountEntity>,
    onBack: () -> Unit,
    onOpen: (AccountEntity) -> Unit,
    onAddCash: () -> Unit,
    onBank: () -> Unit,
    onOrder: (List<String>) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val cards = remember(accounts, settings.primaryAccountId) { homeCards(accounts, settings.primaryAccountId) }
    var adding by remember { mutableStateOf<Int?>(null) }
    val menu: @Composable (Int) -> Unit = { from ->
        DropdownMenu(adding == from, { adding = null }) {
            DropdownMenuItem(text = { Text("Готівка") }, leadingIcon = { Icon(Icons.Rounded.Payments, null) }, onClick = { adding = null; onAddCash() })
            DropdownMenuItem(text = { Text("Картка банку") }, leadingIcon = { Icon(Icons.Rounded.AccountBalance, null) }, onClick = { adding = null; onBank() })
        }
    }
    SubScreenWith({ BarWithAdd("Картки", "Додати картку або готівку", onBack, { adding = 0 }) { menu(0) } }) {
        TwoPanes({
            if (cards.isNotEmpty()) Purse(cards)
            else Hint("Поки порожньо. Зроби будь-яку операцію в Mono або підключи токен API.")
        }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = if (isWide()) 0.dp else 10.dp)) {
                if (cards.isNotEmpty()) Group(Modifier) {
                    DragColumn(cards, { it.id }, { a, to -> onOrder(cards.map { it.id }.toMutableList().apply { remove(a.id); add(to, a.id) }) }) { _, a, lifted, handle ->
                        CardLine(a, cards, a.id == cards.first().id, lifted, handle) { onOpen(a) }
                    }
                }
                Box {
                    Dashed("Додати картку або готівку") { adding = 1 }
                    menu(1)
                }
            }
        }
        listOf(
            "Очікують підтвердження" to accounts.filter { !it.confirmed && !it.hidden },
            "Приховані" to accounts.filter { it.hidden },
        ).forEach { (title, list) ->
            if (list.isEmpty()) return@forEach
            SectionLabel(title)
            Group {
                list.forEachIndexed { i, a ->
                    if (i > 0) GroupDivider()
                    SettingRow(
                        if (!a.confirmed) Icons.Rounded.HelpOutline else if (a.isJar) Icons.Rounded.Savings else if (a.isCash) Icons.Rounded.Payments else Icons.Rounded.CreditCard,
                        a.name,
                        listOfNotNull(a.cur.code, a.available?.let { Money.format(it, a.cur) }, a.maskedPan?.let { "•• " + it.takeLast(4) }).joinToString(" · "),
                        trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = scheme.onSurfaceVariant) },
                        onClick = { onOpen(a) },
                    )
                }
            }
        }
    }
}

/** The balance of every currency on its own. */
@Composable
private fun Purse(cards: List<AccountEntity>) {
    val scheme = MaterialTheme.colorScheme
    val sums = cards.groupBy { it.cur }.map { (c, l) -> Triple(c, l.sumOf { it.available ?: 0 }, l.size) }
    val ink = scheme.onPrimary
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(scheme.primary).padding(22.dp)) {
        val (c, v, _) = sums.first()
        Text(c.title, style = MaterialTheme.typography.labelLarge, color = ink.copy(alpha = 0.8f))
        FitLine(Money.formatShort(v, c), bigNumber(42, ink))
        if (cards.any { it.creditLimit > 0 }) Text("Разом із кредитним лімітом", style = MaterialTheme.typography.labelMedium, color = ink.copy(alpha = 0.8f))
        sums.drop(1).chunked(2).forEach { row ->
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (x, sum, _) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(ink.copy(alpha = 0.12f)).padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(x.title, style = MaterialTheme.typography.labelMedium, color = ink.copy(alpha = 0.8f), maxLines = 1)
                        FitLine(Money.formatShort(sum, x), bigNumber(22, ink))
                    }
                }
            }
        }
    }
}

@Composable
private fun CardLine(a: AccountEntity, cards: List<AccountEntity>, main: Boolean, lifted: Boolean, handle: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(24.dp), color = if (lifted) scheme.surfaceContainerHighest else Color.Transparent, contentColor = scheme.onSurface, shadowElevation = if (lifted) 8.dp else 0.dp) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 14.dp).height(76.dp), verticalAlignment = Alignment.CenterVertically) {
            CardFace(a, cards, RoundedCornerShape(11.dp), Modifier.size(66.dp, 44.dp)) {}
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(a.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (main) Icon(Icons.Rounded.Star, L10n.tr("Основна"), tint = Color(0xFFF2B632), modifier = Modifier.size(17.dp))
                }
                Text(if (a.isCash) "готівка" else a.maskedPan?.let { "•• " + it.takeLast(4) } ?: a.cur.title, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1)
            }
            Text(a.available?.let { Money.formatShort(it, a.cur) } ?: "—", style = bigNumber(18), maxLines = 1)
            Box(handle.width(50.dp).fillMaxHeight(), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.DragHandle, L10n.tr("Перетягнути") + " " + a.name, tint = scheme.onSurfaceVariant) }
        }
    }
}

@Composable
internal fun Dashed(text: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val line = scheme.outlineVariant
    Row(
        Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(24.dp)).drawBehind {
            drawRoundRect(line, cornerRadius = CornerRadius(24.dp.toPx()), style = Stroke(4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 6.dp.toPx()))))
        }.clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(scheme.surfaceContainerHighest), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) }
        Text(text, style = MaterialTheme.typography.titleSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
