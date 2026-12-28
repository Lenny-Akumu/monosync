package ua.monosync.ui.screens

import ua.monosync.data.db.tagIds
import ua.monosync.data.db.limitSum
import ua.monosync.ui.components.isWide
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import ua.monosync.ui.components.rememberPhoneLean
import ua.monosync.common.glare
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.State
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import ua.monosync.ui.components.AskAi
import ua.monosync.ui.components.SyncButton
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ua.monosync.common.Art
import ua.monosync.common.BigSum
import ua.monosync.common.CardChip
import ua.monosync.common.Cash
import ua.monosync.common.CashArt
import ua.monosync.common.TiltedCard
import ua.monosync.common.cardGlow
import ua.monosync.common.cardTint
import ua.monosync.common.quietCents
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.data.AppSettings
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.SubscriptionEntity
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.available
import ua.monosync.data.db.cur
import ua.monosync.data.db.isJar
import ua.monosync.ui.components.CardSkin
import ua.monosync.common.Skins
import ua.monosync.ui.components.Text
import ua.monosync.ui.components.TxRow
import ua.monosync.ui.components.UpdateBanner
import ua.monosync.ui.components.dayTitle
import ua.monosync.ui.theme.Onest
import java.time.LocalDate
import kotlin.math.abs

private val bigNum = TextStyle(fontFamily = Onest, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.05).em)
private const val DAY = 24 * 3600_000L

