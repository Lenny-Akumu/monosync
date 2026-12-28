package ua.monosync.core

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

object Exchange {
    /** "1 € = 48,78 ₴": the dearer currency is always the one. */
    fun rate(a: Long, ca: Currency, b: Long, cb: Currency): String? {
        if (ca == cb || a == 0L || b == 0L) return null
        val (small, big) = if (abs(a) < abs(b)) (a to ca) to (b to cb) else (b to cb) to (a to ca)
        val r = BigDecimal(abs(big.first)).divide(BigDecimal(abs(small.first)), if (abs(big.first) / abs(small.first) >= 5) 2 else 4, RoundingMode.HALF_UP)
        return "1 ${small.second.symbol} = ${r.toPlainString().replace('.', ',')} ${big.second.symbol}"
    }
}
