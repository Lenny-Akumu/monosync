package ua.monosync.desktop

import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ContextMenuArea
import ua.monosync.common.Skins
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.PointerIcon
import ua.monosync.core.History
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import ua.monosync.common.*
import ua.monosync.core.Money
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
        Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(animateColorAsState(if (on) p.ink else p.panel2).value).tap(onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { T(text, color = if (on) (if (p.dark) Color(0xFF111111) else Color.White) else p.ink, size = 13.sp, weight = FontWeight.Medium) }
}

@Composable
fun TxRow(state: AppState, t: Tx, selected: Boolean = false, onClick: () -> Unit = { state.openTx(t) }) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(animateColorAsState(if (selected) p.sideOn else p.sideOn.copy(alpha = 0f)).value)
            .tap(onClick = onClick).padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(if (p.cash) 42.dp else 36.dp).clip(CircleShape).background(if (p.cash) avatarTint(t.description) else p.panel2), contentAlignment = Alignment.Center) {
            T(t.description.take(1).uppercase(), color = if (p.cash) Color.White else p.sub, size = if (p.cash) 17.sp else 14.sp, weight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f)) {
            T(t.description, weight = FontWeight.SemiBold)
            T("${tr(state.category(t))} · ${tr(dayTitle(state.day(t)))}, ${hm(t.time)}", color = p.sub, size = 12.sp)
        }
        T(Money.format(if (p.cash && t.isOut) -t.amount else t.amount, state.cur(t), signed = !(p.cash && t.isOut)), color = if (t.isIn) p.good else if (t.isTransfer) p.sub else p.ink, weight = FontWeight.SemiBold)
    }
}

// ---------- operations: list + detail ----------

