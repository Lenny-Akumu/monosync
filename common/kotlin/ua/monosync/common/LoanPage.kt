package ua.monosync.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.LoanPay
import ua.monosync.core.LoanState
import ua.monosync.core.Money
import ua.monosync.core.Plural
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val bagSign: ImageVector by lazy { sign("bag", "M7 8V7a5 5 0 0 1 10 0v1h1.500a1.500 1.500 0 0 1 1.500 1.400l0.800 10a1.500 1.500 0 0 1-1.500 1.600H4.700a1.500 1.500 0 0 1-1.500-1.600l0.800-10A1.500 1.500 0 0 1 5.500 8zM9 8h6V7a3 3 0 0 0-6 0z") }
private val coinSign: ImageVector by lazy { sign("coins", "M12 3c4.400 0 8 1.600 8 3.500S16.400 10 12 10 4 8.400 4 6.500 7.600 3 12 3zM4 9.500C5.600 11.200 8.600 12 12 12s6.400-.8 8-2.500V12c0 1.900-3.600 3.500-8 3.500S4 13.900 4 12zM4 15c1.600 1.700 4.600 2.500 8 2.500s6.400-.8 8-2.500v2.500c0 1.900-3.600 3.500-8 3.500s-8-1.600-8-3.500z") }

/** All about one credit; it is changed in its own form. */
@Composable
fun LoanPage(s: LoanState, tint: Color, wide: Boolean, look: BoardLook, modifier: Modifier = Modifier, onPay: () -> Unit) {
    val gap = if (wide) 16.dp else 10.dp
    if (wide) Row(modifier, horizontalArrangement = Arrangement.spacedBy(gap)) {
        Column(Modifier.weight(1.15f), verticalArrangement = Arrangement.spacedBy(gap)) { Facts(s, tint, gap, look, onPay) }
        Column(Modifier.weight(1f)) { Payments(s, tint, look, 7) }
    } else Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        Facts(s, tint, gap, look, onPay)
        Payments(s, tint, look, 3)
    }
}

private fun BoardLook.date(d: LocalDate) = DateTimeFormatter.ofPattern(if (d.year == LocalDate.now().year) "d MMMM" else "d MMMM yyyy", locale).format(d)

@Composable
private fun Facts(s: LoanState, tint: Color, gap: Dp, look: BoardLook, onPay: () -> Unit) {
    val l = s.loan
    val on = if (tint.luminance() > 0.45f) Color(0xFF14171A) else Color.White
    Slab(look, tint) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(58.dp).clip(RoundedCornerShape(20.dp)).background(on.copy(alpha = 0.17f)), contentAlignment = Alignment.Center) {
                Image(rememberVectorPainter(if (l.parts) bagSign else coinSign), null, Modifier.size(30.dp), colorFilter = ColorFilter.tint(on))
            }
            Column(Modifier.weight(1f)) {
                look.say(l.name, 16, on, FontWeight.Medium, lines = 2)
                look.num(Money.formatShort(l.sum.takeIf { it > 0 } ?: s.total, s.cur), 29, on)
                if (s.overpay > 0) look.say("Переплата ${Money.formatShort(s.overpay, s.cur)}", 13, on.copy(alpha = 0.85f))
            }
        }
    }
    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(gap)) {
        Slab(look, look.panel, Modifier.weight(1f).fillMaxHeight()) {
            look.say("Платежі", 13, look.sub)
            BasicText(
                buildAnnotatedString {
                    append("${s.paidCount}")
                    withStyle(SpanStyle(look.sub, 17.sp, FontWeight.Normal)) { append(" " + look.tr("з ${l.count}")) }
                }, style = look.number.copy(color = look.ink, fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold), maxLines = 1,
            )
            if (l.count <= 40) PayDots(l.count, s.paidCount, tint, look, Modifier.padding(top = 10.dp))
            else LoanSteps(s.paid.toFloat() / s.total.coerceAtLeast(1), l.count, tint, look.soft, Modifier.padding(top = 12.dp).fillMaxWidth().height(12.dp))
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
            Slab(look, look.panel, Modifier.weight(1f)) {
                look.say("Лишилось", 13, look.sub)
                look.num(Money.formatShort(s.left, s.cur), 20)
                if (!s.done) look.say("до ${look.date(s.last)}", 12, look.sub)
            }
            Slab(look, look.panel, Modifier.weight(1f)) {
                look.say("Виплачено", 13, look.sub)
                look.num(Money.formatShort(s.paid, s.cur), 20)
                look.say("${(s.paid * 100 / s.total.coerceAtLeast(1))}%", 12, look.sub)
            }
        }
    }
    val next = s.next
    Slab(look, look.panel) {
        if (next == null) look.say("Сплачено повністю", 18, look.good, FontWeight.SemiBold)
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                look.say("Наступний платіж", 13, look.sub)
                look.num(look.date(next), 23, if (s.late) look.bad else look.ink)
                val days = ChronoUnit.DAYS.between(LocalDate.now(), next).toInt()
                val time = look.tr(if (days < 0) "Прострочено" else if (days == 0) "сьогодні" else if (days == 1) "завтра" else "через ${Plural.days(days)}")
                look.say(Money.formatShort(s.nextSum, s.cur) + ", " + time.replaceFirstChar(Char::lowercase), 14, if (s.late) look.bad else look.sub, lines = 2)
            }
            Box(Modifier.clip(CircleShape).background(look.ink).clickable(onClick = onPay).padding(horizontal = 22.dp, vertical = 14.dp)) {
                look.say("Сплачено", 15, if (look.ink.luminance() > 0.5f) Color(0xFF14171A) else Color.White, FontWeight.SemiBold)
            }
        }
    }
}

