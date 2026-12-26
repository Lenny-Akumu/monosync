package ua.monosync.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import ua.monosync.ui.components.GlassGroup
import ua.monosync.ui.components.GlassPill
import ua.monosync.ui.components.glass
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import ua.monosync.data.CardStyle
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.shadow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import ua.monosync.ui.components.UpdateBanner

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.IconButtonDefaults
import ua.monosync.core.Plural
import ua.monosync.ui.components.FitLine
import ua.monosync.ui.theme.Bento
import ua.monosync.ui.theme.LocalLook
import java.time.YearMonth
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import ua.monosync.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.CardKeys
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.data.AppSettings
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.SubscriptionEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.available
import ua.monosync.data.db.cur
import ua.monosync.data.db.isJar
import ua.monosync.ui.components.ProgressLine
import ua.monosync.ui.components.SectionLabel
import ua.monosync.ui.components.NotionLogo
import ua.monosync.ui.components.CardSkin
import ua.monosync.ui.components.Skins
import ua.monosync.ui.components.TxRow
import ua.monosync.ui.components.dayOf
import ua.monosync.ui.components.dayTitle
import ua.monosync.ui.theme.LocalMoneyColors
import ua.monosync.ui.theme.MonoRounded
import java.time.LocalDate
import java.time.ZoneId

fun homeCards(accounts: List<AccountEntity>, primaryId: String?) =
    accounts.filter { it.confirmed && !it.hidden && !it.isJar }.sortedWith(compareBy<AccountEntity>({ it.sortOrder }, { it.id != primaryId }))

@Composable
fun accentFor(acc: AccountEntity, cards: List<AccountEntity>): Pair<Color, Color> {
    val s = MaterialTheme.colorScheme
    val bento = LocalLook.current.bento
    if (acc.isJar) return if (bento) Bento.Coral to Bento.Ink else s.tertiaryContainer to s.onTertiaryContainer
    val i = cards.indexOfFirst { it.id == acc.id }.coerceAtLeast(0)
    return if (bento) {
        listOf(Bento.Lime to Bento.Ink, Bento.Sky to Bento.Ink, Bento.Graphite to Bento.Paper)[i % 3]
    } else {
        listOf(
            s.inverseSurface to s.inverseOnSurface,
            s.primaryContainer to s.onPrimaryContainer,
            s.tertiaryContainer to s.onTertiaryContainer,
            s.secondaryContainer to s.onSecondaryContainer,
        )[i % 4]
    }
}

