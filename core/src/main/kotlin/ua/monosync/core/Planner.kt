package ua.monosync.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

class DayLimit(val perDay: Long, val spent: Long) {
    val left get() = perDay - spent
    val used get() = if (perDay > 0) spent.toFloat() / perDay else if (spent > 0) 1.01f else 0f
}

/** Sums behind the widgets. */
object Planner {
    /** What is left of the month's limit, spread evenly over today and the days after it. */
    fun dayLimit(limit: Long, spentBefore: Long, spentToday: Long, today: LocalDate): DayLimit {
        val days = today.lengthOfMonth() - today.dayOfMonth + 1
        return DayLimit(((limit - spentBefore) / days).coerceAtLeast(0), spentToday)
    }

    /** Usual day of the month's biggest income; null without income. */
    fun payday(incomes: List<Pair<LocalDate, Long>>): Int? =
        incomes.groupBy { YearMonth.from(it.first) }
            .map { (_, l) -> l.maxBy { it.second }.first.dayOfMonth }
            .sorted().let { it.getOrNull((it.size - 1) / 2) }

    fun nextPayday(day: Int, today: LocalDate): LocalDate {
        fun at(m: YearMonth) = m.atDay(day.coerceIn(1, m.lengthOfMonth()))
        val month = YearMonth.from(today)
        return at(month).takeIf { it > today } ?: at(month.plusMonths(1))
    }

    /** Part of the way from the previous payday to the next one. */
    fun paydayProgress(day: Int, today: LocalDate): Float {
        val next = nextPayday(day, today)
        val m = YearMonth.from(next).minusMonths(1)
        val prev = m.atDay(day.coerceIn(1, m.lengthOfMonth()))
        return ChronoUnit.DAYS.between(prev, today).toFloat() / ChronoUnit.DAYS.between(prev, next)
    }

    /** Day to 1..4 by rank, so one big purchase does not turn the other days pale. */
    fun heat(byDay: Map<Int, Long>): Map<Int, Int> {
        val spent = byDay.filterValues { it > 0 }
        val sorted = spent.values.sorted()
        return spent.mapValues { (_, v) -> (sorted.count { it <= v } * 4 + sorted.size - 1) / sorted.size }
    }

    /** Running total for the days 1..[last]. */
    fun running(byDay: Map<Int, Long>, last: Int): List<Long> =
        (1..last).runningFold(0L) { sum, d -> sum + (byDay[d] ?: 0) }.drop(1)
}
