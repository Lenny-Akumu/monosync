package ua.monosync.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.Plural
import ua.monosync.core.Yearly
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import java.time.format.TextStyle as NameStyle

private class Paint(val back: Color, val ink: Color, val pop: Color, val art: Color)

private val paints = listOf(
    Paint(Color(0xFF0B3D2A), Color(0xFFF2FFF7), Color(0xFF5CF2A6), Color(0xFF14613F)),
    Paint(Color(0xFFFFD84D), Color(0xFF2A1B00), Color(0xFFD9480F), Color(0xFFFFC21A)),
    Paint(Color(0xFF3A1D8F), Color(0xFFF6F1FF), Color(0xFFFFB3F0), Color(0xFF5230BF)),
    Paint(Color(0xFFFF6B4A), Color(0xFF2B0700), Color(0xFFFFF0C2), Color(0xFFFF8A66)),
    Paint(Color(0xFF0C5C7A), Color(0xFFEFFBFF), Color(0xFF9BF0E1), Color(0xFF137A9E)),
    Paint(Color(0xFFF7C6DC), Color(0xFF3B0A24), Color(0xFFC2185B), Color(0xFFFBA9CB)),
    Paint(Color(0xFF4A2A18), Color(0xFFFFF5EA), Color(0xFFFFC38A), Color(0xFF6B3F25)),
    Paint(Color(0xFF14213D), Color(0xFFF4F7FF), Color(0xFFFCA311), Color(0xFF22356B)),
    Paint(Color(0xFFB8F36B), Color(0xFF16240A), Color(0xFF1E6B2E), Color(0xFF9BE344)),
    Paint(Color(0xFFD7263D), Color(0xFFFFF3F0), Color(0xFFFFD166), Color(0xFFE9485C)),
    Paint(Color(0xFF1F1B2E), Color(0xFFF5F2FF), Color(0xFF8AE9FF), Color(0xFF37305A)),
)

private val ease = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

private object RealTime : androidx.compose.ui.MotionDurationScale { override val scaleFactor = 1f }

/** Type and colours of one page. */
private class Page(val look: BoardLook, val paint: Paint, val hide: Boolean, val live: Boolean) {
    fun sum(v: Long, c: Currency) = if (hide) "••• ${c.symbol}" else Money.formatShort(v, c)

    @Composable
    fun text(s: String, size: Int = 17, color: Color = paint.ink, weight: FontWeight = FontWeight.Medium, modifier: Modifier = Modifier, lines: Int = 3, raw: Boolean = false, align: TextAlign = TextAlign.Start) =
        BasicText(if (raw) s else look.tr(s), modifier, look.number.copy(color = color, fontSize = size.sp, lineHeight = (size * 1.2f).sp, fontWeight = weight, textAlign = align, letterSpacing = if (size > 24) (-0.03).em else 0.em), maxLines = lines, overflow = TextOverflow.Ellipsis)

    @Composable
    fun huge(s: String, size: Int = 64, color: Color = paint.pop, modifier: Modifier = Modifier) =
        BigSum(AnnotatedString(s), look.number.copy(color = color, fontSize = size.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.05).em), modifier.fillMaxWidth())

    /** From nothing to full while the page opens; blocks with a later [wait] start later. */
    @Composable
    fun grow(wait: Int = 0, time: Int = 900): State<Float> {
        val a = remember { Animatable(if (live) 0f else 1f) }
        LaunchedEffect(Unit) { if (live) a.animateTo(1f, tween(time, wait, ease)) }
        return a.asState()
    }

    @Composable
    fun rise(wait: Int, modifier: Modifier = Modifier, body: @Composable ColumnScope.() -> Unit) {
        val a = grow(wait, 650)
        Column(modifier.graphicsLayer { alpha = a.value; translationY = (1 - a.value) * 36.dp.toPx() }, content = body)
    }

    @Composable
    fun counted(v: Long, size: Int = 64, modifier: Modifier = Modifier, show: (Long) -> String) {
        val a = grow(120, 1300)
        val now by remember(v) { derivedStateOf { if (a.value >= 1f) v else (v * a.value).toLong() } }
        huge(show(now), size, modifier = modifier)
    }

    @Composable
    fun row(name: String, value: String, note: String? = null, raw: Boolean = false, first: Boolean = false) = Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            text(name, if (first) 21 else 18, weight = if (first) FontWeight.Bold else FontWeight.SemiBold, lines = 1, raw = raw)
            note?.let { text(it, 14, paint.ink.copy(alpha = 0.7f), lines = 1) }
        }
        text(value, if (first) 21 else 18, if (first) paint.pop else paint.ink, FontWeight.Bold, lines = 1, raw = true)
    }
}

