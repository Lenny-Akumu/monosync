package ua.monosync.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import ua.monosync.core.ai.AiTx
import kotlin.math.abs

/** A part of a bill somebody else owes. [got] is what already came to a card, [done] was marked by hand. */
@Serializable
data class Share(val name: String, val sum: Long, val got: Long = 0, val done: Boolean = false) {
    val left get() = if (done) 0 else (sum - got).coerceAtLeast(0)
}

/** The purchase an income pays back; [who] is set when it is a debt and not a refund from the shop. */
@Serializable
data class Back(val time: Long, val sum: Long, val title: String, val who: String? = null)

/** What an operation has besides the bank's data. */
@Serializable
data class Extra(
    val marks: List<String> = emptyList(),
    /** Marks of a period the user took away from this operation. */
    val off: List<String> = emptyList(),
    val shares: List<Share> = emptyList(),
    /** Refunded by the shop. */
    val refund: Long = 0,
    val back: Back? = null,
    /** The user said it pays nothing back. */
    val alone: Boolean = false,
    /** The user said it is not a copy of another operation. */
    val real: Boolean = false,
    /** Deleted as a copy: the bank's row belongs to the other one. */
    val twin: Boolean = false,
) {
    val isEmpty get() = this == NONE

    /** The part of the sum that is not the user's own money. */
    fun aside(amount: Long): Long = when {
        amount < 0 -> (shares.sumOf { it.sum } + refund).coerceIn(0, -amount)
        back != null -> amount
        else -> 0
    }

    /** The marks the user has chosen; the ones taken away do not come back with their period. */
    fun marked(now: List<String>) = copy(marks = now, off = (off + (marks - now.toSet()) - now.toSet()).distinct())

    fun toJson(): String? = if (isEmpty) null else json.encodeToString(this)

    companion object {
        val NONE = Extra()
        private val json = Json { ignoreUnknownKeys = true }
        fun of(s: String?): Extra = if (s.isNullOrEmpty()) NONE else runCatching { json.decodeFromString<Extra>(s) }.getOrDefault(NONE)

        /** Takes [aside] out of the parts of a purchase, evenly. */
        fun <K> net(parts: Map<K, Long>, aside: Long): Map<K, Long> {
            val total = parts.values.sum()
            if (aside <= 0 || total <= 0) return parts
            val left = (total - aside).coerceAtLeast(0)
            val cut = parts.mapValues { it.value * left / total }
            val rest = left - cut.values.sum()
            val top = cut.maxByOrNull { it.value }?.key
            return cut.mapValues { (k, v) -> if (k == top) v + rest else v }
        }

        /** Equal parts for [names] and the user; the odd kopecks stay with the user. */
        fun evenly(amount: Long, names: List<String>): List<Share> = names.map { Share(it, abs(amount) / (names.size + 1)) }
    }
}

/** Days when a mark is put on every new expense. */
data class MarkDays(val from: LocalDate, val to: LocalDate) {
    override fun toString() = "$from:$to"
    companion object {
        fun of(s: String?): MarkDays? = runCatching { MarkDays(LocalDate.parse(s!!.substringBefore(':')), LocalDate.parse(s.substringAfter(':'))) }.getOrNull()
    }
}

/** One mark with all its expenses. [days] is the period that puts it on by itself. */
class MarkSum(val name: String, val days: MarkDays?, val ops: List<AiTx>) {
    val sums = ops.groupBy { it.currency }.map { (c, l) -> c to l.sumOf { it.cost } }.sortedByDescending { it.second }
    val cats = ops.groupBy { it.currency }.flatMap { (c, l) -> l.flatMap { it.parts.entries }.groupBy({ it.key }, { it.value }).map { (k, v) -> Triple(k, c, v.sum()) } }
        .filter { it.third > 0 }.sortedByDescending { it.third }
    fun on(today: LocalDate) = days != null && today in days.from..days.to

    companion object {
        /** Kept in place of a period for a mark that has none. */
        const val PLAIN = "-"

        fun names(txs: List<AiTx>, days: Map<String, String>) = (days.keys + txs.flatMap { it.marks }).distinct()

        fun all(txs: List<AiTx>, days: Map<String, String>): List<MarkSum> {
            val by = HashMap<String, MutableList<AiTx>>()
            txs.forEach { t -> if (t.isOut) t.marks.forEach { by.getOrPut(it) { ArrayList() } += t } }
            return (days.keys + by.keys).map { n -> MarkSum(n, MarkDays.of(days[n]), by[n].orEmpty().sortedByDescending { it.time }) }
                .sortedWith(compareByDescending<MarkSum> { it.days != null && it.days.to >= LocalDate.now() }.thenByDescending { it.ops.firstOrNull()?.time ?: Long.MAX_VALUE })
        }
    }
}

