package ua.monosync.core

/** Own cash that came to a card through a money transfer point or a terminal. */
object CashIn {
    const val ASK_DAYS = 30L

    private val names = Regex(
        "money\\s?gram|western\\s?union|(?<!\\p{L})(ria|wu|ibox|i-box|ukrpayments)(?!\\p{L})|intel\\s?express|welsend|easy\\s?pay|city\\s?24|nova\\s?pay|paysafecash|" +
            "термінал|(поповн|внес)\\p{L}* .{0,20}готівк|готівк\\p{L}* .{0,20}(поповн|внес)|через касу|cash[ -]?(in|deposit)(?!\\p{L})|(?<!\\p{L})terminal(?!\\p{L})",
        RegexOption.IGNORE_CASE,
    )

    fun matches(mcc: Int?, description: String) = mcc == 6010 || mcc == 6011 || names.containsMatchIn(description)

    /** Who took the fee, for its name. */
    fun feeTitle(description: String) = "Комісія " + description.trim().take(40)

    /** What left the cash box without the fee when the box has another currency; null when [given] does not cover it. */
    fun paid(given: Long, fee: Long): Long? = (given - fee).takeIf { it > 0 && fee >= 0 }
}
