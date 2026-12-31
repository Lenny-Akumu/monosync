package ua.monosync.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.SearchBook
import ua.monosync.core.SearchItem
import ua.monosync.core.SearchKind
import ua.monosync.core.ai.Seek
import ua.monosync.core.ai.SeekOps

/** What the search looks through and where it leads; [T] is an operation. */
class SearchDoor<T>(
    val items: List<SearchItem>,
    /** Operations newest first. */
    val find: (SeekOps) -> List<T>,
    /** What an operation cost, null for income and transfers. */
    val cost: (T) -> Pair<Currency, Long>?,
    /** Null while no AI is connected. */
    val seek: (suspend (String) -> Seek?)?,
    val open: (SearchItem) -> Unit,
    val openOp: (T) -> Unit,
    val all: (SeekOps) -> Unit,
    val chat: (String) -> Unit,
)

private class Hits<T>(val query: String, val items: List<SearchItem>, val ops: List<T>, val by: SeekOps, val ai: Boolean = false)

private const val SHOWN = 4
private val examples = listOf("Кредити", "вчора", ">1000", "курс долара", "де змінити колір")

private val icons = mapOf(
    "home" to MenuIcons.Home.line, "operations" to MenuIcons.Operations.line, "analytics" to MenuIcons.Analytics.line, "cards" to MenuIcons.Cards.line, "jars" to MenuIcons.Jars.line,
    "loans" to MenuIcons.Loans.line, "loan" to MenuIcons.Loans.line, "marks" to MenuIcons.Marks.line, "debts" to MenuIcons.Marks.line, "subscriptions" to MenuIcons.Subscriptions.line, "banks" to MenuIcons.Banks.line, "settings" to MenuIcons.Settings.line,
    "app" to MenuIcons.Settings.line, "chat" to MenuIcons.Ai.line, "ai" to MenuIcons.Ai.line, "inbox" to Icons.Rounded.Notifications, "week" to Icons.Rounded.BarChart, "year" to Icons.Rounded.AutoAwesome,
    "add:expense" to Icons.Rounded.Add, "add:income" to Icons.Rounded.SouthWest, "add:transfer" to Icons.Rounded.SwapHoriz, "scan" to Icons.Rounded.PhotoCamera, "cash" to Icons.Rounded.Payments,
    "rates" to Icons.Rounded.CurrencyExchange, "budgets" to Icons.Rounded.PieChart, "salary" to Icons.Rounded.Payments, "categories" to Icons.Rounded.Category, "drive" to Icons.Rounded.Cloud,
    "backup" to Icons.Rounded.Save, "export" to Icons.Rounded.FileDownload, "sync" to Icons.Rounded.Sync, "devices" to Icons.Rounded.Devices, "notion" to Icons.Rounded.Description,
    "log" to Icons.Rounded.Notes, "errors" to Icons.Rounded.Warning, "appearance" to Icons.Rounded.Palette,
)

private fun iconOf(i: SearchItem): ImageVector = when (i.kind) {
    SearchKind.PAGE, SearchKind.TOOL -> icons[i.go] ?: MenuIcons.Settings.line
    SearchKind.CARD -> MenuIcons.Cards.line
    SearchKind.JAR -> MenuIcons.Jars.line
    SearchKind.LOAN -> MenuIcons.Loans.line
    SearchKind.SUB -> MenuIcons.Subscriptions.line
    SearchKind.CATEGORY -> CatIcons.of(null, null, i.title)?.image ?: Icons.Rounded.Category
    SearchKind.BANK -> MenuIcons.Banks.line
    SearchKind.CHAT -> MenuIcons.Ai.line
}

