package ua.monosync.desktop

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.Plural
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

class CatStat(val name: String, val spent: Long, val before: Long, val count: Int, val budget: Long?) {
    val over get() = budget != null && spent > budget
}

class Stats(
    val month: YearMonth, val currency: Currency, val all: List<Tx>, val spent: Long, val earned: Long, val prevSpent: Long,
    val cats: List<CatStat>, val days: LongArray, val prevDays: LongArray, val budget: Long, val merchants: List<Triple<String, Int, Long>>,
) {
    /** Spending at the current pace by the month's end; null outside the current month or in its first days. */
    fun forecast(today: LocalDate = LocalDate.now()): Long? =
        if (month != YearMonth.from(today) || today.dayOfMonth < 3 || spent <= 0) null else spent * month.lengthOfMonth() / today.dayOfMonth
}

/** Budgets are kept in hryvnias, so other currencies are shown without them. */
fun statsOf(state: AppState, month: YearMonth, currency: Currency): Stats {
    fun of(ym: YearMonth): List<Tx> {
        val a = state.monthStart(ym); val b = state.monthStart(ym.plusMonths(1))
        return state.db.txs.filter { it.time in a until b && it.currency == currency.iso }
    }
    fun days(ym: YearMonth, l: List<Tx>) = LongArray(ym.lengthOfMonth()).also { d -> l.forEach { if (it.isOut) d[state.day(it).dayOfMonth - 1] -= it.amount } }
    fun parts(l: List<Tx>) = l.filter { it.isOut }.flatMap { state.parts(it).entries }.groupBy({ it.key }, { it.value })
    val cur = of(month); val prev = of(month.minusMonths(1))
    val out = cur.filter { it.isOut }
    val before = parts(prev)
    val budgets = if (currency == Currency.UAH) state.prefs.budgets else emptyMap()
    val cats = parts(cur).map { (c, l) -> CatStat(c, l.sum(), before[c]?.sum() ?: 0, l.size, budgets[c]) }.sortedByDescending { it.spent }
    val merchants = out.groupBy { it.description.trim() }.map { (n, l) -> Triple(n, l.size, l.sumOf { -it.amount }) }.sortedByDescending { it.third }.take(5)
    return Stats(
        month, currency, cur, out.sumOf { -it.amount }, cur.filter { it.isIn }.sumOf { it.amount }, prev.filter { it.isOut }.sumOf { -it.amount },
        cats, days(month, cur), days(month.minusMonths(1), prev), budgets.values.sum(), merchants,
    )
}

private val tabs = listOf(
    "Огляд" to Icons.Rounded.PieChart, "Бюджет" to Icons.Rounded.DonutLarge, "Динаміка" to Icons.Rounded.TrendingUp,
    "Порівняння" to Icons.Rounded.BarChart, "Календар" to Icons.Rounded.CalendarMonth,
)

@Composable
private fun palette(): List<Color> {
    val p = LocalPal.current
    return listOf(p.accent) + if (p.dark) listOf(Color(0xFF7CC7FF), Color(0xFFFF9466), Color(0xFFE6C7FF), Color(0xFFFFE08A), Color(0xFF7FE0C9), Color(0xFF9BA097))
    else listOf(Color(0xFF2F80C2), Color(0xFFC46A2B), Color(0xFF8A5FBF), Color(0xFFB08900), Color(0xFF2A8C7B), Color(0xFF858B94))
}

private fun List<Color>.at(i: Int) = this[i.coerceAtMost(lastIndex)]
private fun monthName(ym: YearMonth, pattern: String = "LLLL") = DateTimeFormatter.ofPattern(pattern, I18n.locale).format(ym).replaceFirstChar { it.uppercase() }

