package ua.monosync.core

import java.time.LocalDate
import kotlin.math.abs

/** A search line: words, a sum ("250", "99,90"), a range ("200-300") or a limit (">500", "<100"), a day, a month or a period; "|" stands between alternatives. */
class Finder(query: String, today: LocalDate = LocalDate.now()) {
    private val any = query.split('|').filter { it.isNotBlank() }.takeIf { it.size > 1 }?.map { Finder(it, today) }
    private val dates = DateQuery(query, today)
    /** The days asked for. */
    val period: Pair<LocalDate, LocalDate>? = if (any != null) any.firstNotNullOfOrNull { it.period } else dates.period
    private val typed = query.trim().lowercase()
    private val sums = ArrayList<(Long) -> Boolean>()
    private val words = ArrayList<String>()
    val isEmpty: Boolean

    init {
        val q = (if (period != null) dates.rest else query).trim().lowercase().replace('\u00a0', ' ').replace(Regex("(?<=\\d) (?=\\d{3}(\\D|$))"), "")
        val rest = rule.replace(q) { m ->
            val (sign, a, b) = m.destructured
            val from = Money.parseMinor(a)
            val to = b.takeIf { it.isNotEmpty() }?.let(Money::parseMinor)
            when {
                from == null -> return@replace m.value
                sign == ">" -> sums += { it >= from }
                sign == "<" -> sums += { it <= from }
                to != null -> sums += { it in minOf(from, to)..maxOf(from, to) }
                else -> return@replace m.value
            }
            " "
        }
        rest.split(' ', '|').filterTo(words) { it.isNotBlank() }
        isEmpty = sums.isEmpty() && words.isEmpty() && period == null
    }

    fun matches(amount: Long, texts: Sequence<String?>, day: () -> LocalDate? = { null }): Boolean {
        if (any != null) return any.any { it.matches(amount, texts, day) }
        val sum = abs(amount)
        if (period != null && day()?.let { it in period.first..period.second } != true && !(dates.unsure && shortSum(sum))) return false
        if (sums.any { !it(sum) }) return false
        if (words.isEmpty()) return true
        val all = texts.filterNotNull().map { it.lowercase() }.toList()
        return words.all { w -> all.any { w in it } || number(w, sum) }
    }

    /** "12.05" typed as money, not as a day. */
    private fun shortSum(sum: Long) = short.find(typed)?.let { Money.parseMinor(it.value) == sum } == true

    private fun number(w: String, sum: Long): Boolean {
        if (w.none(Char::isDigit) || w.any { !it.isDigit() && it !in ".,-+" }) return false
        val v = w.trimStart('-', '+').replace(',', '.')
        val full = Money.toDecimal(sum).toPlainString()
        return if ('.' in v) full.startsWith(v) else full.substringBefore('.').startsWith(v)
    }

    private companion object {
        val short = Regex("\\d{1,2}\\.\\d{2}")
        val rule = Regex("(?<![\\p{L}\\d.,])([<>]?) ?(\\d+(?:[.,]\\d{1,2})?)(?: ?[-–] ?(\\d+(?:[.,]\\d{1,2})?))?(?![\\p{L}\\d.,-])")
    }
}