/** A dot for each payment. */
@Composable
private fun PayDots(count: Int, paid: Int, tint: Color, look: BoardLook, modifier: Modifier) {
    val columns = if (count <= 15) 5 else if (count <= 24) 6 else 8
    val rows = (count + columns - 1) / columns
    Box(modifier.fillMaxWidth().aspectRatio(columns.toFloat() / rows).drawBehind {
        val cell = size.width / columns
        val r = cell * 0.39f
        for (i in 0 until count) {
            val at = Offset(cell * (i % columns + 0.5f), cell * (i / columns + 0.5f))
            if (i < paid) drawCircle(tint, r, at)
            else if (i == paid) drawCircle(look.ink, r - 1.dp.toPx(), at, style = Stroke(2.dp.toPx()))
            else drawCircle(look.sub.copy(alpha = 0.28f), r, at)
        }
    })
}

@Composable
private fun Payments(s: LoanState, tint: Color, look: BoardLook, few: Int) {
    var all by rememberSaveable(s.loan.id) { mutableStateOf(false) }
    val list = s.schedule.withIndex().toList()
    val past = list.take(s.paidCount)
    val shown = if (all) list else past.takeLast(few).reversed().ifEmpty { list.take(few) }
    Slab(look, look.panel) {
        Row(Modifier.padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            look.say(if (all || past.isEmpty()) "Платежі" else "Історія", 16, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (list.size > shown.size || all && list.size > few) Box(Modifier.clip(CircleShape).clickable { all = !all }.padding(horizontal = 8.dp, vertical = 4.dp)) {
                look.say(if (all) "Згорнути" else "Показати всі", 14, look.accent, FontWeight.SemiBold)
            }
        }
        shown.forEachIndexed { n, (i, p) -> PayLine(i, p, i == s.paidCount, s, tint, look, n == shown.lastIndex) }
    }
}

@Composable
private fun PayLine(i: Int, p: LoanPay, next: Boolean, s: LoanState, tint: Color, look: BoardLook, last: Boolean) {
    val line = if (p.paid) tint else look.sub.copy(alpha = 0.45f)
    val mark = if (tint.luminance() > 0.45f) Color(0xFF14171A) else Color.White
    Row(
        Modifier.fillMaxWidth().drawBehind {
            val x = 14.dp.toPx(); val r = 14.dp.toPx()
            if (!last) drawLine(line, Offset(x, r * 2 + 5.dp.toPx()), Offset(x, size.height - 3.dp.toPx()), 2.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 5.dp.toPx())))
            if (!p.paid) drawCircle(if (next) look.ink else line, r - 1.dp.toPx(), Offset(x, r), style = Stroke(2.dp.toPx()))
            else {
                drawCircle(tint, r, Offset(x, r))
                val w = 2.6.dp.toPx(); val a = Offset(x - r * 0.42f, r * 1.04f); val b = Offset(x - r * 0.1f, r * 1.36f); val c = Offset(x + r * 0.46f, r * 0.7f)
                drawLine(mark, a, b, w, StrokeCap.Round); drawLine(mark, b, c, w, StrokeCap.Round)
            }
        }.padding(start = 42.dp, bottom = if (last) 0.dp else 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            look.say(look.date(p.day), 15, if (p.paid || next) look.ink else look.sub, FontWeight.Medium)
            look.say(if (next) (if (s.late) "Прострочено" else "Наступний платіж") else "платіж ${i + 1}", 13, if (next && s.late) look.bad else look.sub)
        }
        look.say(Money.format(p.sum, s.cur), 14, if (p.paid || next) look.ink else look.sub, FontWeight.SemiBold)
    }
}