@Composable
fun OpsScreen(state: AppState) {
    val p = LocalPal.current
    val f = state.ops
    val list = state.shown()
    var byCategory by remember { mutableStateOf(false) }
    var byCard by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(400.dp).fillMaxHeight().padding(end = 1.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 14.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.back?.let { b -> IconBtn(Icons.Rounded.ArrowBack, "Назад", { state.open(b) }) }
                Column(Modifier.weight(1f)) {
                    T("Операції", size = 24.sp, weight = FontWeight.Bold)
                    T(state.account(state.accountFilter)?.name ?: "Усі рахунки", color = p.sub, size = 13.sp)
                }
                IconBtn(Icons.Rounded.Add, "Додати операцію", { state.newTx() })
                SyncBtn(state)
            }
            SearchBox(f.query, { state.ops = f.copy(query = it) }, Modifier.fillMaxWidth().padding(end = 12.dp))
            FlowRowCompat(Modifier.padding(vertical = 12.dp)) {
                listOf("all" to "Усі", "out" to "Витрати", "in" to "Надходження", "transfer" to "Перекази").forEach { (k, l) -> Chip(l, f.kind == k) { state.ops = f.copy(kind = k) } }
                Chip(state.account(state.accountFilter)?.name ?: "Картка", state.accountFilter != null) { byCard = !byCard; byCategory = false }
                Chip(f.category ?: "Категорія", f.category != null) { byCategory = !byCategory; byCard = false }
                if (f.from != null && f.to != null) Chip(period(f.from, f.to) + "  ✕", true) { state.ops = f.copy(from = null, to = null, currency = null) }
            }
            AnimatedVisibility(byCard) {
                FlowRowCompat(Modifier.padding(bottom = 12.dp)) {
                    Chip("Усі картки", state.accountFilter == null) { state.accountFilter = null; byCard = false }
                    state.cards.forEach { a -> Chip("${a.name} · ${state.cur(a).code}", state.accountFilter == a.id) { state.accountFilter = a.id; byCard = false } }
                }
            }
            AnimatedVisibility(byCategory) {
                FlowRowCompat(Modifier.padding(bottom = 12.dp)) {
                    Chip("Усі категорії", f.category == null) { state.ops = f.copy(category = null); byCategory = false }
                    state.categories.forEach { c -> Chip(c, f.category == c) { state.ops = f.copy(category = c); byCategory = false } }
                }
            }
            if (state.db.txs.isEmpty()) Empty(state) else if (list.isEmpty()) T("Нічого не знайдено", color = p.sub, modifier = Modifier.padding(10.dp))
            LazyColumn(Modifier.weight(1f)) {
                list.take(1500).groupBy { state.day(it) }.forEach { (d, l) ->
                    item(key = "d$d") {
                        Row(Modifier.animateItem().fillMaxWidth().padding(start = 10.dp, end = 22.dp, top = 12.dp, bottom = 4.dp)) {
                            T(dayTitle(d), color = p.sub, size = 12.sp, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            val spent = l.filter { it.isOut }.groupBy { state.cur(it) }.map { (c, x) -> Money.formatShort(x.sumOf { -it.amount }, c) }
                            if (spent.isNotEmpty()) T("−" + spent.joinToString(" · "), color = p.sub, size = 12.sp)
                        }
                    }
                    items(l, key = { it.id }) { t -> Box(Modifier.animateItem().padding(end = 12.dp)) { TxRow(state, t, t.id == state.selectedTx) { state.draft = null; state.selectedTx = t.id } } }
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(p.line))
        val open = state.draft?.id ?: state.db.txs.firstOrNull { it.id == state.selectedTx }?.id ?: list.firstOrNull()?.id
        AnimatedContent(open, Modifier.weight(1f).fillMaxHeight().padding(start = 32.dp), transitionSpec = { (fadeIn(tween(200)) + slideInVertically(tween(240)) { it / 30 }) togetherWith fadeOut(tween(80)) }) { id ->
            val draft = state.draft?.takeIf { it.id == id }
            val t = state.db.txs.firstOrNull { it.id == id }
            if (draft != null) TxForm(state, draft, t == null) { state.draft = null }
            else if (t != null) TxDetail(state, t) else T("Обери операцію зліва", color = p.sub)
        }
    }
}

private fun period(a: java.time.LocalDate, b: java.time.LocalDate): String {
    val f = { pat: String, d: java.time.LocalDate -> java.time.format.DateTimeFormatter.ofPattern(pat, I18n.locale).format(d) }
    return if (a == b) f("d MMMM", a) else if (a.dayOfMonth == 1 && b == YearMonth.from(a).atEndOfMonth()) f("LLLL yyyy", a) else f("d MMM", a) + " – " + f("d MMM", b)
}

@Composable
fun Empty(state: AppState) {
    val p = LocalPal.current
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        T("Операцій поки немає", weight = FontWeight.SemiBold)
        T("Встав токен Monobank у налаштуваннях, додай виписку іншого банку або глянь на демо-дані", color = p.sub, maxLines = 3)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("Налаштування", { state.open(Screen.SETTINGS) }, primary = true)
            Btn("Мої банки", { state.open(Screen.BANKS) })
            Btn("Демо-дані", { state.loadDemo() })
        }
    }
}

