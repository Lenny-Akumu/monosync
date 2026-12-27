package ua.monosync.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** How far back statements are loaded. Monobank keeps about a year and gives out a month at a time. */
object History {
    const val MAX_DAYS = 366
    private const val DAY = 86_400L
    private const val WINDOW = 31 * DAY - 3600

    /** Days in the last [n] days or months; null when [n] is not a usable number. */
    fun days(n: Int?, months: Boolean, today: LocalDate = LocalDate.now()): Int? {
        if (n == null || n <= 0) return null
        if (!months) return n.coerceAtMost(MAX_DAYS)
        return ChronoUnit.DAYS.between(today.minusMonths(n.coerceAtMost(12).toLong()), today).toInt()
    }

    /** Pieces of [from]..[to] in seconds, newest first. */
    fun windows(from: Long, to: Long): List<LongRange> = buildList {
        var end = to
        while (end > from) {
            val start = maxOf(from, end - WINDOW)
            add(start..end)
            end = start
        }
    }
}
