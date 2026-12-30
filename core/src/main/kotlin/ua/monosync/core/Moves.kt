package ua.monosync.core

/** The bank names the other own card in a transfer: "З Чорної картки", "На білу картку". */
object Moves {
    private const val CARD = "\\s+(?:(?:своєї|моєї|свою|мою)\\s+)?(.+?)\\s+(?:карт|рахун)\\p{L}*"
    private val from = Regex("^(?:(?:переказ|поповнення|зарахування)\\s+)?(?:з|із|зі)$CARD", RegexOption.IGNORE_CASE)
    private val to = Regex("^(?:переказ\\s+)?(?:на|до)$CARD", RegexOption.IGNORE_CASE)

    /** The key of the card on the other side, when the title names one. */
    fun named(title: String, incoming: Boolean): String? =
        (if (incoming) from else to).find(title.trim())?.let { CardKeys.normalize(it.groupValues[1]) }
            ?.takeIf { CardKeys.guessType(it) != null || CardKeys.guessCurrency(it) != null }

    /** False when the title names another card than the one of [type] and [currency]. */
    fun fits(title: String, incoming: Boolean, type: String?, currency: Int): Boolean {
        val key = named(title, incoming) ?: return true
        CardKeys.guessCurrency(key)?.let { return it.iso == currency }
        return currency == Currency.UAH.iso && (type == null || type == CardKeys.guessType(key))
    }
}