@Composable
internal fun CashHome(
    settings: AppSettings,
    visible: List<AccountEntity>,
    jars: List<AccountEntity>,
    unconfirmed: List<AccountEntity>,
    categories: List<CategoryEntity>,
    spent: Long,
    earned: Long,
    mainCurrency: Currency,
    recent: List<TransactionEntity>,
    recentByDay: Map<LocalDate, List<TransactionEntity>>,
    accById: Map<String, AccountEntity>,
    catById: Map<String, CategoryEntity>,
    pendingCount: Int,
    unread: Int,
    subscriptions: List<SubscriptionEntity>,
    listenerEnabled: Boolean,
    monoConnected: Boolean,
    monoRunning: Boolean,
    monoQueued: Boolean,
    contentPadding: PaddingValues,
    actions: CardActions,
    onSync: (Int) -> Unit,
    onGrantListener: () -> Unit,
    onConfirmAccount: (AccountEntity) -> Unit,
    onOpenTx: (TransactionEntity) -> Unit,
    onOpenNotion: () -> Unit,
    onOpenMono: () -> Unit,
    onRestore: (() -> Unit)?,
    onSeeAll: () -> Unit,
    onOpenSubscriptions: () -> Unit,
    onOpenInbox: () -> Unit,
    onAdd: () -> Unit,
    onAnalytics: () -> Unit,
    onAskAi: (() -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    val card = settings.cashLook == Cash.CARD
    val pager = rememberPagerState { visible.size.coerceAtLeast(1) }
    val current = visible.getOrNull(pager.currentPage.coerceIn(0, (visible.size - 1).coerceAtLeast(0)))
    LaunchedEffect(current?.id) { actions.shown(current?.id) }
    var jarsOpen by rememberSaveable { mutableStateOf(false) }
    val lean = rememberPhoneLean(settings.cardLean && current != null)
    val wide = isWide()
    val sheetCard = !card || wide
    val side = if (sheetCard) 14.dp else 0.dp
    val banner = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)

    val under = PaddingValues(bottom = contentPadding.calculateBottomPadding() + if (visible.isEmpty()) 96.dp else 14.dp)
    val head = @Composable {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 6.dp, top = if (wide) 6.dp else 12.dp, bottom = if (wide) 6.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BigSum(AnnotatedString("monosync"), brandStyle.copy(fontSize = 30.sp, color = scheme.onSurface), Modifier.weight(1f).padding(end = 8.dp))
            HeadButton(onOpenInbox) {
                BadgedBox(badge = { if (unread > 0) Badge { Text(if (unread > 9) "9+" else "$unread") } }) {
                    Icon(if (unread > 0) Icons.Rounded.NotificationsActive else Icons.Rounded.Notifications, "Сповіщення")
                }
            }
            NotionStatus(settings, pendingCount, onOpenNotion)
            if (monoConnected) SyncButton(monoRunning, monoQueued, CircleShape, scheme.surfaceContainerHigh, Modifier.padding(end = 8.dp), onSync = onSync)
        }
    }
    val top: LazyListScope.() -> Unit = {
        item(key = "update") { UpdateBanner(banner) }
        if (!listenerEnabled && settings.monoEnabled) item(key = "listener") {
            ActionCard(
                icon = Icons.Rounded.NotificationsActive,
                title = "Дай доступ до сповіщень",
                text = "Без цього MonoSync не бачить пушів Monobank, а читає він лише сповіщення Mono. Якщо перемикач сірий: Налаштування → Додатки → MonoSync → ⋮ → «Дозволити обмежені налаштування», і спробуй ще раз.",
                action = "Відкрити налаштування",
                onAction = onGrantListener,
                modifier = banner,
            )
        }
        items(unconfirmed, key = { "new_" + it.id }) { acc ->
            ActionCard(
                icon = Icons.Rounded.NewReleases,
                title = if (acc.isJar) "Нова банка: ${acc.name}" else "Нова картка: ${acc.name}",
                text = "${acc.cur.code}${acc.maskedPan?.let { " · ${it.takeLast(4)}" } ?: ""}. Підтверди її, і операції почнуть потрапляти в облік та Notion.",
                action = "Підтвердити",
                onAction = { onConfirmAccount(acc) },
                tertiary = true,
                modifier = banner,
            )
        }
        if (visible.isEmpty() && jars.isEmpty() && unconfirmed.isEmpty()) item(key = "empty") {
            Box(Modifier.padding(horizontal = 14.dp)) { EmptyHero(monoConnected && settings.monoEnabled, onOpenMono, settings.monoEnabled, onRestore) }
        }

        if (current != null) item(key = "balance") {
            if (card) CardBalance(visible, pager, current, actions, lean) else TileBalance(visible, pager, actions, onAdd, lean)
            if (visible.size > 1) Dots(visible.size, pager.currentPage)
        }

        if (card) item(key = "actions") {
            Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = if (wide) 14.dp else 22.dp, bottom = 22.dp)) {
                RoundAction(Modifier.weight(1f), Icons.Rounded.Add, "Додати", main = true, onClick = onAdd)
                if (current != null) RoundAction(Modifier.weight(1f), Icons.Rounded.Edit, "Вигляд") { actions.edit(current) }
                RoundAction(Modifier.weight(1f), Icons.Rounded.Subscriptions, "Підписки", onClick = onOpenSubscriptions)
                if (jars.isNotEmpty()) RoundAction(Modifier.weight(1f), Icons.Rounded.Savings, "Банки") { jarsOpen = !jarsOpen }
                else RoundAction(Modifier.weight(1f), Icons.Rounded.PieChart, "Аналітика", onClick = onAnalytics)
            }
        } else item(key = "tiles") {
            val budget = remember(categories, mainCurrency, settings.budgetCur) { categories.limitSum(mainCurrency, settings.budgetCur) }
            val subs = subscriptions.filter { it.currency == mainCurrency.iso }.sumOf { monthlyCost(it) }
            Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Tile(Modifier.weight(1f), Art.BARS, "Витрати", Money.formatShort(spent, mainCurrency), onAnalytics)
                    if (jars.isNotEmpty()) Tile(
                        Modifier.weight(1f), Art.JAR, "Банки",
                        jars.groupBy { it.cur }.maxBy { it.value.size }.let { (c, l) -> Money.formatShort(l.sumOf { it.balance ?: 0 }, c) },
                    ) { jarsOpen = !jarsOpen } else Tile(Modifier.weight(1f), Art.JAR, "Надійшло", Money.formatShort(earned, mainCurrency), onAnalytics)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (budget > 0) Tile(Modifier.weight(1f), Art.COIN, if (budget >= spent) "Лишилось" else "Понад бюджет", Money.formatShort(abs(budget - spent), mainCurrency), onAnalytics)
                    else if (jars.isNotEmpty()) Tile(Modifier.weight(1f), Art.COIN, "Надійшло", Money.formatShort(earned, mainCurrency), onAnalytics)
                    Tile(Modifier.weight(1f), Art.CALENDAR, "Підписки", Money.formatShort(subs, mainCurrency), onOpenSubscriptions)
                }
            }
        }

        if (onAskAi != null) item(key = "ai") {
            AskAi(Modifier.padding(start = 14.dp, end = 14.dp, top = if (card) 0.dp else 12.dp, bottom = if (card) 14.dp else 0.dp), onAskAi)
        }
        if (jarsOpen && jars.isNotEmpty()) item(key = "jars") {
            Box(Modifier.padding(start = 14.dp, end = 14.dp, top = if (card) 0.dp else 12.dp, bottom = if (card) 14.dp else 0.dp).animateItem()) { JarsDropdown(jars, actions, unfolded = true) }
        }
        val now = System.currentTimeMillis()
        val soon = subscriptions.filter { it.nextCharge > now - 5 * DAY && it.nextCharge < now + 7 * DAY }.take(3)
        if (soon.isNotEmpty()) item(key = "soon") {
            Box(Modifier.padding(start = 14.dp, end = 14.dp, top = if (card) 0.dp else 12.dp, bottom = if (card) 14.dp else 0.dp)) { UpcomingCard(soon, onOpenSubscriptions) }
        }

    }
    val ops: LazyListScope.() -> Unit = {
        item(key = "ops") {
            Row(
                Modifier.padding(start = side, end = side, top = if (card || wide) 0.dp else 12.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(scheme.surfaceContainerLow)
                    .clickable(onClick = onSeeAll).padding(start = 20.dp, end = 16.dp, top = 22.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Операції", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Усі операції", tint = scheme.onSurfaceVariant)
            }
        }
        val sheet = Modifier.padding(horizontal = side).fillMaxWidth().background(scheme.surfaceContainerLow)
        if (recent.isEmpty()) item(key = "noops") {
            Text(
                "Тут з'являться операції, щойно Monobank надішле сповіщення",
                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = sheet.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        recentByDay.forEach { (day, list) ->
            item(key = "h_$day") {
                Text(dayTitle(day), style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant, modifier = sheet.padding(start = 20.dp, top = 12.dp, bottom = 2.dp))
            }
            items(list, key = { it.id }) { tx ->
                Box(sheet) { TxRow(tx, accById[tx.accountId], catById[tx.categoryId], accById[tx.transferAccountId], settings.notionEnabled, tx.tagIds.mapNotNull { catById[it]?.name }) { onOpenTx(tx) } }
            }
        }
        item(key = "end") {
            val shape = if (!sheetCard) RectangleShape else RoundedCornerShape(bottomStart = 30.dp, bottomEnd = 30.dp)
            Box(Modifier.padding(horizontal = side).fillMaxWidth().clip(shape).background(scheme.surfaceContainerLow).heightIn(min = 20.dp), contentAlignment = Alignment.Center) {
                if (recent.size >= 40) TextButton(onClick = onSeeAll, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) { Text("Усі операції") }
            }
        }
    }

    if (wide) Column(Modifier.fillMaxSize().background(scheme.background)) {
        head()
        Row(Modifier.weight(1f)) {
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = under, content = top)
            LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = under, content = ops)
        }
    } else LazyColumn(Modifier.fillMaxSize().background(scheme.background), contentPadding = under) {
        item(key = "head") { head() }
        top()
        ops()
    }
}

