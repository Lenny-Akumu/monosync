package ua.monosync.core

import kotlin.math.abs

/** Cash in hand: an account of its own whose balance is the sum of its operations. */
object CashBox {
    const val TYPE = "cash"
    const val PREFIX = "cash:"

    /** Each currency has its own card colour. */
    fun skin(currency: Currency) = "preset:" + when (currency) {
        Currency.UAH -> "green"
        Currency.EUR -> "violet"
        Currency.USD -> "blue"
        Currency.GBP -> "red"
        Currency.PLN -> "pink"
        Currency.CHF -> "yellow"
        Currency.NOK -> "iron"
        Currency.SEK -> "platinum"
        Currency.DKK -> "black"
        Currency.CZK -> "white"
    }

    fun id(currency: Currency) = PREFIX + currency.code
    fun isCash(accountId: String?) = accountId?.startsWith(PREFIX) == true

    private val atm = Regex("банкомат|зняття готівк|видач\\p{L}* готівк|(?<!\\p{L})(atm|cash withdrawal)(?!\\p{L})", RegexOption.IGNORE_CASE)

    fun isAtm(mcc: Int?, description: String) = mcc == 6010 || mcc == 6011 || atm.containsMatchIn(description)

    /** What an operation adds to [box]; [amount] is signed from the side of [accountId]. */
    fun effect(box: String, boxCurrency: Int, accountId: String, transferId: String?, amount: Long, currency: Int, opAmount: Long?, opCurrency: Int?): Long = when {
        accountId == box -> amount
        transferId != box -> 0
        currency == boxCurrency -> -amount
        opAmount != null && opCurrency == boxCurrency -> if (amount < 0) abs(opAmount) else -abs(opAmount)
        else -> 0
    }
}
