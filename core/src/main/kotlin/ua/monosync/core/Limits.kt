package ua.monosync.core

/** Changes of a card's credit limit. The bank never lists them, only the balance shows them. */
object Limits {
    const val PREFIX = "limit:"
    private const val STEP = 100_00L
    private const val MONTHS = 45 * 24 * 3600_000L

    /** An operation of the statement: [balance] is the bank's own number, with the limit inside. */
    class Point(val time: Long, val amount: Long, val balance: Long?)

    /** [after] is the time of the last operation before the change. */
    class Move(val after: Long, val from: Long, val to: Long)

    /** [levels] is the limit at the moment of each operation. */
    class Track(val levels: List<Long>, val moves: List<Move>)

    fun isLimit(id: String?) = id?.startsWith(PREFIX) == true
    fun fits(currency: Int, type: String?) = currency == Currency.UAH.iso && type != "fop"

    fun title(from: Long, to: Long) = if (to < from) "Кредитний ліміт зменшено" else "Кредитний ліміт збільшено"
    fun note(from: Long, to: Long) = "Було ${Money.format(from, Currency.UAH)}, стало ${Money.format(to, Currency.UAH)}. Це гроші банку, а не витрата"

    private fun head(account: String, from: Long, to: Long) = "$PREFIX$account:$from:$to:"

    /** The phone and the PC give one change the same id. */
    fun newId(account: String, from: Long, to: Long, known: Collection<String>): String {
        val h = head(account, from, to)
        return h + ((known.mapNotNull { it.takeIf { i -> i.startsWith(h) }?.substringAfterLast(':')?.toIntOrNull() }.maxOrNull() ?: 0) + 1)
    }

    /** Whether the change is already written down; [known] holds ids with their times, null for deleted ones. */
    fun written(account: String, m: Move, known: Map<String, Long?>): Boolean {
        val h = head(account, m.from, m.to)
        return known.any { (id, t) -> id.startsWith(h) && (t == null || t in m.after..m.after + MONTHS) }
    }

    /**
     * Walks back from today's [limit] over [points], oldest first. [now] is the balance read from the bank later than them.
     * Only cuts are trusted: a cancelled hold also makes the balance grow without an operation.
     */
    fun track(points: List<Point>, limit: Long, now: Point? = null): Track {
        val all = points + listOfNotNull(now)
        val gaps = all.indices.map { i ->
            val b = all[i].balance; val a = all.getOrNull(i - 1)?.balance
            if (a == null || b == null) 0L else b - a - all[i].amount
        }
        val levels = LongArray(all.size)
        val moves = ArrayList<Move>()
        var level = limit
        var sure = true
        for (i in all.indices.reversed()) {
            levels[i] = level
            val g = gaps[i]
            if (!sure || g == 0L || g % STEP != 0L) continue
            // Two rows in the wrong order give a pair of opposite gaps.
            if ((maxOf(1, i - 2)..minOf(all.lastIndex, i + 2)).any { it != i && gaps[it] != 0L && (gaps[it] > 0) != (g > 0) }) continue
            if (g > 0) { sure = false; continue }
            moves += Move(all[i - 1].time, level - g, level)
            level -= g
        }
        return Track(levels.take(points.size), moves.reversed())
    }
}
