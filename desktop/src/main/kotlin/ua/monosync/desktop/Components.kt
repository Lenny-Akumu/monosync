package ua.monosync.desktop

import ua.monosync.common.MenuIcon
import ua.monosync.common.MenuIcons
import ua.monosync.common.MenuMark
import ua.monosync.common.Skins
import ua.monosync.core.History
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.runtime.CompositionLocalProvider
import ua.monosync.common.BrandMark
import ua.monosync.common.Hold
import ua.monosync.common.LocalHold
import ua.monosync.common.hushTap
import ua.monosync.common.veiled
import ua.monosync.core.Money
import kotlin.math.roundToInt

@Composable
fun T(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    size: TextUnit = 14.sp,
    weight: FontWeight = FontWeight.Normal,
    maxLines: Int = 1,
    style: TextStyle = LocalTextStyle.current,
    family: FontFamily? = null,
) {
    I18n.lang
    val cash = LocalPal.current.cash
    Text(
        tr(text).veiled(), modifier, color = if (color == Color.Unspecified) LocalPal.current.ink else color, fontSize = size, fontWeight = weight,
        maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        fontFamily = family ?: if (cash) Onest else null, letterSpacing = if (cash && family == null) (-0.01).em else TextUnit.Unspecified,
        style = style.copy(fontFeatureSettings = "tnum"),
    )
}

@Composable
fun Panel(modifier: Modifier = Modifier, padding: Dp = 20.dp, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(p.radius.dp)
    Column(
        modifier.clip(shape).background(p.panel)
            .then(if (p.glass) Modifier.border(1.dp, p.edge, shape) else Modifier)
            .padding(padding),
        content = content,
    )
}

@Composable
fun Btn(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, primary: Boolean = false, spin: Boolean = false) {
    val p = LocalPal.current
    Row(
        modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(if (primary) p.accent else p.panel2).tap(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        icon?.let { Icon(it, null, tint = if (primary) p.onAccent else p.ink, modifier = Modifier.size(18.dp).turning(spin)) }
        T(text, color = if (primary) p.onAccent else p.ink, weight = FontWeight.SemiBold)
    }
}

@Composable
fun IconBtn(icon: ImageVector, label: String, onClick: () -> Unit, tint: Color = LocalPal.current.ink, spin: Boolean = false) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(LocalPal.current.panel2).tap(label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, tr(label), tint = tint, modifier = Modifier.size(20.dp).turning(spin)) }
}

fun screenIcon(s: Screen): MenuIcon = when (s) {
    Screen.HOME -> MenuIcons.Home
    Screen.OPS -> MenuIcons.Operations
    Screen.ANALYTICS -> MenuIcons.Analytics
    Screen.SUBS -> MenuIcons.Subscriptions
    Screen.CARDS -> MenuIcons.Cards
    Screen.LOANS -> MenuIcons.Loans
    Screen.MARKS -> MenuIcons.Marks
    Screen.JARS -> MenuIcons.Jars
    Screen.BANKS -> MenuIcons.Banks
    Screen.AI -> MenuIcons.Ai
    Screen.SETTINGS -> MenuIcons.Settings
}

/** Asks once more before doing something that cannot be undone. */
@Composable
fun SureBtn(text: String, sure: String, ask: Boolean = true, onClick: () -> Unit) {
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(asked) { if (asked) { kotlinx.coroutines.delay(5000); asked = false } }
    Btn(if (asked) sure else text, { if (asked || !ask) { asked = false; onClick() } else asked = true })
}