/** Big slow shapes behind the text, different on every page. */
private fun DrawScope.shapes(kind: Int, t: Float, c: Color) {
    val w = size.width
    val h = size.height
    val a = t * 2 * PI.toFloat()
    when (kind % 6) {
        0 -> repeat(4) { i -> drawCircle(c, w * (0.95f - i * 0.2f), Offset(w * 0.95f + cos(a) * w * 0.04f, h * 0.9f + sin(a) * w * 0.04f), 1f - i * 0.12f, Stroke(w * 0.055f)) }
        1 -> rotate(t * 360, Offset(w * 0.86f, h * 0.88f)) { repeat(12) { i -> rotate(i * 30f, Offset(w * 0.86f, h * 0.88f)) { drawRoundRect(c, Offset(w * 0.82f, h * 0.88f - w * 0.62f), Size(w * 0.08f, w * 0.4f), CornerRadius(w * 0.04f)) } } }
        2 -> repeat(3) { i -> val s = a + i * 2.1f; drawCircle(c, w * (0.3f + i * 0.07f), Offset(w * (0.2f + i * 0.35f) + cos(s) * w * 0.05f, h * (0.93f - i * 0.05f) + sin(s) * h * 0.02f), 0.75f) }
        3 -> repeat(7) { i -> val hh = h * (0.1f + 0.09f * (1 + sin(a + i * 0.9f))); drawRoundRect(c, Offset(w * (i / 7f) + w * 0.02f, h - hh), Size(w * 0.103f, hh + w * 0.1f), CornerRadius(w * 0.05f)) }
        4 -> rotate(-24f + sin(a) * 3f, Offset(w / 2, h)) { repeat(5) { i -> drawRoundRect(c, Offset(-w * 0.3f, h * 0.72f + i * w * 0.15f), Size(w * 1.7f, w * 0.075f), CornerRadius(w * 0.04f), alpha = 1f - i * 0.12f) } }
        else -> { drawCircle(c, w * 0.52f, Offset(w * 0.1f + sin(a) * w * 0.04f, h * 0.95f)); drawRoundRect(c, Offset(w * 0.66f, h * 0.8f + cos(a) * w * 0.03f), Size(w * 0.6f, w * 0.6f), CornerRadius(w * 0.16f)) }
    }
}

private fun months(n: Int, look: BoardLook) = Month.of(n + 1).getDisplayName(NameStyle.NARROW_STANDALONE, look.locale)
private fun Month.title(look: BoardLook) = getDisplayName(NameStyle.FULL_STANDALONE, look.locale)
private fun DayOfWeek.title(look: BoardLook) = getDisplayName(NameStyle.FULL_STANDALONE, look.locale)
private fun day(d: LocalDate, look: BoardLook) = DateTimeFormatter.ofPattern("d MMMM", look.locale).format(d)

private typealias Body = @Composable Page.(Yearly) -> Unit

private val cover: Body = { y ->
    rise(0) { text("monosync", 24, weight = FontWeight.Bold, raw = true) }
    Spacer(Modifier.height(90.dp))
    rise(150) { text("Твій рік у грошах", 40, weight = FontWeight.Bold) }
    rise(400) { huge("${y.year}", 150) }
    rise(800) { text("${Plural.ops(y.main.count)}, і в кожної своя історія", 18, paint.ink.copy(alpha = 0.8f)) }
}

private fun days(year: Int) = java.time.LocalDate.now().let { if (it.year == year) it.dayOfYear else java.time.Year.of(year).length() }

