package ua.monosync.core

/** A bank fee mentioned next to an operation: it belongs to the comment, not to the name. */
object Fees {
    private const val WORD = "(?:комісі\\p{L}*|комисси\\p{L}*|commission|fee)(?!\\p{L})"
    private const val SUM = "[+\\-−–]?\\s?(\\d{1,3}(?:[ \\u00A0\\u202F\\u2009]\\d{3})+(?:[.,]\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?)[\\s\\u00A0\\u202F\\u2009]?(?:₴|грн\\.?|UAH|€|EUR|\\$|USD|£|GBP|zł|PLN)(?!\\p{L})"
    private val rx = Regex(
        "[(,;·+]?\\s*(?:(?<!\\p{L})(?:в\\s?т\\.?\\s?ч\\.?|[уві]\\s+тому числі|включно|включаючи|плюс|та|і|й)\\s+)?(?:(?<!\\p{L})(?:з|із|с|with)\\s+)?(?<!\\p{L})($WORD(?:\\s+(?:банку|банка|за переказ|за перевод))?\\s*[:=–—-]?\\s*$SUM)\\s*\\)?",
        RegexOption.IGNORE_CASE,
    )

    class Split(val name: String, val fee: String, val sum: Long?)

    /** Parts the text into the name and the fee, or null when no fee is mentioned. */
    fun split(text: String): Split? = rx.find(text)?.let { m ->
        Split(NotificationParser.clean(text.removeRange(m.range).let { if (it.isBlank()) "" else it }), NotificationParser.clean(m.groupValues[1]).replaceFirstChar { it.uppercase() }, Money.parseMinor(m.groupValues[2]))
    }

    /** The name the bank gave to an operation of [amount], and the fee for the comment. A fee charged on its own keeps its name. */
    fun name(description: String, other: String?, amount: Long): Pair<String?, String?> {
        val all = description.trim()
        val s = split(all)?.takeIf { it.sum != kotlin.math.abs(amount) } ?: return all.ifBlank { null } to null
        return (s.name.ifBlank { null } ?: other?.trim()?.ifBlank { null }) to s.fee
    }

    fun comment(vararg parts: String?): String? = parts.filterNotNull().map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n").ifBlank { null }
}
