package ua.monosync.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import ua.monosync.core.Charge
import ua.monosync.core.Money
import ua.monosync.core.SubscriptionDetector
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun Header(title: String, sub: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            T(title, size = 30.sp, weight = FontWeight.Bold)
            sub?.let { T(it, color = LocalPal.current.sub, size = 13.sp) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

@Composable
fun SearchBox(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, hint: String = "Пошук за назвою, сумою, категорією") {
    val p = LocalPal.current
    Row(
        modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(p.panel2).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.Search, null, tint = p.sub, modifier = Modifier.size(18.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) T(hint, color = p.sub)
            BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = p.ink, fontSize = 14.sp), cursorBrush = SolidColor(p.accent), modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    val p = LocalPal.current
    Box(
        Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(if (on) p.ink else p.panel2).clickable(onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { T(text, color = if (on) p.bg else p.ink, size = 13.sp, weight = FontWeight.Medium) }
}

@Composable
fun TxRow(state: AppState, t: Tx, selected: Boolean = false, onClick: () -> Unit = { state.selectedTx = t.id; state.screen = Screen.OPS }) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (selected) p.sideOn else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(p.panel2), contentAlignment = Alignment.Center) {
            T(t.description.take(1).uppercase(), color = p.sub, weight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f)) {
            T(t.description, weight = FontWeight.SemiBold)
            T("${tr(state.category(t))} · ${tr(dayTitle(state.day(t)))}, ${hm(t.time)}", color = p.sub, size = 12.sp)
        }
        T(Money.format(t.amount, state.cur(t), signed = true), color = if (t.amount > 0) p.good else p.ink, weight = FontWeight.SemiBold)
    }
}

// ---------- operations: list + detail ----------

@Composable
fun OpsScreen(state: AppState, showTitle: Boolean = true) {
    val p = LocalPal.current
    var filter by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }
    val list = state.txs(filter, query)
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(400.dp).fillMaxHeight().padding(end = 1.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("Операції", size = 24.sp, weight = FontWeight.Bold)
                    T(state.account(state.accountFilter)?.name ?: "Усі рахунки", color = p.sub, size = 13.sp)
                }
                IconBtn(Icons.Rounded.Sync, "Синхронізувати", { state.sync() })
            }
            SearchBox(query, { query = it }, Modifier.fillMaxWidth())
            Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Усі", filter == "all") { filter = "all" }
                Chip("Витрати", filter == "out") { filter = "out" }
                Chip("Надходження", filter == "in") { filter = "in" }
            }
            if (list.isEmpty()) Empty(state)
            LazyColumn(Modifier.weight(1f)) {
                var last: java.time.LocalDate? = null
                list.take(600).forEach { t ->
                    val d = state.day(t)
                    if (d != last) { last = d; item(key = "d$d") { T(dayTitle(d), color = p.sub, size = 12.sp, weight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp, top = 12.dp, bottom = 4.dp)) } }
                    item(key = t.id) { TxRow(state, t, t.id == state.selectedTx) { state.selectedTx = t.id } }
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(p.line))
        Box(Modifier.weight(1f).fillMaxHeight().padding(start = 32.dp)) {
            val t = state.db.txs.firstOrNull { it.id == state.selectedTx } ?: list.firstOrNull()
            if (t != null) TxDetail(state, t) else T("Обери операцію зліва", color = p.sub)
        }
    }
}

@Composable
fun Empty(state: AppState) {
    val p = LocalPal.current
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        T("Операцій поки немає", weight = FontWeight.SemiBold)
        T("Встав токен Monobank у налаштуваннях або глянь на демо-дані", color = p.sub, maxLines = 3)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("Налаштування", { state.screen = Screen.SETTINGS }, primary = true)
            Btn("Демо-дані", { state.loadDemo() })
        }
    }
}