private val totals: Body = { y ->
    rise(0) { text("Рік у цифрах", 32, weight = FontWeight.Bold) }
    Spacer(Modifier.height(30.dp))
    rise(80) { text("Витрачено") }
    counted(y.main.spent) { sum(it, y.currency) }
    Spacer(Modifier.height(18.dp))
    if (y.main.got > 0) rise(500) { row("Надійшло", "+" + sum(y.main.got, y.currency)) }
    if (y.main.got > 0) rise(600) { (y.main.got - y.main.spent).let { d -> row(if (d >= 0) "Лишилось" else "Витрачено понад дохід", sum(kotlin.math.abs(d), y.currency), first = true) } }
    rise(700) { row("Операцій", "${y.main.count}") }
    if (y.main.spent >= 365_00) rise(760) { row("В середньому за день", sum(y.main.spent / days(y.year), y.currency)) }
    y.sums.drop(1).take(3).forEachIndexed { i, s -> rise(850 + i * 90) { row(s.currency.title, "−" + sum(s.spent, s.currency), if (s.got > 0) "+" + sum(s.got, s.currency) else null) } }
}

private val categories: Body = { y ->
    rise(0) { text("Куди йшли гроші", 32, weight = FontWeight.Bold) }
    Spacer(Modifier.height(24.dp))
    val top = y.cats.first().second
    y.cats.forEachIndexed { i, (n, v) ->
        val a = grow(150 + i * 130)
        rise(100 + i * 130, Modifier.padding(vertical = 7.dp)) {
            Row { text(n ?: "Без категорії", if (i == 0) 22 else 17, weight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(end = 10.dp), lines = 1); text(sum(v, y.currency), if (i == 0) 22 else 17, weight = FontWeight.Bold, lines = 1, raw = true) }
            Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(if (i == 0) 22.dp else 14.dp).drawBehind { drawRoundRect(if (i == 0) paint.pop else paint.ink.copy(alpha = 0.35f), size = Size(size.width * (v.toFloat() / top) * a.value, size.height), cornerRadius = CornerRadius(size.height / 2)) })
        }
    }
    y.grown?.let { (n, was, now) ->
        Spacer(Modifier.height(18.dp))
        rise(1000) { text("Найбільше виросло", 15, paint.ink.copy(alpha = 0.75f)); text(n, 24, paint.pop, FontWeight.Bold, lines = 1); text(look.tr("Було ${sum(was, y.currency)} на місяць, стало ${sum(now, y.currency)}"), 15, raw = true) }
    }
}

private val calendar: Body = { y ->
    rise(0) { text("Місяці року", 32, weight = FontWeight.Bold) }
    Spacer(Modifier.height(26.dp))
    val a = grow(100, 1200)
    val top = y.months.max().coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().height(210.dp), Arrangement.spacedBy(5.dp)) {
        y.months.forEachIndexed { i, v ->
            val on = y.dearest?.value == i + 1
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).fillMaxWidth().drawBehind {
                    val h = (size.height * v / top * ((a.value * 1.8f - i * 0.065f).coerceIn(0f, 1f))).coerceAtLeast(5.dp.toPx())
                    drawRoundRect(if (on) paint.pop else paint.ink.copy(alpha = if (y.thriftiest?.value == i + 1) 0.8f else 0.32f), Offset(0f, size.height - h), Size(size.width, h), CornerRadius(minOf(size.width / 2.6f, h / 2)))
                })
                text(months(i, look).uppercase(), 12, paint.ink.copy(alpha = if (on) 1f else 0.7f), FontWeight.Bold, Modifier.padding(top = 6.dp), raw = true)
            }
        }
    }
    Spacer(Modifier.height(24.dp))
    y.dearest?.let { m -> rise(700) { text("Найдорожчий місяць", 15, paint.ink.copy(alpha = 0.75f)); huge(m.title(look), 44); text(sum(y.months[m.value - 1], y.currency), 20, weight = FontWeight.Bold, raw = true) } }
    y.thriftiest?.let { m -> Spacer(Modifier.height(16.dp)); rise(950) { row("Найощадливіший", sum(y.months[m.value - 1], y.currency), m.title(look)) } }
}

