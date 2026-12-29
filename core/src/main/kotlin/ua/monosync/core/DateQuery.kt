package ua.monosync.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

/** Days found in a search line: "12.05.2025", "травень 2025", "12 і 15 травня", "12.05.2026 – 15.05.2026", "вчора". */
class DateQuery(query: String, private val today: LocalDate = LocalDate.now()) {
    /** First and last day, or null when the line has no dates. */
    var period: Pair<LocalDate, LocalDate>? = null; private set
    /** "12.05" can be a sum as well. */
    var unsure = false; private set
    /** The line without the dates. */
    val rest: String

    /** [year] is null when it was not typed. */
    private class Hit(val start: Int, val end: Int, val year: Int?, val unsure: Boolean, val make: (Int) -> Pair<LocalDate, LocalDate>?)

    init {
        val line = named(query.lowercase().replace('\u00a0', ' '))
        val text = StringBuilder(line)
        val hits = ArrayList<Hit>()
        fun scan(rule: Regex, read: (List<String>) -> Triple<Int?, Boolean, (Int) -> Pair<LocalDate, LocalDate>?>?) {
            rule.findAll(text.toString()).forEach { m ->
                val (year, unsure, make) = read(m.groupValues) ?: return@forEach
                make(year ?: today.year) ?: return@forEach
                hits += Hit(m.range.first, m.range.last + 1, year, unsure, make)
                for (i in m.range) text[i] = TAKEN
            }
        }
        scan(iso) { g -> Triple(g[1].toInt(), false) { y -> day(y, g[2], g[3]) } }
        scan(full) { g -> Triple(year(g[3]), false) { y -> day(y, g[2], g[1]) } }
        scan(numbers) { g -> Triple(g[2].toInt(), false) { y -> month(y, g[1].toInt()) } }
        scan(days) { g -> Triple(g[4].toIntOrNull(), false) { y -> day(y, g[3], g[1])?.let { a -> day(y, g[3], g[2])?.let { b -> minOf(a.first, b.first) to maxOf(a.first, b.first) } } } }
        scan(one) { g -> Triple(g[3].toIntOrNull(), false) { y -> day(y, g[2], g[1]) } }
        scan(yearFirst) { g -> Triple(g[1].toInt(), false) { y -> month(y, g[2].toInt()) } }
        scan(months) { g -> Triple(g[2].toIntOrNull(), false) { y -> month(y, g[1].toInt()) } }
        scan(years) { g -> Triple(g[1].toInt(), false) { y -> LocalDate.of(y, 1, 1) to LocalDate.of(y, 12, 31) } }
        scan(short) { g -> Triple(null, g[2] == ".") { y -> day(y, g[3], g[1]) } }
        scan(near) { g -> spoken(g[1])?.let { p -> Triple(today.year, false) { p } } }
        hits.sortBy { it.start }

        if (hits.isNotEmpty()) {
            val a = hits.first()
            // Only dates joined to each other make a period.
            var last = 0
            while (last + 1 < hits.size && join.matches(line.substring(hits[last].end, hits[last + 1].start))) last++
            val b = hits[last]
            val before = lead.find(line.substring(0, a.start))
            period = if (last > 0) between(a, b) else dated(a).let { (from, to) ->
                when (before?.groupValues?.get(1)) {
                    "з", "із", "від", "from", "since" -> from to maxOf(from, today)
                    "до", "until", "till" -> LocalDate.of(2000, 1, 1) to to
                    else -> from to to
                }
            }
            unsure = last == 0 && a.unsure && before == null
            rest = line.substring(0, before?.range?.first ?: a.start) + " " + line.substring(b.end)
        } else rest = query.lowercase()
    }

    private fun dated(h: Hit): Pair<LocalDate, LocalDate> {
        val p = h.make(h.year ?: today.year)!!
        return if (h.year == null && p.first > today) h.make(today.year - 1) ?: p else p
    }

    private fun between(a: Hit, b: Hit): Pair<LocalDate, LocalDate> {
        val known = b.year ?: a.year
        val end = known?.let { b.make(b.year ?: it) } ?: dated(b)
        var start = a.make(a.year ?: known ?: end.second.year) ?: dated(a)
        if (a.year == null && start.first > end.second) start = a.make(start.first.year - 1) ?: start
        // Without years the whole period moves back together: in April "березень – травень" is this spring.
        if (known == null) b.make(today.year)?.let { e -> a.make(today.year)?.let { s -> if (s.first <= today && s.first <= e.first) return s.first to e.second } }
        return minOf(start.first, end.first) to maxOf(start.second, end.second)
    }

    private fun spoken(s: String): Pair<LocalDate, LocalDate>? {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val ym = YearMonth.from(today)
        return when {
            s == "сьогодні" || s == "today" -> today to today
            s == "вчора" || s == "учора" || s == "yesterday" -> today.minusDays(1).let { it to it }
            s == "позавчора" -> today.minusDays(2).let { it to it }
            s.endsWith("тиждень") || s.endsWith("тижня") || s.endsWith("week") -> monday.minusDays(if (old(s)) 7 else 0).let { it to it.plusDays(6) }
            s.endsWith("місяць") || s.endsWith("місяця") || s.endsWith("month") -> ym.minusMonths(if (old(s)) 1 else 0).let { it.atDay(1) to it.atEndOfMonth() }
            else -> (today.year - if (old(s)) 1 else 0).let { LocalDate.of(it, 1, 1) to LocalDate.of(it, 12, 31) }
        }
    }

