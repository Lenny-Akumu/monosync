package ua.monosync.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

enum class Currency(val iso: Int, val code: String, val symbol: String, val title: String) {
    UAH(980, "UAH", "₴", "Гривня"),
    EUR(978, "EUR", "€", "Євро"),
    USD(840, "USD", "$", "Долар"),
    GBP(826, "GBP", "£", "Фунт"),
    PLN(985, "PLN", "zł", "Злотий"),
    NOK(578, "NOK", "kr", "Норвезька крона"),
    SEK(752, "SEK", "kr", "Шведська крона"),
    DKK(208, "DKK", "kr", "Данська крона"),
    CHF(756, "CHF", "CHF", "Франк"),
    CZK(203, "CZK", "Kč", "Чеська крона");

    companion object {
        fun byIso(iso: Int?): Currency? = entries.firstOrNull { it.iso == iso }
        fun byCode(code: String?): Currency? = entries.firstOrNull { it.code.equals(code, true) }

        fun bySymbol(raw: String?): Currency? {
            val s = raw?.trim()?.lowercase()?.trimEnd('.') ?: return null
            return when (s) {
                "₴", "грн", "гривень", "гривні", "uah" -> UAH
                "€", "eur" -> EUR
                "$", "usd" -> USD
                "£", "gbp" -> GBP
                "zł", "pln" -> PLN
                "nok" -> NOK
                "sek" -> SEK
                "dkk" -> DKK
                "chf" -> CHF
                "kč", "czk" -> CZK
                else -> null
            }
        }
    }
}

object Money {
    private val spaces = Regex("[\\s\\u00A0\\u202F\\u2009\\u2007'’]")
    private val currency = Regex("₴|грн\\.?|uah|€|eur|\\$|usd|£|gbp|zł|pln|chf|nok|sek|dkk|kč|czk|kr", RegexOption.IGNORE_CASE)
    private val grouped = Regex("[1-9]\\d{0,2}([.,])\\d{3}(\\1\\d{3})*")

    /** Parses "1 004,46", "1,004.46", "1.004,46", "1 500 ₴" or "−12" into minor units; null if it is not an amount. */
    fun parseMinor(raw: String): Long? {
        var s = raw.replace(spaces, "").replace(currency, "").replace('−', '-').replace('–', '-')
        val sign = if (s.startsWith("-")) "-" else ""
        s = s.removePrefix("-").removePrefix("+")
        if (s.isEmpty() || !s.all { it.isDigit() || it == '.' || it == ',' } || !s.any { it.isDigit() }) return null
        val lastSep = s.indexOfLast { it == '.' || it == ',' }
        if (lastSep >= 0) {
            val int = s.substring(0, lastSep)
            val sep = s[lastSep]
            s = when {
                // Only grouping separators: "1,500", "1.000.000".
                grouped.matches(s) && (s.count { it == sep } > 1 || s.length - lastSep - 1 == 3) -> s.filter { it.isDigit() }
                int.all { it.isDigit() } || grouped.matches(int) -> int.filter { it.isDigit() }.ifEmpty { "0" } + "." + s.substring(lastSep + 1)
                else -> return null
            }
        }
        return runCatching {
            BigDecimal(sign + s).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
        }.getOrNull()
    }

    /** Machine amounts like "12.500" or "-3.4" from bank APIs: the dot is always decimal. */
    fun parseDecimal(raw: String): Long? = runCatching {
        BigDecimal(raw.trim()).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
    }.getOrNull()

    fun toDecimal(minor: Long): BigDecimal = BigDecimal.valueOf(minor, 2)

    private fun symbols(decimal: Char) = DecimalFormatSymbols(Locale.US).apply {
        groupingSeparator = ' '
        decimalSeparator = decimal
    }

    private val formatter = ThreadLocal.withInitial { DecimalFormat("#,##0.00", symbols(',')) }
    private val shortFormatter = ThreadLocal.withInitial {
        DecimalFormat("#,##0", symbols(',')).apply { roundingMode = RoundingMode.HALF_UP }
    }

    fun format(minor: Long, currency: Currency? = Currency.UAH, signed: Boolean = false): String {
        val sign = when {
            minor < 0 -> "−"
            signed && minor > 0 -> "+"
            else -> ""
        }
        val body = formatter.get().format(toDecimal(minor).abs())
        return if (currency == null) "$sign$body" else "$sign$body ${currency.symbol}"
    }

    /** Whole units, rounded half up; no sign when it rounds to zero. */
    fun formatShort(minor: Long, currency: Currency? = Currency.UAH): String {
        val whole = toDecimal(minor).abs().setScale(0, RoundingMode.HALF_UP)
        val sign = if (minor < 0 && whole.signum() != 0) "−" else ""
        val body = shortFormatter.get().format(whole)
        return if (currency == null) "$sign$body" else "$sign$body ${currency.symbol}"
    }

    fun convert(minor: Long, rate: Double): Long =
        BigDecimal.valueOf(minor).divide(BigDecimal.valueOf(rate), 0, RoundingMode.HALF_UP).toLong()

    fun multiply(minor: Long, rate: Double): Long =
        BigDecimal.valueOf(minor).multiply(BigDecimal.valueOf(rate)).setScale(0, RoundingMode.HALF_UP).toLong()
}
