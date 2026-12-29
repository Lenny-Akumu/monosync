package ua.monosync.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs

enum class SlipNote { SUM, DATE, CARD, CURRENCY }

/** The operation a slip is compared with. [sum] came to the card, [given] left the cash box when it has another currency; [own] is typed by the user, not reported by a bank. */
class SlipOp(
    val sum: Long, val currency: Currency, val cash: Currency = currency, val given: Long = 0, val fee: Long = 0,
    val time: Long, val card: String? = null, val own: Boolean = false, val cards: Map<String, String> = emptyMap(),
)

/** What to change in the operation; null is what is right already. [notes] are left for the user to look at. */
data class SlipCheck(val sum: Long? = null, val given: Long? = null, val fee: Long? = null, val time: Long? = null, val card: String? = null, val notes: List<SlipNote> = emptyList()) {
    val changes get() = sum != null || given != null || fee != null || time != null || card != null
    val fine get() = !changes && notes.isEmpty()
}

/** What a receipt for cash put on a card says: a strip from a terminal or an A4 form from a bank. */
class CashSlip(val sum: Long?, val fee: Long?, val total: Long?, val currency: Currency?, val day: LocalDate?, val time: LocalTime?, val last4: String?) {
    val known get() = sum != null || total != null

    /** The sum without the fee, however it is printed. */
    private val net = when {
        sum == null -> total?.minus(fee ?: 0)
        total != null && total < sum -> total
        fee != null && total == sum -> sum - fee
        else -> sum
    }
    private val paidFee = fee ?: if (sum != null && total != null) abs(total - sum).takeIf { it > 0 } else null

    fun check(op: SlipOp, zone: ZoneId = ZoneId.systemDefault()): SlipCheck {
        val notes = ArrayList<SlipNote>()
        val cur = currency ?: op.cash
        var newSum: Long? = null; var newGiven: Long? = null; var newFee: Long? = null
        when {
            cur != op.cash && cur != op.currency -> notes += SlipNote.CURRENCY
            op.cash == op.currency -> {
                val held = listOfNotNull(sum, total, net).filter { it > op.sum }.minOrNull()?.minus(op.sum)
                when {
                    net == op.sum || paidFee != null && held == paidFee -> newFee = paidFee
                    op.own -> { newSum = net; newFee = paidFee }
                    // The bank has brought less than was given: the rest is the fee.
                    paidFee == null && held != null && held <= op.sum / 5 -> newFee = held
                    else -> notes += SlipNote.SUM
                }
            }
            cur == op.cash -> { newGiven = net; newFee = paidFee }
            net != op.sum -> if (op.own) newSum = net else notes += SlipNote.SUM
        }
        val was = Instant.ofEpochMilli(op.time).atZone(zone).toLocalDateTime()
        val at = day?.atTime(time ?: was.toLocalTime())
        val newTime = at?.takeIf { op.own && (day != was.toLocalDate() || time != null && abs(time.toSecondOfDay() - was.toLocalTime().toSecondOfDay()) > 5 * 60) }
        if (!op.own && day != null && abs(day.toEpochDay() - was.toLocalDate().toEpochDay()) > 3) notes += SlipNote.DATE
        var newCard: String? = null
        if (last4 != null && op.card != null && last4 != op.card) {
            if (op.own) newCard = op.cards[last4]
            if (newCard == null) notes += SlipNote.CARD
        }
        return SlipCheck(
            newSum?.takeIf { it != op.sum && it > 0 }, newGiven?.takeIf { it != op.given && it > 0 }, newFee?.takeIf { it != op.fee && it > 0 },
            newTime?.atZone(zone)?.toInstant()?.toEpochMilli(), newCard, notes,
        )
    }
}
