package ua.monosync.core

/** Dots in place of sums. */
object Veil {
    const val DOTS = "••••"
    private const val SIGNS = "₴|€|\\$|£|(?:грн|zł|kr|Kč|UAH|EUR|USD|GBP|PLN|NOK|SEK|DKK|CHF|CZK)(?!\\p{L})"
    private const val NUMBER = "\\d(?:[\\d\\u00A0\\u202F]|[ .,](?=\\d))*"
    private val sum = Regex("[−+-]?$NUMBER(?:\\s?/\\s?$NUMBER)?(?=[\\s\\u00A0]?(?:$SIGNS))")
    private val number = Regex("[−+-]?$NUMBER")

    fun ranges(s: String): List<IntRange> = if (s.none { it.isDigit() }) emptyList() else sum.findAll(s).map { it.range }.toList()
    fun text(s: String): String = if (s.none { it.isDigit() }) s else sum.replace(s, DOTS)
    /** For numbers shown without a currency. */
    fun all(s: String): String = number.replace(s, DOTS)
}