@Composable
fun AnalyticsScreen(state: AppState) {
    val p = LocalPal.current
    var ym by remember { mutableStateOf(YearMonth.now()) }
    val currencies = remember(state.db) { state.db.txs.map { it.currency }.distinct().mapNotNull(Currency::byIso).sortedBy { it.ordinal } }
    var picked by remember { mutableStateOf(Currency.UAH) }
    val currency = picked.takeIf { it in currencies } ?: currencies.firstOrNull() ?: Currency.UAH
    val s = remember(state.db, state.prefs.budgets, ym, currency) { statsOf(state, ym, currency) }
    Column(Modifier.fillMaxSize()) {
        Header("Аналітика", monthName(ym, "LLLL yyyy")) {
            if (currencies.size > 1) currencies.forEach { c -> Chip(c.code, c == currency) { picked = c } }
            IconBtn(Icons.Rounded.ChevronLeft, "Попередній місяць", { ym = ym.minusMonths(1) })
            IconBtn(Icons.Rounded.ChevronRight, "Наступний місяць", { if (ym < YearMonth.now()) ym = ym.plusMonths(1) })
        }
        Row(Modifier.padding(bottom = 16.dp).clip(RoundedCornerShape(22.dp)).background(p.panel2).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            tabs.forEachIndexed { i, (label, icon) ->
                val on = i == state.analyticsTab
                Row(
                    Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(animateColorAsState(if (on) p.accent else p.accent.copy(alpha = 0f)).value).tap { state.analyticsTab = i }.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(icon, null, tint = if (on) p.onAccent else p.sub, modifier = Modifier.size(18.dp))
                    T(label, color = if (on) p.onAccent else p.ink, weight = FontWeight.SemiBold, size = 13.sp)
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            AnimatedContent(state.analyticsTab, transitionSpec = { (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { if (targetState > initialState) it / 12 else -it / 12 }) togetherWith fadeOut(tween(90)) }) { tab -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { when (tab) {
                0 -> Overview(state, s)
                1 -> BudgetTab(state, s)
                2 -> Dynamics(state, s)
                3 -> Compare(state, s)
                else -> CalendarTab(state, s)
            } } }
        }
    }
}

@Composable
private fun Two(left: @Composable ColumnScope.() -> Unit, right: @Composable ColumnScope.() -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp), content = left)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp), content = right)
    }
}

@Composable
private fun Title(text: String, hint: String? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        T(text, weight = FontWeight.SemiBold, size = 16.sp, modifier = Modifier.weight(1f))
        hint?.let { T(it, color = LocalPal.current.sub, size = 13.sp) }
    }
}

@Composable
private fun Line(v: Float, color: Color) {
    Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(LocalPal.current.panel2)) {
        Box(Modifier.fillMaxWidth(grown(v.coerceIn(0f, 1f))).fillMaxHeight().clip(CircleShape).background(color))
    }
}

@Composable
private fun Dot(c: Color) = Box(Modifier.size(10.dp).clip(CircleShape).background(c))

@Composable
private fun Tile(label: String, value: String, modifier: Modifier, color: Color = Color.Unspecified, onClick: () -> Unit) =
    Panel(modifier.tap(lift = true, onClick = onClick), padding = 16.dp) { T(label, color = LocalPal.current.sub, size = 13.sp); T(value, size = 24.sp, weight = FontWeight.Bold, color = color) }

@Composable
private fun NoSpending() = T("У цьому місяці витрат ще немає", color = LocalPal.current.sub)

