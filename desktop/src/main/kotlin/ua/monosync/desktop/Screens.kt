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
import ua.monosync.core.Currency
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
fun SearchBox(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, hint: String = "Пошук за назвою, сумою, датою") {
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
        val face = if (t.isTransfer) null else ua.monosync.common.faceOf(t.description, t.isOut, t.mcc)
        if (face != null) ua.monosync.common.SubCircle(t.description, face, if (p.cash) 42.dp else 36.dp, font = if (p.cash) Onest else null)
        else Box(Modifier.size(if (p.cash) 42.dp else 36.dp).clip(CircleShape).background(if (p.cash) avatarTint(t.description) else p.panel2), contentAlignment = Alignment.Center) {
            T(t.description.take(1).uppercase(), color = if (p.cash) Color.White else p.sub, size = if (p.cash) 17.sp else 14.sp, weight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f)) {
            T(t.description, weight = FontWeight.SemiBold)
            T("${tr(state.category(t))} · ${tr(dayTitle(state.day(t)))}, ${hm(t.time)}", color = p.sub, size = 12.sp)
        }
        T(Money.format(if (p.cash && t.isOut) -t.amount else t.amount, state.cur(t), signed = !(p.cash && t.isOut)), color = if (t.isIn) p.good else if (t.isTransfer) p.sub else p.ink, weight = FontWeight.SemiBold)
    }
}

@Composable
fun Empty(state: AppState) {
    val p = LocalPal.current
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        T("Операцій поки немає", weight = FontWeight.SemiBold)
        T("Встав токен Monobank у налаштуваннях або додай виписку іншого банку", color = p.sub, maxLines = 3)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("Налаштування", { state.open(Screen.SETTINGS); state.part = Part.LINKS }, primary = true)
            Btn("Мої банки", { state.open(Screen.BANKS) })
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun FlowRowCompat(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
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
            SkinPicker(state, state.cur(a)?.code, skin, look, { skin = it }, { look = it; skin = null })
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
fun CategoryBars(state: AppState, ym: YearMonth, limit: Int = 6, c: Currency = Currency.UAH) {
    val p = LocalPal.current
    val cats = remember(state.db, ym, limit, c, state.bank) { state.byCategory(ym, c.iso).take(limit) }
    val max = (cats.maxOfOrNull { it.second } ?: 1L).coerceAtLeast(1)
    if (cats.isEmpty()) T("Витрат за цей місяць ще немає", color = p.sub)
    cats.forEach { (n, v) ->
        Column(Modifier.clip(RoundedCornerShape(10.dp)).tap { state.drill(OpsFilter.month(ym, "out", n, c.iso)) }.padding(vertical = 6.dp)) {
            Row { T(n, size = 13.sp, weight = FontWeight.Medium, modifier = Modifier.weight(1f)); T(Money.format(v, c), size = 13.sp, color = p.sub) }
            Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(p.panel2)) {
                Box(Modifier.fillMaxWidth(grown(v.toFloat() / max)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(p.accent))
            }
        }
    }
}

@Composable
fun IconDialog(state: AppState, name: String) {
    val p = LocalPal.current
    val close = { state.editingIcon = null }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null) { close() }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(vertical = 16.dp).size(560.dp, 620.dp).clip(RoundedCornerShape(24.dp)).background(p.sheet).clickable(interactionSource = null, indication = null) {}.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Avatar(state.categoryIcon(name), categoryTint(name), 48.dp)
                Column {
                    T(name, size = 20.sp, weight = FontWeight.Bold)
                    T("Іконка категорії", color = p.sub, size = 13.sp)
                }
            }
            ua.monosync.common.CatIconGrid(state.catIcon(name)?.id, pickerInk(), p.accent, p.onAccent, Modifier.weight(1f)) { state.setCatIcon(name, it) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("Готово", close, primary = true)
                if (name in state.db.catIcons) Btn("Повернути звичайну", { state.setCatIcon(name, null) })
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
    var icon by remember(r) { mutableStateOf(state.db.subIcons[r.found.key]) }
    val amount = Money.parseMinor(sum)?.takeIf { it > 0 }
    val ok = amount != null && name.isNotBlank()
    val close = { state.editingSub = null }
    val save = { if (ok) { state.saveSub(r, name, amount!!, period); state.setSubIcon(r, icon); close() } }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null) { close() }, contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(vertical = 16.dp).width(520.dp).clip(RoundedCornerShape(24.dp)).background(p.sheet).clickable(interactionSource = null, indication = null) {}.verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            T("Підписка", size = 20.sp, weight = FontWeight.Bold)
            T("Назва", color = p.sub, size = 13.sp)
            Input(name, { name = it }, "Назва", Modifier.fillMaxWidth().onEnter { save() })
            T("Сума, ${ua.monosync.core.Currency.byIso(s.currencyIso)?.symbol.orEmpty()}", color = p.sub, size = 13.sp)
            Input(sum, { v -> sum = v.filter { it.isDigit() || it == '.' || it == ',' }.take(10) }, "0", Modifier.fillMaxWidth().onEnter { save() })
            T("Колір і зображення", color = p.sub, size = 13.sp)
            ua.monosync.common.SubIconPicker(name, icon, pickerInk(), onPhoto = { ownIcon(state) { icon = ua.monosync.core.SubIcon(picture = ua.monosync.core.SubIcon.PHOTO + it).text() } }) { icon = it }
            T("Як часто", color = p.sub, size = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { ua.monosync.core.Period.entries.forEach { x -> Chip(x.title, period == x) { period = x } } }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("Зберегти", save, primary = ok)
                Btn("Скасувати", close)
                Btn("Це кредит/ОЧ", { close(); state.subToLoan(r) })
                Btn("Це не підписка", { state.hideSub(r); close() })
            }
        }
    }
}