private data class MonthFlow(val spent: Long, val earned: Long)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    settings: AppSettings,
    accounts: List<AccountEntity>,
    categories: List<CategoryEntity>,
    transactions: List<TransactionEntity>,
    pendingCount: Int,
    listenerEnabled: Boolean,
    monoConnected: Boolean,
    monoRunning: Boolean,
    contentPadding: PaddingValues,
    monoQueued: Boolean = false,
    onSync: () -> Unit,
    onGrantListener: () -> Unit,
    onConfirmAccount: (AccountEntity) -> Unit,
    onOpenCard: (AccountEntity, String) -> Unit,
    onEditCard: (AccountEntity) -> Unit,
    onSetPrimary: (AccountEntity) -> Unit,
    onReorder: (List<String>) -> Unit,
    onOpenTx: (TransactionEntity) -> Unit,
    onOpenNotion: () -> Unit,
    onOpenMono: () -> Unit,
    onSeeAll: () -> Unit,
    subscriptions: List<SubscriptionEntity> = emptyList(),
    onOpenSubscriptions: () -> Unit = {},
    unread: Int = 0,
    onOpenInbox: () -> Unit = {},
) {
    val look = LocalLook.current
    var reorder by rememberSaveable { mutableStateOf(false) }
    val actions = CardActions(onOpenCard, onEditCard, onSetPrimary, { reorder = true }, settings.primaryAccountId)
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val accById = remember(accounts) { accounts.associateBy { it.id } }
    val catById = remember(categories) { categories.associateBy { it.id } }
    val jars = remember(accounts) { accounts.filter { it.isJar && it.confirmed && !it.hidden } }
    val visible = remember(accounts, settings.primaryAccountId) { homeCards(accounts, settings.primaryAccountId) }
    val unconfirmed = remember(accounts) { accounts.filter { !it.confirmed && !it.hidden } }

    val mainCurrency = visible.firstOrNull()?.cur ?: Currency.UAH
    val monthStart = remember { LocalDate.now().withDayOfMonth(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }
    val month = remember(transactions, monthStart) { transactions.filter { it.time >= monthStart } }
    val (spent, earned) = remember(month, accById, mainCurrency) {
        val mine = month.filter { accById[it.accountId]?.confirmed == true && it.cur == mainCurrency }
        mine.filter { it.kind == Kind.EXPENSE }.sumOf { -it.amount } to mine.filter { it.kind == Kind.INCOME }.sumOf { it.amount }
    }
    val flows = remember(month) {
        month.groupBy { it.accountId }.mapValues { (_, l) ->
            MonthFlow(l.filter { it.kind == Kind.EXPENSE }.sumOf { -it.amount }, l.filter { it.kind == Kind.INCOME }.sumOf { it.amount })
        }
    }
    val recent = remember(transactions, accById) { transactions.filter { !(accById[it.accountId]?.hidden ?: false) }.take(40) }
    val recentByDay = remember(recent) { recent.groupBy { dayOf(it.time) } }

    if (look.glass) {
        GlassHome(
            settings, visible, jars, unconfirmed, categories, spent, earned, mainCurrency, recent, recentByDay, accById, catById,
            pendingCount, unread, subscriptions, listenerEnabled, monoConnected, monoRunning, monoQueued, contentPadding, actions,
            onSync, onGrantListener, onConfirmAccount, onOpenTx, onOpenNotion, onOpenMono, onSeeAll, onOpenSubscriptions, onOpenInbox,
        )
        if (reorder) ReorderDialog(visible, jars, onSave = onReorder, onDismiss = { reorder = false })
        return
    }

    if (look.premium) {
        PremiumHome(
            settings, visible, jars, unconfirmed, categories, spent, earned, mainCurrency, recent, recentByDay, accById, catById,
            pendingCount, unread, subscriptions, listenerEnabled, monoConnected, monoRunning, monoQueued, contentPadding, actions,
            onSync, onGrantListener, onConfirmAccount, onOpenTx, onOpenNotion, onOpenMono, onSeeAll, onOpenSubscriptions, onOpenInbox,
        )
        if (reorder) ReorderDialog(visible, jars, onSave = onReorder, onDismiss = { reorder = false })
        return
    }

    Column(Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection)) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        "monosync",
                        style = if (look.bento) TextStyle(fontFamily = look.display, fontSize = 22.sp, letterSpacing = (-0.3).sp)
                        else TextStyle(fontFamily = MonoRounded, fontWeight = FontWeight.Black, fontSize = 26.sp, letterSpacing = (-0.3).sp),
                    )
                    if (!look.bento && visible.isNotEmpty()) {
                        Text(
                            monthTitle(YearMonth.now(), false) + " · " + Plural.uk(visible.size, "картка", "картки", "карток"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            actions = {
                BadgedBox(
                    badge = { if (unread > 0) Badge { Text(if (unread > 9) "9+" else "$unread") } },
                    modifier = Modifier.padding(end = 8.dp),
                ) {
                    FilledTonalIconButton(
                        onClick = onOpenInbox,
                        shape = if (look.bento) CircleShape else RoundedCornerShape(14.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Icon(if (unread > 0) Icons.Rounded.NotificationsActive else Icons.Rounded.Notifications, "Сповіщення")
                    }
                }
                NotionStatus(settings, pendingCount, onOpenNotion)
                if (monoConnected) {
                    val rotation = if (monoRunning) {
                        val t = rememberInfiniteTransition(label = "sync")
                        t.animateFloat(0f, -360f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "r").value
                    } else 0f
                    FilledTonalIconButton(
                        onClick = onSync,
                        shape = if (look.bento) CircleShape else RoundedCornerShape(14.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        when {
                            monoRunning -> Icon(Icons.Rounded.Sync, "Синхронізація триває", Modifier.rotate(rotation))
                            monoQueued -> Icon(Icons.Rounded.Schedule, "Синхронізація в черзі, чекає на мережу")
                            else -> Icon(Icons.Rounded.Sync, "Синхронізувати")
                        }
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
                scrolledContainerColor = MaterialTheme.colorScheme.surface,
            ),
            scrollBehavior = scroll,
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = contentPadding.calculateBottomPadding() + 96.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(key = "update") { UpdateBanner(Modifier.padding(bottom = 12.dp)) }

            if (!listenerEnabled && settings.monoEnabled) {
                item {
                    ActionCard(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "Дай доступ до сповіщень",
                        text = "Без цього MonoSync не бачить пушів Monobank, а читає він лише сповіщення Mono. Якщо перемикач сірий: Налаштування → Додатки → MonoSync → ⋮ → «Дозволити обмежені налаштування», і спробуй ще раз.",
                        action = "Відкрити налаштування",
                        onAction = onGrantListener,
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }

            items(unconfirmed, key = { "new_" + it.id }) { acc ->
                ActionCard(
                    icon = Icons.Rounded.NewReleases,
                    title = if (acc.isJar) "Нова банка: ${acc.name}" else "Нова картка: ${acc.name}",
                    text = "${acc.cur.code}${acc.maskedPan?.let { " · ${it.takeLast(4)}" } ?: ""}. Підтверди її, і операції почнуть потрапляти в облік та Notion.",
                    action = "Підтвердити",
                    onAction = { onConfirmAccount(acc) },
                    tertiary = true,
                )
                Spacer(Modifier.height(12.dp))
            }

            if (visible.isEmpty() && jars.isEmpty() && unconfirmed.isEmpty()) {
                item {
                    EmptyHero(monoConnected && settings.monoEnabled, onOpenMono, settings.monoEnabled)
                    Spacer(Modifier.height(12.dp))
                }
            }

            val cardStyle = CardStyle.resolve(settings.cardStyle, look.bento)
            if (look.bento) {
                if (visible.isNotEmpty()) item(key = "bento") { HomeCards(cardStyle, visible, flows, actions) }
                if (jars.isNotEmpty()) item(key = "jars") {
                    Spacer(Modifier.height(10.dp))
                    JarsDropdown(jars, actions)
                }
                item(key = "totals") {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BentoStat(Modifier.weight(1f), "Витрати, " + monthLower(YearMonth.now()), Money.formatShort(spent, mainCurrency), MaterialTheme.colorScheme.onSurface)
                        BentoStat(Modifier.weight(1f), "Надійшло", Money.formatShort(earned, mainCurrency), incomeColor())
                    }
                }
            } else {
                if (visible.isNotEmpty()) item(key = "carousel") { HomeCards(cardStyle, visible, flows, actions) }
                if (jars.isNotEmpty()) item(key = "jars") {
                    Spacer(Modifier.height(10.dp))
                    JarsDropdown(jars, actions)
                }
            }

            item(key = "extras") {
                Spacer(Modifier.height(10.dp))
                val soon = subscriptions.filter { it.nextCharge > System.currentTimeMillis() - 5 * 24 * 3600_000L && it.nextCharge < System.currentTimeMillis() + 7 * 24 * 3600_000L }.take(3)
                if (soon.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    UpcomingCard(soon, onOpenSubscriptions)
                }
            }

            if (recent.isEmpty()) {
                item {
                    Text(
                        "Тут з'являться операції, щойно Monobank надішле сповіщення",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
            recentByDay.entries.forEachIndexed { i, (day, list) ->
                item(key = "h_$day") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionLabel(dayTitle(day), Modifier.weight(1f))
                        if (i == 0) TextButton(onClick = onSeeAll, modifier = Modifier.padding(top = 6.dp)) { Text("Усі") }
                    }
                }
                items(list, key = { it.id }) { tx ->
                    Box(Modifier.clip(groupShape(tx == list.first(), tx == list.last()))) {
                        TxRow(tx, accById[tx.accountId], catById[tx.categoryId], accById[tx.transferAccountId], settings.notionEnabled) { onOpenTx(tx) }
                    }
                }
            }
            if (recent.size >= 40) {
                item {
                    TextButton(onClick = onSeeAll, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Усі операції") }
                }
            }
        }
    }
    if (reorder) ReorderDialog(visible, jars, onSave = onReorder, onDismiss = { reorder = false })
}

fun groupShape(first: Boolean, last: Boolean) = RoundedCornerShape(
    topStart = if (first) 24.dp else 6.dp, topEnd = if (first) 24.dp else 6.dp,
    bottomStart = if (last) 24.dp else 6.dp, bottomEnd = if (last) 24.dp else 6.dp,
)

private fun maskOf(acc: AccountEntity) = acc.maskedPan?.let { "•••• " + it.takeLast(4) }

@Composable
private fun CardCarousel(cards: List<AccountEntity>, flows: Map<String, MonthFlow>, actions: CardActions) {
    val onOpen = actions.open
    val scheme = MaterialTheme.colorScheme
    val pager = rememberPagerState { cards.size }
    val monthName = monthLower(YearMonth.now())
    HorizontalPager(
        state = pager,
        contentPadding = PaddingValues(end = if (cards.size > 1) 40.dp else 0.dp),
        pageSpacing = 12.dp,
        modifier = Modifier.fillMaxWidth(),
    ) { page ->
        val acc = cards[page]
        val (bg, fg0) = accentFor(acc, cards)
        val fg = Skins.ink(acc.skin) ?: fg0
        HoldBox(acc, actions, RoundedCornerShape(32.dp), Modifier.fillMaxWidth().height(196.dp)) {
        Card(
            shape = RoundedCornerShape(32.dp),
            colors = CardDefaults.cardColors(containerColor = bg, contentColor = fg),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize()) {
            CardSkin(acc.skin)
            Column(Modifier.fillMaxSize().padding(22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(acc.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    maskOf(acc)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = fg.copy(alpha = 0.75f)) }
                }
                Spacer(Modifier.weight(1f))
                Text("Баланс", style = MaterialTheme.typography.labelMedium, color = fg.copy(alpha = 0.75f))
                FitLine(
                    acc.available?.let { Money.format(it, acc.cur) } ?: "—",
                    TextStyle(fontFamily = MonoRounded, fontWeight = FontWeight.Black, fontSize = 38.sp, letterSpacing = (-0.5).sp, fontFeatureSettings = "tnum"),
                )
                creditSplit(acc)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = fg.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Spacer(Modifier.height(10.dp))
                val f = flows[acc.id]
                Text(
                    if (f == null) "Цього місяця операцій ще не було"
                    else "↓ ${Money.formatShort(f.earned, acc.cur)}    ↑ ${Money.formatShort(f.spent, acc.cur)} за $monthName",
                    style = MaterialTheme.typography.labelMedium.merge(TextStyle(fontFeatureSettings = "tnum")),
                    color = fg.copy(alpha = 0.8f),
                    maxLines = 1,
                )
            }
            }
        }
        }
    }
    if (cards.size > 1) {
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.Center) {
            repeat(cards.size) { i ->
                val on = i == pager.currentPage
                Box(
                    Modifier.padding(horizontal = 3.dp).height(6.dp).width(if (on) 18.dp else 6.dp)
                        .clip(CircleShape).background(if (on) scheme.primary else scheme.outlineVariant),
                )
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    val current = cards[pager.currentPage.coerceIn(0, cards.lastIndex)]
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PillButton(Modifier.weight(1f), "Витрати", scheme.secondaryContainer, scheme.onSecondaryContainer) { onOpen(current, Tabs.OUT) }
        PillButton(Modifier.weight(1f), "Надходження", scheme.tertiaryContainer, scheme.onTertiaryContainer) { onOpen(current, Tabs.IN) }
        PillButton(Modifier.weight(1f), "Фільтри", scheme.surfaceContainerHigh, scheme.onSurface) { onOpen(current, Tabs.ALL) }
    }
}

@Composable
private fun PillButton(modifier: Modifier, label: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(24.dp), color = bg, contentColor = fg, modifier = modifier.height(48.dp)) {
        Box(contentAlignment = Alignment.Center) { Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun BentoCards(cards: List<AccountEntity>, flows: Map<String, MonthFlow>, onOpen: CardActions) {
    val gap = 10.dp
    val first = cards.first()
    val side = cards.drop(1).take(2)
    val rest = cards.drop(3)
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        if (side.isEmpty()) {
            BentoCard(first, cards, flows, big = true, Modifier.fillMaxWidth().height(200.dp), onOpen)
        } else {
            Row(Modifier.height(292.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
                BentoCard(first, cards, flows, big = true, Modifier.weight(1.1f).fillMaxHeight(), onOpen)
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    side.forEach { BentoCard(it, cards, flows, big = false, Modifier.fillMaxWidth().weight(1f), onOpen) }
                }
            }
        }
        rest.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                pair.forEach { BentoCard(it, cards, flows, big = false, Modifier.weight(1f).height(140.dp), onOpen) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BentoCard(
    acc: AccountEntity,
    cards: List<AccountEntity>,
    flows: Map<String, MonthFlow>,
    big: Boolean,
    modifier: Modifier,
    actions: CardActions,
) {
    val (bg, fg0) = accentFor(acc, cards)
    val fg = Skins.ink(acc.skin) ?: fg0
    HoldBox(acc, actions, RoundedCornerShape(28.dp), modifier) {
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = bg, contentColor = fg),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(Modifier.fillMaxSize()) {
        CardSkin(acc.skin)
        Column(Modifier.fillMaxSize().padding(18.dp)) {
            Text(acc.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (big) maskOf(acc)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = fg.copy(alpha = 0.7f)) }
            Spacer(Modifier.weight(1f))
            FitLine(
                acc.available?.let { if (big) Money.formatShort(it, acc.cur) else Money.format(it, acc.cur) } ?: "—",
                TextStyle(fontFamily = LocalLook.current.display, fontSize = if (big) 34.sp else 22.sp, letterSpacing = (-0.5).sp, fontFeatureSettings = "tnum"),
            )
            if (big) {
                flows[acc.id]?.let { f ->
                    Text(
                        "−${Money.formatShort(f.spent, acc.cur)} за ${monthLower(YearMonth.now())}",
                        style = MaterialTheme.typography.labelMedium,
                        color = fg.copy(alpha = 0.75f),
                        modifier = Modifier.padding(top = 4.dp),
                        maxLines = 1,
                    )
                }
            }
        }
        }
    }
    }
}

@Composable
private fun BentoStat(modifier: Modifier, label: String, value: String, valueColor: Color) {
    Surface(modifier = modifier, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            FitLine(value, TextStyle(fontFamily = LocalLook.current.display, fontSize = 20.sp, color = valueColor, fontFeatureSettings = "tnum"))
        }
    }
}

@Composable
private fun JarsDropdown(jars: List<AccountEntity>, actions: CardActions) {
    val scheme = MaterialTheme.colorScheme
    val bento = LocalLook.current.bento
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    val totals = remember(jars) {
        jars.groupBy { it.cur }.map { (c, l) -> Money.formatShort(l.sumOf { it.balance ?: 0 }, c) }.joinToString(" · ")
    }
    val tnum = if (bento) TextStyle(fontFamily = LocalLook.current.display, fontSize = 17.sp, fontFeatureSettings = "tnum")
    else MaterialTheme.typography.titleMedium.merge(TextStyle(fontFeatureSettings = "tnum"))
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (bento) scheme.surfaceContainerHigh else scheme.surfaceContainerLowest,
            contentColor = scheme.onSurface,
        ),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (bento) Bento.Lime else scheme.tertiaryContainer,
                contentColor = if (bento) Bento.Ink else scheme.onTertiaryContainer,
            ) { Icon(Icons.Rounded.Savings, null, Modifier.padding(10.dp).size(20.dp)) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Банки", style = MaterialTheme.typography.titleSmall)
                Text(Plural.uk(jars.size, "банка", "банки", "банок"), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            Text(totals, style = tnum, maxLines = 1)
            Icon(Icons.Rounded.KeyboardArrowDown, if (open) "Згорнути" else "Розгорнути", Modifier.padding(start = 6.dp).rotate(turn))
        }
        if (open) {
            jars.forEachIndexed { i, jar ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 66.dp, end = 16.dp), color = scheme.outlineVariant.copy(alpha = 0.5f))
                HoldBox(jar, actions, RoundedCornerShape(0.dp), Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(start = 66.dp, end = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(jar.name.removePrefix("Банка ").trim('«', '»', '"'), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val goal = jar.goal
                            if (goal != null && goal > 0) {
                                ProgressLine((jar.balance ?: 0).toFloat() / goal, if (bento) Bento.Lime else scheme.tertiary)
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(jar.balance?.let { Money.formatShort(it, jar.cur) } ?: "—", style = MaterialTheme.typography.titleSmall.merge(TextStyle(fontFeatureSettings = "tnum")))
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

class CardActions(
    val open: (AccountEntity, String) -> Unit,
    val edit: (AccountEntity) -> Unit,
    val primary: (AccountEntity) -> Unit,
    val reorder: () -> Unit,
    val primaryId: String?,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HoldBox(acc: AccountEntity, actions: CardActions, shape: Shape, modifier: Modifier, content: @Composable () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    Box(
        modifier.clip(shape).combinedClickable(
            onClickLabel = "Відкрити операції",
            onLongClickLabel = "Дії з карткою",
            onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
            onClick = { actions.open(acc, Tabs.ALL) },
        ),
    ) {
        content()
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            MenuItem("Операції картки", Icons.AutoMirrored.Rounded.ReceiptLong) { menu = false; actions.open(acc, Tabs.ALL) }
            MenuItem("Лише витрати", Icons.Rounded.ArrowUpward) { menu = false; actions.open(acc, Tabs.OUT) }
            MenuItem("Лише надходження", Icons.Rounded.ArrowDownward) { menu = false; actions.open(acc, Tabs.IN) }
            if (!acc.isJar && acc.id != actions.primaryId) {
                MenuItem("Зробити основною", Icons.Rounded.Star) { menu = false; actions.primary(acc) }
            }
            HorizontalDivider()
            MenuItem("Змінити порядок карток", Icons.Rounded.SwapVert) { menu = false; actions.reorder() }
            MenuItem("Налаштування картки", Icons.Rounded.Edit) { menu = false; actions.edit(acc) }
        }
    }
}

@Composable
private fun MenuItem(text: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(text) }, leadingIcon = { Icon(icon, null) }, onClick = onClick)
}

@Composable
private fun ReorderDialog(cards: List<AccountEntity>, jars: List<AccountEntity>, onSave: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val order = remember { mutableStateListOf<AccountEntity>().apply { addAll(cards); addAll(jars) } }
    fun move(from: Int, to: Int) {
        if (to !in order.indices || order[to].isJar != order[from].isJar) return
        order.add(to, order.removeAt(from))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Порядок карток") },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp)) {
                itemsIndexed(order, key = { _, a -> a.id }) { i, a ->
                    Column(Modifier.animateItem()) {
                        if (a.isJar && (i == 0 || !order[i - 1].isJar)) {
                            Text("Банки", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(a.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOfNotNull(a.cur.code, a.maskedPan?.let { "•• " + it.takeLast(4) }).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            val canUp = i > 0 && order[i - 1].isJar == a.isJar
                            val canDown = i < order.lastIndex && order[i + 1].isJar == a.isJar
                            IconButton(onClick = { move(i, i - 1) }, enabled = canUp) { Icon(Icons.Rounded.KeyboardArrowUp, "Вище") }
                            IconButton(onClick = { move(i, i + 1) }, enabled = canDown) { Icon(Icons.Rounded.KeyboardArrowDown, "Нижче") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(order.map { it.id }); onDismiss() }) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Скасувати") } },
    )
}

@Composable
private fun UpcomingCard(subs: List<SubscriptionEntity>, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Subscriptions, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Найближчі списання", style = MaterialTheme.typography.titleSmall)
            }
            subs.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(dueText(s), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        Money.format(s.amount, Currency.byIso(s.currency)),
                        style = MaterialTheme.typography.titleSmall.merge(TextStyle(fontFeatureSettings = "tnum")),
                    )
                }
            }
        }
    }
}

@Composable
private fun NotionStatus(settings: AppSettings, pending: Int, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val money = LocalMoneyColors.current
    val look = LocalLook.current
    val ok = settings.notionConfig != null && settings.notionEnabled && settings.notionLastError == null
    val (mark, tint, label) = when {
        settings.notionConfig == null -> Triple(Icons.Rounded.Close, scheme.error, "Notion не підключено")
        !settings.notionEnabled -> Triple(Icons.Rounded.Close, scheme.onSurfaceVariant, "Синхронізацію з Notion призупинено")
        settings.notionLastError != null -> Triple(Icons.Rounded.Close, scheme.error, "Notion: ${settings.notionLastError}")
        pending > 0 -> Triple(Icons.Rounded.Schedule, scheme.tertiary, "Notion: у черзі $pending")
        else -> Triple(Icons.Rounded.Check, money.income, "Notion синхронізовано")
    }
    BadgedBox(
        badge = {
            Badge(containerColor = tint, contentColor = scheme.surface, modifier = Modifier.offset((-6).dp, 6.dp)) {
                Icon(mark, null, Modifier.size(10.dp))
            }
        },
        modifier = Modifier.padding(end = 8.dp),
    ) {
        FilledTonalIconButton(
            onClick = onClick,
            shape = if (look.bento) CircleShape else RoundedCornerShape(14.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = scheme.surfaceContainerHigh),
        ) {
            Icon(NotionLogo, label, tint = if (ok || pending > 0) scheme.onSurface else scheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ActionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    text: String,
    action: String,
    onAction: () -> Unit,
    tertiary: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (tertiary) scheme.tertiaryContainer else scheme.secondaryContainer,
            contentColor = if (tertiary) scheme.onTertiaryContainer else scheme.onSecondaryContainer,
        ),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null)
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Text(text, style = MaterialTheme.typography.bodyMedium)
            FilledTonalButton(onClick = onAction, modifier = Modifier.align(Alignment.End)) { Text(action) }
        }
    }
}

@Composable
private fun EmptyHero(monoConnected: Boolean, onOpenBanks: () -> Unit, monoEnabled: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(32.dp), color = scheme.primaryContainer, contentColor = scheme.onPrimaryContainer) {
        Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Привіт!", style = MaterialTheme.typography.headlineSmall)
            Text(
                when {
                    monoConnected -> "Підтягую рахунки з банку…"
                    monoEnabled -> "Картки з'являться після першого сповіщення від Mono. Або підключи свій банк, щоб одразу бачити всі баланси."
                    else -> "Підключи свій банк у налаштуваннях, і рахунки з'являться тут."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!monoConnected) {
                FilledTonalButton(onClick = onOpenBanks, modifier = Modifier.align(Alignment.End)) { Text("Вибрати банк") }
            }
        }
    }
}

@Composable
fun incomeColor() = LocalMoneyColors.current.income

@Composable
private fun HomeCards(style: String, cards: List<AccountEntity>, flows: Map<String, MonthFlow>, actions: CardActions) {
    when (style) {
        CardStyle.BENTO -> BentoCards(cards, flows, actions)
        CardStyle.STRIP -> StripCards(cards, flows, actions)
        CardStyle.BANK -> BankCards(cards, flows, actions)
        CardStyle.SQUARE -> SquareCards(cards, flows, actions)
        CardStyle.RINGS -> RingCards(cards, flows, actions)
        CardStyle.FAN -> FanCards(cards, flows, actions)
        else -> CardCarousel(cards, flows, actions)
    }
}

@Composable
private fun skinFg(acc: AccountEntity, fg: Color) = Skins.ink(acc.skin) ?: fg

@Composable
private fun CardFace(acc: AccountEntity, cards: List<AccountEntity>, shape: Shape, modifier: Modifier, content: @Composable BoxScope.(Color) -> Unit) {
    val (bg, fg) = accentFor(acc, cards)
    val ink = skinFg(acc, fg)
    Box(modifier.clip(shape).background(bg)) {
        CardSkin(acc.skin)
        CompositionLocalProvider(LocalContentColor provides ink) { content(ink) }
    }
}

private val numStyle get() = TextStyle(fontFamily = MonoRounded, fontWeight = FontWeight.Black, fontFeatureSettings = "tnum", letterSpacing = (-0.4).sp)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StripCards(cards: List<AccountEntity>, flows: Map<String, MonthFlow>, actions: CardActions) {
    val scheme = MaterialTheme.colorScheme
    var sel by rememberSaveable { mutableStateOf(0) }
    val i = sel.coerceIn(0, cards.lastIndex)
    val shape = RoundedCornerShape(22.dp)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 4.dp, horizontal = 2.dp)) {
        itemsIndexed(cards, key = { _, a -> a.id }) { idx, acc ->
            CardFace(
                acc, cards, shape,
                Modifier.width(140.dp).height(92.dp)
                    .then(if (idx == i) Modifier.border(2.dp, scheme.primary, shape) else Modifier)
                    .combinedClickable(onClick = { sel = idx }, onLongClick = { actions.edit(acc) }),
            ) { fg ->
                Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row {
                        Text(acc.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        acc.maskedPan?.let { Text("•• " + it.takeLast(4), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f)) }
                    }
                    Spacer(Modifier.weight(1f))
                    FitLine(acc.available?.let { Money.formatShort(it, acc.cur) } ?: "—", numStyle.copy(fontSize = 20.sp))
                }
            }
        }
    }
    val acc = cards[i]
    val f = flows[acc.id]
    Spacer(Modifier.height(10.dp))
    Surface(onClick = { actions.open(acc, Tabs.ALL) }, shape = RoundedCornerShape(26.dp), color = scheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text("${acc.name} · Баланс", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
            FitLine(acc.available?.let { Money.format(it, acc.cur) } ?: "—", numStyle.copy(fontSize = 36.sp), Modifier.padding(top = 2.dp, bottom = 10.dp))
            creditSplit(acc)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 0.dp, bottom = 10.dp).offset(y = (-6).dp)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BentoStat(Modifier.weight(1f), "Витрачено", Money.formatShort(f?.spent ?: 0, acc.cur), scheme.onSurface)
                BentoStat(Modifier.weight(1f), "Надійшло", Money.formatShort(f?.earned ?: 0, acc.cur), incomeColor())
            }
        }
    }
}

