package ua.monosync.core

/** Limits for categories, separate for every currency. Hryvnia ones are kept by name, the others by [key]. */
object Budgets {
    fun key(currency: Currency, category: String) = "${currency.iso}|$category"

    fun of(currency: Currency, main: Map<String, Long>, more: Map<String, Long>): Map<String, Long> =
        if (currency == Currency.UAH) main else "${currency.iso}|".let { p -> more.filterKeys { it.startsWith(p) }.mapKeys { it.key.removePrefix(p) } }

    fun currencies(main: Map<String, Long>, more: Map<String, Long>): Set<Currency> =
        (if (main.isEmpty()) emptyList() else listOf(Currency.UAH)).plus(more.keys.mapNotNull { Currency.byIso(it.substringBefore('|').toIntOrNull()) }).toSet()

    /** Average over the past months that have operations; the current month when there are none. */
    fun <K> usual(past: List<Map<K, Long>>, now: Map<K, Long>): Map<K, Long> {
        val full = past.filter { it.isNotEmpty() }
        if (full.isEmpty()) return now.filterValues { it > 0 }
        return full.flatMap { it.keys }.toSet().associateWith { k -> full.sumOf { it[k] ?: 0 } / full.size }.filterValues { it > 0 }
    }

    /** How much one press of plus or minus changes. */
    fun step(v: Long): Long = 100 * when {
        v < 50_00 -> 5L
        v < 200_00 -> 10L
        v < 1_000_00 -> 50L
        v < 10_000_00 -> 100L
        v < 50_000_00 -> 500L
        else -> 1_000L
    }

    fun more(v: Long): Long = step(v).let { (v / it + 1) * it }
    fun less(v: Long): Long = if (v <= 0) 0 else step(v - 1).let { (v - 1) / it * it }

    /** A round limit a little above the usual spending. */
    fun suggest(usual: Long): Long = if (usual <= 0) 0 else step(usual).let { (usual + it - 1) / it * it }

    /** The end of a slider that has room above the biggest value. */
    fun scale(top: Long): Long = suggest(maxOf(top + top / 4, 100_00))
}
