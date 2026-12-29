package ua.monosync.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.selection.DisableSelection
import ua.monosync.core.ai.AppAction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.ai.Answer
import ua.monosync.core.ai.Part

data class AnswerLook(val ink: Color, val sub: Color, val accent: Color, val box: Color, val bad: Color, val font: FontFamily? = null, val locale: java.util.Locale = java.util.Locale.ROOT, val tr: (String) -> String = { it }) {
    internal fun text(size: Int = 15, color: Color = ink, weight: FontWeight = FontWeight.Normal) =
        TextStyle(color = color, fontSize = size.sp, lineHeight = (size * 1.45f).sp, fontWeight = weight, fontFamily = font)
}

private val series = listOf(0xFF2F6BFF, 0xFFC2570C, 0xFF9C3FC4, 0xFF0E9F8F, 0xFFD0365F, 0xFF9A7200, 0xFF5AA500, 0xFF870078, 0xFF1E4B69, 0xFFB48796, 0xFF963C00, 0xFF8778FF, 0xFF879669, 0xFF6B7F8F).map { Color(it) }

private fun colour(look: AnswerLook, i: Int) = if (i == 0) look.accent else series[(i - 1) % series.size]

private fun rich(text: String): AnnotatedString = buildAnnotatedString {
    Answer.spans(text).forEach { s ->
        withStyle(SpanStyle(fontWeight = if (s.bold) FontWeight.Bold else null, fontStyle = if (s.italic) FontStyle.Italic else null)) { append(s.text) }
    }
}

/** What the app gives to an answer: [card] draws an account by name or returns null, [run] does what a button says, [year] draws the banner of the year in money. */
class Hands(val card: (String) -> (@Composable (Modifier) -> Unit)?, val label: (AppAction) -> String, val run: (AppAction) -> Unit, val year: @Composable (AppAction) -> Unit = {})

