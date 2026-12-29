package ua.monosync.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import ua.monosync.core.ai.AiTx
import ua.monosync.core.ai.SortBook
import ua.monosync.core.sync.syncJson
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** A payment of [from]..[to] that comes around [days] of the month. */
@Serializable
data class PayPart(val from: Long, val to: Long, val days: Set<Int> = emptySet()) {
    /** Neighbouring days are one payday: 5, 6 and 7 mean "about the 6th". */
    internal fun windows(): List<IntRange> = days.sorted().fold(emptyList()) { l, d ->
        if (l.isNotEmpty() && l.last().last == d - 1) l.dropLast(1) + listOf(l.last().first..d) else l + listOf(d..d)
    }

    val dates: String get() = windows().joinToString(", ") { if (it.first == it.last) "${it.first}" else "${it.first}–${it.last}" }
    fun sums(c: Currency) = if (from == to) Money.formatShort(to, c) else Money.formatShort(from, c).substringBeforeLast(c.symbol).trim() + "–" + Money.formatShort(to, c)
}

enum class PaidBy { SHIFT, WEEK, DATES }

/** Pay for the work done: [sum] for an hour or for a day, [work] and [payday] are days of the week from 1. */
@Serializable
data class Rate(val sum: Long, val hourly: Boolean, val hoursFrom: Double = 8.0, val hoursTo: Double = 8.0, val work: Set<Int> = setOf(1, 2, 3, 4, 5), val paid: PaidBy = PaidBy.DATES, val payday: Int = 5) {
    val shift: PayPart get() = if (hourly) PayPart((sum * hoursFrom).toLong(), (sum * hoursTo).toLong()) else PayPart(sum, sum)
}

/** The salary as the user described it: once a month, with an [advance] or without, or by the [rate] for the work done. */
@Serializable
data class Salary(val cur: Int, val main: PayPart, val advance: PayPart? = null, val rate: Rate? = null) {
    val currency: Currency get() = Currency.byIso(cur) ?: Currency.UAH
    /** One line for the settings. */
    val brief: String get() = rate?.let { r -> Money.formatShort(r.sum, currency).let { if (r.hourly) "$it за годину" else "$it за день" } } ?: listOfNotNull(advance, main).joinToString(" + ") { "${it.sums(currency)} · ${it.dates}" }
    fun encode() = syncJson.encodeToString(this)

    /** What can come in one payment. Work differs from week to week, so the sums of a rate are loose. */
    private val parts: List<PayPart> = if (rate == null) listOfNotNull(advance, main) else {
        val s = rate.shift
        val low = s.from * 8 / 10
        val high = s.to * 12 / 10
        val week = rate.work.size.coerceAtLeast(1)
        listOf(when (rate.paid) {
            PaidBy.SHIFT -> PayPart(low, high)
            PaidBy.WEEK -> PayPart(low, high * week)
            PaidBy.DATES -> main.windows().size.coerceAtLeast(1).let { n -> PayPart(low * week * 2 / n, high * week * 9 / 2 / n, main.days) }
        })
    }

    private val valid get() = Currency.byIso(cur) != null && parts.all { it.from in 1..it.to } && when {
        rate == null -> parts.all { it.days.isNotEmpty() }
        rate.paid == PaidBy.DATES -> main.days.isNotEmpty()
        else -> rate.payday in 1..7
    }

    /** One payday; [part] says what is waited for. */
    internal class Slot(val start: LocalDate, val end: LocalDate, val part: PayPart) {
        val id = start to part
        fun away(d: LocalDate) = if (d < start) ChronoUnit.DAYS.between(d, start) else if (d > end) ChronoUnit.DAYS.between(end, d) else 0
    }

    private val near get() = if (rate?.paid == PaidBy.WEEK) 2L else 4L