private val savings: Body = { y ->
    rise(0) { text("Відкладено в банки", 32, weight = FontWeight.Bold) }
    Spacer(Modifier.height(18.dp))
    val (c, v) = y.saved.first()
    counted(v) { sum(it, c) }
    y.saved.drop(1).forEach { (c2, v2) -> rise(600) { text("і ще ${sum(v2, c2)}", 20, weight = FontWeight.Bold) } }
    Spacer(Modifier.height(26.dp))
    val a = grow(300, 1400)
    val top = y.jars.maxOf { it.saved }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.Bottom) {
        y.jars.take(3).forEachIndexed { i, j ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(0.82f)) {
                    val lid = size.height * 0.1f
                    drawRoundRect(paint.ink, Offset(size.width * 0.16f, 0f), Size(size.width * 0.68f, lid), CornerRadius(lid / 2), alpha = 0.55f)
                    val body = Size(size.width, size.height - lid * 1.4f)
                    val r = CornerRadius(size.width * 0.24f)
                    drawRoundRect(paint.ink, Offset(0f, lid * 1.4f), body, r, alpha = 0.18f)
                    val k = (0.25f + 0.65f * j.saved / top) * a.value
                    val h = (body.height * k).coerceAtLeast(r.y * 2)
                    if (a.value > 0.02f) drawRoundRect(if (i == 0) paint.pop else paint.ink.copy(alpha = 0.5f), Offset(0f, size.height - h), Size(size.width, h), r)
                }
                text(j.name, 14, modifier = Modifier.padding(top = 8.dp), lines = 1, raw = true)
                text(sum(j.saved, j.currency), 15, weight = FontWeight.Bold, lines = 1, raw = true)
            }
        }
        repeat(3 - y.jars.size.coerceAtMost(3)) { Spacer(Modifier.weight(1f)) }
    }
    Spacer(Modifier.height(22.dp))
    rise(1000) { text("Найбільше поповнилась «${y.jars.first().name}»", 17) }
}

private val shops: Body = { y ->
    rise(0) { text("Улюблені місця", 32, weight = FontWeight.Bold) }
    Spacer(Modifier.height(20.dp))
    y.places.forEachIndexed { i, p ->
        rise(120 + i * 150) {
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                text("${i + 1}", if (i == 0) 58 else 34, paint.pop, FontWeight.Bold, Modifier.width(56.dp), raw = true)
                Column(Modifier.weight(1f)) {
                    text(p.name, if (i == 0) 26 else 19, weight = FontWeight.Bold, lines = 1, raw = true)
                    text(look.tr(Plural.uk(p.visits, "візит", "візити", "візитів")) + " · " + sum(p.sum, y.currency), 15, paint.ink.copy(alpha = 0.75f), lines = 1, raw = true)
                }
            }
        }
    }
}

private val coffee: Body = { y ->
    rise(0) { text("Кава і смаколики", 32, weight = FontWeight.Bold) }
    Spacer(Modifier.height(20.dp))
    if (y.cups > 0) {
        counted(y.cups.toLong(), 110) { "$it" }
        rise(300) { text(Plural.form(y.cups.toLong(), "кава за рік", "кави за рік", "кав за рік"), 22, weight = FontWeight.Bold); text("на ${sum(y.cupsSum, y.currency)}", 19) }
        val a = grow(400, 1500)
        val n = y.cups.coerceAtMost(60)
        Canvas(Modifier.padding(vertical = 22.dp).fillMaxWidth().height((((n + 11) / 12) * 26).dp)) {
            val step = size.width / 12
            for (i in 0 until n) {
                val k = (a.value * (n + 6) - i).coerceIn(0f, 1f)
                if (k <= 0f) continue
                val x = (i % 12) * step
                val top = (i / 12) * 26.dp.toPx()
                val w = step * 0.52f
                drawRoundRect(paint.pop, Offset(x, top + 4.dp.toPx()), Size(w, 14.dp.toPx()), CornerRadius(5.dp.toPx()), alpha = k)
                drawCircle(paint.pop, 3.6.dp.toPx(), Offset(x + w, top + 10.dp.toPx()), k, Stroke(1.8.dp.toPx()))
            }
        }
    }
    if (y.snacks > 0) rise(900) { row("Смаколики", sum(y.snacksSum, y.currency), Plural.uk(y.snacks, "раз", "рази", "разів"), first = y.cups == 0) }
}

