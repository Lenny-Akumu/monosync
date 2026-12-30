package ua.monosync.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.Plural
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
internal fun CurrencyPills(list: List<Currency>, on: Currency, pick: (Currency) -> Unit) {
    val p = LocalPal.current
    Row(Modifier.clip(CircleShape).background(p.panel2).padding(4.dp)) {
        list.forEach { c ->
            Box(Modifier.height(32.dp).widthIn(min = 42.dp).clip(CircleShape).background(animateColorAsState(if (c == on) p.ink else p.ink.copy(alpha = 0f)).value).tap(c.title) { pick(c) }.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                T(c.symbol, color = if (c == on) p.bg.copy(alpha = 1f) else p.ink, weight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun MonthPill(ym: YearMonth, pick: (YearMonth) -> Unit) {
    val p = LocalPal.current
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.height(40.dp).clip(CircleShape).background(p.panel2).tap { open = !open }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            T(monthName(ym, "LLLL yyyy"), weight = FontWeight.SemiBold)
            Icon(Icons.Rounded.ExpandMore, null, tint = p.sub, modifier = Modifier.size(18.dp))
        }
        if (open) Popup(offset = IntOffset(0, 104), onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
            val shape = RoundedCornerShape(22.dp)
            Column(Modifier.width(300.dp).shadow(18.dp, shape).clip(shape).background(p.bg.copy(alpha = 1f)).background(p.panel2).border(1.dp, p.line, shape).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (11L downTo 0L).map { YearMonth.now().minusMonths(it) }.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { m ->
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (m == ym) p.accent else Color.Transparent).tap { pick(m); open = false }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                T(monthName(m, "LLL"), color = if (m == ym) p.onAccent else p.ink, weight = FontWeight.SemiBold)
                                T("${m.year}", color = if (m == ym) p.onAccent else p.sub, size = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The whole month on one page; every panel opens its details. */
@Composable
internal fun Board(state: AppState, s: Stats, whole: Stats) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gap = Arrangement.spacedBy(16.dp)
        if (maxWidth >= 1120.dp && maxHeight >= 660.dp) Column(verticalArrangement = gap) {
            Row(Modifier.weight(1.12f), horizontalArrangement = gap) {
                Month(state, s, Modifier.weight(1.55f).fillMaxHeight())
                Shares(state, s, Modifier.weight(1f).fillMaxHeight())
                Heat(state, s, Modifier.weight(1f).fillMaxHeight())
            }
            Row(Modifier.weight(1f), horizontalArrangement = gap) {
                HalfYear(state, s, Modifier.weight(1.55f).fillMaxHeight())
                Shops(state, s, Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = gap) { Flow(state, s); Limit(state, whole, Modifier.weight(1f).fillMaxWidth()) }
            }
        } else Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = gap) {
            Month(state, s, Modifier.fillMaxWidth().height(330.dp))
            Row(horizontalArrangement = gap) { Shares(state, s, Modifier.weight(1f).height(390.dp)); Heat(state, s, Modifier.weight(1f).height(390.dp)) }
            Row(horizontalArrangement = gap) {
                Shops(state, s, Modifier.weight(1f).height(330.dp))
                Column(Modifier.weight(1f).height(330.dp), verticalArrangement = gap) { Flow(state, s); Limit(state, whole, Modifier.weight(1f).fillMaxWidth()) }
            }
            HalfYear(state, s, Modifier.fillMaxWidth().height(280.dp))
        }
    }
}

@Composable
private fun Top(title: String, hint: String? = null, open: (() -> Unit)? = null) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(10.dp)).then(if (open != null) Modifier.tap(onClick = open) else Modifier), verticalAlignment = Alignment.CenterVertically) {
        T(title, weight = FontWeight.SemiBold, size = 17.sp, modifier = Modifier.weight(1f))
        hint?.let { T(it, color = p.sub, size = 12.sp) }
        if (open != null) Icon(Icons.Rounded.ChevronRight, null, tint = p.sub, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun Month(state: AppState, s: Stats, modifier: Modifier) {
    val p = LocalPal.current
    val now = LocalDate.now()
    val elapsed = if (s.month == YearMonth.from(now)) now.dayOfMonth else s.month.lengthOfMonth()
    Panel(modifier, padding = 24.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("Витрачено за ${monthName(s.month).lowercase()}", color = p.sub, modifier = Modifier.weight(1f))
            if (s.prevSpent > 0) {
                val d = ((s.spent - s.prevSpent) * 100.0 / s.prevSpent).roundToInt()
                val c = if (d > 0) p.bad else p.good
                Row(Modifier.clip(CircleShape).background(c.copy(alpha = 0.16f)).tap { state.analyticsTab = 3 }.padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(if (d > 0) Icons.Rounded.TrendingUp else Icons.Rounded.TrendingDown, null, tint = c, modifier = Modifier.size(18.dp))
                    T("${if (d > 0) "+" else if (d < 0) "−" else ""}${abs(d)}% до минулого місяця", color = c, size = 13.sp, weight = FontWeight.SemiBold)
                }
            }
            Box(Modifier.padding(start = 8.dp).size(32.dp).clip(CircleShape).tap("Динаміка") { state.analyticsTab = 2 }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.ChevronRight, null, tint = p.sub) }
        }
        T(Money.formatShort(rolled(s.spent), s.currency), size = 46.sp, weight = FontWeight.Black, modifier = Modifier.clip(RoundedCornerShape(14.dp)).tap("Операції") { state.drill(OpsFilter.month(s.month, "out", null, s.currency.iso)) })
        Spacer(Modifier.height(6.dp))
        Cumulative(s, elapsed, Modifier.weight(1f)) { d -> s.month.atDay(d).let { state.drill(OpsFilter("out", null, it, it, currency = s.currency.iso)) } }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) { listOf(1, 8, 15, 22, s.month.lengthOfMonth()).forEach { T("$it", color = p.sub, size = 11.sp) } }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Mark(p.accent, "цей місяць"); Mark(p.sub, "минулий")
            if (s.budget > 0) Mark(p.bad, "бюджет ${Money.formatShort(s.budget, s.currency)}")
            s.forecast()?.let { Mark(p.accent.copy(alpha = 0.5f), "прогноз ${Money.formatShort(it, s.currency)}") }
        }
    }
}

@Composable
private fun Mark(c: Color, text: String) {
    Box(Modifier.size(9.dp).clip(CircleShape).background(c)); T(text, color = LocalPal.current.sub, size = 12.sp, modifier = Modifier.padding(end = 8.dp))
}

@Composable
private fun Shares(state: AppState, s: Stats, modifier: Modifier) {
    val p = LocalPal.current
    fun open(c: CatStat) = state.drill(OpsFilter.month(s.month, "out", c.name, s.currency.iso))
    var over by remember(s) { mutableStateOf<Int?>(null) }
    Panel(modifier, padding = 22.dp) {
        Top("Куди пішли", open = { state.analyticsTab = 3 })
        if (s.cats.isEmpty()) { NoSpending(); return@Panel }
        val sum = s.cats.sumOf { it.spent }.coerceAtLeast(1)
        val grow = grown(1f)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(
                Modifier.fillMaxHeight().widthIn(max = 260.dp).aspectRatio(1f, true).pointerHoverIconHand().pointerInput(s) {
                    fun hit(at: Offset): Int? {
                        val dx = at.x - size.width / 2f; val dy = at.y - size.height / 2f
                        val r = hypot(dx, dy) / (size.width / 2f)
                        if (r !in 0.6f..1.02f) return null
                        val turn = (Math.toDegrees(atan2(dy, dx).toDouble()) + 450) % 360 / 360
                        var from = 0.0
                        s.cats.forEachIndexed { i, c -> from += c.spent.toDouble() / sum; if (turn <= from) return i }
                        return s.cats.lastIndex
                    }
                    awaitPointerEventScope {
                        var down: Int? = null
                        while (true) {
                            val e = awaitPointerEvent()
                            val i = hit(e.changes.first().position)
                            when (e.type) {
                                PointerEventType.Exit -> { over = null; down = null }
                                PointerEventType.Press -> down = i
                                PointerEventType.Release -> { if (i != null && down == i) open(s.cats[i]); down = null }
                                else -> over = i
                            }
                        }
                    }
                },
            ) {
                val w = size.width * 0.13f
                val box = Size(size.width - w, size.height - w)
                var from = -90f
                s.cats.forEachIndexed { i, c ->
                    val turn = 360f * c.spent / sum * grow
                    drawArc(categoryTint(c.name).copy(alpha = if (over == null || over == i) 1f else 0.4f), from, (turn - if (s.cats.size > 1) 1.6f else 0f).coerceAtLeast(0.4f), false, Offset(w / 2, w / 2), box, style = Stroke(w))
                    from += turn
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val c = over?.let { s.cats.getOrNull(it) }
                T(c?.name ?: Plural.uk(s.cats.size, "категорія", "категорії", "категорій"), color = p.sub, size = 12.sp)
                T(Money.formatShort(c?.spent ?: s.spent, s.currency), size = 22.sp, weight = FontWeight.Bold)
            }
        }
        Column(Modifier.padding(top = 12.dp)) {
            s.cats.take(6).withIndex().chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEach { (_, c) ->
                        Row(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).tap { open(c) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(9.dp).clip(CircleShape).background(categoryTint(c.name)))
                            T(c.name, size = 13.sp, modifier = Modifier.weight(1f)); T("${c.spent * 100 / sum}%", size = 13.sp, weight = FontWeight.SemiBold)
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Heat(state: AppState, s: Stats, modifier: Modifier) {
    val p = LocalPal.current
    val today = LocalDate.now()
    val max = s.days.max().coerceAtLeast(1)
    val top = s.days.indices.maxBy { s.days[it] }
    Panel(modifier, padding = 22.dp) {
        Top("Календар", if (s.days[top] > 0) "${top + 1}-го найбільше" else null) { state.analyticsTab = 4 }
        Row { listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Нд").forEach { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { T(it, color = p.sub, size = 12.sp) } } }
        val cells = List(s.month.atDay(1).dayOfWeek.value - 1) { 0 } + (1..s.month.lengthOfMonth())
        Column(Modifier.weight(1f).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            cells.chunked(7).forEach { week ->
                Row(Modifier.weight(1f).heightIn(max = 64.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    week.forEach { d ->
                        if (d == 0) { Spacer(Modifier.weight(1f)); return@forEach }
                        val date = s.month.atDay(d)
                        val v = s.days[d - 1]
                        val a = grown(if (v <= 0) 0f else 0.25f + 0.75f * v / max, d * 6)
                        val shape = RoundedCornerShape(12.dp)
                        Box(
                            Modifier.weight(1f).fillMaxHeight().clip(shape).background(if (a > 0) p.accent.copy(alpha = a) else if (date > today) Color.Transparent else p.panel2)
                                .then(if (date > today) Modifier.border(1.dp, p.line, shape) else if (date == today) Modifier.border(2.dp, p.ink, shape) else Modifier)
                                .tap(if (v > 0) Money.formatShort(v, s.currency) else null, lift = true, enabled = v > 0) { state.drill(OpsFilter("out", null, date, date, currency = s.currency.iso)) },
                            contentAlignment = Alignment.Center,
                        ) { T("$d", color = if (a > 0.6f) p.onAccent else if (v > 0) p.ink else p.sub, size = 13.sp, weight = FontWeight.SemiBold) }
                    }
                    repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun HalfYear(state: AppState, s: Stats, modifier: Modifier) {
    val months = remember(s) { (5 downTo 0).map { s.month.minusMonths(it.toLong()) } }
    val sums = remember(s) { months.map { state.spentIn(it, s.currency.iso) } }
    Panel(modifier, padding = 24.dp) {
        val known = sums.dropLast(1).filter { it > 0 }
        Top("Пів року", if (known.isEmpty()) null else "у середньому ${Money.formatShort(known.sum() / known.size, s.currency)}") { state.analyticsTab = 3 }
        Bars(months.zip(sums) { m, v -> monthLabel(m) to v }, Modifier.weight(1f).fillMaxWidth(), s.currency) { state.drill(OpsFilter.month(months[it], currency = s.currency.iso)) }
    }
}

@Composable
private fun Shops(state: AppState, s: Stats, modifier: Modifier) {
    val p = LocalPal.current
    Panel(modifier, padding = 22.dp) {
        Top("Де найбільше", open = { state.analyticsTab = 3 })
        if (s.merchants.isEmpty()) { NoSpending(); return@Panel }
        BoxWithConstraints(Modifier.weight(1f)) {
            val fit = (maxHeight / 56.dp).toInt().coerceIn(1, 8)
            Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                s.merchants.take(fit).forEach { (name, n, v) ->
                    Row(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(16.dp)).tap { state.drill(OpsFilter.month(s.month, "out", null, s.currency.iso, name)) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(p.panel2), contentAlignment = Alignment.Center) { T(name.take(1).uppercase(), weight = FontWeight.Bold) }
                        Column(Modifier.weight(1f)) { T(name, weight = FontWeight.SemiBold); T(Plural.uk(n, "раз", "рази", "разів"), color = p.sub, size = 12.sp) }
                        T(Money.formatShort(v, s.currency), weight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun Flow(state: AppState, s: Stats) {
    val p = LocalPal.current
    val left = s.earned - s.spent
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        listOf(Triple("Надійшло", "+" + Money.formatShort(s.earned, s.currency), p.good) to "in", Triple(if (left >= 0) "Лишилось" else "Більше, ніж надійшло", Money.formatShort(abs(left), s.currency), if (left >= 0) p.ink else p.bad) to "all").forEach { (t, kind) ->
            Panel(Modifier.weight(1f).tap(lift = true) { state.drill(OpsFilter.month(s.month, kind, null, s.currency.iso)) }, padding = 18.dp) {
                T(t.first, color = p.sub, size = 13.sp)
                BoxWithConstraints { T(t.second, color = t.third, size = if (maxWidth < 130.dp) 18.sp else 22.sp, weight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun Limit(state: AppState, s: Stats, modifier: Modifier) {
    val p = LocalPal.current
    val now = LocalDate.now()
    val left = s.budget - s.spent
    val days = if (s.month == YearMonth.from(now)) now.lengthOfMonth() - now.dayOfMonth + 1 else 0
    Panel(modifier.tap { if (s.budget > 0) state.analyticsTab = 1 else state.budgetSetup = s.currency }, padding = 22.dp) {
        Top("Бюджет", if (s.budget > 0) "${s.spent * 100 / s.budget}%" else null)
        Spacer(Modifier.weight(1f))
        if (s.budget <= 0) {
            T("Ще не заданий: ${tr(s.currency.title)}", color = p.sub, maxLines = 2)
            Btn("Налаштувати", { state.budgetSetup = s.currency }, Modifier.padding(top = 12.dp), icon = Icons.Rounded.Tune, primary = true)
            return@Panel
        }
        val c = if (left < 0) p.bad else p.accent
        T(Money.formatShort(abs(left), s.currency), size = 34.sp, weight = FontWeight.Black, color = if (left < 0) p.bad else p.ink)
        T(if (left < 0) "понад бюджет" else if (days > 0) "лишилось, по ${Money.formatShort(left / days, s.currency)} на день" else "лишилось", color = p.sub, size = 13.sp)
        Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(14.dp).clip(CircleShape).background(p.panel2)) {
            Box(Modifier.fillMaxWidth(grown((s.spent.toFloat() / s.budget).coerceIn(0f, 1f))).fillMaxHeight().clip(CircleShape).background(c))
        }
        Row(Modifier.padding(top = 8.dp)) { T(Money.formatShort(s.spent, s.currency), color = p.sub, size = 12.sp, modifier = Modifier.weight(1f)); T(Money.formatShort(s.budget, s.currency), color = p.sub, size = 12.sp) }
    }
}