    private fun old(s: String) = s.startsWith("мин") || s.startsWith("last")

    private companion object {
        const val TAKEN = '\uE001'
        /** Stands before the number of a month that was typed as a word. */
        const val M = "\uE000"
        const val Y = "((?:19|20)\\d{2})(?: ?(?:рік|року|році|р\\.?)(?!\\p{L}))?"
        const val A = "(?<![\uE000\\p{L}\\d.,/-])"
        const val Z = "(?![\\p{L}\\d]|[.,/-]\\d)"
        // Two dates can be written together: "12.05-15.05".
        const val A2 = "(?<![\uE000\\p{L}\\d.,/])"
        const val Z2 = "(?![\\p{L}\\d]|[.,/]\\d)"
        val iso = Regex("$A(\\d{4})-(\\d{1,2})-(\\d{1,2})$Z")
        val full = Regex("$A2(\\d{1,2})[./-](\\d{1,2})[./-](\\d{4}|\\d{2})$Z2")
        val numbers = Regex("$A2(\\d{1,2})[./]((?:19|20)\\d{2})$Z2")
        val days = Regex("$A(\\d{1,2})(?: ?[-–—] ?| (?:і|й|та|по|до|and|to) )(\\d{1,2}) $M(\\d+)(?: $Y)?$Z")
        val one = Regex("$A(\\d{1,2}) $M(\\d+)(?: $Y)?$Z")
        val yearFirst = Regex("$A$Y $M(\\d+)$Z")
        val months = Regex("$M(\\d+)(?: $Y)?$Z")
        val years = Regex("$A((?:19|20)\\d{2}) ?(?:рік|року|році|р\\.?|year)(?!\\p{L})")
        val short = Regex("$A2(\\d{1,2})([./])(\\d{2})$Z2")
        val near = Regex("(?<!\\p{L})(сьогодні|позавчора|вчора|учора|today|yesterday|(?:цей|цього|минулий|минулого|this|last) (?:тиждень|тижня|місяць|місяця|рік|року|week|month|year))(?!\\p{L})")
        val join = Regex(" *(?:(?:і|й|та|по|до|and|to)(?!\\p{L})|[-–—,;]|\\.{2,3})? *(?:(?:до|по) +)?")
        val lead = Regex("(?<!\\p{L})(з|із|від|до|за|у|в|на|from|since|until|till|in|on|for) +$")

        val names: Map<String, Int> = HashMap<String, Int>().apply {
            listOf(
                "січень січня січні january", "лютий лютого лютому february", "березень березня березні march", "квітень квітня квітні april",
                "травень травня травні may", "червень червня червні june", "липень липня липні july", "серпень серпня серпні august",
                "вересень вересня вересні september", "жовтень жовтня жовтні october", "листопад листопада листопаді november", "грудень грудня грудні december",
            ).forEachIndexed { i, l -> l.split(' ').forEach { put(it, i + 1) } }
        }
        val abbr = Regex("(?:(?<=(?<!\\d)\\d{1,2} )(\\p{L}{3,4})\\.?(?!\\p{L}))|(?:(?<!\\p{L})(\\p{L}{3,4})\\.?(?= (?:19|20)\\d{2}(?!\\d)))")
        val word = Regex("\\p{L}{3,}")

        fun named(s: String): String {
            val all = word.replace(s) { m -> monthOf(m.value)?.let { M + it } ?: m.value }
            return abbr.replace(all) { m ->
                val w = m.groupValues[1].ifEmpty { m.groupValues[2] }
                names.entries.filter { it.key.startsWith(w) }.map { it.value }.distinct().singleOrNull()?.let { M + it } ?: m.value
            }
        }

        /** One wrong, missing or extra letter is forgiven in a long word. */
        fun monthOf(w: String): Int? = names[w] ?: if (w.length < 6) null else names.entries.filter { it.key.length >= 6 && near(it.key, w) }.map { it.value }.distinct().singleOrNull()

        fun near(a: String, b: String): Boolean {
            if (abs(a.length - b.length) > 1) return false
            val i = a.commonPrefixWith(b).length
            val x = a.drop(i); val y = b.drop(i)
            return x.drop(1) == y.drop(1) || x.drop(1) == y || x == y.drop(1) || x.length == y.length && x.length > 1 && x[0] == y[1] && x[1] == y[0] && x.drop(2) == y.drop(2)
        }

        fun year(s: String) = if (s.length == 2) 2000 + s.toInt() else s.toInt()
        fun day(y: Int, m: String, d: String) = runCatching { LocalDate.of(y, m.toInt(), d.toInt()) }.getOrNull()?.let { it to it }
        fun month(y: Int, m: Int) = runCatching { YearMonth.of(y, m) }.getOrNull()?.let { it.atDay(1) to it.atEndOfMonth() }
    }
}