@Composable
private fun Overview(state: AppState, s: Stats) {
    val p = LocalPal.current
    val colors = palette()
    fun open(kind: String, c: String? = null) = state.drill(OpsFilter.month(s.month, kind, c, s.currency.iso))
    Two({
        Panel(Modifier.fillMaxWidth().tap(lift = true) { open("out") }) {
            T("Витрачено за місяць", color = p.sub)
            T(Money.format(rolled(s.spent), s.currency), size = 42.sp, weight = FontWeight.Black)
            if (s.prevSpent > 0) {
                val d = ((s.spent - s.prevSpent) * 100.0 / s.prevSpent).roundToInt()
                T(when { d < 0 -> "на ${-d}% менше, ніж минулого місяця"; d > 0 -> "на $d% більше, ніж минулого місяця"; else -> "стільки ж, як минулого місяця" }, color = p.sub, size = 13.sp)
            }
            s.forecast()?.let { f ->
                val base = "За такого темпу до кінця місяця ~${Money.formatShort(f, s.currency)}"
                T(
                    when {
                        s.budget > 0 && f > s.budget -> "$base, це на ${Money.formatShort(f - s.budget, s.currency)} більше за бюджет"
                        s.budget > 0 -> "$base, у бюджет вкладаєшся"
                        else -> base
                    },
                    color = p.sub, size = 13.sp, maxLines = 2,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile("Надійшло", "+" + Money.formatShort(s.earned, s.currency), Modifier.weight(1f), p.good) { open("in") }
            Tile("Різниця", (if (s.earned >= s.spent) "+" else "") + Money.formatShort(s.earned - s.spent, s.currency), Modifier.weight(1f), if (s.earned >= s.spent) p.good else p.bad) { open("all") }
            Tile("Операцій", "${s.all.size}", Modifier.weight(0.7f)) { open("all") }
        }
        Panel(Modifier.fillMaxWidth().height(260.dp)) {
            Title("Витрати за пів року")
            val months = (5 downTo 0).map { s.month.minusMonths(it.toLong()) }
            Bars(months.map { monthLabel(it) to state.spentIn(it, s.currency.iso) }, Modifier.fillMaxSize(), s.currency) { state.drill(OpsFilter.month(months[it], currency = s.currency.iso)) }
        }
    }, {
        if (s.cats.isEmpty()) NoSpending() else Panel(Modifier.fillMaxWidth()) {
            Title("Куди пішли гроші", Plural.uk(s.cats.size, "категорія", "категорії", "категорій"))
            Row(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                s.cats.forEachIndexed { i, c -> Box(Modifier.weight(c.spent.coerceAtLeast(1).toFloat()).fillMaxHeight().background(colors.at(i)).tap(c.name) { open("out", c.name) }) }
            }
            s.cats.forEachIndexed { i, c ->
                Column(Modifier.padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).tap { open("out", c.name) }.padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Dot(colors.at(i)); T(c.name, modifier = Modifier.weight(1f)); T(Money.formatShort(c.spent, s.currency), weight = FontWeight.SemiBold)
                    }
                    Row {
                        T("${c.spent * 100 / s.spent.coerceAtLeast(1)}% усіх витрат", color = p.sub, size = 12.sp, modifier = Modifier.weight(1f))
                        T(
                            when { c.over -> "+${Money.formatShort(c.spent - c.budget!!, s.currency)} понад бюджет"; c.budget != null -> "з ${Money.formatShort(c.budget, s.currency)}"; else -> Plural.ops(c.count) },
                            color = if (c.over) p.bad else p.sub, size = 12.sp,
                        )
                    }
                    Line(c.spent.toFloat() / (c.budget ?: s.cats.first().spent).coerceAtLeast(1), if (c.over) p.bad else colors.at(i))
                }
            }
        }
    })
}

