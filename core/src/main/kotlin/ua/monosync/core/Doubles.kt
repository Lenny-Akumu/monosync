package ua.monosync.core

import kotlin.math.abs

/** [bank]: the row came from the bank's statement. [idle]: its card has no money and no statement. */
class DoubleRow(
    val id: String, val account: String, val time: Long, val amount: Long, val currency: Int, val title: String, val kind: String,
    val balance: Long? = null, val bank: Boolean = false, val idle: Boolean = false, val edited: Boolean = false, val real: Boolean = false,
)

/** Operations that look recorded twice. */
object Doubles {
    private const val NEAR = 10 * 60_000L

    private fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }.toSet()

    fun alike(a: String, b: String): Boolean {
        val x = words(a); val y = words(b)
        if (x.isEmpty() || y.isEmpty()) return a.trim().equals(b.trim(), true)
        return x.count { it in y } * 2 >= minOf(x.size, y.size)
    }

    private fun same(a: DoubleRow, b: DoubleRow): Boolean = when {
        a.real || b.real || a.bank && b.bank -> false
        abs(a.time - b.time) > NEAR || !alike(a.title, b.title) -> false
        // Every real purchase changes the balance.
        a.account == b.account && a.balance != null && b.balance != null -> a.balance == b.balance
        else -> true
    }

    /** The copy and the operation it repeats. */
    fun find(rows: List<DoubleRow>): Map<String, String> {
        val out = HashMap<String, String>()
        for (group in rows.groupBy { Triple(it.amount, it.currency, it.kind) }.values) {
            if (group.size < 2) continue
            val kept = ArrayList<DoubleRow>()
            for (r in group.sortedWith(compareBy({ !it.bank }, { it.idle }, { !it.edited }, { it.balance == null }, { it.time }, { it.id }))) {
                val twin = kept.filter { same(it, r) }.minByOrNull { abs(it.time - r.time) }
                if (twin == null) kept += r else out[r.id] = twin.id
            }
        }
        return out
    }
}