@Composable
fun TxDetail(state: AppState, t: Tx) {
    val p = LocalPal.current
    var note by remember(t.id) { mutableStateOf(t.note ?: "") }
    var picking by remember(t.id) { mutableStateOf(false) }
    var sure by remember(t.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(p.sideOn), contentAlignment = Alignment.Center) {
                T(t.description.take(1).uppercase(), color = p.sideOnInk, size = 20.sp, weight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f)) {
                T(t.description, size = 20.sp, weight = FontWeight.Bold, maxLines = 2, modifier = Modifier.tap("Усі операції з такою назвою") { state.drill(OpsFilter(query = t.description)) })
                T("${tr(dayTitle(state.day(t)))} о ${hm(t.time)} · ${state.account(t.accountId)?.name ?: ""}", color = p.sub, size = 13.sp)
            }
            Btn("Редагувати", { state.draft = t }, icon = Icons.Rounded.Edit)
        }
        T(Money.format(t.amount, state.cur(t), signed = true), size = 52.sp, weight = FontWeight.Black, color = if (t.isIn) p.good else p.ink, modifier = Modifier.padding(vertical = 22.dp))
        @Composable fun line(k: String, v: String, go: (() -> Unit)? = null) {
            Row(Modifier.fillMaxWidth().tap(enabled = go != null) { go?.invoke() }.padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                T(k, color = p.sub, modifier = Modifier.weight(1f)); T(v, weight = FontWeight.SemiBold, maxLines = 3)
                if (go != null) Icon(Icons.Rounded.ChevronRight, null, tint = p.sub, modifier = Modifier.size(18.dp))
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
        line("Категорія", tr(state.category(t))) { state.drill(OpsFilter(category = state.category(t))) }
        line(if (t.isTransfer) (if (t.amount > 0) "На картку" else "З картки") else "Картка", state.account(t.accountId)?.name ?: "—") { state.drill(OpsFilter(), t.accountId) }
        if (t.isTransfer) state.account(t.transferId)?.let { o -> line(if (t.amount > 0) "З рахунку" else "На рахунок", o.name) { state.drill(OpsFilter(kind = "transfer"), o.id) } }
        if (t.opCurrency != null) line("Сума операції", t.opAmount?.let { Money.format(it, ua.monosync.core.Currency.byIso(t.opCurrency), signed = true) } ?: ua.monosync.core.Currency.byIso(t.opCurrency)?.code ?: "—")
        if (t.mcc > 0) line("MCC", "${t.mcc}" + (ua.monosync.core.Mcc.group(t.mcc)?.let { " · " + tr(it.title) } ?: ""))
        t.balance?.let { line("Залишок після", Money.format(it, state.cur(t))) }
        t.comment?.let { line("Коментар", it) }
        line("Джерело", if (t.id.startsWith("demo")) "Демо-дані" else if (t.id.startsWith("imp:")) "Виписка з файлу" else if (t.id.startsWith("own:")) "Вручну" else "Monobank API")
        if (t.isOut) ReceiptPanel(state, t)
        T("Нотатка", color = p.sub, size = 13.sp, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
        Box(Modifier.fillMaxWidth().heightIn(min = 80.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, p.line, RoundedCornerShape(14.dp)).padding(14.dp)) {
            if (note.isEmpty()) T("Додай нотатку", color = p.sub)
            BasicTextField(note, { note = it; state.setNote(t.id, it) }, textStyle = TextStyle(color = p.ink, fontSize = 14.sp), cursorBrush = SolidColor(p.accent), modifier = Modifier.fillMaxWidth())
        }
        FlowRowCompat(Modifier.padding(top = 16.dp)) {
            if (!t.isTransfer) Btn("Змінити категорію", { picking = !picking }, icon = Icons.Rounded.Category)
            if (t.category != null) Btn("Як було", { state.setCategory(t.id, null) })
            if (t.isOut) Btn(if (ua.monosync.core.SubscriptionDetector.key(t.description) in state.db.subs) "Не підписка" else "Це підписка", { state.toggleSub(t) }, icon = Icons.Rounded.EventRepeat)
            Btn(if (sure) "Точно видалити?" else "Видалити", { if (sure) state.removeTx(t.id) else sure = true }, icon = Icons.Rounded.Delete)
        }
        AnimatedVisibility(picking) {
            Box(Modifier.padding(top = 12.dp)) { CategoryPicker(state, state.category(t)) { state.setCategory(t.id, it); picking = false } }
        }
        Spacer(Modifier.height(20.dp))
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
        Header("Картки", "Затисни крапки й перетягни картку, щоб змінити порядок. Правий клік — меню.") {
            Btn("Додати готівку", { state.askCash = "" }, icon = Icons.Rounded.Payments)
        }
        val cards = state.cards
        if (cards.isEmpty()) { Empty(state); return }
        val primary = state.homeCards.firstOrNull()?.id
        Box(Modifier.verticalScroll(rememberScrollState())) {
            DragColumn(cards, { it.id }, { a, to -> state.moveCardTo(a.id, to) }, gap = 12.dp) { i, a, lifted, handle ->
                Panel(Modifier.fillMaxWidth().height(112.dp).shadow(if (lifted) 14.dp else 0.dp, RoundedCornerShape(p.radius.dp)), padding = 14.dp) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Box(handle.fillMaxHeight().width(40.dp).pointerHoverIcon(PointerIcon.Hand), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.DragIndicator, tr("Перетягнути"), tint = if (lifted) p.ink else p.sub)
                        }
                        CardThumb(a, i, Modifier.size(104.dp, 66.dp).clip(RoundedCornerShape(12.dp)), live = true) {
                            T(state.cur(a).code, color = Skins.ink(a.skin) ?: Color.White, size = 12.sp, weight = FontWeight.Bold, modifier = Modifier.padding(10.dp))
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
                        IconBtn(if (a.hidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (a.hidden) "Показувати на головній" else "Сховати з головної", { state.toggleHidden(a.id) })
                        if (a.isCash) Btn("Уточнити залишок", { state.askCash = a.id }, icon = Icons.Rounded.Payments)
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
    var skin by remember(a.id) { mutableStateOf(a.skin) }
    val index = state.cards.indexOfFirst { it.id == a.id }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null) { state.editing = null }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(vertical = 24.dp).width(580.dp).clip(RoundedCornerShape(28.dp)).background(p.sheet)
                .clickable(interactionSource = null, indication = null) {}.padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            T("Редагувати картку", size = 22.sp, weight = FontWeight.Bold)
            val preview = a.copy(name = name.ifBlank { a.name }, color = look, skin = skin)
            CardView(state, preview, index, Modifier.align(Alignment.CenterHorizontally).size(301.dp, 190.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            T("Назва", color = p.sub, size = 13.sp)
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, p.line, RoundedCornerShape(14.dp)).padding(14.dp)) {
                BasicTextField(name, { name = it.take(32) }, singleLine = true, textStyle = TextStyle(color = p.ink, fontSize = 15.sp), cursorBrush = SolidColor(p.accent), modifier = Modifier.fillMaxWidth())
            }
            SkinPicker(state, skin, look, { skin = it }, { look = it; skin = null })
            val others = state.cards.filter { it.id != a.id }
            if (others.isNotEmpty()) {
                T("Поміняти місцями з", color = p.sub, size = 13.sp)
                FlowRowCompat { others.forEach { o -> Chip(o.name, false) { state.swapCards(a.id, o.id) } } }
            }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn(if (a.hidden) "Показувати на головній" else "Сховати з головної", { state.toggleHidden(a.id); state.editing = null })
                if (a.isCash) Btn("Прибрати рахунок", { state.removeCash(a.id); state.editing = null })
                Spacer(Modifier.weight(1f))
                Btn("Скасувати", { state.editing = null })
                Btn("Зберегти", {
                    state.editCard(a.id, name, look, skin)
                    state.editing = null
                }, primary = true)
            }
        }
    }
}

// ---------- analytics / subs / jars ----------

@Composable
fun Bars(values: List<Pair<String, Long>>, modifier: Modifier = Modifier, currency: ua.monosync.core.Currency = ua.monosync.core.Currency.UAH, onClick: (Int) -> Unit) {
    val p = LocalPal.current
    val max = (values.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
        values.forEachIndexed { i, (label, v) ->
            val source = remember { MutableInteractionSource() }
            val hovered by source.collectIsHoveredAsState()
            Column(Modifier.weight(1f).fillMaxHeight().hoverable(source).tap { onClick(i) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    val h = grown((v.toFloat() / max).coerceAtLeast(0.02f), i * 30)
                    Spacer(Modifier.weight((1f - h).coerceAtLeast(0.001f)))
                    T(if (v > 0) Money.formatShort(v, if (values.size > 6) null else currency) else "", color = if (hovered) p.ink else p.sub, size = 11.sp, weight = if (hovered) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.padding(bottom = 4.dp))
                    Box(
                        Modifier.fillMaxWidth().weight(h.coerceAtLeast(0.001f)).clip(RoundedCornerShape(10.dp))
                            .background(animateColorAsState(if (i == values.size - 1) p.accent else if (hovered) p.sub else p.panel2).value),
                    )
                }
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
        Column(Modifier.clip(RoundedCornerShape(10.dp)).tap { state.drill(OpsFilter.month(ym, "out", c, 980)) }.padding(vertical = 6.dp)) {
            Row { T(c, size = 13.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f)); T(Money.format(v), size = 13.sp, color = p.sub) }
            Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(p.panel2)) {
                Box(Modifier.fillMaxWidth(grown(v.toFloat() / max)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(p.accent))
            }
        }
    }
}

@Composable
fun SubsScreen(state: AppState) {
    val p = LocalPal.current
    val rows = remember(state.db) { subRows(state.db) }
    val hidden = rows.filter { it.hidden }
    var showHidden by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Header("Підписки", "Знайдено автоматично за повторними списаннями. Правий клік — редагувати") {
            if (hidden.isNotEmpty()) Chip("Приховані: ${hidden.size}", showHidden) { showHidden = !showHidden }
        }
        if (rows.size == hidden.size) T("Підписок поки не знайдено", color = p.sub)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(rows.filter { !it.hidden } + if (showHidden) hidden else emptyList(), key = { it.found.key }) { r -> SubItem(state, r) }
        }
    }
}

