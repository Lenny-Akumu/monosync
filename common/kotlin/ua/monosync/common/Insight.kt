package ua.monosync.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ua.monosync.core.Currency
import ua.monosync.core.Due
import ua.monosync.core.Free
import ua.monosync.core.Money
import ua.monosync.core.Odd
import ua.monosync.core.OddKind
import ua.monosync.core.Plural
import ua.monosync.core.Week
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayStyle
import java.time.temporal.ChronoUnit

@Composable
internal fun Mark(icon: ImageVector, tint: Color, size: Dp, modifier: Modifier = Modifier) = Image(rememberVectorPainter(icon), null, modifier.size(size), colorFilter = ColorFilter.tint(tint))

@Composable
private fun BoardLook.big(s: String, size: Int, color: Color = ink, modifier: Modifier = Modifier) =
    BigSum(AnnotatedString(s), number.copy(color = color, fontSize = size.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.03).em), modifier)

/** Light of the app's accent slowly running through whatever is drawn. */
@Composable
fun Modifier.shimmer(accent: Color, base: Color) = shimmer(listOf(accent, lerp(accent, base, 0.55f), lerp(accent, Color.White, 0.25f), accent))

/** The first and the last of [colors] are the same, so there is no seam. */
@Composable
fun Modifier.shimmer(colors: List<Color>): Modifier {
    val run = rememberInfiniteTransition(label = "shimmer").animateFloat(0f, 1f, infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart), label = "shimmer")
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val w = size.width.coerceAtLeast(1f)
        val x = run.value * w
        drawRect(Brush.linearGradient(colors, Offset(x, 0f), Offset(x + w, size.height), TileMode.Repeated), blendMode = BlendMode.SrcIn)
    }
}

/** A line on the main page that calls to look at the week. */
@Composable
fun SeasonRow(title: String, icon: ImageVector, look: BoardLook, modifier: Modifier = Modifier, onClick: () -> Unit) = Row(
    modifier.fillMaxWidth().height(54.dp).glowRing(look.accent).clip(CircleShape).background(look.panel).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Mark(icon, look.accent, 20.dp)
    look.say(title, 16, look.accent, FontWeight.SemiBold, Modifier.weight(1f, fill = false).shimmer(look.accent, look.ink))
}

fun dueText(d: LocalDate, today: LocalDate): String = when (val n = ChronoUnit.DAYS.between(today, d).toInt()) {
    in Int.MIN_VALUE..0 -> "Сьогодні"
    1 -> "Завтра"
    else -> "Через ${Plural.days(n)}"
}