@Composable
private fun BankCards(cards: List<AccountEntity>, flows: Map<String, MonthFlow>, actions: CardActions) {
    val shape = RoundedCornerShape(18.dp)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
        items(cards, key = { it.id }) { acc ->
            HoldBox(acc, actions, shape, Modifier.width(300.dp).aspectRatio(1.586f)) {
                CardFace(acc, cards, shape, Modifier.fillMaxSize()) { fg ->
                    Box(Modifier.size(200.dp).offset(x = 160.dp, y = (-70).dp).clip(CircleShape).background(fg.copy(alpha = 0.06f)))
                    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(acc.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text("mono", style = TextStyle(fontFamily = MonoRounded, fontWeight = FontWeight.Black, fontSize = 13.sp), color = fg.copy(alpha = 0.8f))
                        }
                        Box(
                            Modifier.padding(top = 14.dp).size(40.dp, 30.dp).clip(RoundedCornerShape(7.dp))
                                .background(Brush.linearGradient(listOf(Color(0xFFE8D28A), Color(0xFFB8963E)))),
                        )
                        Spacer(Modifier.weight(1f))
                        FitLine(acc.available?.let { Money.format(it, acc.cur) } ?: "—", numStyle.copy(fontSize = 28.sp))
                        Row {
                            Text(acc.maskedPan?.let { "•••• " + it.takeLast(4) } ?: "", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), color = fg.copy(alpha = 0.75f), modifier = Modifier.weight(1f))
                            flows[acc.id]?.let { f ->
                                Text("↓${Money.formatShort(f.earned, acc.cur)} ↑${Money.formatShort(f.spent, acc.cur)}", style = MaterialTheme.typography.labelMedium, color = fg.copy(alpha = 0.75f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SquareCards(cards: List<AccountEntity>, flows: Map<String, MonthFlow>, actions: CardActions) {
    val shape = RoundedCornerShape(30.dp)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(cards, key = { it.id }) { acc ->
            HoldBox(acc, actions, shape, Modifier.size(156.dp, 172.dp)) {
                CardFace(acc, cards, shape, Modifier.fillMaxSize()) { fg ->
                    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(34.dp).clip(RoundedCornerShape(12.dp)).background(fg.copy(alpha = 0.12f)))
                        Text(acc.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                        acc.maskedPan?.let { Text("•• " + it.takeLast(4), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.65f)) }
                        Spacer(Modifier.weight(1f))
                        FitLine(acc.available?.let { Money.formatShort(it, acc.cur) } ?: "—", numStyle.copy(fontSize = 22.sp, textAlign = TextAlign.Center))
                        flows[acc.id]?.let { Text("−" + Money.formatShort(it.spent, acc.cur), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RingCards(cards: List<AccountEntity>, flows: Map<String, MonthFlow>, actions: CardActions) {
    val scheme = MaterialTheme.colorScheme
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items(cards, key = { it.id }) { acc ->
            val f = flows[acc.id]
            val part = if (f == null || f.earned <= 0) (if ((f?.spent ?: 0) > 0) 1f else 0f) else (f.spent.toFloat() / f.earned).coerceIn(0f, 1f)
            val (bg, _) = accentFor(acc, cards)
            val ring = if (bg == scheme.primary) scheme.onSurface else scheme.primary
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(150.dp)) {
                HoldBox(acc, actions, CircleShape, Modifier.size(150.dp)) {
                    Canvas(Modifier.fillMaxSize()) {
                        val w = 9.dp.toPx()
                        drawArc(scheme.surfaceContainerHighest, 0f, 360f, false, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), style = Stroke(w))
                        drawArc(ring, -90f, 360f * part, false, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
                    }
                    CardFace(acc, cards, CircleShape, Modifier.fillMaxSize().padding(9.dp)) { fg ->
                        Column(Modifier.fillMaxSize().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            acc.maskedPan?.let { Text("•• " + it.takeLast(4), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f)) }
                            FitLine(acc.available?.let { Money.formatShort(it, acc.cur) } ?: "—", numStyle.copy(fontSize = 20.sp, textAlign = TextAlign.Center))
                            f?.let { Text("−" + Money.formatShort(it.spent, acc.cur), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f)) }
                        }
                    }
                }
                Text(acc.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun FanCards(cards: List<AccountEntity>, flows: Map<String, MonthFlow>, actions: CardActions) {
    val shape = RoundedCornerShape(30.dp)
    val tilt = listOf(-4f, 3f, -2f, 4f, -3f)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 14.dp, bottom = 18.dp, end = 70.dp)) {
        cards.forEachIndexed { idx, acc ->
            Box(Modifier.zIndex((cards.size - idx).toFloat()).width(150.dp).wrapContentWidth(Alignment.Start, unbounded = true)) {
                HoldBox(
                    acc, actions, shape,
                    Modifier.size(220.dp, 250.dp).graphicsLayer { rotationZ = tilt[idx % tilt.size] }
                        .shadow(14.dp, shape),
                ) {
                    CardFace(acc, cards, shape, Modifier.fillMaxSize()) { fg ->
                        Column(Modifier.fillMaxSize().padding(20.dp)) {
                            Text(acc.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            acc.maskedPan?.let { Text("•• " + it.takeLast(4), style = MaterialTheme.typography.labelMedium, color = fg.copy(alpha = 0.7f)) }
                            Spacer(Modifier.weight(1f))
                            Text("Баланс", style = MaterialTheme.typography.labelMedium, color = fg.copy(alpha = 0.7f))
                            FitLine(acc.available?.let { Money.formatShort(it, acc.cur) } ?: "—", numStyle.copy(fontSize = 30.sp))
                            creditSplit(acc)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            flows[acc.id]?.let { f ->
                                Text("↓ ${Money.formatShort(f.earned, acc.cur)}   ↑ ${Money.formatShort(f.spent, acc.cur)}", style = MaterialTheme.typography.labelMedium, color = fg.copy(alpha = 0.75f), modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private val premiumNum = TextStyle(fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum", letterSpacing = (-1.5).sp)

@Composable
private fun PremiumHome(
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
    onSync: () -> Unit,
    onGrantListener: () -> Unit,
    onConfirmAccount: (AccountEntity) -> Unit,
    onOpenTx: (TransactionEntity) -> Unit,
    onOpenNotion: () -> Unit,
    onOpenMono: () -> Unit,
    onSeeAll: () -> Unit,
    onOpenSubscriptions: () -> Unit,
    onOpenInbox: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val list = rememberLazyListState()
    val pager = rememberPagerState { visible.size.coerceAtLeast(1) }
    val current = visible.getOrNull(pager.currentPage.coerceIn(0, (visible.size - 1).coerceAtLeast(0)))
    val density = LocalDensity.current
    val overHeader by remember { derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < with(density) { 200.dp.toPx() } } }
    val view = LocalView.current
    val darkTheme = scheme.surface.luminance() < 0.5f
    DisposableEffect(overHeader, darkTheme) {
        val window = (view.context as? android.app.Activity)?.window
        val ctl = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        ctl?.isAppearanceLightStatusBars = !darkTheme && !overHeader
        onDispose { ctl?.isAppearanceLightStatusBars = !darkTheme }
    }

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize().background(scheme.surface),
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 96.dp),
    ) {
        item(key = "head") {
            Box(Modifier.fillMaxWidth()) {
                Box(Modifier.matchParentSize()) {
                    if (current?.skin != null) CardSkin(current.skin) else PremiumTexture()
                }
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 12.dp, top = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Гроші", color = Color.White, style = premiumNum.copy(fontSize = 28.sp, letterSpacing = (-0.8).sp), modifier = Modifier.weight(1f))
                        GlassButton(onOpenInbox) {
                            BadgedBox(badge = { if (unread > 0) Badge { Text(if (unread > 9) "9+" else "$unread") } }) {
                                Icon(if (unread > 0) Icons.Rounded.NotificationsActive else Icons.Rounded.Notifications, "Сповіщення", tint = Color.White)
                            }
                        }
                        NotionStatus(settings, pendingCount, onOpenNotion)
                        if (monoConnected) GlassButton(onSync) {
                            val rotation = if (monoRunning) {
                                val t = rememberInfiniteTransition(label = "sync")
                                t.animateFloat(0f, -360f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "r").value
                            } else 0f
                            Icon(if (monoQueued && !monoRunning) Icons.Rounded.Schedule else Icons.Rounded.Sync, "Синхронізувати", tint = Color.White, modifier = Modifier.rotate(rotation))
                        }
                    }
                    Spacer(Modifier.height(if (visible.isEmpty()) 40.dp else 24.dp))
                    Box(Modifier.fillMaxWidth().height(if (visible.isEmpty()) 28.dp else 92.dp)) {
                        if (visible.isNotEmpty()) {
                            HorizontalPager(
                                state = pager,
                                contentPadding = PaddingValues(horizontal = 18.dp),
                                pageSpacing = 10.dp,
                                modifier = Modifier.fillMaxSize(),
                            ) { page ->
                                val acc = visible[page]
                                val shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
                                HoldBox(acc, actions, shape, Modifier.fillMaxSize()) {
                                    Row(
                                        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)).padding(horizontal = 18.dp, vertical = 16.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Icon(Icons.Rounded.CreditCard, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        Text(
                                            listOfNotNull(acc.maskedPan?.let { "•• " + it.takeLast(4) }, acc.name).joinToString(" · "),
                                            color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f).padding(start = 8.dp),
                                        )
                                        Text(acc.cur.code, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace))
                                    }
                                }
                            }
                        }
                        Box(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(28.dp)
                                .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(scheme.surface),
                        )
                    }
                }
            }
        }

        item(key = "update") { UpdateBanner(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)) }
        if (!listenerEnabled && settings.monoEnabled) item(key = "listener") {
            ActionCard(
                icon = Icons.Rounded.NotificationsActive,
                title = "Дай доступ до сповіщень",
                text = "Без цього MonoSync не бачить пушів Monobank, а читає він лише сповіщення Mono. Якщо перемикач сірий: Налаштування → Додатки → MonoSync → ⋮ → «Дозволити обмежені налаштування», і спробуй ще раз.",
                action = "Відкрити налаштування",
                onAction = onGrantListener,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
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
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        if (visible.isEmpty() && jars.isEmpty() && unconfirmed.isEmpty()) item(key = "empty") {
            Box(Modifier.padding(horizontal = 16.dp)) { EmptyHero(monoConnected && settings.monoEnabled, onOpenMono, settings.monoEnabled) }
        }

        if (current != null) item(key = "balance") {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Row(
                    Modifier.clip(RoundedCornerShape(10.dp)).clickable { actions.open(current, Tabs.ALL) }.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Баланс картки" + (current.maskedPan?.let { " •• " + it.takeLast(4) } ?: ""),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp))
                }
                FitLine(current.available?.let { Money.format(it, current.cur) } ?: "—", premiumNum.copy(fontSize = 56.sp), Modifier.padding(top = 2.dp, bottom = if (current.creditLimit > 0) 2.dp else 22.dp))
                creditSplit(current)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 22.dp)) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PremiumPill(Modifier.weight(1f), "Витрати") { actions.open(current, Tabs.OUT) }
                    PremiumPill(Modifier.weight(1f), "Надходження") { actions.open(current, Tabs.IN) }
                }
            }
        }

        item(key = "status") {
            val budget = remember(categories) { categories.sumOf { it.budget ?: 0L } }
            val green = LocalMoneyColors.current.income
            val red = LocalMoneyColors.current.warning
            val (title, right, part, color) = if (budget > 0) {
                val left = budget - spent
                Quad("Бюджет місяця", if (left >= 0) "${Money.formatShort(left, mainCurrency)} лишилось" else "понад на ${Money.formatShort(-left, mainCurrency)}", spent.toFloat() / budget, if (left >= 0) green else red)
            } else {
                Quad("Цього місяця", "−${Money.formatShort(spent, mainCurrency)} · +${Money.formatShort(earned, mainCurrency)}", if (earned > 0) spent.toFloat() / earned else if (spent > 0) 1f else 0f, if (spent <= earned) green else red)
            }
            Surface(shape = RoundedCornerShape(24.dp), color = scheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp, 16.dp).border(2.dp, color, RoundedCornerShape(3.dp)))
                        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 10.dp).weight(1f))
                        Text(right, style = MaterialTheme.typography.titleSmall.merge(TextStyle(fontFeatureSettings = "tnum")), maxLines = 1)
                    }
                    Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(5.dp).clip(CircleShape).background(scheme.surfaceContainerHighest)) {
                        Box(Modifier.fillMaxWidth(part.coerceIn(0.02f, 1f)).fillMaxHeight().clip(CircleShape).background(color))
                    }
                }
            }
        }

        if (jars.isNotEmpty()) item(key = "jars") {
            Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) { JarsDropdown(jars, actions) }
        }
        item(key = "soon") {
            val soon = subscriptions.filter { it.nextCharge > System.currentTimeMillis() - 5 * 24 * 3600_000L && it.nextCharge < System.currentTimeMillis() + 7 * 24 * 3600_000L }.take(3)
            if (soon.isNotEmpty()) Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) { UpcomingCard(soon, onOpenSubscriptions) }
        }

        if (recent.isEmpty()) item(key = "noops") {
            Text(
                "Тут з'являться операції, щойно Monobank надішле сповіщення",
                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(24.dp),
            )
        }
        recentByDay.entries.forEachIndexed { i, (day, dayList) ->
            item(key = "h_$day") {
                Row(Modifier.padding(start = 20.dp, end = 8.dp, top = if (i == 0) 18.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(dayTitle(day), style = premiumNum.copy(fontSize = 19.sp, letterSpacing = (-0.4).sp), modifier = Modifier.weight(1f))
                    if (i == 0) TextButton(onClick = onSeeAll) { Text("Усі") }
                }
            }
            items(dayList, key = { it.id }) { tx ->
                Box(Modifier.padding(horizontal = 16.dp).clip(groupShape(tx == dayList.first(), tx == dayList.last()))) {
                    TxRow(tx, accById[tx.accountId], catById[tx.categoryId], accById[tx.transferAccountId], settings.notionEnabled) { onOpenTx(tx) }
                }
            }
        }
        if (recent.size >= 40) item(key = "all") {
            TextButton(onClick = onSeeAll, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Усі операції") }
        }
    }
}

private data class Quad(val a: String, val b: String, val c: Float, val d: Color)

@Composable
private fun GlassButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = Color.White.copy(alpha = 0.14f), modifier = Modifier.padding(end = 8.dp).size(42.dp)) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun PremiumPill(modifier: Modifier, label: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(27.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.height(54.dp)) {
        Box(contentAlignment = Alignment.Center) { Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun PremiumTexture() {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color(0xFF1A1412))
        fun blob(x: Float, y: Float, r: Float, c: Color) = drawCircle(
            Brush.radialGradient(listOf(c, c.copy(alpha = 0f)), center = Offset(size.width * x, size.height * y), radius = size.width * r),
            radius = size.width * r, center = Offset(size.width * x, size.height * y),
        )
        blob(0.2f, 0.3f, 0.38f, Color(0xFF6B2A1A))
        blob(0.75f, 0.6f, 0.42f, Color(0xFF3A1410))
        blob(0.85f, 0.15f, 0.3f, Color(0xFF8A4A2A))
        blob(0.4f, 0.95f, 0.45f, Color(0xFF2A0F0C))
        blob(0.55f, 0.35f, 0.22f, Color(0xFF5A2418))
    }
}

private val glassCards = listOf(
    listOf(Color(0xFF2C2C2E), Color(0xFF0B0B0C)),
    listOf(Color(0xFF0A84FF), Color(0xFF5E5CE6)),
    listOf(Color(0xFFFF9F0A), Color(0xFFFF375F)),
    listOf(Color(0xFF30D158), Color(0xFF0A84FF)),
    listOf(Color(0xFFBF5AF2), Color(0xFFFF375F)),
)

@Composable
private fun GlassHome(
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
    onSync: () -> Unit,
    onGrantListener: () -> Unit,
    onConfirmAccount: (AccountEntity) -> Unit,
    onOpenTx: (TransactionEntity) -> Unit,
    onOpenNotion: () -> Unit,
    onOpenMono: () -> Unit,
    onSeeAll: () -> Unit,
    onOpenSubscriptions: () -> Unit,
    onOpenInbox: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val list = rememberLazyListState()
    val pager = rememberPagerState { visible.size.coerceAtLeast(1) }
    val current = visible.getOrNull(pager.currentPage.coerceIn(0, (visible.size - 1).coerceAtLeast(0)))
    val density = LocalDensity.current
    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > with(density) { 110.dp.toPx() } } }
    val back = rememberLayerBackdrop()
    val headBack = rememberLayerBackdrop()
    val title = TextStyle(fontWeight = FontWeight.Bold, fontSize = 34.sp, letterSpacing = (-0.6).sp)
    val group = RoundedCornerShape(26.dp)

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().layerBackdrop(back).background(scheme.background),
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 16.dp),
        ) {
            item(key = "head") {
                Box(Modifier.fillMaxWidth()) {
                    Box(Modifier.matchParentSize().layerBackdrop(headBack)) {
                        GlassWallpaper(current?.let { glassCards[visible.indexOf(it).coerceAtLeast(0) % glassCards.size] })
                    }
                    Column(Modifier.fillMaxWidth().statusBarsPadding()) {
                        Spacer(Modifier.height(64.dp))
                        Text("Гроші", style = title, modifier = Modifier.padding(horizontal = 20.dp))
                        if (visible.isNotEmpty()) Text(
                            monthTitle(YearMonth.now(), false) + " · " + Plural.uk(visible.size, "картка", "картки", "карток"),
                            style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                        Spacer(Modifier.height(18.dp))
                        if (visible.isNotEmpty()) {
                            HorizontalPager(
                                state = pager,
                                contentPadding = PaddingValues(horizontal = 24.dp),
                                pageSpacing = 12.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) { page -> WalletCard(visible[page], page, actions) }
                            if (visible.size > 1) Row(
                                Modifier.fillMaxWidth().padding(top = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            ) {
                                repeat(visible.size) {
                                    Box(
                                        Modifier.size(if (it == pager.currentPage) 18.dp else 6.dp, 6.dp).clip(CircleShape)
                                            .background(if (it == pager.currentPage) scheme.onSurface else scheme.onSurface.copy(alpha = 0.25f)),
                                    )
                                }
                            }
                        }
                        if (current != null) Row(
                            Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GlassPill(headBack, "Витрати", Modifier.weight(1f)) { actions.open(current, Tabs.OUT) }
                            GlassPill(headBack, "Надходження", Modifier.weight(1f)) { actions.open(current, Tabs.IN) }
                        }
                        Spacer(Modifier.height(22.dp))
                    }
                }
            }

            item(key = "update") { UpdateBanner(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp)) }
            if (!listenerEnabled && settings.monoEnabled) item(key = "listener") {
                ActionCard(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Дай доступ до сповіщень",
                    text = "Без цього MonoSync не бачить пушів Monobank, а читає він лише сповіщення Mono. Якщо перемикач сірий: Налаштування → Додатки → MonoSync → ⋮ → «Дозволити обмежені налаштування», і спробуй ще раз.",
                    action = "Відкрити налаштування",
                    onAction = onGrantListener,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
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
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            if (visible.isEmpty() && jars.isEmpty() && unconfirmed.isEmpty()) item(key = "empty") {
                Box(Modifier.padding(horizontal = 16.dp)) { EmptyHero(monoConnected && settings.monoEnabled, onOpenMono, settings.monoEnabled) }
            }

            item(key = "status") {
                val budget = remember(categories) { categories.sumOf { it.budget ?: 0L } }
                val green = LocalMoneyColors.current.income
                val red = LocalMoneyColors.current.warning
                val (label, right, part, color) = if (budget > 0) {
                    val left = budget - spent
                    Quad("Бюджет місяця", if (left >= 0) "${Money.formatShort(left, mainCurrency)} лишилось" else "понад на ${Money.formatShort(-left, mainCurrency)}", spent.toFloat() / budget, if (left >= 0) green else red)
                } else {
                    Quad("Цього місяця", "−${Money.formatShort(spent, mainCurrency)} · +${Money.formatShort(earned, mainCurrency)}", if (earned > 0) spent.toFloat() / earned else if (spent > 0) 1f else 0f, if (spent <= earned) green else red)
                }
                Surface(shape = group, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp)) {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(label, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
                            Text(right, style = MaterialTheme.typography.titleSmall.merge(TextStyle(fontFeatureSettings = "tnum")), color = scheme.onSurfaceVariant, maxLines = 1)
                        }
                        Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(scheme.surfaceContainerHigh)) {
                            Box(Modifier.fillMaxWidth(part.coerceIn(0.02f, 1f)).fillMaxHeight().clip(CircleShape).background(color))
                        }
                    }
                }
            }

            if (jars.isNotEmpty()) item(key = "jars") {
                Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) { JarsDropdown(jars, actions) }
            }
            item(key = "soon") {
                val soon = subscriptions.filter { it.nextCharge > System.currentTimeMillis() - 5 * 24 * 3600_000L && it.nextCharge < System.currentTimeMillis() + 7 * 24 * 3600_000L }.take(3)
                if (soon.isNotEmpty()) Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) { UpcomingCard(soon, onOpenSubscriptions) }
            }

            if (recent.isEmpty()) item(key = "noops") {
                Text(
                    "Тут з'являться операції, щойно Monobank надішле сповіщення",
                    style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(24.dp),
                )
            }
            recentByDay.entries.forEachIndexed { i, (day, dayList) ->
                item(key = "h_$day") {
                    Row(Modifier.padding(start = 20.dp, end = 8.dp, top = if (i == 0) 20.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(dayTitle(day), style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = (-0.3).sp), modifier = Modifier.weight(1f))
                        if (i == 0) TextButton(onClick = onSeeAll) { Text("Усі") }
                    }
                }
                items(dayList, key = { it.id }) { tx ->
                    val first = tx == dayList.first()
                    val last = tx == dayList.last()
                    Box(
                        Modifier.padding(horizontal = 16.dp).clip(
                            RoundedCornerShape(
                                topStart = if (first) 26.dp else 0.dp, topEnd = if (first) 26.dp else 0.dp,
                                bottomStart = if (last) 26.dp else 0.dp, bottomEnd = if (last) 26.dp else 0.dp,
                            ),
                        ),
                    ) {
                        Column {
                            TxRow(tx, accById[tx.accountId], catById[tx.categoryId], accById[tx.transferAccountId], settings.notionEnabled) { onOpenTx(tx) }
                            if (!last) Box(Modifier.fillMaxWidth().background(scheme.surfaceContainer).padding(start = 72.dp).height(0.5.dp).background(scheme.outlineVariant))
                        }
                    }
                }
            }
            if (recent.size >= 40) item(key = "all") {
                TextButton(onClick = onSeeAll, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Усі операції") }
            }
        }

        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(scrolled, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut() + scaleOut(targetScale = 0.9f)) {
                Box(Modifier.glass(back).height(48.dp).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
                    Text("Гроші", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                }
            }
            Spacer(Modifier.weight(1f))
            GlassGroup(back) {
                IconButton(onClick = onOpenInbox) {
                    BadgedBox(badge = { if (unread > 0) Badge { Text(if (unread > 9) "9+" else "$unread") } }) {
                        Icon(if (unread > 0) Icons.Rounded.NotificationsActive else Icons.Rounded.Notifications, "Сповіщення")
                    }
                }
                GlassNotion(settings, pendingCount, onOpenNotion)
                if (monoConnected) IconButton(onClick = onSync) {
                    val rotation = if (monoRunning) {
                        val t = rememberInfiniteTransition(label = "sync")
                        t.animateFloat(0f, -360f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "r").value
                    } else 0f
                    Icon(if (monoQueued && !monoRunning) Icons.Rounded.Schedule else Icons.Rounded.Sync, "Синхронізувати", modifier = Modifier.rotate(rotation))
                }
            }
        }
    }
}

