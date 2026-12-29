package ua.monosync.core

import ua.monosync.core.ai.AiTx
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

class WeekCat(val name: String?, val sum: Long, val before: Long)

/** One week from Monday next to the weeks before it. */
class Week(val from: LocalDate, val currency: Currency, txs: List<AiTx>, zone: ZoneId) {
    val to: LocalDate = from.plusDays(6)
    private val out = txs.filter { it.isOut && it.currency == currency }.groupBy { it.day(zone).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
    val ops = out[from].orEmpty().sortedBy { it.amount }
    val days = List(7) { i -> ops.filter { it.day(zone) == from.plusDays(i.toLong()) }.sumOf { -it.amount } }
    val spent = days.sum()
    val before = out[from.minusWeeks(1)].orEmpty().sumOf { -it.amount }
    private val past = (1L..4L).mapNotNull { out[from.minusWeeks(it)] }
    /** An average week of the month before, 0 without one. */
    val usual = if (past.size < 2) 0 else past.sumOf { l -> l.sumOf { -it.amount } } / past.size
    val income = txs.filter { it.isIn && it.currency == currency && it.day(zone) in from..to }.sumOf { it.amount }
    val change: Int? = usual.takeIf { it > 0 }?.let { ((spent - it) * 100 / it).toInt() }
    val cats: List<WeekCat>
    /** Categories well above their usual week. */
    val grown: List<WeekCat>
    val biggest = ops.firstOrNull()
    val isEmpty get() = ops.isEmpty() && income == 0L

    init {
        fun by(l: List<AiTx>) = l.flatMap { it.parts.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.sum() }
        val was = by(past.flatten()).mapValues { it.value / past.size.coerceAtLeast(1) }
        cats = by(ops).map { (n, v) -> WeekCat(n, v, was[n] ?: 0) }.filter { it.sum > 0 }.sortedByDescending { it.sum }
        grown = if (past.size < 2) emptyList() else cats.filter { it.sum > it.before * 14 / 10 && it.sum - it.before > spent / 12 }.sortedByDescending { it.sum - it.before }.take(3)
    }

    companion object {
        const val HOUR = 18

        fun question(from: LocalDate, english: Boolean) = "Sum up my week from $from to ${from.plusDays(6)} and compare it with the weeks before: where the money went, what grew and why, and one or two concrete ways to save next week. " +
            "Warm and to the point, plain text without formatting, tables or lists, 3 to 5 short sentences, at most 500 characters, in ${if (english) "English" else "Ukrainian"}."

        /** Sunday evening, when the week is worth looking at. */
        fun evening(now: LocalDateTime) = now.dayOfWeek == DayOfWeek.SUNDAY && now.hour >= HOUR

        /** The week that ends this Sunday or ended on the last one. */
        fun start(today: LocalDate): LocalDate = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)).minusDays(6)

        fun of(from: LocalDate, txs: List<AiTx>, zone: ZoneId = ZoneId.systemDefault(), main: Currency? = null): List<Week> {
            val near = txs.filter { val d = it.day(zone); d >= from.minusWeeks(4) && d <= from.plusDays(6) }
            return near.filter { it.day(zone) >= from && !it.transfer }.groupBy { it.currency }.entries.sortedWith(compareBy({ it.key != main }, { -it.value.size }, { it.key.ordinal }))
                .map { Week(from, it.key, near, zone) }.filter { !it.isEmpty }
        }
    }
}