/** Subscriptions and loan payments that come next. */
@Composable
fun DuesCard(list: List<Due>, look: BoardLook, modifier: Modifier = Modifier, pad: Dp = 16.dp, onClick: (Due) -> Unit) {
    val today = LocalDate.now()
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(look.radius)).background(look.panel).padding(vertical = pad - 6.dp)) {
        Row(Modifier.padding(start = pad, end = pad, top = 6.dp, bottom = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Mark(Icons.Rounded.CalendarMonth, look.accent, 18.dp)
            look.say("Найближчі списання", 14, weight = FontWeight.SemiBold)
        }
        list.forEach { d ->
            Row(Modifier.fillMaxWidth().clickable { onClick(d) }.padding(horizontal = pad, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(look.accent.copy(alpha = 0.13f)), Alignment.Center) { Mark(if (d.loan) Icons.Rounded.Payments else Icons.Rounded.EventRepeat, look.accent, 18.dp) }
                Column(Modifier.weight(1f)) {
                    BasicText(d.name, style = look.text.copy(color = look.ink, fontSize = 15.sp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    look.say(look.tr(dueText(d.day, today)) + if (d.loan) " · " + look.tr("Кредит") else "", 13, look.sub)
                }
                look.num(Money.format(d.sum, d.currency), 15)
            }
        }
    }
}

/** What can be spent until the next salary; a tap shows how it was counted. */
@Composable
fun FreeCard(f: Free, look: BoardLook, modifier: Modifier = Modifier, pad: Dp = 18.dp) {
    var open by rememberSaveable { mutableStateOf(false) }
    val day = DateTimeFormatter.ofPattern("d MMMM", look.locale).format(f.until)
    val bad = f.left < 0
    fun sum(v: Long) = Money.formatShort(v, f.currency)
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(look.radius)).background(look.panel).clickable(role = Role.Button) { open = !open }.padding(pad)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                look.say(if (f.payday) "Можна витратити до зарплати" else "Можна витратити до кінця місяця", 14, look.sub, lines = 2)
                look.big(sum(f.left), 32, if (bad) look.bad else look.ink, Modifier.fillMaxWidth().padding(top = 2.dp))
            }
            if (!bad) Column(Modifier.padding(start = 12.dp).clip(RoundedCornerShape(18.dp)).background(look.accent.copy(alpha = 0.14f)).padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                look.num(sum(f.perDay), 17, look.accent)
                look.say("на день", 12, look.sub)
            }
        }
        val parts = listOf(f.left.coerceAtLeast(0) to look.accent, f.usual to look.accent.copy(alpha = 0.42f), f.subs + f.loans to look.sub.copy(alpha = 0.42f)).filter { it.first > 0 }
        if (parts.isNotEmpty()) Row(Modifier.padding(top = 14.dp).fillMaxWidth().height(10.dp).clip(CircleShape), Arrangement.spacedBy(3.dp)) {
            parts.forEach { (v, c) -> Box(Modifier.weight(v.toFloat().coerceAtLeast(parts.sumOf { it.first } * 0.02f)).fillMaxHeight().background(c)) }
        }
        look.say(
            if (bad) "Списання й звичні витрати до $day більші за залишок" else if (f.next?.late == true) "Зарплата затримується, чекаємо з дня на день"
            else if (f.next?.advance == true) "Аванс орієнтовно $day, ще ${Plural.days(f.days)}" else if (f.next != null) "Зарплата орієнтовно $day, ще ${Plural.days(f.days)}" else if (f.payday) "Зарплата зазвичай $day, ще ${Plural.days(f.days)}" else "Ще ${Plural.days(f.days)}",
            13, look.sub, modifier = Modifier.padding(top = 10.dp), lines = 2,
        )
        AnimatedVisibility(open) {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                @Composable fun line(name: String, v: Long, dot: Color?, minus: Boolean = true) = Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(dot ?: Color.Transparent))
                    look.say(name, 14, modifier = Modifier.padding(start = 9.dp).weight(1f), lines = 2)
                    look.num((if (minus && v > 0) "−" else "") + sum(v), 14)
                }
                line("Зараз на картках і в готівці", f.balance, null, false)
                @Composable fun plus(name: String, v: String) = Row(verticalAlignment = Alignment.CenterVertically) {
                    look.say(name, 14, modifier = Modifier.padding(start = 18.dp).weight(1f), lines = 2)
                    look.num(v, 14, look.good)
                }
                f.next?.let { plus(if (it.advance) "Очікуваний аванс" else "Очікувана зарплата", it.sums) }
                if (f.earned > 0) plus("Зароблено цього місяця", sum(f.earned))
                if (f.subs > 0) line("Підписки", f.subs, look.sub.copy(alpha = 0.42f))
                if (f.loans > 0) line("Кредити й частини", f.loans, look.sub.copy(alpha = 0.42f))
                if (f.usual > 0) line("Щоденне, як зазвичай: продукти, транспорт, житло, здоров'я", f.usual, look.accent.copy(alpha = 0.42f))
                line("Вільні гроші", f.left, look.accent, false)
            }
        }
    }
}

/** Two cards side by side; the second one is never lower than the first. */
@Composable
fun Pair2(gap: Dp, modifier: Modifier = Modifier, first: @Composable () -> Unit, second: @Composable () -> Unit) = androidx.compose.ui.layout.Layout(listOf(first, second), modifier.fillMaxWidth()) { (a, b), c ->
    val g = gap.roundToPx()
    val w = (c.maxWidth - g) / 2
    val x = a.map { it.measure(androidx.compose.ui.unit.Constraints.fixedWidth(w)) }
    val h = x.maxOfOrNull { it.height } ?: 0
    val z = b.map { it.measure(androidx.compose.ui.unit.Constraints(w, w, h)) }
    layout(c.maxWidth, maxOf(h, z.maxOfOrNull { it.height } ?: 0)) { x.forEach { it.place(0, 0) }; z.forEach { it.place(w + g, 0) } }
}

/** Something odd in the operations. */
@Composable
fun OddCard(o: Odd, look: BoardLook, modifier: Modifier = Modifier, onClick: () -> Unit, onClose: () -> Unit) =
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(look.radius)).background(look.panel).clickable(onClick = onClick).padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(look.bad.copy(alpha = 0.15f)), Alignment.Center) { Mark(if (o.kind == OddKind.TWICE) Icons.Rounded.Payments else Icons.Rounded.TrendingUp, look.bad, 20.dp) }
        Column(Modifier.weight(1f)) {
            look.say(o.title, 15, weight = FontWeight.SemiBold, lines = 2)
            look.say(o.text, 13, look.sub, lines = 3)
        }
        Box(Modifier.size(36.dp).hint(look.tr("Сховати")).clip(CircleShape).clickable(role = Role.Button, onClickLabel = look.tr("Сховати"), onClick = onClose), Alignment.Center) { Mark(Icons.Rounded.Close, look.sub, 18.dp) }
    }