@Composable
private fun GlassNotion(settings: AppSettings, pending: Int, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val money = LocalMoneyColors.current
    val (mark, tint, label) = when {
        settings.notionConfig == null -> Triple(Icons.Rounded.Close, scheme.error, "Notion не підключено")
        !settings.notionEnabled -> Triple(Icons.Rounded.Close, scheme.onSurfaceVariant, "Синхронізацію з Notion призупинено")
        settings.notionLastError != null -> Triple(Icons.Rounded.Close, scheme.error, "Notion: ${settings.notionLastError}")
        pending > 0 -> Triple(Icons.Rounded.Schedule, scheme.tertiary, "Notion: у черзі $pending")
        else -> Triple(Icons.Rounded.Check, money.income, "Notion синхронізовано")
    }
    IconButton(onClick = onClick) {
        BadgedBox(badge = {
            Badge(containerColor = tint, contentColor = Color.White, modifier = Modifier.offset((-4).dp, 4.dp)) { Icon(mark, null, Modifier.size(9.dp)) }
        }) { Icon(NotionLogo, label) }
    }
}

@Composable
private fun WalletCard(acc: AccountEntity, index: Int, actions: CardActions) {
    val shape = RoundedCornerShape(22.dp)
    val ink = Skins.ink(acc.skin) ?: Color.White
    HoldBox(acc, actions, shape, Modifier.fillMaxWidth().aspectRatio(1.586f)) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(glassCards[index % glassCards.size]))) {
            CardSkin(acc.skin)
            Column(Modifier.fillMaxSize().padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(acc.name, color = ink, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(acc.cur.code, color = ink.copy(alpha = 0.75f), style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.weight(1f))
                Text("Баланс", color = ink.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
                FitLine(acc.available?.let { Money.format(it, acc.cur) } ?: "—", TextStyle(color = ink, fontWeight = FontWeight.Bold, fontSize = 34.sp, letterSpacing = (-0.8).sp, fontFeatureSettings = "tnum"))
                creditSplit(acc)?.let { Text(it, color = ink.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                acc.maskedPan?.let { Text("•••• " + it.takeLast(4), color = ink.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.5.sp), modifier = Modifier.padding(top = 4.dp)) }
            }
        }
    }
}

@Composable
private fun GlassWallpaper(colors: List<Color>?) {
    val bg = MaterialTheme.colorScheme.background
    val light = bg.luminance() > 0.5f
    val a = colors?.getOrNull(0)?.takeIf { it.luminance() > 0.08f } ?: Color(0xFF0A84FF)
    val b = colors?.getOrNull(1)?.takeIf { it.luminance() > 0.08f } ?: Color(0xFFBF5AF2)
    val t by rememberInfiniteTransition(label = "wall").animateFloat(
        0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(20000, easing = LinearEasing), RepeatMode.Restart), label = "t",
    )
    val k = if (light) 0.45f else 0.55f
    Canvas(Modifier.fillMaxSize()) {
        drawRect(bg)
        val w = size.width
        val h = size.height
        fun blob(c: Color, x: Float, y: Float, r: Float) = drawCircle(
            Brush.radialGradient(listOf(c.copy(alpha = k), c.copy(alpha = 0f)), center = Offset(x, y), radius = r),
            radius = r, center = Offset(x, y),
        )
        blob(a, w * (0.2f + 0.12f * kotlin.math.sin(t)), h * (0.18f + 0.06f * kotlin.math.cos(t)), w * 0.75f)
        blob(b, w * (0.85f + 0.1f * kotlin.math.cos(t * 2)), h * (0.3f + 0.08f * kotlin.math.sin(t)), w * 0.7f)
        blob(Color(0xFF64D2FF), w * (0.5f + 0.25f * kotlin.math.sin(t + 2f)), h * (0.62f + 0.05f * kotlin.math.cos(t * 2)), w * 0.6f)
        drawRect(Brush.verticalGradient(0.6f to bg.copy(alpha = 0f), 1f to bg))
    }
}

/** "X кредитних | Y власних" for cards with a credit limit, null otherwise. */
fun creditSplit(acc: AccountEntity): String? {
    if (acc.creditLimit <= 0 || acc.isJar) return null
    val own = acc.balance ?: return null
    val f = { v: Long -> Money.formatShort(v, acc.cur) }
    return if (own >= 0) "${f(acc.creditLimit)} кредитних | ${f(own)} власних"
    else "${f((acc.creditLimit + own).coerceAtLeast(0))} кредитних | борг ${f(-own)}"
}
