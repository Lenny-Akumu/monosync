package ua.monosync.core

import ua.monosync.core.ai.AiTx
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

enum class OddKind { TWICE, JUMP, PRICE }

/** Something in the operations worth a second look; [key] stays the same between checks. */
class Odd(val key: String, val kind: OddKind, val title: String, val text: String, val tx: String? = null, val category: String? = null, val time: Long = 0)

object Oddities {
    private const val MIN = 60_000L
    private const val DAY = 24 * 3600_000L
    private val rides = Mcc.groups.filter { it.key in setOf("transport", "taxi", "transfers", "cash") }

    fun find(txs: List<AiTx>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Odd> = twice(txs, now) + prices(txs, now) + jumps(txs, now, zone)

    /** The same sum taken twice within minutes in a place where that is not a habit. */
    fun twice(txs: List<AiTx>, now: Long): List<Odd> {
        val out = txs.filter { it.isOut && it.key.length >= 3 && now - it.time < 200 * DAY }
        val back = txs.filter { it.isIn && now - it.time < 10 * DAY }
        fun same(a: AiTx, b: AiTx) = a.amount == b.amount && a.currency == b.currency && a.accountId == b.accountId && a.key == b.key && abs(a.time - b.time) <= 10 * MIN
        return out.filter { now - it.time < 4 * DAY }.groupBy { it.key }.flatMap { (key, fresh) ->
            val all = out.filter { it.key == key }.sortedBy { it.time }
            val pairs = all.zipWithNext().filter { (a, b) -> same(a, b) }
            if (pairs.any { (_, b) -> now - b.time >= 4 * DAY }) return@flatMap emptyList()
            pairs.filter { (_, b) -> b in fresh }.mapNotNull { (a, b) ->
                val c = b.currency
                if (Mcc.groupForMerchant(b.description) in rides || b.category?.let { n -> rides.any { Mcc.matchCategory(it, listOf(n)) { x -> x } != null } } == true) return@mapNotNull null
                if (back.any { it.amount == -b.amount && it.currency == c && it.time >= a.time }) return@mapNotNull null
                Odd("twice:${b.id}", OddKind.TWICE, "Схоже на подвійне списання", "${b.description}: двічі по ${Money.format(-b.amount, c)} за кілька хвилин", b.id, time = b.time)
            }.takeLast(1)
        }
    }

    /** A regular payment that became dearer with its last charge. */
    fun prices(txs: List<AiTx>, now: Long): List<Odd> {
        val out = txs.filter { it.isOut && now - it.time < 420 * DAY }
        val charges = out.map { Charge(it.description, it.time, -it.amount, it.currency.iso, it.accountId, it.category?.contains("підпис", true) == true) }
        return SubscriptionDetector.detect(charges, now).filter { it.charges >= 2 && now - it.lastCharge < 10 * DAY }.mapNotNull { s ->
            val root = SubscriptionDetector.root(s.key)
            val c = Currency.byIso(s.currencyIso) ?: return@mapNotNull null
            val was = charges.filter { it.currencyIso == s.currencyIso && SubscriptionDetector.root(SubscriptionDetector.key(it.name)) == root && it.time < s.lastCharge - 3 * DAY && abs(it.amountMinor - s.amountMinor) <= s.amountMinor / 2 }
                .maxByOrNull { it.time }?.amountMinor ?: return@mapNotNull null
            // Many purchases a month are a shop, not a bill.
            if (charges.count { SubscriptionDetector.root(SubscriptionDetector.key(it.name)) == root && now - it.time < 95 * DAY } > 5) return@mapNotNull null
            if (s.amountMinor <= was + maxOf(was / 50, 1)) return@mapNotNull null
            Odd("price:$root:${s.amountMinor}", OddKind.PRICE, "${s.name} подорожчала", "Було ${Money.format(was, c)}, тепер ${Money.format(s.amountMinor, c)} (+${(s.amountMinor - was) * 100 / was}%).", time = s.lastCharge)
        }
    }

    /** A category that this month runs far ahead of the same days of the months before. */
    fun jumps(txs: List<AiTx>, now: Long, zone: ZoneId): List<Odd> {
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        if (today.dayOfMonth < 8) return emptyList()
        val month = YearMonth.from(today)
        val out = txs.filter { it.isOut }
        fun spent(m: YearMonth, l: List<AiTx>) = l.filter { val d = it.day(zone); YearMonth.from(d) == m && d.dayOfMonth <= today.dayOfMonth }
            .flatMap { it.parts.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.sum() }
        return out.filter { it.day(zone) >= month.minusMonths(3).atDay(1) }.groupBy { it.currency }.flatMap { (c, l) ->
            val first = l.minOf { it.day(zone) }
            val past = (1L..3L).map { month.minusMonths(it) }.filter { it.atDay(1) >= first.withDayOfMonth(1) }.map { spent(it, l) }.filter { it.isNotEmpty() }
            if (past.size < 2) return@flatMap emptyList()
            val all = past.sumOf { it.values.sum() } / past.size
            spent(month, l).filter { it.key != null }.map { (cat, v) -> Triple(cat!!, v, past.sumOf { it[cat] ?: 0 } / past.size) }
                .filter { (_, v, was) -> was > 0 && v > was * 17 / 10 && v - was > all / 8 }.sortedByDescending { it.second - it.third }.take(2)
                .map { (cat, v, was) ->
                    Odd("jump:$month:${c.iso}:$cat", OddKind.JUMP, "«$cat»: цього місяця більше, ніж завжди", "Вже ${Money.formatShort(v, c)}, а зазвичай на цей день ${Money.formatShort(was, c)}", category = cat, time = now)
                }
        }
    }
}