@Composable
fun Window(width: androidx.compose.ui.unit.Dp, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPal.current
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(interactionSource = null, indication = null) { close() }, contentAlignment = Alignment.Center) {
        Column(Modifier.padding(vertical = 16.dp).width(width).clip(RoundedCornerShape(24.dp)).background(p.sheet).clickable(interactionSource = null, indication = null) {}.padding(24.dp)) { content() }
    }
}

/** Lets the home page show the rates. */
@Composable
fun Rates(state: AppState, modifier: Modifier = Modifier) = CompositionLocalProvider(
    ua.monosync.common.LocalRates provides ua.monosync.common.RateDoor(state.rateBook, state.rateCurs, state.withMono) { state.ratesOpen = true },
) { ua.monosync.common.RateRow(boardLook(), modifier) }

@Composable
fun RatesDialog(state: AppState) = Window(500.dp, { state.ratesOpen = false }) {
    ua.monosync.common.Converter(
        state.rateBook, state.withMono, state.rateCurs, state.rateBusy, boardLook(), title = { T(it, size = 20.sp, weight = FontWeight.Bold) },
        onRefresh = { state.refreshRates() }, onPick = state::pickRates, onClose = { state.ratesOpen = false },
    )
}

@Composable
fun SalaryAskDialog(state: AppState, m: ua.monosync.core.Missed, alike: List<ua.monosync.core.ai.AiTx>) {
    val own = state.cards.filter { (it.isCash || it.isBank) && !it.hidden }.sortedWith(compareBy({ !it.isCash }, { it.currency != m.currency.iso })).map { ua.monosync.common.PayPlace(it.id, it.name, state.cur(it)) }
    val cash = ua.monosync.core.CashBox.id(m.currency)
    val places = if (own.any { it.id == cash }) own else listOf(ua.monosync.common.PayPlace(cash, "Готівка", m.currency)) + own
    Window(480.dp, { state.payLater(m) }) {
        ua.monosync.common.SalaryAsk(
            m, alike, places, boardLook(), title = { T(it, size = 20.sp, weight = FontWeight.Bold) },
            onThis = { state.payThis(m, it) }, onAdd = { p, v -> state.payAdd(m, p, v) }, onLater = { state.payLater(m) }, onSkip = { state.paySkip(m) },
        )
    }
}

@Composable
fun DaysDialog(state: AppState) {
    val close = { state.pickDays = false }
    val f = state.ops
    Window(480.dp, close) {
        ua.monosync.common.PeriodPicker(
            f.from, f.to, state.db.txs.minByOrNull { it.time }?.let(state::day) ?: java.time.LocalDate.now(), boardLook(),
            title = { T("Період", size = 20.sp, weight = FontWeight.Bold) }, onClose = close,
        ) { p -> state.ops = f.copy(from = p?.first, to = p?.second); close() }
    }
}

/** A photo, logo or colour for everything with this name. */
@Composable
fun FaceDialog(state: AppState, name: String) {
    val p = LocalPal.current
    val now = ua.monosync.common.LocalFaces.current[ua.monosync.core.SubscriptionDetector.key(name)]
    var icon by remember(name) { mutableStateOf(now) }
    val close = { state.facing = null }
    Window(520.dp, close) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            T("Картинка", size = 20.sp, weight = FontWeight.Bold)
            T("Буде в усіх операціях «$name»", color = p.sub, maxLines = 2)
            ua.monosync.common.SubIconPicker(name, icon, pickerInk(), onPhoto = { ownIcon(state) { icon = ua.monosync.core.SubIcon(picture = ua.monosync.core.SubIcon.PHOTO + it).text() } }) { icon = it }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Btn("Зберегти", { state.setFace(name, icon); close() }, primary = true)
                Btn("Скасувати", close)
                if (now != null) Btn("Повернути звичайну", { state.setFace(name, null); close() })
            }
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
internal fun CashTile(id: String, title: String, on: Boolean, dark: Boolean, onClick: () -> Unit) {
    val p = LocalPal.current
    val c = palFor(Style.PREMIUM, dark)
    Column(
        Modifier.width(220.dp).clip(RoundedCornerShape(18.dp)).border(if (on) 3.dp else 1.dp, if (on) p.accent else p.line, RoundedCornerShape(18.dp))
            .tap(title, lift = true, onClick = onClick).padding(10.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(10.dp)).background(c.bg).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (id == Cash.CARD) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { TiltedCard(cardTint(0), Modifier.width(104.dp)) {} }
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
fun StyleTile(s: Style, on: Boolean, dark: Boolean, accent: Color?, onClick: () -> Unit) {
    val p = LocalPal.current
    val sp = palFor(s, dark, accent)
    Column(
        Modifier.width(143.dp).clip(RoundedCornerShape(18.dp)).border(if (on) 3.dp else 1.dp, if (on) p.accent else p.line, RoundedCornerShape(18.dp))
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

@Composable
fun pickerInk() = LocalPal.current.let { ua.monosync.common.PickerInk(TextStyle(fontFamily = if (it.cash) Onest else null), it.ink, it.sub, it.panel2, ::tr) }

fun absMoney(v: Long) = Money.format(abs(v))