@Composable
fun Sidebar(state: AppState) {
    val p = LocalPal.current
    val screens = if (state.style == Style.PANES) Screen.entries.filter { it != Screen.HOME } else Screen.entries
    val slim = state.prefs.slim ?: p.rail
    val shape = RoundedCornerShape(if (p.glass) 28.dp else 0.dp)
    val width by animateDpAsState(if (slim) (if (p.glass) 104.dp else 80.dp) else if (p.glass) 280.dp else 252.dp, tween(260))
    val align = if (slim) Alignment.CenterHorizontally else Alignment.Start
    Column(
        Modifier.width(width).fillMaxHeight()
            .then(if (p.glass) Modifier.padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 12.dp).clip(shape).background(p.side).border(1.dp, p.edge, shape) else Modifier.background(p.side))
            .padding(horizontal = 14.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = align,
    ) {
        if (slim) Icon(BrandMark, "monosync", tint = p.accent, modifier = Modifier.size(48.dp))
        Row(Modifier.padding(bottom = 14.dp).then(if (slim) Modifier else Modifier.fillMaxWidth().padding(start = 4.dp)), verticalAlignment = Alignment.CenterVertically) {
            if (!slim) {
                Icon(BrandMark, null, tint = p.accent, modifier = Modifier.padding(end = 4.dp).size(40.dp))
                T("monosync", color = p.sideInk, size = 23.sp, weight = FontWeight.Black, family = MonoRounded, modifier = Modifier.weight(1f))
            }
            Box(Modifier.size(40.dp).clip(CircleShape).tap(if (slim) "Розгорнути меню" else "Згорнути меню") { state.toggleSide(slim) }, contentAlignment = Alignment.Center) {
                Icon(if (slim) Icons.Rounded.Menu else Icons.Rounded.MenuOpen, tr(if (slim) "Розгорнути меню" else "Згорнути меню"), tint = p.sideSub, modifier = Modifier.size(22.dp))
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = align) {
            if (slim) Box(Modifier.size(48.dp).clip(CircleShape).tap("Пошук") { state.search() }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Search, tr("Пошук"), tint = p.sideSub, modifier = Modifier.size(24.dp)) }
            else Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(if (p.cash) 24.dp else 14.dp)).border(1.dp, p.sideSub.copy(alpha = 0.32f), RoundedCornerShape(if (p.cash) 24.dp else 14.dp))
                    .tap { state.search() }.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Rounded.Search, null, tint = p.sideSub, modifier = Modifier.size(21.dp))
                T("Пошук", color = p.sideSub, weight = FontWeight.Medium, modifier = Modifier.weight(1f))
                T("Ctrl K", color = p.sideSub, size = 12.sp)
            }
            screens.forEach { s ->
                val on = state.screen == s
                val fill by animateColorAsState(if (on) p.sideOn else p.sideOn.copy(alpha = 0f))
                val ink by animateColorAsState(if (s == Screen.AI) p.sideInk else if (on) p.sideOnInk else p.sideSub)
                val solid by animateFloatAsState(if (on) 1f else 0f)
                val back = if (s == Screen.AI) Modifier.aiFlow(on) else Modifier.background(fill)
                if (slim) Box(Modifier.size(48.dp).clip(CircleShape).then(back).tap(s.title) { state.open(s) }, contentAlignment = Alignment.Center) {
                    MenuMark(screenIcon(s), solid, ink, label = tr(s.title))
                } else Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(if (p.cash) 24.dp else 14.dp)).then(back).tap { state.open(s) }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MenuMark(screenIcon(s), solid, ink, 21.dp)
                    T(s.title, color = ink, weight = if (on || s == Screen.AI) FontWeight.SemiBold else FontWeight.Medium)
                }
            }
            if (state.style == Style.PANES) {
                Spacer(Modifier.height(10.dp))
                if (slim) state.cards.forEachIndexed { i, a ->
                    val on = state.accountFilter == a.id
                    Box(Modifier.size(48.dp, 36.dp).clip(RoundedCornerShape(10.dp)).background(if (on) p.sideOn else Color.Transparent).tap(a.name) { state.drill(OpsFilter(), a.id) }, contentAlignment = Alignment.Center) {
                        CardThumb(a, i, Modifier.size(30.dp, 20.dp).clip(RoundedCornerShape(5.dp)))
                    }
                } else {
                    AccountRow(state, null, "Усі рахунки", null, state.accountFilter == null)
                    Section(state, "accounts", "РАХУНКИ", state.cards, 0)
                    Section(state, "jars", "БАНКИ", state.jars, state.cards.size)
                }
            }
        }
        val box = RoundedCornerShape(if (p.cash) 22.dp else 16.dp)
        Column(
            Modifier.padding(top = 8.dp).then(if (slim) Modifier else Modifier.fillMaxWidth()).clip(box).border(1.dp, p.sideSub.copy(alpha = 0.32f), box).padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = align,
        ) {
            PhoneDot(state, slim)
            SyncDot(state, slim)
        }
    }
}

