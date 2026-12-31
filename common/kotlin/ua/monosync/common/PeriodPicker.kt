package ua.monosync.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** "12 травня", "травень 2025", "2025" or "12 трав. – 15 трав."; the year is told when it is not this one. */
fun periodName(a: LocalDate, b: LocalDate, locale: Locale): String {
    fun f(pattern: String, d: LocalDate) = DateTimeFormatter.ofPattern(pattern, locale).format(d)
    val now = LocalDate.now().year
    val months = a.dayOfMonth == 1 && b == YearMonth.from(b).atEndOfMonth()
    return when {
        a == b -> f(if (a.year == now) "d MMMM" else "d MMMM yyyy", a)
        months && a.monthValue == 1 && b.monthValue == 12 -> if (a.year == b.year) "${a.year}" else "${a.year} – ${b.year}"
        months && YearMonth.from(a) == YearMonth.from(b) -> f("LLLL yyyy", a)
        months -> f(if (a.year == b.year) "LLLL" else "LLLL yyyy", a) + " – " + f("LLLL yyyy", b)
        a.year == b.year && a.year == now -> f("d MMM", a) + " – " + f("d MMM", b)
        else -> f(if (a.year == b.year) "d MMM" else "d MMM yyyy", a) + " – " + f("d MMM yyyy", b)
    }
}

private enum class Span(val title: String) { DAYS("Дні"), MONTHS("Місяці"), YEARS("Роки") }