private val clock: Body = { y ->
    rise(0) { text("День і година", 32, weight = FontWeight.Bold) }
    Spacer(Modifier.height(16.dp))
    val a = grow(150, 1400)
    val hour = y.hour
    if (hour != null) Box(Modifier.fillMaxWidth(), Alignment.Center) {
        Canvas(Modifier.size(250.dp)) {
            val top = y.hours.max().coerceAtLeast(1)
            y.hours.forEachIndexed { h, n ->
                val k = (a.value * 1.6f - h / 40f).coerceIn(0f, 1f)
                val from = size.width * 0.23f
                val len = size.width * (0.03f + 0.23f * n / top * k)
                val ang = (h * 15 - 90) * PI.toFloat() / 180
                val dir = Offset(cos(ang), sin(ang))
                drawLine(if (h == hour) paint.pop else paint.ink.copy(alpha = 0.4f), center + dir * from, center + dir * (from + len), size.width * 0.038f, StrokeCap.Round)
            }
        }
        text("%02d:00".format(hour), 34, paint.pop, FontWeight.Bold, raw = true)
    }
    Spacer(Modifier.height(14.dp))
    rise(500) { if (hour != null) text("О цій годині ти витрачаєш найчастіше", 17) }
    y.weekday?.let { d ->
        Spacer(Modifier.height(18.dp))
        rise(750) { text("Найдорожчий день тижня", 15, paint.ink.copy(alpha = 0.75f)); huge(d.title(look), 42) }
        val best = y.weekdays.max().coerceAtLeast(1)
        Row(Modifier.padding(top = 10.dp).fillMaxWidth().height(46.dp), Arrangement.spacedBy(6.dp), Alignment.Bottom) {
            y.weekdays.forEachIndexed { i, v -> Box(Modifier.weight(1f).fillMaxHeight().drawBehind { val h = (size.height * v / best * a.value).coerceAtLeast(5.dp.toPx()); drawRoundRect(if (i == d.value - 1) paint.pop else paint.ink.copy(alpha = 0.35f), Offset(0f, size.height - h), Size(size.width, h), CornerRadius(6.dp.toPx())) }) }
        }
    }
}

private val calm: Body = { y ->
    rise(0) { text("Найдовша серія без витрат", 32, weight = FontWeight.Bold) }
    Spacer(Modifier.height(20.dp))
    counted(y.streak.toLong(), 130) { "$it" }
    rise(300) { text(Plural.form(y.streak.toLong(), "день поспіль", "дні поспіль", "днів поспіль"), 24, weight = FontWeight.Bold) }
    y.streakFrom?.let { f -> rise(420) { text(if (y.streak == 1) day(f, look) else day(f, look) + " – " + day(f.plusDays(y.streak - 1L), look), 17, raw = true) } }
    y.record?.let { (d, v) ->
        Spacer(Modifier.height(34.dp))
        rise(850) { text("А найдорожчий день", 15, paint.ink.copy(alpha = 0.75f)); text(day(d, look), 28, weight = FontWeight.Bold, raw = true); huge(sum(v, y.currency), 40) }
    }
}

private val purchase: Body = { y ->
    rise(0) { text("Найбільша покупка", 32, weight = FontWeight.Bold) }
    Spacer(Modifier.height(24.dp))
    y.biggest?.let { b ->
        counted(-b.amount) { sum(it, y.currency) }
        rise(350) { text(b.description, 28, weight = FontWeight.Bold, lines = 2, raw = true); text(day(b.day(java.time.ZoneId.systemDefault()), look), 17, paint.ink.copy(alpha = 0.8f), raw = true) }
    }
    y.smallest?.let { s ->
        Spacer(Modifier.height(32.dp))
        rise(900) { text("А найменша", 15, paint.ink.copy(alpha = 0.75f)); row(s.description, if (hide) sum(0, y.currency) else Money.format(-s.amount, y.currency), day(s.day(java.time.ZoneId.systemDefault()), look), raw = true, first = true) }
    }
    val moves = listOfNotNull(y.toJar?.let { "Найбільше в банку" to it }, y.sent?.let { "Найбільший переказ" to it })
    if (moves.isNotEmpty()) {
        Spacer(Modifier.height(22.dp))
        rise(1200) {
            moves.forEach { (title, t) ->
                val name = t.description.substringAfter('«', "").substringBefore('»').ifBlank { t.description }
                row(look.tr(title), sum(-t.amount, y.currency), name + " · " + day(t.day(java.time.ZoneId.systemDefault()), look), raw = true)
            }
        }
    }
}