private fun title(acc: AccountEntity) = acc.name + (acc.maskedPan?.let { " •• " + it.takeLast(4) } ?: "")

private fun sum(acc: AccountEntity) = acc.available?.let { Money.format(it, acc.cur) } ?: "—"

/** On a white tile light does not show, so the far side gets a little darker instead. */
private fun DrawScope.tileShade(lean: Offset) {
    val k = (abs(lean.x) * 0.07f).coerceAtMost(0.07f)
    val clear = Color.Black.copy(alpha = 0f); val dark = Color.Black.copy(alpha = k)
    drawRect(Brush.horizontalGradient(if (lean.x > 0) listOf(dark, clear) else listOf(clear, dark)))
}

@Composable
private fun TileBalance(cards: List<AccountEntity>, pager: PagerState, actions: CardActions, onAdd: () -> Unit, lean: State<Offset>?) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(30.dp)
    val anyCredit = cards.any { creditSplit(it) != null }
    HorizontalPager(pager, contentPadding = PaddingValues(horizontal = 14.dp), pageSpacing = 10.dp, modifier = Modifier.fillMaxWidth()) { page ->
        val acc = cards[page]
        val ink = Skins.ink(acc.skin) ?: scheme.onSurface
        val turn = if (lean == null) Modifier else Modifier.graphicsLayer {
            rotationY = lean.value.x * 7f; rotationX = -lean.value.y * 6f; cameraDistance = 12f * density; compositingStrategy = CompositingStrategy.Offscreen
        }
        HoldBox(acc, actions, shape, turn.fillMaxWidth().background(scheme.surfaceContainerLow, shape)) {
            if (acc.skin != null) Box(Modifier.matchParentSize()) { CardSkin(acc.skin) }
            if (lean != null) Canvas(Modifier.matchParentSize()) { if (acc.skin != null) glare(lean.value) else tileShade(lean.value) }
            Column(Modifier.padding(20.dp)) {
                Text(title(acc), color = ink, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BigSum(AnnotatedString(sum(acc)), bigNum.copy(color = ink, fontSize = 60.sp), Modifier.fillMaxWidth().padding(top = 6.dp))
                if (anyCredit) Text(creditSplit(acc).orEmpty(), color = ink.copy(alpha = 0.65f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CashPill(Modifier.weight(1f), "Додати", scheme.primaryContainer, scheme.onPrimaryContainer, onAdd)
                    CashPill(Modifier.weight(1f), "Операції", scheme.surfaceContainerHigh, scheme.onSurface) { actions.open(acc, Tabs.ALL) }
                }
            }
        }
    }
}

@Composable
private fun CardBalance(cards: List<AccountEntity>, pager: PagerState, current: AccountEntity, actions: CardActions, lean: State<Offset>?) {
    val scheme = MaterialTheme.colorScheme
    val wide = isWide()
    val glow by animateColorAsState(cardTint(pager.currentPage).main, label = "glow")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(pager, modifier = Modifier.fillMaxWidth().cardGlow(glow, if (wide) 0.36f else 0.56f)) { page ->
            val acc = cards[page]
            val tint = cardTint(page)
            val ink = Skins.ink(acc.skin) ?: tint.ink
            val text = MaterialTheme.typography.titleMedium.copy(color = ink)
            Box(Modifier.fillMaxWidth().padding(vertical = if (wide) 20.dp else 26.dp), contentAlignment = Alignment.Center) {
                TiltedCard(tint, Modifier.fillMaxWidth(if (wide) 0.66f else 0.76f), skin = acc.skin?.let { s -> { CardSkin(s) } }, lean = lean?.let { l -> { l.value } }) {
                    HoldBox(acc, actions, RectangleShape, Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().padding(18.dp)) {
                            Row(Modifier.fillMaxWidth()) {
                                Text(acc.name, style = text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                acc.maskedPan?.let { Text("•• " + it.takeLast(4), style = text) }
                            }
                            CardChip(Modifier.align(Alignment.CenterStart).width(38.dp))
                            Text(acc.cur.code, style = text, modifier = Modifier.align(Alignment.BottomStart))
                        }
                    }
                }
            }
        }
        BigSum(quietCents(sum(current), scheme.onSurfaceVariant), bigNum.copy(color = scheme.onSurface, fontSize = if (wide) 44.sp else 60.sp), Modifier.fillMaxWidth().padding(horizontal = 24.dp), Alignment.Center)
        if (cards.any { creditSplit(it) != null }) Text(
            creditSplit(current).orEmpty(), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp),
        )
    }
}