@Composable
fun RichAnswer(text: String, look: AnswerLook, modifier: Modifier = Modifier, hands: Hands? = null) {
    val parts = remember(text) { Answer.parse(text) }
    Column(modifier) {
        parts.forEachIndexed { i, p ->
            val before = parts.getOrNull(i - 1)
            val gap = when {
                before == null -> 0
                p is Part.Item && before is Part.Item -> 6
                p is Part.Heading -> 18
                before is Part.Heading -> 6
                p is Part.Item || p is Part.Text -> 10
                else -> 14
            }
            Box(Modifier.padding(top = gap.dp)) { if (p is Part.Buttons) hands?.let { ActionRow(p, look, it) } else Draw(p, look) }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ActionRow(p: Part.Buttons, look: AnswerLook, hands: Hands) = DisableSelection {
    val asks = p.items.filter { it.verb == AppAction.Verb.ASK }
    val years = p.items.filter { it.isYear }.distinctBy { it.year }
    val rest = p.items.filter { !it.isYear && it.verb != AppAction.Verb.ASK }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        years.forEach { hands.year(it) }
        if (rest.isNotEmpty() || p.items.isEmpty()) Buttons(p.account?.let(hands.card), rest, look, hands)
        if (asks.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { asks.forEach { a -> AskChip(a.label, look) { hands.run(a) } } }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Buttons(card: (@Composable (Modifier) -> Unit)?, items: List<AppAction>, look: AnswerLook, hands: Hands) {
    val buttons: @Composable (Modifier) -> Unit = { m ->
        items.forEachIndexed { i, a ->
            val main = i == 0
            Box(
                m.clip(RoundedCornerShape(14.dp)).background(if (main) look.accent else look.sub.copy(alpha = 0.16f)).clickable { hands.run(a) }.padding(horizontal = 14.dp, vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) { BasicText(hands.label(a), style = look.text(14, if (main) Accent.ink(look.accent) else look.ink, FontWeight.SemiBold).copy(textAlign = TextAlign.Center, lineHeight = 18.sp)) }
        }
    }
    if (card != null) BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(look.box).padding(12.dp)) {
        if (maxWidth < 320.dp) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            card(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(16.dp)))
            buttons(Modifier.fillMaxWidth())
        } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        card(Modifier.width(148.dp).height(94.dp).clip(RoundedCornerShape(16.dp)))
        Column(Modifier.weight(1f).widthIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { buttons(Modifier.fillMaxWidth()) }
        }
    } else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { buttons(Modifier) }
}

@Composable
private fun Draw(p: Part, look: AnswerLook) {
    when (p) {
        is Part.Buttons -> Unit
        is Part.Heading -> BasicText(rich(p.text), style = look.text(18, weight = FontWeight.Bold))
        is Part.Text -> BasicText(rich(p.text), style = look.text())
        is Part.Item -> Row(Modifier.padding(start = (p.level * 18).dp)) {
            if (p.mark != null) Box(Modifier.padding(end = 10.dp, top = 1.dp).size(22.dp).clip(CircleShape).background(look.accent.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                BasicText(p.mark!!, style = look.text(11, weight = FontWeight.Bold).copy(lineHeight = 13.sp), maxLines = 1)
            } else Box(Modifier.padding(end = 11.dp, top = 8.dp, start = 2.dp).size(6.dp).clip(CircleShape).background(look.accent))
            BasicText(rich(p.text), style = look.text(), modifier = Modifier.weight(1f))
        }
        is Part.Tip -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(16.dp)).background(look.accent.copy(alpha = 0.14f))) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(look.accent))
            BasicText(rich(p.text), style = look.text(weight = FontWeight.Medium), modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp))
        }
        is Part.Table -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(look.box).padding(horizontal = 14.dp, vertical = 6.dp)) {
            (listOf(p.head) + p.rows).forEachIndexed { r, row ->
                if (r > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(look.sub.copy(alpha = 0.18f)))
                Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEachIndexed { i, c ->
                        BasicText(
                            rich(c), Modifier.weight(if (i == 0) 1.4f else 1f),
                            style = (if (r == 0) look.text(12, look.sub, FontWeight.Medium) else look.text(14, weight = if (i == 0) FontWeight.Medium else FontWeight.SemiBold)).copy(textAlign = if (i == 0) TextAlign.Start else TextAlign.End),
                        )
                    }
                }
            }
        }
        is Part.Stats -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            p.items.chunked(2).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { s ->
                        Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(look.box).padding(horizontal = 14.dp, vertical = 11.dp)) {
                            BasicText(s.label, style = look.text(12, look.sub))
                            BasicText(s.value, style = look.text(19, weight = FontWeight.Bold))
                            s.note?.let { BasicText(it, style = look.text(12, look.sub)) }
                        }
                    }
                }
            }
        }
        is Part.Chart -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(look.box).padding(16.dp)) {
            p.title?.let { BasicText(it, Modifier.padding(bottom = 12.dp), style = look.text(14, weight = FontWeight.SemiBold)) }
            val grow = remember { Animatable(0f) }
            LaunchedEffect(Unit) { grow.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
            when (p.type) {
                Part.Chart.Type.DONUT -> Donut(p, look, grow.value)
                Part.Chart.Type.LINE -> Trend(p, look, grow.value)
                else -> Rows(p, look, grow.value)
            }
        }
    }
}

@Composable
private fun Rows(c: Part.Chart, look: AnswerLook, grow: Float) {
    val limits = c.type == Part.Chart.Type.PROGRESS
    val top = c.points.maxOf { it.value }.coerceAtLeast(0.01)
    Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
        c.points.forEach { p ->
            val max = if (limits) p.max ?: top else top
            val over = limits && p.max != null && p.value > max
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BasicText(p.label, Modifier.weight(1f), style = look.text(13), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(buildAnnotatedString {
                        withStyle(SpanStyle(color = if (over) look.bad else look.ink, fontWeight = FontWeight.SemiBold)) { append(Answer.amount(p.value, if (limits && p.max != null) "" else c.unit)) }
                        if (limits && p.max != null) append(" / " + Answer.amount(p.max!!, c.unit))
                    }, style = look.text(13, look.sub))
                }
                Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(look.sub.copy(alpha = 0.18f))) {
                    Box(Modifier.fillMaxWidth(((p.value / max).toFloat() * grow).coerceIn(0.012f, 1f)).fillMaxHeight().clip(CircleShape).background(if (over) look.bad else look.accent))
                }
            }
        }
    }
}