private val bills: Body = { y ->
    rise(0) { text(if (y.loansPaid > 0 && y.subsYear > 0) "Підписки й кредити" else if (y.subsYear > 0) "Підписки" else "Кредити", 32, weight = FontWeight.Bold) }
    Spacer(Modifier.height(20.dp))
    if (y.subsYear > 0) {
        rise(80) { text("На підписки за рік пішло") }
        counted(y.subsYear) { sum(it, y.currency) }
        y.topSub?.let { (n, v) -> rise(450) { row(n, sum(v, y.currency), "Найдорожча", raw = true) } }
        Spacer(Modifier.height(26.dp))
    }
    if (y.loansPaid > 0) {
        rise(650) { text("За кредитами сплачено"); huge(sum(y.loansPaid, y.currency), 46) }
        y.loansClosed.take(3).forEach { n -> rise(850) { row(n, "✓", "Закрито повністю", raw = true) } }
        if (y.loansLeft > 0) rise(950) { row("Лишилось сплатити", sum(y.loansLeft, y.currency)) }
    }
}

private fun story(y: Yearly): List<Pair<Int, Body>> = listOfNotNull(
    0 to cover, 1 to totals, (2 to categories).takeIf { y.cats.isNotEmpty() }, (3 to calendar).takeIf { y.months.count { it > 0 } > 1 }, (4 to savings).takeIf { y.jars.isNotEmpty() },
    (5 to shops).takeIf { y.places.isNotEmpty() }, (6 to coffee).takeIf { y.cups + y.snacks > 0 }, (7 to clock).takeIf { y.hour != null || y.weekday != null },
    (8 to calm).takeIf { y.streak > 0 }, (9 to purchase).takeIf { y.biggest != null }, (10 to bills).takeIf { y.subsYear + y.loansPaid > 0 },
)

fun wrappedPages(y: Yearly) = story(y).size + 1

/** The year on one picture, 360 by 640. */
@Composable
private fun Poster(y: Yearly, look: BoardLook, hide: Boolean) {
    val p = Page(look, paints[0], hide, false)
    Column(Modifier.size(360.dp, 640.dp).background(p.paint.back).drawBehind { shapes(0, 0.1f, p.paint.art) }.padding(26.dp)) {
        with(p) {
            text("monosync", 20, weight = FontWeight.Bold, raw = true)
            huge("${y.year}", 92)
            text("Мій рік у грошах", 21, weight = FontWeight.Bold)
            Spacer(Modifier.height(18.dp))
            row("Витрачено", sum(y.main.spent, y.currency), first = true)
            y.cats.firstOrNull()?.let { (n, v) -> row("Найбільше", sum(v, y.currency), n ?: "Без категорії") }
            y.places.firstOrNull()?.let { row("Улюблене місце", look.tr(Plural.uk(it.visits, "візит", "візити", "візитів")), it.name) }
            y.dearest?.let { row("Місяць-рекорд", it.title(look)) }
            if (y.cups > 0) row("Кава", "${y.cups}")
            y.saved.firstOrNull()?.let { (c, v) -> row("Відкладено", sum(v, c)) }
            if (y.streak > 1) row("Серія без витрат", look.tr(Plural.days(y.streak)))
        }
    }
}

/** Draws [body] as if the screen were 1080 pixels wide and shows it as wide as [w], so the saved picture is always sharp. */
@Composable
private fun Canvas1080(layer: GraphicsLayer, w: Dp, body: @Composable () -> Unit) {
    val out = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(3f, 1f)) {
        Box(Modifier.layout { m, _ ->
            val p = m.measure(Constraints.fixed(1080, 1920))
            val k = with(out) { w.toPx() } / 1080f
            layout((1080 * k).toInt(), (1920 * k).toInt()) { p.placeWithLayer(0, 0) { scaleX = k; scaleY = k; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) } }
        }.drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) }) { body() }
    }
}