    private fun slots(from: LocalDate, to: LocalDate): List<Slot> {
        if (rate?.paid == PaidBy.WEEK) return generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }.filter { it.dayOfWeek.value == rate.payday }.map { Slot(it, it, parts[0]) }.toList()
        return generateSequence(YearMonth.from(from)) { it.plusMonths(1) }.takeWhile { it <= YearMonth.from(to) }.flatMap { m ->
            val last = m.lengthOfMonth()
            parts.flatMap { p -> p.windows().map { w -> Slot(m.atDay(minOf(w.first, last)), m.atDay(minOf(w.last, last)), p) } }
        }.toList()
    }

    /** The payday this day belongs to; with [sum] only one that such a sum fits. */
    internal fun slot(day: LocalDate, sum: Long? = null): Slot? {
        if (rate?.paid == PaidBy.SHIFT) return Slot(day, day, parts[0]).takeIf { sum == null || sum in it.part.from..it.part.to }
        return slots(day.minusDays(35), day.plusDays(35)).filter { it.away(day) <= near && (sum == null || sum in it.part.from..it.part.to) }.minByOrNull { it.away(day) }
    }

    /** The next payment after those that have come. A late one is waited for from day to day, if any has ever been noticed. Null when the money comes after every shift. */
    fun next(paid: Collection<AiTx>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault(), book: SortBook? = null): Payday? {
        if (rate?.paid == PaidBy.SHIFT) return null
        val done = paid.mapNotNullTo(HashSet()) { t -> (slot(t.day(zone), t.amount) ?: slot(t.day(zone)))?.id }
        val s = slots(today.minusDays(35), today.plusDays(65)).sortedBy { it.start }.first { it.id !in done && book?.payday(mark(it)) !in settled && it.end.plusDays(if (paid.isEmpty()) 0 else near) >= today }
        return Payday(maxOf(s.end, today.plusDays(1)), s.end < today, s.part.sums(currency), advance != null && s.part === parts[0])
    }

    private fun mark(s: Slot) = "${s.start}" + if (advance != null && s.part === parts[0]) "a" else ""

    /** A payday that has passed with no money like that; [paid] are the operations already taken for the salary. */
    fun missed(paid: Collection<AiTx>, book: SortBook, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): Missed? {
        val today = now.toLocalDate()
        val shift = rate?.paid == PaidBy.SHIFT
        val done = if (shift) paid.flatMapTo(HashSet()) { t -> t.day(zone).let { listOf(it, it.minusDays(1)) } }
        else paid.mapNotNullTo(HashSet<Any>()) { t -> (slot(t.day(zone), t.amount) ?: slot(t.day(zone)))?.id }
        val all = if (shift) (0L..2L).map { today.minusDays(it) }.filter { it.dayOfWeek.value in rate!!.work }.map { Slot(it, it, parts[0]) } else slots(today.minusDays(ASK_DAYS), today)
        // The money may still come during the day itself.
        val s = all.filter { it.end < today && it.end >= today.minusDays(ASK_DAYS) || it.end == today && now.hour >= 19 }.maxByOrNull { it.end } ?: return null
        if ((if (shift) s.start else s.id) in done) return null
        val said = book.payday(mark(s))
        if (said in settled || said?.toLongOrNull()?.let { today.toEpochDay() < it } == true) return null
        return Missed(mark(s), s.start, s.end, s.part, currency, advance != null && s.part === parts[0])
    }

    companion object {
        /** How long after a payday it is still asked about. */
        const val ASK_DAYS = 7L
        private val settled = setOf("yes", "no")

        /** Incomes that could be the missing salary, the most alike first. */
        fun like(m: Missed, txs: List<AiTx>, pays: Set<String>, book: SortBook, zone: ZoneId = ZoneId.systemDefault()): List<AiTx> =
            txs.filter { it.isIn && it.id !in pays && it.day(zone) >= m.start.minusDays(5) && book.paySaid(it.key) != false }
                .sortedWith(compareBy({ it.currency != m.currency }, { if (it.amount in m.part.from..m.part.to) 0 else minOf(kotlin.math.abs(it.amount - m.part.from), kotlin.math.abs(it.amount - m.part.to)) })).take(4)

        operator fun invoke(from: Long, to: Long, currency: Currency, days: Set<Int>) = Salary(currency.iso, PayPart(from, to, days))

        private val words = Regex("зарплат|заробітн|зарпл(?!\\p{L})|(?<!\\p{L})зп(?!\\p{L})|з/п|аванс|salary|payroll|(?<!\\p{L})wages?(?!\\p{L})|zarplat|zarobitn", RegexOption.IGNORE_CASE)

        fun parse(s: String?): Salary? = runCatching {
            if (s!!.startsWith("{")) syncJson.decodeFromString<Salary>(s) else {
                val (iso, from, to, days) = s.split(';')
                Salary(iso.toInt(), PayPart(from.toLong(), to.toLong(), days.split(',').map { it.toInt() }.filter { it in 1..31 }.toSet()))
            }
        }.getOrNull()?.takeIf { it.valid }

        fun named(q: String) = words.containsMatchIn(q)
        private fun named(t: AiTx) = listOfNotNull(t.description, t.comment, t.category).any(words::containsMatchIn)

        /** Ids of the operations that are the salary. The user's word is first, then the name, then the AI, then the sum and the day. */
        fun find(txs: List<AiTx>, s: Salary?, book: SortBook, zone: ZoneId = ZoneId.systemDefault()): Set<String> {
            if (s == null) return emptySet()
            val sure = HashSet<String>()
            val taken = HashSet<Any>()
            val maybe = ArrayList<Pair<AiTx, Slot>>()
            val least = s.parts.minOf { it.from } / 2
            txs.forEach { t ->
                if (!t.isIn || t.currency != s.currency) return@forEach
                val said = book.paySaid(t.key)
                if (said == false) return@forEach
                val slot = s.slot(t.day(zone), t.amount)
                if (said == true && t.amount >= least || named(t)) { sure += t.id; (slot ?: s.slot(t.day(zone)))?.let { taken += it.id } }
                else if (said == null && slot != null && book.payGuess(t.key) != "no") maybe += t to slot
            }
            // The sums of a rate are too loose to trust one payment from a stranger.
            val often = if (s.rate == null) emptySet() else maybe.groupingBy { it.first.key }.eachCount().filterValues { it > 1 }.keys
            maybe.filter { (t, slot) -> slot.id !in taken && (s.rate == null || t.key in often || book.payGuess(t.key) == "yes") }.groupBy { it.second.id }.values.forEach { l ->
                sure += l.sortedWith(compareBy({ book.payGuess(it.first.key) != "yes" }, { it.second.away(it.first.day(zone)) }, { -it.first.amount })).first().first.id
            }
            return sure
        }

        /** Payers that fit by the sum and the day, but nobody has told what they are. */
        fun doubts(txs: List<AiTx>, s: Salary?, book: SortBook, zone: ZoneId = ZoneId.systemDefault()): List<AiTx> = if (s == null) emptyList() else
            txs.filter { it.isIn && it.currency == s.currency && it.key.isNotEmpty() && book.paySaid(it.key) == null && book.payGuess(it.key) == null && !named(it) && s.slot(it.day(zone), it.amount) != null }
                .distinctBy { it.key }
    }
}

class Payday(val day: LocalDate, val late: Boolean, val sums: String, val advance: Boolean)

/** The salary that was waited for on [start]..[end] and has not been seen. */
class Missed(val id: String, val start: LocalDate, val end: LocalDate, val part: PayPart, val currency: Currency, val advance: Boolean) {
    val sums get() = part.sums(currency)
    /** What an operation made from the answer is called; the name makes it the salary. */
    val name get() = if (advance) "Аванс" else "Зарплата"
    /** When the money came: now, or on the payday if that was long ago. */
    fun time(now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): Long =
        (if (ChronoUnit.DAYS.between(end, now.toLocalDate()) <= 3) now else end.atTime(12, 0)).atZone(zone).toInstant().toEpochMilli()
}
