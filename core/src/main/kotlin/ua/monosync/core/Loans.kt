package ua.monosync.core

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

@Serializable
data class LoanMark(val day: Long, val sum: Long)

/** A credit or a purchase in parts. Days are epoch days, sums are in minor units. */
@Serializable
data class Loan(
    val id: String,
    val name: String,
    val currency: Int,
    /** Price or borrowed sum. */
    val sum: Long,
    val payment: Long,
    val count: Int,
    /** Day of the first payment. */
    val first: Long,
    val parts: Boolean = true,
    /** Payments made before the ones seen in operations. */
    val before: Int = 0,
    /** When [before] was typed: operations up to this day are already in it. */
    val since: Long = 0,
    /** Keys of operations that pay it, see [SubscriptionDetector.key]. */
    val match: Set<String> = emptySet(),
    /** Payments noted by hand. */
    val marks: List<LoanMark> = emptyList(),
    /** Past payments read from a bank's screen, only to be shown. */
    val history: List<LoanMark> = emptyList(),
    val color: String? = null,
    /** Deleted ones stay so that they do not come back from another device. */
    val gone: Boolean = false,
)

class LoanOp(val day: Long, val title: String, val amount: Long, val currency: Int) { val key by lazy { SubscriptionDetector.key(title) } }

class LoanPay(val day: LocalDate, val sum: Long, val paid: Boolean)

class LoanState(val loan: Loan, val ops: List<LoanOp>, today: LocalDate) {
    val cur = Currency.byIso(loan.currency) ?: Currency.UAH
    val total = Loans.total(loan)
    /** A payment noted by hand gives way to the operation that came later. */
    private val marked = loan.marks.toMutableList().also { left ->
        ops.forEach { op -> left.firstOrNull { abs(it.day - op.day) <= 7 && abs(it.sum - op.amount) <= maxOf(op.amount / 20, 100) }?.let(left::remove) }
    }.sumOf { it.sum }
    val paid = (loan.before * loan.payment + ops.sumOf { it.amount } + marked).coerceAtMost(total)
    val left = total - paid
    val done = left <= loan.payment / 50
    val paidCount = if (done) loan.count else ((paid + loan.payment / 20) / loan.payment.coerceAtLeast(1)).toInt().coerceIn(0, loan.count - 1)
    val overpay = (total - loan.sum).coerceAtLeast(0)
    val next: LocalDate? = if (done) null else day(paidCount)
    val last: LocalDate = day(loan.count - 1)
    val late = next != null && next < today
    val nextSum = minOf(loan.payment, left)

    private fun day(i: Int) = LocalDate.ofEpochDay(loan.first).plusMonths(i.toLong())

    /** All payments in order: real dates and sums where they are known, planned ones elsewhere. */
    val schedule: List<LoanPay> by lazy {
        val known = (loan.history + loan.marks + ops.map { LoanMark(it.day, it.amount) }).sortedBy { it.day }
            .fold(emptyList<LoanMark>()) { a, m -> if (a.any { abs(it.day - m.day) <= 7 && abs(it.sum - m.sum) <= maxOf(m.sum / 20, 100) }) a else a + m }
        List(loan.count) { i ->
            val plan = if (i == loan.count - 1) (total - loan.payment * i).takeIf { it > 0 } ?: loan.payment else loan.payment
            val real = if (i < paidCount) known.getOrNull(known.size - paidCount + i) else null
            LoanPay(real?.let { LocalDate.ofEpochDay(it.day) } ?: day(i), real?.sum ?: plan, i < paidCount)
        }
    }

    /** What is still to be paid until the end of [month], late payments included. */
    fun due(month: YearMonth): Long {
        if (done) return 0
        val n = (paidCount until loan.count).count { day(it) <= month.atEndOfMonth() }
        return minOf(n * loan.payment - (paid - paidCount * loan.payment).coerceAtLeast(0), left).coerceAtLeast(0)
    }
}

/** Payments that look like a credit nobody has added yet. */
class LoanHint(val key: String, val title: String, val payment: Long, val currency: Int, val seen: Int, val first: Long, val last: Long, val parts: Boolean)