@Composable
private fun Section(state: AppState, id: String, title: String, list: List<Account>, from: Int) {
    if (list.isEmpty()) return
    val p = LocalPal.current
    val open = id !in state.prefs.closed
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = tr(if (open) "Згорнути" else "Розгорнути")) { state.toggleSection(id) }.padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        T(title, color = p.sideSub, size = 12.sp, weight = FontWeight.SemiBold)
        T("${list.size}", color = p.sideSub, size = 12.sp, modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.ExpandMore, null, tint = p.sideSub, modifier = Modifier.size(18.dp).rotate(animateFloatAsState(if (open) 180f else 0f).value))
    }
    AnimatedVisibility(open) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            list.forEachIndexed { i, a -> AccountRow(state, a, a.name, Money.formatShort(a.available(), state.cur(a)), state.accountFilter == a.id, from + i) }
        }
    }
}

@Composable
private fun AccountRow(state: AppState, a: Account?, title: String, amount: String?, on: Boolean, index: Int = 0) {
    val p = LocalPal.current
    val row = @Composable {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) p.sideOn else Color.Transparent)
                .tap { state.drill(OpsFilter(), a?.id) }.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val chip = Modifier.size(30.dp, 20.dp).clip(RoundedCornerShape(5.dp))
            if (a == null) Box(chip.background(p.line)) else CardThumb(a, index, chip)
            T(title, color = p.sideInk, weight = if (on) FontWeight.SemiBold else FontWeight.Medium, modifier = Modifier.weight(1f))
            amount?.let { T(it, color = p.sideSub, size = 13.sp) }
        }
    }
    if (a != null && !a.isJar) CardMenu(state, a) { row() } else row()
}

/** The paired phone and when it last came; without one, the way to pair it. */
@Composable
private fun PhoneDot(state: AppState, slim: Boolean) {
    val p = LocalPal.current
    val on = state.prefs.linkKey != null
    val name = state.prefs.phoneName.ifBlank { "Телефон" }
    val sub = when {
        !on -> null
        state.phoneBusy -> "Синхронізую…"
        state.prefs.phoneSeen > 0 -> "Оновлено ${timeOf(state.prefs.phoneSeen)}"
        else -> "Чекаю на телефон"
    }
    val icon = @Composable { size: Int -> Icon(Icons.Rounded.PhoneAndroid, null, tint = if (on && state.prefs.phoneSeen > 0) p.accent else p.sideSub, modifier = Modifier.size(size.dp)) }
    ContextMenuArea(items = {
        if (!on) emptyList() else listOf(
            MenuItem(tr("Синхронізувати"), Icons.Rounded.Sync) { state.syncPhone() },
            MenuItem(tr("Показати код"), Icons.Rounded.QrCode) { state.pair() },
            MenuItem(tr("Від'єднати"), Icons.Rounded.LinkOff, bad = true) { state.unpair() },
        )
    }) {
        if (slim) Box(Modifier.size(40.dp).clip(CircleShape).tap(if (on) name else "Під'єднати телефон") { state.syncPhone() }, contentAlignment = Alignment.Center) {
            SyncLine(state.phoneBusy, null, Modifier.align(Alignment.BottomCenter).width(22.dp))
            if (state.phoneBusy) Icon(Icons.Rounded.Sync, tr("Синхронізую…"), tint = p.accent, modifier = Modifier.size(20.dp).turning(true)) else icon(20)
        } else Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).tap(if (on) "Синхронізувати з телефоном" else null) { state.syncPhone() }.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            icon(18)
            Column(Modifier.weight(1f)) {
                T(if (on) name else "Під'єднати телефон", color = if (on) p.sideInk else p.sideSub, size = 12.sp, weight = FontWeight.Medium)
                sub?.let { T(it, color = p.sideSub, size = 11.sp) }
                SyncLine(state.phoneBusy, null, Modifier.padding(top = 6.dp).fillMaxWidth())
            }
            AnimatedVisibility(state.phoneBusy, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                Icon(Icons.Rounded.Sync, null, tint = p.accent, modifier = Modifier.size(18.dp).turning(true))
            }
        }
    }
}