@Composable
private fun SubItem(state: AppState, r: SubRow) {
    val p = LocalPal.current
    val s = r.shown
    val ops = { state.drill(OpsFilter("out", query = r.found.name)) }
    ContextMenuArea(items = {
        if (r.hidden) listOf(ContextMenuItem(tr("Повернути")) { state.saveSub(r) }, ContextMenuItem(tr("Показати операції"), ops))
        else listOf(
            ContextMenuItem(tr("Редагувати")) { state.editingSub = r },
            ContextMenuItem(tr("Показати операції"), ops),
            ContextMenuItem(tr("Це не підписка")) { state.hideSub(r) },
        )
    }) {
        Panel(Modifier.fillMaxWidth().alpha(if (r.hidden) 0.55f else 1f).tap(onClick = ops), padding = 16.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(s.name, weight = FontWeight.SemiBold, size = 16.sp)
                    val due = java.time.Instant.ofEpochMilli(s.nextCharge).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                    val date = java.time.format.DateTimeFormatter.ofPattern("d MMMM", I18n.locale).format(due)
                    T(if (due < java.time.LocalDate.now()) "${tr(s.period.title)} · мало списатись $date" else "${tr(s.period.title)} · наступне $date", color = p.sub, size = 13.sp)
                }
                T(Money.format(-s.amountMinor, ua.monosync.core.Currency.byIso(s.currencyIso)), weight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun SubDialog(state: AppState, r: SubRow) {
    val p = LocalPal.current
    val s = r.shown
    var name by remember(r) { mutableStateOf(s.name) }
    var sum by remember(r) { mutableStateOf(Money.toDecimal(s.amountMinor).toPlainString()) }
    var period by remember(r) { mutableStateOf(s.period) }
    val amount = Money.parseMinor(sum)?.takeIf { it > 0 }
    val ok = amount != null && name.isNotBlank()
    val close = { state.editingSub = null }
    val save = { if (ok) { state.saveSub(r, name, amount!!, period); close() } }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null) { close() }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(500.dp).clip(RoundedCornerShape(24.dp)).background(p.sheet).clickable(interactionSource = null, indication = null) {}.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            T("Підписка", size = 20.sp, weight = FontWeight.Bold)
            T("Назва", color = p.sub, size = 13.sp)
            Input(name, { name = it }, "Назва", Modifier.fillMaxWidth().onEnter { save() })
            T("Сума, ${ua.monosync.core.Currency.byIso(s.currencyIso)?.symbol.orEmpty()}", color = p.sub, size = 13.sp)
            Input(sum, { v -> sum = v.filter { it.isDigit() || it == '.' || it == ',' }.take(10) }, "0", Modifier.fillMaxWidth().onEnter { save() })
            T("Як часто", color = p.sub, size = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { ua.monosync.core.Period.entries.forEach { x -> Chip(x.title, period == x) { period = x } } }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("Зберегти", save, primary = ok)
                Btn("Скасувати", close)
                Btn("Це не підписка", { state.hideSub(r); close() })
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
            state.jars.forEach { j -> Panel(Modifier.width(300.dp).tap(lift = true) { state.drill(OpsFilter(query = j.name)) }) { JarBody(state, j) } }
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
            Box(Modifier.fillMaxWidth(grown((j.balance.toFloat() / g).coerceIn(0f, 1f))).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(p.accent))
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
            val system = isSystemInDarkTheme()
            FlowRowCompat { Style.entries.forEach { s -> StyleTile(s, state.style == s, state.mode.dark(s, system, state.prefs.cash)) { state.setStyle(s) } } }
            AnimatedVisibility(state.style == Style.PREMIUM) {
                Column {
                    T("Вигляд Cash", weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp, bottom = 12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf(Cash.TILES to "Світлі плитки", Cash.CARD to "Чорний з карткою").forEach { (id, title) ->
                            CashTile(id, title, state.prefs.cash == id, state.mode.dark(Style.PREMIUM, system, id)) { state.updatePrefs { it.copy(cash = id) } }
                        }
                    }
                }
            }
            T("Тема", weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp, bottom = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Mode.entries.forEach { m -> Chip(m.title, state.mode == m) { state.setMode(m) } } }
        }
        Panel(Modifier.fillMaxWidth()) {
            T("Зима", weight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Сніг", state.prefs.snow) { state.updatePrefs { it.copy(snow = !it.snow) } }
                Chip("Зимова іконка", state.prefs.winterIcon) { state.updatePrefs { it.copy(winterIcon = !it.winterIcon) } }
            }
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
            if (state.prefs.token != null) {
                T("Завантажити історію", weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp, bottom = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    periods.forEach { (n, label) -> Chip(label, false) { state.sync(History.days(n, true) ?: 0) } }
                    Chip("Свій період…", false) { state.askPeriod = true }
                }
            }
        }
        PhonePanel(state)
        UpdatePanel(state)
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
fun PeriodDialog(state: AppState) {
    val p = LocalPal.current
    var text by remember { mutableStateOf("") }
    var months by remember { mutableStateOf(false) }
    val days = History.days(text.toIntOrNull(), months)
    val go = { if (days != null) { state.askPeriod = false; state.sync(days) } }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null) { state.askPeriod = false }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(400.dp).clip(RoundedCornerShape(24.dp)).background(p.sheet).clickable(interactionSource = null, indication = null) {}.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            T("Свій період", size = 20.sp, weight = FontWeight.Bold)
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).border(1.dp, p.line, RoundedCornerShape(14.dp)).padding(14.dp)) {
                if (text.isEmpty()) T("Скільки", color = p.sub)
                BasicTextField(text, { v -> text = v.filter(Char::isDigit).take(3) }, singleLine = true, textStyle = TextStyle(color = p.ink, fontSize = 14.sp), cursorBrush = SolidColor(p.accent), modifier = Modifier.fillMaxWidth().onEnter { go() })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Днів", !months) { months = false }
                Chip("Місяців", months) { months = true }
            }
            T("Не більше року. Monobank віддає місяць за хвилину на кожну картку", color = p.sub, size = 13.sp, maxLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("Завантажити", go, primary = days != null)
                Btn("Скасувати", { state.askPeriod = false })
            }
        }
    }
}