@Composable
private fun BudgetTab(state: AppState, s: Stats) {
    val p = LocalPal.current
    if (s.currency != Currency.UAH) { T("Бюджети рахуються лише в гривнях", color = p.sub); return }
    var editing by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf("") }
    val left = s.budget - s.spent
    val now = LocalDate.now()
    val daysLeft = if (s.month == YearMonth.from(now)) now.lengthOfMonth() - now.dayOfMonth + 1 else 0
    fun save() {
        val v = if (text.isBlank()) 0L else Money.parseMinor(text)
        if (v != null) { state.setBudget(editing!!, v); editing = null }
    }
    Two({
        Panel(Modifier.fillMaxWidth()) {
            if (s.budget <= 0) {
                Title("Бюджети не задані")
                T("Натисни на категорію праворуч і впиши, скільки готовий витрачати на неї за місяць.", color = p.sub, maxLines = 3)
                return@Panel
            }
            val ring = if (left < 0) p.bad else p.accent
            val part = grown((s.spent.toFloat() / s.budget).coerceIn(0f, 1f))
            Box(Modifier.fillMaxWidth().height(250.dp).tap { state.drill(OpsFilter.month(s.month, currency = s.currency.iso)) }, contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(230.dp)) {
                    val w = 24.dp.toPx(); val box = Size(size.width - w, size.height - w); val at = Offset(w / 2, w / 2)
                    drawArc(p.panel2, 0f, 360f, false, at, box, style = Stroke(w))
                    drawArc(ring, -90f, 360f * part, false, at, box, style = Stroke(w, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    T(if (left >= 0) "лишилось" else "перевищено на", color = p.sub, size = 13.sp)
                    T(Money.formatShort(abs(left), s.currency), size = 28.sp, weight = FontWeight.Black, color = if (left < 0) p.bad else p.ink)
                    T("з ${Money.formatShort(s.budget, s.currency)}", color = p.sub, size = 13.sp)
                }
            }
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOfNotNull(
                    "${s.spent * 100 / s.budget}%" to "бюджету",
                    if (daysLeft > 0 && left > 0) Money.formatShort(left / daysLeft, s.currency) to "на день" else null,
                    if (daysLeft > 0) "$daysLeft" to Plural.form(daysLeft.toLong(), "день лишився", "дні лишилось", "днів лишилось") else null,
                    s.forecast()?.let { Money.formatShort(it, s.currency) to "прогноз" },
                ).forEach { (v, l) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(p.panel2).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        T(v, weight = FontWeight.Bold, size = 15.sp); T(l, color = p.sub, size = 12.sp)
                    }
                }
            }
        }
    }, {
        T("Бюджети категорій", weight = FontWeight.SemiBold, size = 16.sp)
        val spent = s.cats.associateBy { it.name }
        val shown = (state.prefs.budgets.keys + spent.keys).map { spent[it] ?: CatStat(it, 0, 0, 0, state.prefs.budgets[it]) }.sortedWith(compareBy({ it.budget == null }, { -it.spent }))
        shown.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { c ->
                    val shape = RoundedCornerShape(p.radius.dp)
                    Panel(Modifier.weight(1f).then(if (c.over) Modifier.border(2.dp, p.bad, shape) else Modifier).clip(shape).tap(lift = true) { editing = c.name; text = c.budget?.let { Money.toDecimal(it).toPlainString() }.orEmpty() }, padding = 14.dp) {
                        T(c.name, weight = FontWeight.Medium, size = 13.sp)
                        T(Money.formatShort(c.spent, s.currency), size = 20.sp, weight = FontWeight.Bold, modifier = Modifier.tap("Операції", enabled = c.count > 0) { state.drill(OpsFilter.month(s.month, "out", c.name, s.currency.iso)) })
                        T(
                            when { c.over -> "понад на ${Money.formatShort(c.spent - c.budget!!, s.currency)}"; c.budget != null -> "лишилось ${Money.formatShort(c.budget - c.spent, s.currency)}"; else -> "без бюджету" },
                            color = if (c.over) p.bad else p.sub, size = 12.sp, modifier = Modifier.padding(bottom = 8.dp),
                        )
                        if (editing == c.name) BudgetInput(text, { text = it }, ::save) else Line(if (c.budget != null) c.spent.toFloat() / c.budget else 0f, if (c.over) p.bad else p.accent)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        T("Додати бюджет", color = p.sub, size = 13.sp)
        FlowRowCompat { state.categories.filter { c -> shown.none { it.name == c } }.forEach { c -> Chip(c, editing == c) { editing = c; text = "" } } }
        if (editing != null && shown.none { it.name == editing }) Panel(Modifier.fillMaxWidth(), padding = 14.dp) {
            T(editing!!, weight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp)); BudgetInput(text, { text = it }, ::save)
        }
    })
}

@Composable
private fun BudgetInput(text: String, onText: (String) -> Unit, save: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Input(text, { v -> onText(v.filter { it.isDigit() || it in ".," }.take(10)) }, "₴ на місяць", Modifier.weight(1f))
        IconBtn(Icons.Rounded.Check, "Зберегти", save)
    }
}