@Composable
fun SyncDot(state: AppState, slim: Boolean) {
    val p = LocalPal.current
    val text = state.syncStatus ?: if (state.prefs.demo) "Демо-дані" else if (state.prefs.lastSync > 0) "Оновлено ${timeOf(state.prefs.lastSync)}" else "Ще не синхронізовано"
    if (slim) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { SyncBtn(state, p.sideInk); SyncLine(state.syncStatus != null, state.syncPart, Modifier.width(22.dp)) }
        return
    }
    SyncMenu(state) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).tap("Лише нове") { state.sync() }.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Rounded.Sync, tr("Синхронізувати"), tint = p.sideSub, modifier = Modifier.size(18.dp).turning(state.syncStatus != null))
            Column(Modifier.weight(1f)) {
                T(text, color = p.sideSub, size = 12.sp, maxLines = 2)
                SyncLine(state.syncStatus != null, state.syncPart, Modifier.padding(top = 6.dp).fillMaxWidth())
            }
        }
    }
}

/** Thin line of a running sync: how much is done, or a light going across when nobody knows. */
@Composable
fun SyncLine(on: Boolean, part: Float?, modifier: Modifier = Modifier) {
    val p = LocalPal.current
    AnimatedVisibility(on, modifier, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        val done by animateFloatAsState(part ?: 0f, tween(900, easing = LinearEasing))
        val run by rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing)))
        Canvas(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape)) {
            drawRect(p.sideSub.copy(alpha = 0.22f))
            val r = CornerRadius(size.height / 2)
            if (part != null) drawRoundRect(p.accent, size = Size(size.width * done, size.height), cornerRadius = r)
            else { val w = size.width * 0.38f; drawRoundRect(p.accent, Offset(-w + (size.width + w) * run, 0f), Size(w, size.height), r) }
        }
    }
}

val periods = listOf(1 to "За місяць", 3 to "За 3 місяці", 6 to "За 6 місяців")

/** Right-click menu of a sync button: how far back to load. */
@Composable
fun SyncMenu(state: AppState, content: @Composable () -> Unit) = ContextMenuArea(items = {
    listOf(MenuItem(tr("Лише нове"), Icons.Rounded.Sync) { state.sync() }) +
        periods.map { (n, label) -> MenuItem(tr(label), Icons.Rounded.History) { state.sync(History.days(n, true) ?: 0) } } +
        MenuItem(tr("Свій період…"), Icons.Rounded.DateRange) { state.askPeriod = true }
}) { content() }

@Composable
fun SyncBtn(state: AppState, tint: Color = LocalPal.current.ink) = SyncMenu(state) { IconBtn(Icons.Rounded.Sync, "Лише нове", { state.sync() }, tint, spin = state.syncStatus != null) }

