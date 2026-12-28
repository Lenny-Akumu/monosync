package ua.monosync.core

import java.time.YearMonth

/** A row that may have moved money into a jar or out of it. */
class JarMove(val account: String, val other: String?, val text: String, val amount: Long, val currency: Int, val month: YearMonth)

object Jars {
    fun title(name: String): String = name.removePrefix("Банка ").trim('«', '»', '"', ' ')

    /** How much went into the jar in each month; the jar's own rows are more exact than the card's ones. */
    fun saved(id: String, name: String, currency: Int, rows: List<JarMove>): Map<YearMonth, Long> {
        val title = title(name)
        return rows.filter { it.currency == currency }.groupBy { it.month }.mapValues { (_, l) ->
            val own = l.filter { it.account == id }
            if (own.isNotEmpty()) own.sumOf { it.amount }
            else l.filter { it.other == id || (it.other == null && title.length > 2 && it.text.contains("«$title»")) }.sumOf { -it.amount }
        }.filterValues { it != 0L }
    }

    /** The usual monthly saving: the last three full months, or this one when there is nothing before. */
    fun pace(saved: Map<YearMonth, Long>, now: YearMonth): Long {
        val past = (1L..3L).mapNotNull { saved[now.minusMonths(it)] }
        return if (past.isNotEmpty()) past.sum() / 3 else saved[now] ?: 0
    }

    /** When the goal will be reached at this pace; nothing for five years ahead and more. */
    fun reached(balance: Long, goal: Long?, pace: Long, now: YearMonth): YearMonth? {
        val rest = (goal ?: return null) - balance
        if (rest <= 0 || pace <= 0) return null
        val months = (rest + pace - 1) / pace
        return if (months < 60) now.plusMonths(months) else null
    }
}