@Composable
fun TxDetail(state: AppState, t: Tx) {
    val p = LocalPal.current
    var note by remember(t.id) { mutableStateOf(t.note ?: "") }
    var picking by remember(t.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(p.sideOn), contentAlignment = Alignment.Center) {
                T(t.description.take(1).uppercase(), color = p.sideOnInk, size = 20.sp, weight = FontWeight.Bold)
            }
            Column {
                T(t.description, size = 20.sp, weight = FontWeight.Bold)
                T("${tr(dayTitle(state.day(t)))} о ${hm(t.time)} · ${state.account(t.accountId)?.name ?: ""}", color = p.sub, size = 13.sp)
            }
        }
        T(Money.format(t.amount, state.cur(t), signed = true), size = 52.sp, weight = FontWeight.Black, color = if (t.amount > 0) p.good else p.ink, modifier = Modifier.padding(vertical = 22.dp))
        @Composable fun line(k: String, v: String) {
            Row(Modifier.fillMaxWidth().padding(vertical = 11.dp)) { T(k, color = p.sub, modifier = Modifier.weight(1f)); T(v, weight = FontWeight.SemiBold) }
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
        line("Категорія", tr(state.category(t)))
        if (t.mcc > 0) line("MCC", "${t.mcc}" + (ua.monosync.core.Mcc.group(t.mcc)?.let { " · " + tr(it.title) } ?: ""))
        t.balance?.let { line("Залишок після", Money.format(it, state.cur(t))) }
        t.comment?.let { line("Коментар", it) }
        line("Джерело", if (t.id.startsWith("demo")) tr("Демо-дані") else "Monobank API")
        T("Нотатка", color = p.sub, size = 13.sp, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
        Box(Modifier.fillMaxWidth().heightIn(min = 80.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, p.line, RoundedCornerShape(14.dp)).padding(14.dp)) {
            if (note.isEmpty()) T("Додай нотатку", color = p.sub)
            BasicTextField(note, { note = it; state.setNote(t.id, it) }, textStyle = TextStyle(color = p.ink, fontSize = 14.sp), cursorBrush = SolidColor(p.accent), modifier = Modifier.fillMaxWidth())
        }
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn("Змінити категорію", { picking = !picking }, icon = Icons.Rounded.Category)
            if (t.category != null) Btn("Як було", { state.setCategory(t.id, null) })
        }
        if (picking) {
            FlowRowCompat(Modifier.padding(top = 12.dp)) {
                state.categories.forEach { c -> Chip(c, state.category(t) == c) { state.setCategory(t.id, c); picking = false } }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun FlowRowCompat(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

// ---------- cards management ----------

@Composable
fun CardsScreen(state: AppState) {
    val p = LocalPal.current
    Column(Modifier.fillMaxSize()) {
        Header("Картки", "Перетягни картку, щоб змінити порядок. Правий клік — меню.")
        val cards = state.cards
        if (cards.isEmpty()) { Empty(state); return }
        var dragging by remember { mutableStateOf<String?>(null) }
        var dy by remember { mutableStateOf(0f) }
        val rowH = 112.dp
        val step = with(LocalDensity.current) { (rowH + 12.dp).toPx() }
        val primary = state.homeCards.firstOrNull()?.id
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            cards.forEachIndexed { i, a ->
                val me = dragging == a.id
                Panel(
                    Modifier.fillMaxWidth().height(rowH).zIndex(if (me) 1f else 0f).offset { IntOffset(0, if (me) dy.roundToInt() else 0) },
                    padding = 14.dp,
                ) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Icon(
                            Icons.Rounded.DragIndicator, tr("Перетягнути"), tint = p.sub,
                            modifier = Modifier.pointerInput(a.id) {
                                detectDragGestures(
                                    onDragStart = { dragging = a.id; dy = 0f },
                                    onDragEnd = {
                                        val list = state.cards
                                        val from = list.indexOfFirst { it.id == a.id }
                                        if (from >= 0) state.moveCardTo(a.id, (from + (dy / step).roundToInt()).coerceIn(0, list.size - 1))
                                        dragging = null; dy = 0f
                                    },
                                    onDragCancel = { dragging = null; dy = 0f },
                                ) { c, d -> c.consume(); dy += d.y }
                            },
                        )
                        Box(Modifier.size(104.dp, 66.dp).clip(RoundedCornerShape(12.dp)).background(cardBrush(a, i)).padding(10.dp)) {
                            T(state.cur(a).code, color = Color.White, size = 12.sp, weight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                T(a.name, size = 17.sp, weight = FontWeight.Bold)
                                if (a.id == primary) Tag("Основна")
                                if (a.hidden) Tag("Схована")
                            }
                            T(Money.format(a.available(), state.cur(a)) + (a.maskedPan?.let { "  ·  •••• " + it.takeLast(4) } ?: ""), color = p.sub, size = 13.sp)
                            creditSplit(state, a)?.let { T(it, color = p.sub, size = 12.sp) }
                        }
                        IconBtn(Icons.Rounded.KeyboardArrowUp, "Вище", { state.moveCard(a.id, -1) })
                        IconBtn(Icons.Rounded.KeyboardArrowDown, "Нижче", { state.moveCard(a.id, 1) })
                        IconBtn(if (a.hidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (a.hidden) "Показувати на головній" else "Сховати з головної", { state.toggleHidden(a.id) })
                        Btn("Редагувати", { state.editing = a }, icon = Icons.Rounded.Edit)
                    }
                }
            }
        }
    }
}

@Composable
fun Tag(text: String) {
    val p = LocalPal.current
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(p.panel2).padding(horizontal = 8.dp, vertical = 2.dp)) { T(text, color = p.sub, size = 11.sp, weight = FontWeight.SemiBold) }
}

/** Overlay editor: rename, change look, swap with another card, hide. */
@Composable
fun CardEditor(state: AppState, a: Account) {
    val p = LocalPal.current
    var name by remember(a.id) { mutableStateOf(a.name) }
    var look by remember(a.id) { mutableStateOf(a.color) }
    val index = state.cards.indexOfFirst { it.id == a.id }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null) { state.editing = null }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(560.dp).clip(RoundedCornerShape(28.dp)).background(if (p.glass) Color(0xF2FFFFFF) else if (p.dark) p.panel else Color.White)
                .clickable(interactionSource = null, indication = null) {}.padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            T("Редагувати картку", size = 22.sp, weight = FontWeight.Bold)
            val preview = a.copy(name = name.ifBlank { a.name }, color = look)
            CardView(state, preview, index, Modifier.fillMaxWidth().height(190.dp))
            T("Назва", color = p.sub, size = 13.sp)
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, p.line, RoundedCornerShape(14.dp)).padding(14.dp)) {
                BasicTextField(name, { name = it.take(32) }, singleLine = true, textStyle = TextStyle(color = p.ink, fontSize = 15.sp), cursorBrush = SolidColor(p.accent), modifier = Modifier.fillMaxWidth())
            }
            T("Вигляд", color = p.sub, size = 13.sp)
            FlowRowCompat {
                cardLooks.forEachIndexed { i, (title, colors) ->
                    val on = look == i || (look !in cardLooks.indices && lookOf(a, index) == colors)
                    Box(
                        Modifier.size(64.dp, 42.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(colors))
                            .border(if (on) 3.dp else 0.dp, if (on) p.accent else Color.Transparent, RoundedCornerShape(10.dp)).clickable(onClickLabel = tr(title)) { look = i },
                    )
                }
            }
            val others = state.cards.filter { it.id != a.id }
            if (others.isNotEmpty()) {
                T("Поміняти місцями з", color = p.sub, size = 13.sp)
                FlowRowCompat { others.forEach { o -> Chip(o.name, false) { state.swapCards(a.id, o.id) } } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn(if (a.hidden) "Показувати на головній" else "Сховати з головної", { state.toggleHidden(a.id); state.editing = null })
                Spacer(Modifier.weight(1f))
                Btn("Скасувати", { state.editing = null })
                Btn("Зберегти", {
                    state.editCard(a.id, name, look)
                    state.editing = null
                }, primary = true)
            }
        }
    }
}