/** One search for the whole app: pages, functions, own things and operations; the AI helps when nothing is found. */
@Composable
fun <T> SearchBoard(
    query: String, onQuery: (String) -> Unit, door: SearchDoor<T>, look: BoardLook, onClose: () -> Unit, modifier: Modifier = Modifier, side: Dp = 0.dp, keys: Boolean = false,
    scroll: ScrollState = rememberScrollState(), row: @Composable (T, () -> Unit) -> Unit,
) {
    val now by rememberUpdatedState(door)
    val book = remember(door.items, look.locale) { SearchBook(door.items, look.tr) }
    var hits by remember { mutableStateOf<Hits<T>?>(null) }
    var thinking by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf<String?>(null) }
    var again by remember { mutableIntStateOf(0) }
    val asked = remember { HashMap<String, Seek>() }
    var wide by rememberSaveable(query) { mutableStateOf("") }
    var at by remember(query) { mutableIntStateOf(0) }
    val field = remember { FocusRequester() }
    val focus = LocalFocusManager.current

    LaunchedEffect(Unit) { if (query.isBlank()) { delay(120); runCatching { field.requestFocus() } } }
    LaunchedEffect(query, book, door.seek == null, again) {
        thinking = false; failed = null
        val q = query.trim()
        if (q.isEmpty()) { hits = null; return@LaunchedEffect }
        delay(60)
        val plain = withContext(Dispatchers.Default) { SeekOps(q).let { by -> 
            val items = book.find(q)
            // A misspelled shop is still known by its subscription.
            val near = items.firstOrNull()?.takeIf { it.kind == SearchKind.SUB }
            val ops = now.find(by)
            if (ops.isEmpty() && near != null) SeekOps(near.title).let { Hits(q, items, now.find(it), it) } else Hits(q, items, ops, by)
        } }
        hits = plain
        val seek = now.seek
        if (plain.items.isNotEmpty() || plain.ops.isNotEmpty() || seek == null || q.count(Char::isLetterOrDigit) < 3) return@LaunchedEffect
        val key = q.lowercase()
        if (key !in asked) delay(900)
        thinking = true
        try {
            val found = asked[key] ?: seek(q)?.also { asked[key] = it }
            if (found != null) hits = withContext(Dispatchers.Default) { Hits(q, found.places, found.ops?.let(now.find).orEmpty(), found.ops ?: SeekOps(q), true) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = e.message ?: "ШІ не відповів"
        }
        thinking = false
    }

    val shown = hits
    val groups = remember(shown, wide) {
        shown?.items?.groupBy { it.kind }?.map { (k, l) -> Triple(k, if (wide == k.name || l.size == SHOWN + 1) l else l.take(SHOWN), l.size) }.orEmpty()
    }
    val steps = groups.flatMap { g -> g.second.map { i -> { now.open(i) } } } + shown?.ops?.take(5)?.map { o -> { now.openOp(o) } }.orEmpty()

    Column(modifier) {
        SearchField(
            query, onQuery, look, thinking, onClose, Modifier.padding(horizontal = side), field,
            onEnter = { focus.clearFocus() },
        ) { e ->
            if (e.type != KeyEventType.KeyDown || steps.isEmpty()) return@SearchField false
            when (e.key) {
                Key.DirectionDown -> at = (at + 1).coerceAtMost(steps.size - 1)
                Key.DirectionUp -> at = (at - 1).coerceAtLeast(0)
                Key.Enter, Key.NumPadEnter -> steps[at.coerceIn(steps.indices)]()
                else -> return@SearchField false
            }
            true
        }
        Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = side).padding(top = 8.dp, bottom = 24.dp)) {
            if (query.isBlank()) { Start(look, door, onQuery); return@Column }
            if (shown == null) return@Column
            val none = shown.items.isEmpty() && shown.ops.isEmpty()
            if (shown.ai && !none) Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Mark(MenuIcons.Ai.fill, aiGlow[1], 20.dp)
                look.say(meant(shown.by, look).let { if (it.isEmpty()) "Ось що знайшов ШІ" else look.tr("ШІ шукав") + ": " + it }, 14, look.sub, lines = 3)
            }
            var n = 0
            groups.forEach { (kind, list, size) ->
                Head(kind.title, look, if (list.size < size) look.tr("Ще") + " ${size - list.size}" else null) { wide = kind.name }
                list.forEach { i -> Entry(i, look, n++ == at && keys) { door.open(i) } }
            }
            if (shown.ops.isNotEmpty()) {
                Head(look.tr("Операції") + " · ${shown.ops.size}", look, "Показати всі".takeIf { shown.ops.size > 5 || shown.ai }) { door.all(shown.by) }
                val spent = remember(shown) { shown.ops.mapNotNull(door.cost).groupBy({ it.first }, { it.second }).map { (c, l) -> Money.formatShort(l.sum(), c) } }
                if (spent.isNotEmpty() && shown.ops.size > 1) look.say(look.tr("Витрачено") + ": " + spent.joinToString(" · "), 14, look.sub, modifier = Modifier.padding(bottom = 4.dp), lines = 2)
                shown.ops.take(5).forEach { o ->
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (n++ == at && keys) look.soft else androidx.compose.ui.graphics.Color.Transparent)) { row(o) { door.openOp(o) } }
                }
            }
            if (none) when {
                thinking -> look.say("Звичайний пошук нічого не знайшов, питаю ШІ…", 15, look.sub, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp), lines = 3)
                else -> {
                    look.say("Нічого не знайдено", 17, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 20.dp))
                    failed?.let { look.say(it, 14, look.sub, modifier = Modifier.padding(top = 4.dp), lines = 4); Box(Modifier.padding(top = 10.dp)) { look.button("Спробувати ще", false) { again++ } } }
                }
            }
            Box(Modifier.padding(top = 14.dp)) {
                if (door.seek != null) Line(MenuIcons.Ai.line, look.tr("Спитати ШІ") + ": «${query.trim()}»", "Відповідь у чаті", look) { door.chat(query.trim()) }
                else Line(MenuIcons.Ai.line, "Підключи ШІ", "Він зрозуміє запит своїми словами, коли звичайний пошук нічого не знайде", look) { door.open(SearchItem(SearchKind.TOOL, "ШІ-помічник", go = "ai")) }
            }
        }
    }
}