@Composable
private fun WeekBars(w: Week, look: BoardLook, modifier: Modifier) {
    val top = w.days.max().coerceAtLeast(1)
    val run = remember(w.from, w.currency) { Animatable(0f) }
    LaunchedEffect(w.from, w.currency) { run.animateTo(1f, tween(750)) }
    Row(modifier, Arrangement.spacedBy(8.dp)) {
        w.days.forEachIndexed { i, v ->
            val best = v == w.days.max() && v > 0
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.BottomCenter) {
                    Canvas(Modifier.fillMaxSize()) {
                        val h = maxOf(size.height * v / top * run.value, 6.dp.toPx())
                        drawRoundRect(if (best) look.accent else if (v > 0) look.accent.copy(alpha = 0.38f) else look.soft, Offset(0f, size.height - h), Size(size.width, h), CornerRadius(10.dp.toPx().coerceAtMost(h / 2)))
                    }
                }
                look.say(w.from.plusDays(i.toLong()).dayOfWeek.getDisplayName(DayStyle.SHORT_STANDALONE, look.locale), 12, if (best) look.ink else look.sub, if (best) FontWeight.SemiBold else FontWeight.Normal, Modifier.padding(top = 6.dp))
            }
        }
    }
}

/** What the AI says about the week; without [ask] there is no AI connected. */
class WeekAi(val text: String?, val busy: Boolean, val ask: (() -> Unit)?, val chat: (() -> Unit)?)