// ---------- analytics / subs / jars ----------

@Composable
fun Bars(values: List<Pair<String, Long>>, modifier: Modifier = Modifier, highlightLast: Boolean = true) {
    val p = LocalPal.current
    val max = (values.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
        values.forEachIndexed { i, (label, v) ->
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Box(
                    Modifier.fillMaxWidth().fillMaxHeight((v.toFloat() / max * 0.88f).coerceAtLeast(0.02f)).clip(RoundedCornerShape(10.dp))
                        .background(if (highlightLast && i == values.size - 1) p.accent else p.panel2),
                )
                T(label, color = p.sub, size = 11.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

fun monthLabel(ym: YearMonth) = java.time.format.DateTimeFormatter.ofPattern("LLL", I18n.locale).format(ym)

@Composable
fun CategoryBars(state: AppState, ym: YearMonth, limit: Int = 6) {
    val p = LocalPal.current
    val cats = state.byCategory(ym).take(limit)
    val max = (cats.maxOfOrNull { it.second } ?: 1L).coerceAtLeast(1)
    if (cats.isEmpty()) T("Витрат за цей місяць ще немає", color = p.sub)
    cats.forEach { (c, v) ->
        Column(Modifier.padding(vertical = 6.dp)) {
            Row { T(c, size = 13.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f)); T(Money.format(v), size = 13.sp, color = p.sub) }
            Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(p.panel2)) {
                Box(Modifier.fillMaxWidth(v.toFloat() / max).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(p.accent))
            }
        }
    }
}

@Composable
fun AnalyticsScreen(state: AppState) {
    val p = LocalPal.current
    var ym by remember { mutableStateOf(YearMonth.now()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Header("Аналітика", java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy", I18n.locale).format(ym)) {
            IconBtn(Icons.Rounded.ChevronLeft, "Попередній місяць", { ym = ym.minusMonths(1) })
            IconBtn(Icons.Rounded.ChevronRight, "Наступний місяць", { if (ym < YearMonth.now()) ym = ym.plusMonths(1) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Panel(Modifier.weight(1f)) { T("Витрати", color = p.sub); T(Money.format(state.spentIn(ym)), size = 30.sp, weight = FontWeight.Bold) }
            Panel(Modifier.weight(1f)) { T("Надходження", color = p.sub); T(Money.format(state.earnedIn(ym)), size = 30.sp, weight = FontWeight.Bold, color = p.good) }
            Panel(Modifier.weight(1f)) {
                T("Різниця", color = p.sub)
                val d = state.earnedIn(ym) - state.spentIn(ym)
                T(Money.format(d, signed = true), size = 30.sp, weight = FontWeight.Bold, color = if (d >= 0) p.good else p.bad)
            }
        }
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Panel(Modifier.weight(1.2f).height(340.dp)) {
                T("Витрати за пів року", weight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 14.dp))
                Bars((5 downTo 0).map { ym.minusMonths(it.toLong()) }.map { monthLabel(it) to state.spentIn(it) }, Modifier.fillMaxSize())
            }
            Panel(Modifier.weight(1f).height(340.dp)) {
                T("Категорії", weight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
                CategoryBars(state, ym)
            }
        }
    }
}

@Composable
fun SubsScreen(state: AppState) {
    val p = LocalPal.current
    val subs = remember(state.db) {
        SubscriptionDetector.detect(
            state.db.txs.filter { it.amount < 0 }.map { Charge(it.description, it.time, -it.amount, it.currency, it.accountId, it.mcc == 4899) },
            System.currentTimeMillis(),
        )
    }
    Column(Modifier.fillMaxSize()) {
        Header("Підписки", "Знайдено автоматично за повторними списаннями")
        if (subs.isEmpty()) T("Підписок поки не знайдено", color = p.sub)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(subs, key = { it.key }) { s ->
                Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            T(s.name, weight = FontWeight.SemiBold, size = 16.sp)
                            T("${tr(s.period.title)} · наступне ${java.time.format.DateTimeFormatter.ofPattern("d MMMM", I18n.locale).format(java.time.Instant.ofEpochMilli(s.nextCharge).atZone(java.time.ZoneId.systemDefault()))}", color = p.sub, size = 13.sp)
                        }
                        T(Money.format(-s.amountMinor, ua.monosync.core.Currency.byIso(s.currencyIso)), weight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun JarsScreen(state: AppState) {
    val p = LocalPal.current
    Column(Modifier.fillMaxSize()) {
        Header("Банки", "Накопичувальні банки Monobank")
        if (state.jars.isEmpty()) T("Банок поки немає", color = p.sub)
        FlowRowCompat {
            state.jars.forEach { j -> Panel(Modifier.width(300.dp)) { JarBody(state, j) } }
        }
    }
}

@Composable
fun JarBody(state: AppState, j: Account) {
    val p = LocalPal.current
    T(j.name, weight = FontWeight.SemiBold)
    T(Money.format(j.balance, state.cur(j)), size = 24.sp, weight = FontWeight.Bold, modifier = Modifier.padding(vertical = 6.dp))
    j.goal?.takeIf { it > 0 }?.let { g ->
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(p.panel2)) {
            Box(Modifier.fillMaxWidth((j.balance.toFloat() / g).coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(p.accent))
        }
        T("${(j.balance * 100 / g).coerceAtMost(999)}% з ${Money.formatShort(g, state.cur(j))}", color = p.sub, size = 12.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

// ---------- settings ----------

@Composable
fun SettingsScreen(state: AppState) {
    val p = LocalPal.current
    var token by remember { mutableStateOf(state.prefs.token ?: "") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Header("Налаштування")
        Panel(Modifier.fillMaxWidth()) {
            T("Дизайн", weight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 12.dp))
            FlowRowCompat { Style.entries.forEach { s -> StyleTile(s, state.style == s) { state.setStyle(s) } } }
        }
        Panel(Modifier.fillMaxWidth()) {
            T("Мова", weight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Як у системі", state.prefs.lang == "system") { state.setLang("system") }
                Chip("Українська", state.prefs.lang == "uk") { state.setLang("uk") }
                Chip("English", state.prefs.lang == "en") { state.setLang("en") }
            }
        }
        Panel(Modifier.fillMaxWidth()) {
            T("Monobank", weight = FontWeight.SemiBold)
            T("Особистий токен з api.monobank.ua. Зберігається тільки на цьому комп'ютері.", color = p.sub, size = 13.sp, maxLines = 2, modifier = Modifier.padding(vertical = 8.dp))
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, p.line, RoundedCornerShape(14.dp)).padding(14.dp)) {
                if (token.isEmpty()) T("Встав токен", color = p.sub)
                BasicTextField(token, { token = it }, singleLine = true, textStyle = TextStyle(color = p.ink, fontSize = 14.sp), cursorBrush = SolidColor(p.accent),
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("Зберегти й синхронізувати", { state.saveToken(token); state.sync() }, primary = true, icon = Icons.Rounded.Sync)
                if (state.prefs.token != null) Btn("Видалити токен", { token = ""; state.saveToken("") })
            }
        }
        Panel(Modifier.fillMaxWidth()) {
            T("Дані", weight = FontWeight.SemiBold)
            T("Папка: ${Store.dir.absolutePath}", color = p.sub, size = 13.sp, maxLines = 2, modifier = Modifier.padding(vertical = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("Демо-дані", { state.loadDemo() })
                Btn("Стерти все", { state.resetData() })
            }
        }
    }
}

@Composable
fun StyleTile(s: Style, on: Boolean, onClick: () -> Unit) {
    val p = LocalPal.current
    val sp = palFor(s)
    Column(
        Modifier.width(150.dp).clip(RoundedCornerShape(18.dp)).border(if (on) 3.dp else 1.dp, if (on) p.accent else p.line, RoundedCornerShape(18.dp))
            .clickable(onClickLabel = tr(s.title), onClick = onClick).padding(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(10.dp))
                .background(if (s == Style.GLASS) Brush.linearGradient(listOf(Color(0xFF8CD0FF), Color(0xFFE5C8FF), Color(0xFFFFD9A8))) else SolidColor(sp.bg)),
        ) {
            Box(Modifier.width(if (sp.rail) 14.dp else 34.dp).fillMaxHeight().padding(if (sp.glass) 4.dp else 0.dp).clip(RoundedCornerShape(if (sp.glass) 6.dp else 0.dp)).background(sp.side))
            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(50.dp, 18.dp).clip(RoundedCornerShape(5.dp)).background(sp.accent))
                Box(Modifier.size(70.dp, 8.dp).clip(RoundedCornerShape(4.dp)).background(sp.panel2))
                Box(Modifier.size(60.dp, 8.dp).clip(RoundedCornerShape(4.dp)).background(sp.panel2))
            }
        }
        T(s.title, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
    }
}

fun absMoney(v: Long) = Money.format(abs(v))
