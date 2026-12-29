package ua.monosync.core

/** Changes of a card's credit limit. The bank never lists them, only the balance shows them. */
object Limits {
    const val PREFIX = "limit:"
    private const val STEP = 100_00L
    private const val MONTHS = 45 * 24 * 3600_000L

    /**
     * An operation of the statement: [balance] is the bank's own number, with the limit inside.
     * [own] is the balance without the limit, as it was saved when the operation first came.
     */
    class Point(val time: Long, val amount: Long, val balance: Long?, val own: Long? = null)

    /** [after] is the time of the last operation before the change. */
    class Move(val after: Long, val from: Long, val to: Long)

    /** [levels] is the limit at the moment of each operation. */
    class Track(val levels: List<Long>, val moves: List<Move>)

    fun isLimit(id: String?) = id?.startsWith(PREFIX) == true
    fun fits(currency: Int, type: String?) = currency == Currency.UAH.iso && type != "fop"

    fun title(from: Long, to: Long) = if (to < from) "Кредитний ліміт зменшено" else "Кредитний ліміт збільшено"
    fun note(from: Long, to: Long) = "Було ${Money.format(from, Currency.UAH)}, стало ${Money.format(to, Currency.UAH)}. Це гроші банку, а не витрата"

    /** Added when the bank only shows between which operations the change happened. */
    const val ABOUT = "Час приблизний, точного банк не дав"

    private val limitRx = Regex("кредитн\\p{L}*\\s+л[іи]м[іи]т|credit limit", RegexOption.IGNORE_CASE)
    private val changedRx = Regex(
        "(?:змінен|зменшен|збільшен|встановлен|знижен|підвищен|оновлен|змінили|зменшили|збільшили|встановили|" +
            "изменен|изменён|уменьшен|увеличен|установлен|изменили|уменьшили|увеличили|changed|lowered|reduced|decreased|increased|raised|updated)",
        RegexOption.IGNORE_CASE,
    )

    /** A notification about the limit itself; under an ordinary purchase the bank mentions the limit too. */
    fun isNews(title: String?, text: String?): Boolean {
        val lines = listOfNotNull(title, text).flatMap { it.split('\n') }.filter { it.isNotBlank() }
        val said = lines.filter { limitRx.containsMatchIn(it) && changedRx.containsMatchIn(it) }
        if (said.isEmpty()) return false
        return lines.first() in said || NotificationParser.parse(null, (lines - said.toSet()).joinToString("\n")) == null
    }

    /** The sums written in an id. */
    fun sums(id: String): Pair<Long, Long>? = id.split(':').takeLast(3).let { p -> p.getOrNull(0)?.toLongOrNull()?.let { a -> p.getOrNull(1)?.toLongOrNull()?.let { b -> a to b } } }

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
            // Rows in the wrong order give gaps that add up to nothing.
            if ((2..3).any { n -> (i - n + 1..i).any { s -> s >= 1 && s + n <= gaps.size && (s until s + n).sumOf { gaps[it] } == 0L } }) continue
            // The limit could not have been below zero, so this one is a cancelled hold.
            if (g > level) continue
            if (g > 0) { sure = false; continue }
            moves += Move(all[i - 1].time, level - g, level)
            level -= g
        }
        if (moves.isEmpty()) saved(points, limit)?.let { (i, was) ->
            for (j in 0..i) levels[j] = was
            moves += Move(points[i].time, was, limit)
        }
        return Track(levels.take(points.size), moves.reversed())
    }

    /** The last operation saved while the limit was higher, and that limit. */
    private fun saved(points: List<Point>, limit: Long): Pair<Int, Long>? {
        val was = points.map { p -> if (p.balance == null || p.own == null) null else p.balance - p.own }
        val i = was.indexOfLast { it != null && it > limit && it % STEP == 0L }
        return if (i < 0) null else i to was[i]!!
    }
}