/** Right-click menu for a card: edit, move, hide, make primary. */
@Composable
fun CardMenu(state: AppState, a: Account, content: @Composable () -> Unit) {
    ContextMenuArea(items = {
        listOf(
            MenuItem(tr("Редагувати картку"), Icons.Rounded.Edit) { state.editing = a },
            MenuItem(tr("Перемістити ліворуч"), Icons.Rounded.ChevronLeft) { state.moveCard(a.id, -1) },
            MenuItem(tr("Перемістити праворуч"), Icons.Rounded.ChevronRight) { state.moveCard(a.id, 1) },
            MenuItem(tr("Зробити основною"), Icons.Rounded.Star) { state.makePrimary(a.id) },
            MenuItem(tr(if (a.hidden) "Показувати на головній" else "Сховати з головної"), if (a.hidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff) { state.toggleHidden(a.id) },
        )
    }) { content() }
}

@Composable
fun CardView(state: AppState, a: Account, index: Int, modifier: Modifier = Modifier, compact: Boolean = false) {
    val shape = RoundedCornerShape(if (compact) 18.dp else 24.dp)
    val ink = Skins.ink(a.skin) ?: Color.White
    val soft = ink.copy(alpha = 0.85f)
    CardMenu(state, a) {
        CardThumb(a, index, modifier.shadow(10.dp, shape).clip(shape).tap(lift = true) { state.drill(OpsFilter(), a.id) }, live = true) {
            Column(Modifier.fillMaxSize().padding(if (compact) 16.dp else 22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T(a.name, color = ink, weight = FontWeight.SemiBold, size = 15.sp, modifier = Modifier.weight(1f))
                    T(state.cur(a).code, color = soft, size = 13.sp)
                }
                Spacer(Modifier.weight(1f))
                T("Баланс", color = soft, size = 12.sp)
                CompositionLocalProvider(LocalHold provides Hold({ state.drill(OpsFilter(), a.id) }) {}) {
                    T(Money.format(rolled(a.available()), state.cur(a)), color = ink, size = if (compact) 22.sp else 30.sp, weight = FontWeight.Bold, modifier = Modifier.hushTap())
                }
                creditSplit(state, a)?.let { T(it, color = soft, size = 12.sp) }
                a.maskedPan?.let { T("•••• " + it.takeLast(4), color = soft, size = 12.sp, modifier = Modifier.padding(top = 2.dp)) }
            }
        }
    }
}

fun creditSplit(state: AppState, a: Account): String? {
    if (a.creditLimit <= 0) return null
    val f = { v: Long -> Money.formatShort(v, state.cur(a)) }
    return if (a.balance >= 0) "${f(a.creditLimit)} кредитних | ${f(a.balance)} власних"
    else "${f((a.creditLimit + a.balance).coerceAtLeast(0))} кредитних | борг ${f(-a.balance)}"
}

/** A row of cards that can be dragged to new places. */
@Composable
fun ReorderRow(state: AppState, cards: List<Account>, width: Dp, height: Dp, gap: Dp = 16.dp, compact: Boolean = false) {
    var dragging by remember { mutableStateOf<String?>(null) }
    var offset by remember { mutableStateOf(0f) }
    val step = with(LocalDensity.current) { (width + gap).toPx() }
    val current by rememberUpdatedState(cards)
    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
        cards.forEachIndexed { i, a ->
            val me = dragging == a.id
            CardView(
                state, a, state.cards.indexOfFirst { it.id == a.id }, compact = compact,
                modifier = Modifier.size(width, height).zIndex(if (me) 1f else 0f)
                    .offset { IntOffset(if (me) offset.roundToInt() else 0, 0) }
                    .pointerInput(a.id) {
                        detectDragGestures(
                            onDragStart = { dragging = a.id; offset = 0f },
                            onDragEnd = {
                                // index and list read at drop time: the row may have been reordered since
                                val list = current
                                val from = list.indexOfFirst { it.id == a.id }
                                val target = (from + (offset / step).roundToInt()).coerceIn(0, list.size - 1)
                                if (from >= 0 && target != from) state.moveCardTo(a.id, state.cards.indexOfFirst { it.id == list[target].id })
                                dragging = null; offset = 0f
                            },
                            onDragCancel = { dragging = null; offset = 0f },
                        ) { c, d -> c.consume(); offset += d.x }
                    },
            )
        }
    }
}

fun timeOf(ms: Long): String = java.time.format.DateTimeFormatter.ofPattern("d MMM, HH:mm", I18n.locale)
    .format(java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()))

fun dayTitle(d: java.time.LocalDate): String {
    val today = java.time.LocalDate.now()
    return when (d) {
        today -> "Сьогодні"
        today.minusDays(1) -> "Вчора"
        else -> java.time.format.DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMMM" else "d MMMM yyyy", I18n.locale).format(d)
    }
}

fun hm(ms: Long): String = java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()))