/** A debt written down by hand, without a purchase. */
@Serializable
data class Owed(val who: String, val sum: Long, val currency: Int, val time: Long, val note: String = "", val got: Long = 0, val done: Boolean = false) {
    val cur get() = Currency.byIso(currency) ?: Currency.UAH
    private val share get() = Share(who, sum, got, done)
    fun toJson() = json.encodeToString(this)
    fun row(id: String) = ExtraRow(id, time, -sum, currency, note.ifBlank { who }, null, false, Extra(shares = listOf(share)))
    fun tx(id: String) = AiTx(time, -sum, cur, note, null, null, null, id = id, extra = Extra(shares = listOf(share)))

    companion object {
        const val KEY = "debt:"
        private val json = Json { ignoreUnknownKeys = true }
        fun isId(id: String) = id.startsWith(KEY)
        fun newId() = KEY + java.util.UUID.randomUUID().toString().take(8)
        fun of(s: String?): Owed? = s?.takeIf { it.isNotEmpty() }?.let { runCatching { json.decodeFromString<Owed>(it) }.getOrNull() }
        fun all(m: Map<String, String>): Map<String, Owed> = m.mapNotNull { (k, v) -> of(v)?.let { k to it } }.toMap()
        fun rows(m: Map<String, String>) = all(m).map { (k, d) -> d.row(k) }
        /** [m] with what [Extras.settle] has counted; a debt changed meanwhile stays. */
        fun settled(m: Map<String, String>, was: Map<String, String>, got: Map<String, Extra>): Map<String, String> =
            m.mapValues { (k, v) -> got[k]?.takeIf { was[k] == v }?.shares?.firstOrNull()?.let { s -> of(v)?.copy(got = s.got)?.toJson() } ?: v }
    }
}

/** Everything one person owes; closed parts are kept at the end. */
class Debt(val who: String, val rows: List<Pair<AiTx, Share>>) {
    val left = rows.groupBy { it.first.currency }.map { (c, l) -> c to l.sumOf { it.second.left } }.filter { it.second > 0 }.sortedByDescending { it.second }
    val open get() = left.isNotEmpty()

    companion object {
        fun all(txs: List<AiTx>, loose: Map<String, String> = emptyMap()): List<Debt> = (txs + Owed.all(loose).map { (k, d) -> d.tx(k) }).filter { it.isOut }.flatMap { t -> t.extra.shares.map { t to it } }.groupBy { it.second.name.trim().lowercase() }
            .map { (_, l) -> Debt(l.first().second.name.trim(), l.sortedWith(compareBy({ it.second.left == 0L }, { -it.first.time }))) }
            .sortedWith(compareBy({ !it.open }, { -(it.rows.firstOrNull()?.first?.time ?: 0) }))
    }
}

class ExtraRow(val id: String, val time: Long, val amount: Long, val currency: Int, val title: String, val mcc: Int?, val transfer: Boolean, val extra: Extra)

/** Links refunds and repaid debts to their purchases and puts the marks of a period. */
object Extras {
    private const val DAY = 24 * 3600_000L
    private val moneyMcc = setOf(0, 4829, 6010, 6011, 6012, 6050, 6051, 6538, 6540)
    private val undo = Regex("^(скасування|повернення|відшкодування|сторно|refund|reversal)\\S*[\\s.:«\"]*", RegexOption.IGNORE_CASE)