@Composable
private fun Donut(c: Part.Chart, look: AnswerLook, grow: Float) {
    val sum = c.points.sumOf { it.value }
    val ring: @Composable () -> Unit = {
        Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 18.dp.toPx(); val at = Offset(w / 2, w / 2); val box = Size(size.width - w, size.height - w)
                var from = -90f
                c.points.forEachIndexed { i, p ->
                    val turn = (360 * p.value / sum).toFloat() * grow
                    drawArc(colour(look, i), from, (turn - if (c.points.size > 1) 2f else 0f).coerceAtLeast(0.8f), false, at, box, style = Stroke(w))
                    from += turn
                }
            }
            if (c.unit != "%") BasicText(Answer.amount(sum, c.unit), Modifier.widthIn(max = 88.dp), style = look.text(14, weight = FontWeight.Bold).copy(textAlign = TextAlign.Center))
        }
    }
    val legend: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(7.dp)) {
            c.points.forEachIndexed { i, p ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(colour(look, i)))
                    BasicText(p.label, Modifier.weight(1f), style = look.text(13), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(Answer.amount(p.value, c.unit), style = look.text(13, weight = FontWeight.SemiBold), maxLines = 1)
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 330.dp) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) { ring(); legend(Modifier.weight(1f).widthIn(max = 320.dp)) }
        else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) { ring(); legend(Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun Trend(c: Part.Chart, look: AnswerLook, grow: Float) {
    val top = c.points.maxOf { it.value }.coerceAtLeast(0.01)
    val few = c.points.size <= 7
    Column {
        if (few) Row { c.points.forEach { BasicText(Answer.amount(it.value), Modifier.weight(1f).padding(bottom = 6.dp), style = look.text(11, weight = FontWeight.SemiBold).copy(textAlign = TextAlign.Center), maxLines = 1) } }
        else BasicText("max ${Answer.amount(top, c.unit)}", Modifier.padding(bottom = 6.dp), style = look.text(11, look.sub))
        Canvas(Modifier.fillMaxWidth().height(110.dp)) {
            val slot = size.width / c.points.size
            val pad = 6.dp.toPx()
            val dots = c.points.mapIndexed { i, p -> Offset(slot * (i + 0.5f), pad + (size.height - pad) * (1f - (p.value / top).toFloat().coerceIn(0f, 1f) * grow)) }
            val line = Path().apply { dots.forEachIndexed { i, d -> if (i == 0) moveTo(d.x, d.y) else lineTo(d.x, d.y) } }
            val area = Path().apply { addPath(line); lineTo(dots.last().x, size.height); lineTo(dots.first().x, size.height); close() }
            drawLine(look.sub.copy(alpha = 0.25f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            drawPath(area, Brush.verticalGradient(listOf(look.accent.copy(alpha = 0.35f), look.accent.copy(alpha = 0f))))
            drawPath(line, look.accent, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (few) dots.forEach { drawCircle(look.accent, 4.5f.dp.toPx(), it) } else drawCircle(look.accent, 5.dp.toPx(), dots.last())
        }
        Row(Modifier.padding(top = 6.dp)) {
            if (few) c.points.forEach { BasicText(it.label, Modifier.weight(1f), style = look.text(11, look.sub).copy(textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            else {
                BasicText(c.points.first().label, style = look.text(11, look.sub), maxLines = 1)
                Spacer(Modifier.weight(1f))
                BasicText(c.points.last().label, style = look.text(11, look.sub), maxLines = 1)
            }
        }
    }
}