@Composable
private fun Dynamics(state: AppState, s: Stats) {
    val p = LocalPal.current
    val now = LocalDate.now()
    val elapsed = if (s.month == YearMonth.from(now)) now.dayOfMonth else s.month.lengthOfMonth()
    fun open(day: Int) = s.month.atDay(day).let { state.drill(OpsFilter("out", null, it, it, currency = s.currency.iso)) }
    val maxIdx = s.days.indices.maxByOrNull { s.days[it] } ?: 0
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Tile("Витрачено", Money.formatShort(s.spent, s.currency), Modifier.weight(1f)) { state.drill(OpsFilter.month(s.month, currency = s.currency.iso)) }
        Tile("У середньому за день", Money.formatShort(s.spent / elapsed.coerceAtLeast(1), s.currency), Modifier.weight(1f)) { state.analyticsTab = 4 }
    }
    Two({
        Panel(Modifier.fillMaxWidth()) {
            Title("Накопичено за місяць")
            Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Dot(p.accent); T("цей місяць", color = p.sub, size = 12.sp); Spacer(Modifier.width(8.dp)); Dot(p.sub); T("минулий", color = p.sub, size = 12.sp)
            }
            Cumulative(s, elapsed, ::open)
            Row(Modifier.padding(top = 6.dp)) { T("1", color = p.sub, size = 11.sp, modifier = Modifier.weight(1f)); T("${s.month.lengthOfMonth()}", color = p.sub, size = 11.sp) }
        }
    }, {
        Panel(Modifier.fillMaxWidth()) {
            Title("По днях", if (s.days[maxIdx] > 0) "макс. ${maxIdx + 1}-го · ${Money.formatShort(s.days[maxIdx], s.currency)}" else null)
            DayBars(s, maxIdx, ::open)
        }
    })
    val tips = buildList<Triple<String, String, () -> Unit>> {
        s.merchants.maxByOrNull { it.second }?.takeIf { it.second > 1 }?.let { (name, n, v) -> add(Triple("Найчастіше", "$name · ${Plural.uk(n, "раз", "рази", "разів")}, ${Money.formatShort(v, s.currency)}") { state.drill(OpsFilter.month(s.month, "out", null, s.currency.iso, name)) }) }
        if (s.spent > 0) {
            val weekend = s.days.indices.filter { s.month.atDay(it + 1).dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) }.sumOf { s.days[it] }
            add(Triple("Вихідні", "${weekend * 100 / s.spent}% витрат припадає на суботу й неділю") { state.analyticsTab = 4 })
        }
        s.cats.firstOrNull { it.over }?.let { add(Triple(it.name, "уже на ${Money.formatShort(it.spent - it.budget!!, s.currency)} понад бюджет") { state.analyticsTab = 1 }) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        tips.forEach { (a, b, go) -> Panel(Modifier.weight(1f).tap(lift = true, onClick = go), padding = 16.dp) { T(a, color = p.sub, size = 13.sp); T(b, maxLines = 2) } }
    }
}