/** Days, months or years: the first tap picks one, the second stretches it to a period. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PeriodPicker(
    from: LocalDate?, to: LocalDate?, first: LocalDate, look: BoardLook, modifier: Modifier = Modifier, ahead: Boolean = false, done: String = "Показати", none: String = "Увесь час", title: @Composable () -> Unit,
    onClose: () -> Unit, onPick: (Pair<LocalDate, LocalDate>?) -> Unit,
) {
    val today = remember { LocalDate.now() }
    // Plans may lie ahead of today.
    val edge = if (ahead) today.plusYears(1) else today
    var a by remember { mutableStateOf(from) }
    var b by remember { mutableStateOf(to) }
    // The next tap ends the period.
    var open by remember { mutableStateOf(false) }
    var span by remember {
        mutableStateOf(
            if (from == null || to == null || from.dayOfMonth != 1 || to != YearMonth.from(to).atEndOfMonth()) Span.DAYS
            else if (from.monthValue == 1 && to.monthValue == 12) Span.YEARS else Span.MONTHS,
        )
    }
    var month by remember { mutableStateOf(YearMonth.from(to?.coerceAtMost(edge) ?: today)) }
    fun set(x: LocalDate, y: LocalDate) { a = x; b = y; open = false; month = YearMonth.from(y.coerceAtMost(edge)) }
    fun tap(x: LocalDate, y: LocalDate) {
        val s = a
        if (open && s != null) { a = minOf(s, x); b = maxOf(b ?: y, y); open = false } else { a = x; b = y; open = true }
    }
    fun has(x: LocalDate, y: LocalDate) = a != null && b != null && x >= a!! && y <= b!!

    @Composable fun step(icon: ImageVector, label: String, on: Boolean, go: () -> Unit) = Box(
        Modifier.size(38.dp).hint(look.tr(label)).alpha(if (on) 1f else 0.3f).clip(CircleShape).background(look.soft).clickable(on, look.tr(label), Role.Button, go).semantics { contentDescription = look.tr(label) },
        Alignment.Center,
    ) { Mark(icon, look.ink, 22.dp) }
    @Composable fun cell(text: String, on: Boolean, dim: Boolean, m: Modifier, go: () -> Unit) = Box(
        m.height(40.dp).clip(CircleShape).background(if (on) look.accent else look.soft).clickable(role = Role.Button, onClick = go).semantics { selected = on }.alpha(if (dim && !on) 0.4f else 1f),
        Alignment.Center,
    ) { look.say(text, 14, if (on) look.onAccent else look.ink, FontWeight.SemiBold) }
    @Composable fun head(text: String, back: Boolean, on: Boolean, shift: (Long) -> Unit, whole: () -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        step(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Назад", back) { shift(-1) }
        Box(Modifier.weight(1f), Alignment.Center) {
            Box(Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = whole).padding(horizontal = 14.dp, vertical = 8.dp)) { look.say(text, 16, weight = FontWeight.Bold) }
        }
        step(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Далі", on) { shift(1) }
    }

    val old = minOf(first, today)
    Column(modifier) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            title()
            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val ym = YearMonth.from(today)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "Сьогодні" to (today to today), "Вчора" to (today.minusDays(1) to today.minusDays(1)), "Цей тиждень" to (monday to monday.plusDays(6)),
                    "Цей місяць" to (ym.atDay(1) to ym.atEndOfMonth()), "Минулий місяць" to ym.minusMonths(1).let { it.atDay(1) to it.atEndOfMonth() },
                    "Цей рік" to (LocalDate.of(today.year, 1, 1) to LocalDate.of(today.year, 12, 31)),
                ).forEach { (n, p) -> look.button(n, a == p.first && b == p.second) { set(p.first, p.second) } }
            }
            Row(Modifier.fillMaxWidth().clip(CircleShape).background(look.soft).padding(4.dp)) {
                Span.entries.forEach { s ->
                    Box(
                        Modifier.weight(1f).height(38.dp).clip(CircleShape).background(if (s == span) look.accent else look.accent.copy(alpha = 0f)).clickable(role = Role.Tab) { span = s; open = false }.semantics { selected = s == span },
                        Alignment.Center,
                    ) { look.say(s.title, 14, if (s == span) look.onAccent else look.ink, FontWeight.SemiBold) }
                }
            }
            when (span) {
                Span.DAYS -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    head(DateTimeFormatter.ofPattern("LLLL yyyy", look.locale).format(month).replaceFirstChar { it.uppercase() }, month > YearMonth.from(old), month < YearMonth.from(edge), { month = month.plusMonths(it) }) { set(month.atDay(1), month.atEndOfMonth()) }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DayOfWeek.entries.forEach { d -> Box(Modifier.weight(1f), Alignment.Center) { look.say(d.getDisplayName(TextStyle.SHORT_STANDALONE, look.locale), 12, look.sub) } }
                    }
                    val skip = month.atDay(1).dayOfWeek.value - 1
                    (List(skip) { 0 } + (1..month.lengthOfMonth())).chunked(7).forEach { week ->
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            week.forEach { n -> if (n == 0) Spacer(Modifier.weight(1f)) else month.atDay(n).let { d -> cell("$n", has(d, d), d > edge, Modifier.weight(1f)) { tap(d, d) } } }
                            repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                Span.MONTHS -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    head("${month.year}", month.year > old.year, month.year < edge.year, { month = month.plusYears(it).coerceAtMost(YearMonth.from(edge)) }) { set(LocalDate.of(month.year, 1, 1), LocalDate.of(month.year, 12, 31)) }
                    (1..12).chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { n ->
                                val m = YearMonth.of(month.year, n)
                                val name = m.month.getDisplayName(TextStyle.FULL_STANDALONE, look.locale).replaceFirstChar { it.uppercase() }
                                cell(name, has(m.atDay(1), m.atEndOfMonth()), m > YearMonth.from(edge), Modifier.weight(1f)) { tap(m.atDay(1), m.atEndOfMonth()) }
                            }
                        }
                    }
                }
                Span.YEARS -> (old.year..edge.year).reversed().chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { y -> LocalDate.of(y, 1, 1).let { x -> LocalDate.of(y, 12, 31).let { z -> cell("$y", has(x, z), false, Modifier.weight(1f)) { tap(x, z) } } } }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(look.soft).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                look.say(if (a == null) none else periodName(a!!, b!!, look.locale).replaceFirstChar { it.uppercase() }, 16, weight = FontWeight.Bold)
                look.say(if (open) "Натисни ще раз, щоб вибрати кінець періоду" else "Натисни на початок і кінець періоду", 13, look.sub, lines = 2)
            }
        }
        FlowRow(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            look.button(done, a != null) { a?.let { x -> onPick(x to b!!) } ?: onPick(null) }
            if (from != null) look.button(none, false) { onPick(null) }
            look.button("Скасувати", false, onClick = onClose)
        }
    }
}