    private fun low(s: String) = s.lowercase().filter(Char::isLetterOrDigit)
    private fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}]+")).filter { it.length >= 3 }
    /** "Іван" is "Іван П.", but "Саша" is not "Олександр". */
    fun sameName(a: String, b: String): Boolean = words(a).let { x -> x.isNotEmpty() && words(b).let { y -> x.any { it in y } } }

    /** The purchase of a link; the statement may have moved its time. */
    fun find(rows: List<ExtraRow>, b: Back, currency: Int): ExtraRow? = rows.filter { it.amount == b.sum && it.currency == currency && !it.transfer }
        .filter { abs(it.time - b.time) <= 3600_000L || (abs(it.time - b.time) <= DAY && low(it.title) == low(b.title)) }.minByOrNull { abs(it.time - b.time) }

    /** What [income] may pay back: open debts, then purchases with the same name, then the latest ones. */
    fun choices(rows: List<ExtraRow>, income: ExtraRow, find: String = "", max: Int = 30): List<Back> {
        val out = rows.filter { it.amount < 0 && !it.transfer && it.currency == income.currency && it.time <= income.time + DAY }.sortedByDescending { it.time }
        val q = find.trim().lowercase()
        val owed = out.flatMap { p -> p.extra.shares.filter { it.left > 0 }.map { Back(p.time, p.amount, p.title, it.name) } }.sortedByDescending { sameName(it.who!!, income.title) }
        val name = low(income.title.replace(undo, ""))
        val shops = out.sortedByDescending { low(it.title).let { t -> t.isNotEmpty() && t == name } }.filter { !Owed.isId(it.id) }.map { Back(it.time, it.amount, it.title) }
        return (owed + shops).filter { q.isEmpty() || q in it.title.lowercase() || q in it.who.orEmpty().lowercase() }.take(max)
    }

    /** Only the operations that change, by id. */
    fun settle(all: List<ExtraRow>, marks: Map<String, MarkDays> = emptyMap(), zone: ZoneId = ZoneId.systemDefault()): Map<String, Extra> {
        val rows = all.sortedBy { it.time }
        val extra = rows.associateTo(HashMap()) { it.id to it.extra }
        val out = rows.filter { it.amount < 0 && !it.transfer }
        val refund = HashMap<String, Long>(); val got = HashMap<Pair<String, String>, Long>()

        fun take(inc: ExtraRow, b: Back, p: ExtraRow) {
            if (b.who == null) refund.merge(p.id, inc.amount, Long::plus) else got.merge(p.id to b.who, inc.amount, Long::plus)
            val now = b.copy(time = p.time, title = p.title)
            if (extra.getValue(inc.id).back != now) extra[inc.id] = extra.getValue(inc.id).copy(back = now)
        }

        val incomes = rows.filter { it.amount > 0 && !it.transfer }
        val byKey = out.filter { !Owed.isId(it.id) }.groupBy { low(it.title) to it.currency }
        val split = out.filter { it.extra.shares.isNotEmpty() }
        for (i in incomes) i.extra.back?.let { b ->
            val p = find(out, b, i.currency)
            if (p == null) extra[i.id] = i.extra.copy(back = null) else take(i, b, p)
        }
        fun left(p: ExtraRow, s: Share) = if (s.done) 0 else s.sum - (got[p.id to s.name] ?: 0)
        for (i in incomes) {
            if (i.extra.alone || extra.getValue(i.id).back != null) continue
            val person = i.mcc == null || i.mcc in moneyMcc
            if (person && split.isNotEmpty()) {
                val open = split.filter { it.currency == i.currency && it.time < i.time && (i.time - it.time <= 180 * DAY || Owed.isId(it.id)) }
                    .flatMap { p -> p.extra.shares.filter { left(p, it) > 0 }.map { p to it } }
                val hit = open.firstOrNull { (p, s) -> sameName(s.name, i.title) && i.amount <= left(p, s) + left(p, s) / 50 }
                    ?: open.singleOrNull { (p, s) -> i.amount == left(p, s) && i.time - p.time <= 60 * DAY }
                if (hit != null) { take(i, Back(hit.first.time, hit.first.amount, hit.first.title, hit.second.name), hit.first); continue }
            }
            val bare = i.title.replace(undo, "").trim(' ', '»', '"')
            val said = bare.length < i.title.trim().length
            byKey[low(bare) to i.currency].orEmpty()
                .filter { p -> p.time < i.time && i.time - p.time <= 180 * DAY && i.amount <= -p.amount - (refund[p.id] ?: 0) }
                .filter { p -> said || ((i.mcc ?: p.mcc).let { it != null && it !in moneyMcc } && p.mcc !in moneyMcc) }
                .let { l -> l.lastOrNull { -it.amount == i.amount } ?: l.lastOrNull() }
                ?.let { p -> take(i, Back(p.time, p.amount, p.title), p) }
        }
        for (p in out) {
            val e = extra.getValue(p.id)
            val day = if (marks.isEmpty() || Owed.isId(p.id)) null else Instant.ofEpochMilli(p.time).atZone(zone).toLocalDate()
            val auto = if (day == null) emptyList() else marks.filter { (m, d) -> m !in e.marks && m !in e.off && day in d.from..d.to }.keys
            val now = e.copy(marks = e.marks + auto, refund = refund[p.id] ?: 0, shares = e.shares.map { it.copy(got = got[p.id to it.name] ?: 0) })
            if (now != e) extra[p.id] = now
        }
        return rows.filter { extra[it.id] != it.extra }.associate { it.id to extra.getValue(it.id) }
    }
}