@Composable
private fun Dots(count: Int, selected: Int) {
    val ink = MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        repeat(count) { Box(Modifier.size(if (it == selected) 18.dp else 6.dp, 6.dp).clip(CircleShape).background(if (it == selected) ink else ink.copy(alpha = 0.25f))) }
    }
}

@Composable
private fun HeadButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.padding(end = 8.dp).size(40.dp)) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun CashPill(modifier: Modifier, label: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = bg, contentColor = fg, modifier = modifier.height(52.dp)) {
        Box(contentAlignment = Alignment.Center) { Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun RoundAction(modifier: Modifier, icon: ImageVector, label: String, main: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick, shape = CircleShape, modifier = Modifier.size(58.dp),
            color = if (main) scheme.primary else scheme.surfaceContainerHigh, contentColor = if (main) scheme.onPrimary else scheme.onSurface,
            border = if (main) null else BorderStroke(1.dp, scheme.outlineVariant),
        ) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, label, Modifier.size(26.dp)) }
        }
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun Tile(modifier: Modifier, art: Art, title: String, value: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick = onClick, shape = RoundedCornerShape(30.dp), color = scheme.surfaceContainerLow, modifier = modifier) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 20.dp)) {
            CashArt(art, Modifier.size(46.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 18.dp))
            BigSum(AnnotatedString(value), bigNum.copy(color = scheme.onSurface, fontSize = 27.sp), Modifier.fillMaxWidth().padding(top = 2.dp))
        }
    }
}