@Composable
private fun CashTile(id: String, title: String, on: Boolean, dark: Boolean, onClick: () -> Unit) {
    val p = LocalPal.current
    val c = palFor(Style.PREMIUM, dark)
    Column(
        Modifier.width(220.dp).clip(RoundedCornerShape(18.dp)).border(if (on) 3.dp else 1.dp, if (on) p.accent else p.line, RoundedCornerShape(18.dp))
            .tap(title, lift = true, onClick = onClick).padding(10.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(10.dp)).background(c.bg).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (id == Cash.CARD) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TiltedCard(cardTints[0], Modifier.width(104.dp)) {} }
            else {
                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(c.panel).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(64.dp, 14.dp).clip(RoundedCornerShape(4.dp)).background(c.ink))
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(9.dp)).background(c.accent))
                }
                Column(Modifier.width(56.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Art.BARS, Art.JAR).forEach { a -> Box(Modifier.fillMaxWidth().height(41.dp).clip(RoundedCornerShape(10.dp)).background(c.panel), contentAlignment = Alignment.Center) { CashArt(a, Modifier.size(28.dp)) } }
                }
            }
        }
        T(title, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
fun StyleTile(s: Style, on: Boolean, dark: Boolean, onClick: () -> Unit) {
    val p = LocalPal.current
    val sp = palFor(s, dark)
    Column(
        Modifier.width(150.dp).clip(RoundedCornerShape(18.dp)).border(if (on) 3.dp else 1.dp, if (on) p.accent else p.line, RoundedCornerShape(18.dp))
            .tap(s.title, lift = true, onClick = onClick).padding(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().height(80.dp).clip(RoundedCornerShape(10.dp))
                .background(sp.backdrop),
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