/** The whole week on one page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeekBoard(weeks: List<Week>, wide: Boolean, look: BoardLook, ai: WeekAi, modifier: Modifier = Modifier, onCategory: (Week, String?) -> Unit) {
    var cur by remember(weeks.firstOrNull()?.from) { mutableStateOf(weeks.firstOrNull()?.currency) }
    val w = weeks.firstOrNull { it.currency == cur } ?: weeks.firstOrNull()
    val gap = if (wide) 16.dp else 12.dp
    if (w == null) {
        Slab(look, look.panel, modifier) { look.say("Цього тижня ще немає операцій", 16, look.sub, lines = 2) }
        return
    }
    fun sum(v: Long) = Money.formatShort(v, w.currency)
    val total: @Composable (Modifier) -> Unit = { m ->
        Slab(look, look.panel, m) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                look.say("Витрачено за тиждень", 14, look.sub, modifier = Modifier.weight(1f))
                if (weeks.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { weeks.take(4).forEach { x -> look.button(x.currency.symbol, x === w) { cur = x.currency } } }
            }
            look.big(sum(w.spent), if (wide) 46 else 40, modifier = Modifier.fillMaxWidth())
            w.change?.let { c ->
                val text = if (c in -4..4) "Як у звичайний тиждень" else if (c > 0) "На $c% більше, ніж зазвичай" else "На ${-c}% менше, ніж зазвичай"
                look.say(text, 14, if (c > 4) look.bad else if (c < -4) look.good else look.sub, FontWeight.SemiBold)
            }
            WeekBars(w, look, Modifier.padding(top = 18.dp).fillMaxWidth().height(if (wide) 210.dp else 150.dp))
        }
    }
    val cats: @Composable (Modifier) -> Unit = { m ->
        Slab(look, look.panel, m) {
            look.say("Куди пішли гроші", 16, weight = FontWeight.SemiBold)
            w.cats.take(6).forEach { c ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onCategory(w, c.name) }.padding(vertical = 7.dp)) {
                    Row { look.say(c.name ?: "Без категорії", 14, modifier = Modifier.weight(1f)); look.num(sum(c.sum), 14) }
                    LoanSteps(c.sum.toFloat() / w.cats[0].sum, 1, look.accent, look.soft, Modifier.padding(top = 6.dp).fillMaxWidth().height(7.dp))
                }
            }
            if (w.cats.isEmpty()) look.say("Витрат не було", 14, look.sub)
        }
    }
    val facts: @Composable (Modifier) -> Unit = { m ->
        Slab(look, look.panel, m) {
            @Composable fun fact(name: String, value: String, color: Color = look.ink, note: String? = null) = Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { look.say(name, 14, look.sub, lines = 2); note?.let { look.say(it, 14, lines = 1) } }
                look.num(value, 15, color)
            }
            w.grown.forEach { g -> fact("Виросло проти звичного", "+" + sum(g.sum - g.before), look.bad, g.name ?: "Без категорії") }
            w.biggest?.let { fact("Найбільша покупка", sum(-it.amount), note = it.description) }
            if (w.income > 0) fact("Надійшло", "+" + sum(w.income), look.good)
            fact("Покупок", "${w.ops.size}")
            fact("Днів без витрат", "${w.days.count { it == 0L }}")
        }
    }
    val talk: @Composable (Modifier) -> Unit = { m ->
        if (ai.ask != null) Slab(look, look.accent.copy(alpha = 0.12f), m) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { Mark(Icons.Rounded.AutoAwesome, look.accent, 20.dp); look.say("Підсумок від ШІ", 16, weight = FontWeight.SemiBold) }
            val text = ai.text
            if (text != null) BasicText(text, Modifier.padding(top = 8.dp), look.text.copy(color = look.ink, fontSize = 15.sp, lineHeight = 21.sp))
            else look.say(if (ai.busy) "ШІ дивиться на твій тиждень…" else "Розповість, що виросло і де можна зекономити", 14, look.sub, lines = 3, modifier = Modifier.padding(top = 8.dp).then(if (ai.busy) Modifier.shimmer(look.accent, look.ink) else Modifier))
            if (!ai.busy) FlowRow(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                if (text == null) look.button("Зробити підсумок", true, onClick = ai.ask)
                ai.chat?.let { look.button("Поговорити в чаті", text != null, onClick = it) }
            }
        }
    }
    if (wide) Row(modifier, Arrangement.spacedBy(gap)) {
        Column(Modifier.weight(1.35f), Arrangement.spacedBy(gap)) { total(Modifier); talk(Modifier) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(gap)) { cats(Modifier); facts(Modifier) }
    } else Column(modifier, Arrangement.spacedBy(gap)) { total(Modifier); talk(Modifier); cats(Modifier); facts(Modifier) }
}

fun weekTitle(from: LocalDate, look: BoardLook): String {
    val f = DateTimeFormatter.ofPattern("d MMMM", look.locale)
    return f.format(from) + " – " + f.format(from.plusDays(6))
}

private val typed = DateTimeFormatter.ofPattern("dd.MM.yyyy")

/** Period and kind of the file with operations. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportForm(look: BoardLook, first: LocalDate, count: (LocalDate, LocalDate) -> Int, busy: Boolean, onSave: (from: LocalDate, to: LocalDate, pdf: Boolean) -> Unit) {
    val today = LocalDate.now()
    val month = today.withDayOfMonth(1)
    val ready = listOf(
        "Цей місяць" to (month to today), "Минулий місяць" to (month.minusMonths(1) to month.minusDays(1)), "Три місяці" to (month.minusMonths(2) to today),
        "Цей рік" to (today.withDayOfYear(1) to today), "Минулий рік" to (today.withDayOfYear(1).minusYears(1) to today.withDayOfYear(1).minusDays(1)), "Увесь час" to (minOf(first, today) to today),
    )
    var from by remember { mutableStateOf(month) }
    var to by remember { mutableStateOf(today) }
    var a by remember { mutableStateOf(typed.format(from)) }
    var b by remember { mutableStateOf(typed.format(to)) }
    var pdf by rememberSaveable { mutableStateOf(false) }
    fun parse(s: String) = runCatching { LocalDate.parse(s.trim(), typed) }.getOrNull()
    val good = parse(a) != null && parse(b) != null && from <= to

    @Composable fun field(title: String, v: String, m: Modifier, set: (String) -> Unit) = Column(m, Arrangement.spacedBy(5.dp)) {
        look.say(title, 13, look.sub)
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(look.soft).padding(horizontal = 14.dp, vertical = 12.dp)) {
            BasicTextField(v, { x -> set(x.filter { it.isDigit() || it == '.' }.take(10)) }, Modifier.fillMaxWidth(), singleLine = true, textStyle = look.text.copy(color = if (parse(v) == null) look.bad else look.ink, fontSize = 16.sp), cursorBrush = SolidColor(look.accent))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ready.forEach { (n, p) -> look.button(n, from == p.first && to == p.second) { from = p.first; to = p.second; a = typed.format(from); b = typed.format(to) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            field("Від", a, Modifier.weight(1f)) { a = it; parse(it)?.let { d -> from = d } }
            field("До", b, Modifier.weight(1f)) { b = it; parse(it)?.let { d -> to = d } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(Triple(false, "Excel", "Таблиця для підрахунків"), Triple(true, "PDF", "Гарний звіт для друку")).forEach { (v, n, note) ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(if (pdf == v) look.accent.copy(alpha = 0.16f) else look.soft).clickable(role = Role.RadioButton) { pdf = v }.padding(16.dp)) {
                    look.say(n, 18, if (pdf == v) look.accent else look.ink, FontWeight.Bold)
                    look.say(note, 13, look.sub, lines = 2)
                }
            }
        }
        val n = if (good) count(from, to) else 0
        Row(verticalAlignment = Alignment.CenterVertically) {
            look.say(if (!good) "Перевір дати" else if (n == 0) "За цей період операцій немає" else Plural.ops(n), 14, look.sub, modifier = Modifier.weight(1f))
            look.button(if (busy) "Готую…" else "Зберегти файл", n > 0 && !busy) { if (n > 0 && !busy) onSave(from, to, pdf) }
        }
    }
}
