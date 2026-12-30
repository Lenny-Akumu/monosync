package ua.monosync.core

/** The bank names the other own card in a transfer: "З Чорної картки", "На білу картку", "На картку Дія". */
object Moves {
    private const val CARD = "\\s+(?:(?:своєї|моєї|свою|мою)\\s+)?(?:(.+?)\\s+(?:карт|рахун)\\p{L}*|картк\\p{L}*\\s+[«\"“]?(\\p{L}[^•*\\d]*?)[»\"”]?$)"
    private val from = Regex("^(?:(?:переказ|поповнення|зарахування)\\s+)?(?:з|із|зі)$CARD", RegexOption.IGNORE_CASE)
    private val to = Regex("^(?:переказ\\s+)?(?:на|до)$CARD", RegexOption.IGNORE_CASE)

    /** The card on the other side as the title calls it. */
    fun phrase(title: String, incoming: Boolean): String? =
        (if (incoming) from else to).find(title.trim())?.let { m -> m.groupValues[1].ifEmpty { m.groupValues[2] }.trim().ifEmpty { null } }

    /** The key of the card on the other side, when the title names one. */
    fun named(title: String, incoming: Boolean): String? =
        phrase(title, incoming)?.let(CardKeys::normalize)?.takeIf { CardKeys.guessType(it) != null || CardKeys.guessCurrency(it) != null }

    /** Whether [phrase] means the card of [type] and [currency]; null when the words are not known. */
    fun isCard(phrase: String, type: String?, currency: Int): Boolean? {
        val key = CardKeys.normalize(phrase)
        CardKeys.guessCurrency(key)?.let { return it.iso == currency }
        val said = CardKeys.guessType(key) ?: return null
        return currency == Currency.UAH.iso && (type == null || type == said)
    }

    /** False when the title names another card than the one of [type] and [currency]. */
    fun fits(title: String, incoming: Boolean, type: String?, currency: Int): Boolean =
        phrase(title, incoming)?.let { isCard(it, type, currency) } ?: true

    /** The sums of two sides of a transfer in one currency: the bank may add its fee to the one that is sent. */
    fun sameSum(sent: Long, got: Long, named: Boolean): Boolean = sent == got || (named && sent > got && sent - got <= minOf(got / 20 + 10_00, got / 5))
}