/** The year as a story: a tap moves on, a tap on the left goes back, a held finger stops the time. */
@Composable
fun WrappedShow(years: List<Yearly>, look: BoardLook, start: Int = 0, live: Boolean = true, sound: Boolean = false, onSound: () -> Unit = {}, onSave: (ImageBitmap, String) -> Unit, onShare: (ImageBitmap, String) -> Unit, onClose: () -> Unit) {
    var pick by remember { mutableIntStateOf(0) }
    val y = years.getOrElse(pick) { years[0] }
    val pages = remember(y) { story(y) }
    val last = pages.size
    var at by remember { mutableIntStateOf(start.coerceIn(0, last)) }
    var held by remember { mutableStateOf(false) }
    var hide by remember { mutableStateOf(false) }
    val time = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    LaunchedEffect(at, pick) { time.snapTo(0f) }
    LaunchedEffect(at, pick, held) {
        if (!live || held || at >= last) return@LaunchedEffect
        // A page stays for its time even when animations are off on the phone.
        withContext(RealTime) { time.animateTo(1f, tween(((1f - time.value) * 8000).toInt(), easing = LinearEasing)) }
        at++
    }
    val drift = if (live && !Lite.on && androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused) rememberInfiniteTransition(label = "drift").animateFloat(0f, 1f, infiniteRepeatable(tween(26_000, easing = LinearEasing)), label = "drift") else remember { mutableFloatStateOf(0.1f) }
    fun go(d: Int) { at = (at + d).coerceIn(0, last) }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color(0xFF08090C)).focusRequester(focus).focusable().onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (e.key) { Key.DirectionRight, Key.Spacebar, Key.Enter -> go(1); Key.DirectionLeft -> go(-1); Key.Escape -> onClose(); else -> return@onPreviewKeyEvent false }
            true
        },
        Alignment.Center,
    ) {
        val tall = maxWidth <= 600.dp
        val w = if (tall) maxWidth else minOf(maxWidth, maxHeight * 0.6f)
        val outer = LocalDensity.current
        // Everything is laid out for a 390 by 760 screen and scaled to the real one.
        val k = minOf(w / 390.dp, maxHeight / 760.dp).coerceIn(0.5f, 1.7f)
        Box(Modifier.width(w).fillMaxHeight().then(if (tall) Modifier else Modifier.padding(vertical = 18.dp).clip(RoundedCornerShape(34.dp)))) {
            AnimatedContent(at to pick, transitionSpec = { (fadeIn(tween(260)) + scaleIn(tween(420, easing = ease), 1.06f)) togetherWith fadeOut(tween(200)) }, label = "page") { (n, i) ->
                val y = years.getOrElse(i) { years[0] }
                val pages = remember(y) { story(y) }
                val last = pages.size
                @Composable fun Page.choice() {
                    if (years.size > 1) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        text(if (n < last) "Обери валюту" else "Глянути іншу валюту", 15, paint.ink.copy(alpha = 0.8f))
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                            years.forEachIndexed { k, o -> if (n < last || k != i) pill(if (years.size < 4) "${o.currency.symbol} ${look.tr(o.currency.title)}" else o.currency.symbol, k == i, Modifier.weight(1f)) { pick = k; at = 1 } }
                        }
                    }
                }
                val paint = paints[pages.getOrNull(n)?.first ?: 7]
                Box(
                    Modifier.fillMaxSize().background(paint.back).drawBehind { shapes(pages.getOrNull(n)?.first ?: 4, drift.value, paint.art) }
                        .pointerInput(Unit) { detectTapGestures(onPress = { held = true; tryAwaitRelease(); held = false }, onTap = { go(if (it.x < size.width * 0.3f) -1 else 1) }, onLongPress = {}) },
                ) {
                    CompositionLocalProvider(LocalDensity provides Density(outer.density * k, 1f)) {
                        if (n < last) Box(Modifier.fillMaxSize().safeContentPadding().padding(start = 26.dp, end = 26.dp, top = 52.dp, bottom = 18.dp), androidx.compose.ui.BiasAlignment(-1f, -0.4f)) { Column(Modifier.fillMaxWidth()) { pages[n].second(Page(look, paint, hide, live), y) } }
                        if (n == 0) Box(Modifier.fillMaxSize().safeContentPadding().padding(horizontal = 26.dp, vertical = 30.dp), Alignment.BottomStart) { Page(look, paint, hide, live).choice() }
                        if (n >= last) Column(Modifier.fillMaxSize().safeContentPadding().padding(start = 22.dp, end = 22.dp, top = 48.dp, bottom = 16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
                            val layer = rememberGraphicsLayer()
                            val p = Page(look, paint, hide, live)
                            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                                val pw = minOf(maxWidth, maxHeight * 0.5625f)
                                Box(Modifier.clip(RoundedCornerShape(24.dp)).background(paint.art)) { Canvas1080(layer, pw) { Poster(y, look, hide) } }
                            }
                            p.choice()
                            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                                p.pill(if (hide) "Показати суми" else "Сховати суми", false, Modifier.weight(1.25f)) { hide = !hide }
                                fun give(to: (ImageBitmap, String) -> Unit) { scope.launch { to(layer.toImageBitmap(), "monosync ${y.year}" + if (years.size > 1) " ${y.currency.code}" else "") } }
                                val load = look.tr("Завантажити картинку")
                                Box(Modifier.size(50.dp).hint(load).clip(CircleShape).background(paint.ink.copy(alpha = 0.16f)).clickable(role = Role.Button, onClickLabel = load) { give(onSave) }, Alignment.Center) {
                                    Mark(MenuIcons.Download, paint.ink, 23.dp, Modifier.semantics { contentDescription = load })
                                }
                                p.pill("Поділитись", true, Modifier.weight(1f)) { give(onShare) }
                            }
                        }
                    }
                }
            }
            val ink = paints[pages.getOrNull(at)?.first ?: 7].ink
            Row(Modifier.safeContentPadding().padding(start = 18.dp, end = 8.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                    for (i in 0..last) Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(ink.copy(alpha = 0.28f)).drawBehind { drawRect(ink, size = Size(size.width * (if (i < at) 1f else if (i == at) (if (at == last) 1f else time.value) else 0f), size.height)) })
                }
                val soundText = look.tr(if (sound) "Вимкнути музику" else "Увімкнути музику")
                Box(Modifier.padding(start = 6.dp).size(40.dp).hint(soundText).clip(CircleShape).clickable(role = Role.Button, onClickLabel = soundText, onClick = onSound), Alignment.Center) {
                    Mark(if (sound) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff, ink, 21.dp, Modifier.semantics { contentDescription = soundText })
                }
                Box(Modifier.size(40.dp).hint(look.tr("Закрити")).clip(CircleShape).clickable(role = Role.Button, onClickLabel = look.tr("Закрити"), onClick = onClose), Alignment.Center) { Mark(Icons.Rounded.Close, ink, 22.dp) }
            }
        }
    }
}