object Loans {
    private val partWords = Regex("частинами|розстрочк|рассрочк|installment|pay ?parts|по частям", RegexOption.IGNORE_CASE)
    private val creditWords = Regex("(погашен|повернен|платіж|оплата|сплата|внесок|payment|repay)\\p{L}* .{0,20}(кредит|заборгован|loan|credit|іпотек|позик)|іпотек|автокредит", RegexOption.IGNORE_CASE)

    fun looksLike(title: String) = partWords.containsMatchIn(title) || creditWords.containsMatchIn(title)

    fun total(l: Loan): Long = (l.payment * l.count).let { t -> if (abs(t - l.sum) <= l.count * 100L) l.sum else t }

    /** The user's own number of payments wins over the counted one; null goes back to counting. */
    fun withPaid(l: Loan, paid: Int?, today: LocalDate): Loan =
        if (paid == null) l.copy(before = 0, since = 0) else l.copy(before = paid.coerceIn(0, l.count), since = today.toEpochDay(), marks = emptyList())

    /** Equal monthly payment for a yearly [rate] in percent. */
    fun annuity(sum: Long, count: Int, rate: Double): Long {
        if (count <= 0) return 0
        val r = rate / 1200
        return if (r <= 0) ceil(sum, count) else (sum * r / (1 - (1 + r).pow(-count))).roundToLong()
    }

    /** Payment when a fee of [fee] percent of the whole sum is added every month. */
    fun withFee(sum: Long, count: Int, fee: Double): Long = if (count <= 0) 0 else ceil(sum, count) + (sum * fee / 100).roundToLong()

    private fun ceil(sum: Long, count: Int) = (sum + count - 1) / count

    fun all(loans: Collection<Loan>, ops: List<LoanOp>, today: LocalDate): List<LoanState> {
        val live = loans.filter { !it.gone }
        val mine = live.associate { it.id to ArrayList<LoanOp>() }
        ops.sortedBy { it.day }.forEach { op ->
            live.filter { l -> op.currency == l.currency && op.key in l.match && op.day >= l.first - 20 && (l.since == 0L || op.day > l.since) && fits(l, op) && mine.getValue(l.id).sumOf { it.amount } + l.before * l.payment < total(l) - l.payment / 50 }
                .minWithOrNull(compareBy({ l -> mine.getValue(l.id).any { op.day - it.day < 20 } }, { abs(it.payment - op.amount) }))
                ?.let { mine.getValue(it.id) += op }
        }
        return live.map { LoanState(it, mine.getValue(it.id), today) }.sortedWith(compareBy({ it.done }, { it.next ?: it.last }))
    }

    private fun fits(l: Loan, op: LoanOp) = abs(op.amount - l.payment) <= maxOf(l.payment / 20, 100) || looksLike(op.title)

    fun hints(loans: Collection<Loan>, ops: List<LoanOp>, today: LocalDate): List<LoanHint> {
        val known = loans.flatMapTo(HashSet()) { it.match }
        val now = today.toEpochDay()
        return ops.filter { it.amount > 0 && looksLike(it.title) && it.key !in known }.groupBy { it.key to it.currency }
            .mapNotNull { (k, l) ->
                val list = l.sortedBy { it.day }
                val last = list.last()
                if (now - last.day > 45) null else LoanHint(k.first, last.title, last.amount, k.second, list.size, list.first().day, last.day, partWords.containsMatchIn(last.title))
            }.sortedByDescending { it.last }
    }

    /** A credit that was taken for a subscription: starts with the first similar payment. */
    fun ofSub(name: String, keys: Set<String>, amount: Long, currency: Int, next: Long, ops: List<LoanOp>): Loan {
        val own = ops.filter { it.currency == currency && it.key in keys && abs(it.amount - amount) <= maxOf(amount / 20, 100) }
        return Loan("loan:" + java.util.UUID.randomUUID(), name.take(40), currency, 0, amount, 0, own.minOfOrNull { it.day } ?: next, own.isEmpty() || own.none { creditWords.containsMatchIn(it.title) }, match = keys.filterTo(HashSet()) { it.isNotEmpty() })
    }

    fun skip(h: LoanHint) = Loan("skip:" + h.key, h.title, h.currency, 0, 0, 0, 0, match = setOf(h.key), gone = true)
}