/** What the AI looked for, in words. */
private fun meant(o: SeekOps, look: BoardLook): String {
    fun date(d: java.time.LocalDate) = DateTimeFormatter.ofPattern("d MMM yyyy", look.locale).format(d)
    return listOfNotNull(
        when (o.kind) { "expense" -> "Витрати"; "income" -> "Надходження"; "transfer" -> "Перекази"; else -> null }?.let(look.tr), o.category?.let(look.tr), o.account,
        o.query.split(" | ").map(String::trim).filter { it.isNotEmpty() }.distinct().take(4).joinToString(", ").takeIf { it.isNotEmpty() },
        when { o.from != null && o.to != null -> date(o.from!!) + " – " + date(o.to!!); o.from != null -> look.tr("з") + " " + date(o.from!!); o.to != null -> look.tr("до") + " " + date(o.to!!); else -> null },
    ).joinToString(" · ")
}

@Composable
private fun SearchField(
    query: String, onQuery: (String) -> Unit, look: BoardLook, thinking: Boolean, onClose: () -> Unit, modifier: Modifier, focus: FocusRequester, onEnter: () -> Unit, onKey: (KeyEvent) -> Boolean,
) = Row(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    val shape = RoundedCornerShape(26.dp)
    val glow = if (thinking) rememberInfiniteTransition().animateFloat(0.35f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse)).value else 0f
    Row(
        Modifier.weight(1f).height(52.dp).clip(shape).background(look.soft).border(1.5.dp, Brush.horizontalGradient(aiGlow.map { it.copy(alpha = glow) }), shape).padding(horizontal = 16.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        if (thinking) Mark(MenuIcons.Ai.fill, aiGlow[1], 22.dp) else Mark(Icons.Rounded.Search, look.sub, 22.dp)
        Box(Modifier.weight(1f), Alignment.CenterStart) {
            if (query.isEmpty()) look.say("Операції, сторінки, картки, кредити…", 16, look.sub)
            BasicTextField(
                query, { onQuery(it.take(200)) }, Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent(onKey).semantics { contentDescription = look.tr("Пошук") }, singleLine = true,
                textStyle = look.text.copy(color = look.ink, fontSize = 16.sp), cursorBrush = SolidColor(look.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { onEnter() }),
            )
        }
        AnimatedVisibility(query.isNotEmpty()) { Tap("Очистити", Icons.Rounded.Close, look, 32.dp) { onQuery(""); runCatching { focus.requestFocus() } } }
    }
    look.say("Закрити", 15, look.accent, FontWeight.SemiBold, Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClose).padding(horizontal = 8.dp, vertical = 10.dp))
}

@Composable
private fun Tap(label: String, icon: ImageVector, look: BoardLook, size: Dp, onClick: () -> Unit) =
    Box(Modifier.size(size).hint(look.tr(label)).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = look.tr(label) }, Alignment.Center) { Mark(icon, look.sub, 20.dp) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Start(look: BoardLook, door: SearchDoor<T>, onQuery: (String) -> Unit) {
    Head("Спробуй", look)
    FlowRow(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { examples.forEach { e -> look.button(e, false) { onQuery(look.tr(e)) } } }
    Head("Швидкий доступ", look)
    listOf("add:expense", "scan", "rates", "budgets", "salary", "export", "banks", "appearance").mapNotNull { go -> door.items.firstOrNull { it.go == go && it.spot == null } }.forEach { i -> Entry(i, look, false) { door.open(i) } }
}

@Composable
private fun Head(title: String, look: BoardLook, more: String? = null, onMore: () -> Unit = {}) = Row(Modifier.fillMaxWidth().padding(top = 14.dp).heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
    look.say(title, 13, look.sub, FontWeight.SemiBold, Modifier.weight(1f))
    if (more != null) look.say(more, 14, look.accent, FontWeight.SemiBold, Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onMore).padding(horizontal = 10.dp, vertical = 8.dp))
}

@Composable
private fun Entry(i: SearchItem, look: BoardLook, on: Boolean, onClick: () -> Unit) = Line(iconOf(i), i.title, i.hint, look, i.sum, on, onClick)

@Composable
private fun Line(icon: ImageVector, title: String, hint: String, look: BoardLook, sum: String? = null, on: Boolean = false, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (on) look.soft.copy(alpha = 0.6f) else androidx.compose.ui.graphics.Color.Transparent).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 8.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(look.accent.copy(alpha = 0.14f)), Alignment.Center) { Mark(icon, look.ink, 20.dp) }
    Column(Modifier.weight(1f)) {
        look.say(title, 15, weight = FontWeight.SemiBold)
        if (hint.isNotBlank()) look.say(hint, 13, look.sub, lines = 2)
    }
    if (sum != null) look.num(sum, 15) else Mark(Icons.Rounded.ChevronRight, look.sub, 20.dp)
}