const val WRAPPED_WAIT = 15_000L

/** While the AI looks through the names; a tap skips it. */
@Composable
fun WrappedWait(look: BoardLook, onSkip: () -> Unit) {
    val beat = rememberInfiniteTransition(label = "wait").animateFloat(0f, 3f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "beat")
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(350); slow = true }
    Box(Modifier.fillMaxSize().background(Color(0xFF08090C)).clickable(interactionSource = null, indication = null, onClick = onSkip), Alignment.Center) {
        if (slow) Column(Modifier.padding(32.dp), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(Color(0xFFFF6B4A), Color(0xFFFFD84D), Color(0xFF5CF2A6)).forEachIndexed { i, c ->
                    Box(Modifier.size(16.dp).drawBehind { drawCircle(c, size.minDimension / 2 * (if (beat.value.toInt() == i) 1f else 0.6f)) })
                }
            }
            BasicText(look.tr("ШІ перевіряє твій рік"), style = look.number.copy(color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
            BasicText(look.tr("Торкнись, щоб не чекати"), style = look.text.copy(color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp, textAlign = TextAlign.Center))
        }
    }
}

@Composable
private fun Page.pill(s: String, main: Boolean, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.height(50.dp).clip(CircleShape).background(if (main) paint.pop else paint.ink.copy(alpha = 0.16f)).clickable(role = Role.Button, onClick = onClick), Alignment.Center) {
        val style = look.number.copy(color = if (main) paint.back else paint.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        BigSum(androidx.compose.ui.text.AnnotatedString(look.tr(s)), style, Modifier.padding(horizontal = 12.dp), Alignment.Center)
    }
