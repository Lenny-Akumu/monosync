package ua.monosync.core

import ua.monosync.core.ai.AiTx
import ua.monosync.core.ai.SortBook
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** One payment is [from]..[to] and comes around [days] of the month. */
data class Salary(val from: Long, val to: Long, val currency: Currency, val days: Set<Int>) {
    fun encode() = listOf(currency.iso, from, to, days.sorted().joinToString(",")).joinToString(";")

    /** Neighbouring days are one payday: 5, 6 and 7 mean "about the 6th". */
    private val windows: List<IntRange> = days.sorted().fold(emptyList()) { l, d ->
        if (l.isNotEmpty() && l.last().last == d - 1) l.dropLast(1) + listOf(l.last().first..d) else l + listOf(d..d)
    }

    val sums: String get() = if (from == to) Money.formatShort(to, currency) else Money.formatShort(from, currency).substringBeforeLast(currency.symbol).trim() + "–" + Money.formatShort(to, currency)
    val dates: String get() = windows.joinToString(", ") { if (it.first == it.last) "${it.first}" else "${it.first}–${it.last}" }

    private fun paydays(month: YearMonth) = windows.map { w ->
        val last = month.lengthOfMonth()
        month.atDay(minOf(w.first, last))..month.atDay(minOf(w.last, last))
    }

    private fun away(day: LocalDate, p: ClosedRange<LocalDate>) = when {
        day < p.start -> ChronoUnit.DAYS.between(day, p.start)
        day > p.endInclusive -> ChronoUnit.DAYS.between(p.endInclusive, day)
        else -> 0
    }

    /** The payday this day belongs to and how far it is from it. */
    internal fun slot(day: LocalDate): Pair<LocalDate, Long>? = YearMonth.from(day).let { m -> listOf(m.minusMonths(1), m, m.plusMonths(1)) }
        .flatMap(::paydays).map { it.start to away(day, it) }.filter { it.second <= NEAR }.minByOrNull { it.second }

    /** The next salary after those that have come on [paid] days. A late one is waited for from day to day, if any has ever been noticed. */
    fun next(paid: Collection<LocalDate>, today: LocalDate): Payday {
        val done = paid.mapNotNullTo(HashSet()) { slot(it)?.first }
        val month = YearMonth.from(today)
        val p = (-1L..2L).flatMap { paydays(month.plusMonths(it)) }.sortedBy { it.start }.first { it.start !in done && it.endInclusive.plusDays(if (paid.isEmpty()) 0 else NEAR) >= today }
        return Payday(maxOf(p.endInclusive, today.plusDays(1)), p.endInclusive < today)
    }

    companion object {
        /** Money comes earlier before a weekend and later when someone is slow. */
        private const val NEAR = 4L
        private val words = Regex("зарплат|заробітн|зарпл(?!\\p{L})|(?<!\\p{L})зп(?!\\p{L})|з/п|аванс|salary|payroll|(?<!\\p{L})wages?(?!\\p{L})|zarplat|zarobitn", RegexOption.IGNORE_CASE)

        fun parse(s: String?): Salary? = runCatching {
            val (iso, from, to, days) = s!!.split(';')
            Salary(from.toLong(), to.toLong(), Currency.byIso(iso.toInt())!!, days.split(',').map { it.toInt() }.filter { it in 1..31 }.toSet())
        }.getOrNull()?.takeIf { it.from in 1..it.to && it.days.isNotEmpty() }

        fun named(q: String) = words.containsMatchIn(q)
        private fun named(t: AiTx) = listOfNotNull(t.description, t.comment, t.category).any(words::containsMatchIn)

        /** Ids of the operations that are the salary. The user's word is first, then the name, then the AI, then the sum and the day. */
        fun find(txs: List<AiTx>, s: Salary?, book: SortBook, zone: ZoneId = ZoneId.systemDefault()): Set<String> {
            if (s == null) return emptySet()
            val sure = HashSet<String>()
            val taken = HashSet<LocalDate>()
            val maybe = ArrayList<Triple<AiTx, LocalDate, Long>>()
            txs.forEach { t ->
                if (!t.isIn || t.currency != s.currency) return@forEach
                val said = book.paySaid(t.key)
                if (said == false) return@forEach
                val slot = s.slot(t.day(zone))
                if (said == true && t.amount >= s.from / 2 || named(t)) { sure += t.id; slot?.let { taken += it.first } }
                else if (said == null && t.amount in s.from..s.to && slot != null && book.payGuess(t.key) != "no") maybe += Triple(t, slot.first, slot.second)
            }
            maybe.filter { it.second !in taken }.groupBy { it.second }.values.forEach { l ->
                sure += l.sortedWith(compareBy({ book.payGuess(it.first.key) != "yes" }, { it.third }, { -it.first.amount })).first().first.id
            }
            return sure
        }

        /** Payers that fit by the sum and the day, but nobody has told what they are. */
        fun doubts(txs: List<AiTx>, s: Salary?, book: SortBook, zone: ZoneId = ZoneId.systemDefault()): List<AiTx> = if (s == null) emptyList() else
            txs.filter { it.isIn && it.currency == s.currency && it.amount in s.from..s.to && it.key.isNotEmpty() && book.paySaid(it.key) == null && book.payGuess(it.key) == null && !named(it) && s.slot(it.day(zone)) != null }
                .distinctBy { it.key }
    }
}

class Payday(val day: LocalDate, val late: Boolean)
