package ua.monosync.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

class LoanShotPay(val day: LocalDate, val sum: Long?, val paid: Boolean)

/** What a bank's screen says about a credit; null is what it does not show. */
class LoanShot(
    val name: String? = null, val parts: Boolean? = null, val currency: Currency? = null, val price: Long? = null, val payment: Long? = null, val count: Int? = null,
    val paid: Int? = null, val left: Long? = null, val first: LocalDate? = null, val next: LocalDate? = null, val pays: List<LoanShotPay> = emptyList(),
) {
    val known get() = (payment != null || pays.isNotEmpty()) && (count != null || paid != null || left != null || pays.size > 1 || next != null)

    /** Undoes what small models mix up: the two dates, and a payment given as the price. */
    fun tidy(today: LocalDate): LoanShot {
        val swap = first != null && next != null && next < first
        val a = if (swap) next else first
        val b = (if (swap) first else next)?.takeIf { it <= today.plusDays(100) }
        val pay = payment ?: pays.firstNotNullOfOrNull { it.sum }
        val many = (count ?: pays.size) > 1
        return LoanShot(name, parts, currency, price?.takeIf { !many || pay == null || it > pay }, payment, count, paid, left, a, b, pays)
    }

    /** Puts the facts over [l] and leaves the rest as it was. */
    fun over(l: Loan, today: LocalDate): Loan {
        val list = pays.sortedBy { it.day }
        val sums = list.mapNotNull { it.sum }
        val pay = payment ?: sums.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: if (price != null && count != null) (price + count - 1) / count else l.payment
        val whole = list.size > 1 && list.any { it.paid } && list.any { !it.paid }
        val n = count ?: l.count.takeIf { it >= list.size && it > 0 } ?: list.size.takeIf { whole } ?: price?.takeIf { pay > 0 }?.let { (it.toDouble() / pay).roundToInt() } ?: 0
        val gone = (l.history + list.filter { it.paid }.map { LoanMark(it.day.toEpochDay(), it.sum ?: pay) }).sortedBy { it.day }
            .fold(emptyList<LoanMark>()) { a, m -> if (a.any { abs(it.day - m.day) <= 5 && abs(it.sum - m.sum) <= pay / 20 }) a else a + m }
        val seen = list.count { it.paid }
        val done = paid?.takeIf { it > 0 }?.let { maxOf(it, seen) }
            ?: left?.takeIf { pay > 0 && n > 0 && it in 1..pay * n }?.let { n - ((it + pay / 20) / pay.toDouble()).let { v -> kotlin.math.ceil(v - 0.1).toInt() } }
            ?: next?.let { x -> first?.let { ChronoUnit.MONTHS.between(it.withDayOfMonth(1), x.withDayOfMonth(1)).toInt() } }
            ?: gone.size.takeIf { seen > 0 }
            ?: paid
        val start = first ?: next?.takeIf { done != null }?.minusMonths(done!!.toLong()) ?: list.firstOrNull()?.day?.takeIf { l.payment == 0L || done == null || seen >= done }
        val r = l.copy(
            name = name?.take(40) ?: l.name, parts = parts ?: l.parts, currency = currency?.iso ?: l.currency, payment = pay, count = n,
            sum = price ?: l.sum.takeIf { it > 0 } ?: pay * n, first = start?.toEpochDay() ?: l.first,
        )
        return if (done == null) r.copy(history = gone) else Loans.withPaid(r, done, today).copy(history = gone)
    }
}

/** Dates the way banks print them: 03.01.2027, 2027-01-03, 3 січня 2027, 5 груд. */
object ShotDate {
    private val months = listOf(
        listOf("січ", "янв", "jan"), listOf("лют", "фев", "feb"), listOf("бер", "мар", "mar"), listOf("кві", "апр", "apr"), listOf("тра", "май", "мая", "may"), listOf("чер", "июн", "jun"),
        listOf("лип", "июл", "jul"), listOf("сер", "авг", "aug"), listOf("вер", "сен", "sep"), listOf("жов", "окт", "oct"), listOf("лис", "ноя", "nov"), listOf("гру", "дек", "dec"),
    )
    private val iso = Regex("""(\d{4})-(\d{1,2})-(\d{1,2})""")
    private val dots = Regex("""(\d{1,2})[./](\d{1,2})(?:[./](\d{4}|\d{2}))?""")
    private val words = Regex("""(\d{1,2})\s+(\p{L}{3,})\.?,?(?:\s+(\d{4}))?""")
    private val wordFirst = Regex("""(\p{L}{3,})\.?\s+(\d{1,2})(?:,?\s+(\d{4}))?""")

    /** Without a year a [past] date is the last such day, another one is the nearest to come. */
    fun parse(s: String, today: LocalDate, past: Boolean): LocalDate? {
        iso.find(s)?.destructured?.let { (y, m, d) -> return of(y, m.toInt(), d, today, past) }
        dots.find(s)?.destructured?.let { (d, m, y) -> return of(y, m.toInt(), d, today, past) }
        words.find(s)?.destructured?.let { (d, w, y) -> month(w)?.let { return of(y, it, d, today, past) } }
        wordFirst.find(s)?.destructured?.let { (w, d, y) -> month(w)?.let { return of(y, it, d, today, past) } }
        return null
    }

    private fun month(w: String) = months.indexOfFirst { l -> l.any { w.lowercase().startsWith(it) } }.takeIf { it >= 0 }?.plus(1)

    private fun of(y: String, m: Int, d: String, today: LocalDate, past: Boolean): LocalDate? {
        fun at(year: Int) = runCatching { LocalDate.of(year, m, d.toInt()) }.getOrNull()
        if (y.isNotEmpty()) return at(y.toInt().let { if (it < 100) 2000 + it else it })
        val all = (-1..1).mapNotNull { at(today.year + it) }
        return if (past) all.lastOrNull { it <= today } else all.firstOrNull { it >= today.minusDays(35) }
    }
}