@Composable
private fun DayBars(s: Stats, maxIdx: Int, open: (Int) -> Unit) {
    val p = LocalPal.current
    val max = s.days[maxIdx].coerceAtLeast(1L)
    var over by remember(s.month) { mutableStateOf<Int?>(null) }
    T(over?.let { "${it + 1}-го · ${Money.formatShort(s.days[it], s.currency)}" } ?: "Наведи на стовпчик, клікни — покажу операції", color = p.sub, size = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
    Row(Modifier.fillMaxWidth().height(230.dp), verticalAlignment = Alignment.Bottom) {
        s.days.forEachIndexed { i, v ->
            val source = remember { MutableInteractionSource() }
            val hovered by source.collectIsHoveredAsState()
            LaunchedEffect(hovered) { if (hovered) over = i else if (over == i) over = null }
            Box(Modifier.weight(1f).fillMaxHeight().hoverable(source).tap(enabled = v > 0) { open(i + 1) }, contentAlignment = Alignment.BottomCenter) {
                val h = grown((v.toFloat() / max).coerceAtLeast(0.02f), i * 8)
                Box(Modifier.fillMaxWidth(if (hovered) 0.86f else 0.62f).fillMaxHeight(h).clip(RoundedCornerShape(5.dp)).background(if (v <= 0) p.panel2 else if (i == maxIdx) p.bad else p.accent))
            }
        }
    }
}

@Composable
private fun Cumulative(s: Stats, elapsed: Int, open: (Int) -> Unit) {
    val p = LocalPal.current
    val cum = remember(s) { s.days.take(elapsed).runningFold(0L) { a, v -> a + v }.drop(1) }
    val prev = remember(s) { s.prevDays.toList().runningFold(0L) { a, v -> a + v }.drop(1) }
    val max = maxOf(cum.lastOrNull() ?: 0, prev.lastOrNull() ?: 0, 1)
    val n = maxOf(s.days.size, s.prevDays.size, 2) - 1
    val grow = grown(1f)
    var over by remember(s) { mutableStateOf<Int?>(null) }
    T(over?.let { i -> "${i + 1}-го · ${Money.formatShort(cum.getOrElse(i) { cum.lastOrNull() ?: 0 }, s.currency)}, минулого місяця ${Money.formatShort(prev.getOrElse(i) { prev.lastOrNull() ?: 0 }, s.currency)}" } ?: "Наведи на графік, щоб побачити суму", color = p.sub, size = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
    Canvas(Modifier.fillMaxWidth().height(182.dp).pointerHoverIconHand().pointerInput(s) {
        awaitPointerEventScope {
            var down: Int? = null
            while (true) {
                val e = awaitPointerEvent()
                val i = (e.changes.first().position.x / size.width * n + 0.5f).toInt().coerceIn(0, (elapsed - 1).coerceAtLeast(0))
                when (e.type) {
                    PointerEventType.Exit -> { over = null; down = null }
                    PointerEventType.Press -> down = i
                    PointerEventType.Release -> { if (down == i) open(i + 1); down = null }
                    else -> over = i
                }
            }
        }
    }) {
        fun pt(i: Int, v: Long) = Offset(size.width * i / n, size.height - size.height * grow * v / max)
        fun path(l: List<Long>) = Path().apply { l.forEachIndexed { i, v -> pt(i, v).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
        drawLine(p.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        drawLine(p.line, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx())
        drawPath(path(prev), p.sub, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))))
        if (cum.isEmpty()) return@Canvas
        val line = path(cum)
        val at = (over ?: cum.lastIndex).coerceIn(0, cum.lastIndex)
        drawPath(Path().apply { addPath(line); lineTo(pt(cum.lastIndex, 0).x, size.height); lineTo(0f, size.height); close() }, p.accent.copy(alpha = 0.16f))
        drawPath(line, p.accent, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (over != null) drawLine(p.sub, Offset(pt(at, 0).x, 0f), Offset(pt(at, 0).x, size.height), 1.dp.toPx())
        drawCircle(p.accent, 5.dp.toPx(), pt(at, cum[at]))
    }
}

@Composable
private fun Compare(state: AppState, s: Stats) {
    val p = LocalPal.current
    val colors = palette()
    Two({
        Panel(Modifier.fillMaxWidth()) {
            Title("Проти минулого місяця")
            val top = maxOf(s.spent, s.prevSpent, 1)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Bottom) {
                listOf(Triple(s.month.minusMonths(1), s.prevSpent, p.panel2), Triple(s.month, s.spent, p.accent)).forEach { (ym, v, c) ->
                    val n = monthName(ym)
                    Column(Modifier.weight(1f).tap(lift = true) { state.drill(OpsFilter.month(ym, currency = s.currency.iso)) }) {
                        T(n, color = p.sub, size = 13.sp)
                        T(Money.formatShort(v, s.currency), size = 20.sp, weight = FontWeight.Bold)
                        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(grown((110f * v / top).coerceAtLeast(4f)).dp).clip(RoundedCornerShape(12.dp)).background(c))
                    }
                }
            }
            if (s.prevSpent > 0) {
                val diff = s.spent - s.prevSpent
                T(if (diff > 0) "▲ на ${Money.formatShort(diff, s.currency)} більше" else "▼ на ${Money.formatShort(-diff, s.currency)} менше", color = if (diff > 0) p.bad else p.good, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp))
            }
        }
        if (s.merchants.isNotEmpty()) Panel(Modifier.fillMaxWidth()) {
            Title("Де витрачаєш найбільше")
            s.merchants.forEach { (name, n, v) ->
                Column(Modifier.clip(RoundedCornerShape(12.dp)).tap { state.drill(OpsFilter.month(s.month, "out", null, s.currency.iso, name)) }.padding(7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row {
                        T("$name · ${Plural.uk(n, "раз", "рази", "разів")}", weight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        T(Money.formatShort(v, s.currency), weight = FontWeight.SemiBold)
                    }
                    Line(v.toFloat() / s.merchants.first().third.coerceAtLeast(1), colors[1])
                }
            }
        }
    }, {
        if (s.cats.isEmpty()) NoSpending() else Panel(Modifier.fillMaxWidth()) {
            Title("Категорії", "зміна")
            s.cats.forEachIndexed { i, c ->
                Row(Modifier.clip(RoundedCornerShape(12.dp)).tap { state.drill(OpsFilter.month(s.month, "out", c.name, s.currency.iso)) }.padding(7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Dot(colors.at(i))
                    Column(Modifier.weight(1f)) { T(c.name); T("було ${Money.formatShort(c.before, s.currency)}", color = p.sub, size = 12.sp) }
                    T(Money.formatShort(c.spent, s.currency), weight = FontWeight.SemiBold)
                    val d = if (c.before > 0) ((c.spent - c.before) * 100.0 / c.before).roundToInt() else null
                    val color = if (d == null || d == 0) p.sub else if (d > 0) p.bad else p.good
                    Box(Modifier.width(78.dp).clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.14f)).padding(vertical = 5.dp), contentAlignment = Alignment.Center) {
                        T(when { d == null -> "нове"; d > 0 -> "▲ +$d%"; d < 0 -> "▼ −${-d}%"; else -> "= 0%" }, color = color, size = 12.sp, weight = FontWeight.SemiBold)
                    }
                }
            }
        }
    })
}

@Composable
private fun CalendarTab(state: AppState, s: Stats) {
    val p = LocalPal.current
    val today = LocalDate.now()
    var day by remember(s.month, s.currency) { mutableStateOf(if (s.month == YearMonth.from(today)) today.dayOfMonth else (s.days.indices.maxByOrNull { s.days[it] } ?: 0) + 1) }
    val max = (s.days.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Two({
        Panel(Modifier.fillMaxWidth()) {
            Title("Календар витрат", "вибери день")
            Row { listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Нд").forEach { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { T(it, color = p.sub, size = 12.sp) } } }
            val cells = List(s.month.atDay(1).dayOfWeek.value - 1) { 0 } + (1..s.month.lengthOfMonth())
            cells.chunked(7).forEach { week ->
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    week.forEach { d ->
                        if (d == 0) { Spacer(Modifier.weight(1f)); return@forEach }
                        val future = s.month.atDay(d) > today
                        val v = s.days[d - 1]
                        val a = grown(if (future || v == 0L) 0f else 0.18f + 0.82f * v / max)
                        val shape = RoundedCornerShape(12.dp)
                        Column(
                            Modifier.weight(1f).height(56.dp).clip(shape).background(if (a > 0) p.accent.copy(alpha = a) else p.panel2.copy(alpha = p.panel2.alpha * if (future) 0.4f else 1f))
                                .then(if (d == day) Modifier.border(2.dp, p.ink, shape) else Modifier).tap(lift = true, enabled = !future) { day = d },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                        ) {
                            val fg = if (a > 0.55f) p.onAccent else if (future) p.sub else p.ink
                            T("$d", color = fg, weight = if (d == day) FontWeight.Black else FontWeight.SemiBold)
                            if (v > 0) T(Money.formatShort(v, null), color = fg, size = 11.sp)
                        }
                    }
                    repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }, {
        val date = s.month.atDay(day.coerceIn(1, s.month.lengthOfMonth()))
        val list = s.all.filter { state.day(it) == date }
        Panel(Modifier.fillMaxWidth()) {
            val spent = s.days[date.dayOfMonth - 1]
            Title(DateTimeFormatter.ofPattern("d MMMM, EEEE", I18n.locale).format(date), if (spent > 0) "−" + Money.formatShort(spent, s.currency) else null)
            if (list.isEmpty()) T("Цього дня операцій не було", color = p.sub)
            list.forEach { TxRow(state, it) }
        }
    })
}
