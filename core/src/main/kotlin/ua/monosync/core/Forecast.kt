package ua.monosync.core

import ua.monosync.core.ai.AiAccount
import ua.monosync.core.ai.AiSub
import ua.monosync.core.ai.AiTx
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** A charge that is about to come. */
data class Due(val name: String, val day: LocalDate, val sum: Long, val currency: Currency, val loan: Boolean = false, val id: String = "")

/** Money that can be spent until [until] without touching the bills and everyday needs. */
class Free(val currency: Currency, val balance: Long, val until: LocalDate, val payday: Boolean, val dues: List<Due>, val usual: Long, today: LocalDate, val salary: Salary? = null, val next: Payday? = null, val earned: Long = 0) {
    val days = ChronoUnit.DAYS.between(today, until).toInt().coerceAtLeast(1)
    val subs = dues.filter { !it.loan }.sumOf { it.sum }
    val loans = dues.filter { it.loan }.sumOf { it.sum }
    val left = balance - subs - loans - usual
    val perDay = left.coerceAtLeast(0) / days
}

object Forecast {
    private val needs = setOf("groceries", "transport", "fuel", "health", "utilities", "mobile", "pets")
    private val everyday = Mcc.groups.filter { it.key in needs }

    /** Subscriptions and loan payments up to [until], the nearest first. A late one counts as due today. */
    fun dues(subs: List<AiSub>, loans: List<LoanState>, today: LocalDate, until: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<Due> {
        val list = ArrayList<Due>()
        subs.filter { it.next > 0 }.forEach { s ->
            var t = s.next
            val period = Period.byName(s.period.uppercase())
            for (i in 0 until 60) {
                val day = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
                if (day > until) break
                if (day >= today.minusDays(5)) list += Due(s.name, maxOf(day, today), s.amount, s.currency, id = "sub:${s.name}")
                t = period.next(t, zone)
            }
        }
        loans.filter { !it.done }.forEach { l ->
            l.schedule.drop(l.paidCount).filter { it.day <= until }.forEachIndexed { i, p ->
                list += Due(l.loan.name, maxOf(p.day, today), if (i == 0) l.nextSum else p.sum, l.cur, true, l.loan.id)
            }
        }
        return list.sortedWith(compareBy({ it.day }, { -it.sum }))
    }

    fun isNeed(category: String?): Boolean = category != null && everyday.any { Mcc.matchCategory(it, listOf(category)) { n -> n } != null }

    fun free(accounts: List<AiAccount>, txs: List<AiTx>, subs: List<AiSub>, loans: List<LoanState>, currency: Currency, today: LocalDate, zone: ZoneId = ZoneId.systemDefault(), salary: Salary? = null, pays: Set<String> = emptySet(), book: ua.monosync.core.ai.SortBook? = null): Free? {
        val mine = accounts.filter { it.type != "jar" && it.currency == currency && it.balance != null }
        if (mine.isEmpty()) return null
        val own = txs.filter { it.currency == currency }
        val incomes = own.filter { it.isIn && it.day(zone) > today.minusMonths(5) }.map { it.day(zone) to it.amount }
        val plan = salary?.takeIf { it.currency == currency }
        val next = plan?.next(own.filter { it.id in pays }, today, zone, book)
        val payday = if (plan != null || incomes.map { it.first.withDayOfMonth(1) }.distinct().size < 2) null else Planner.payday(incomes)
        val until = next?.day ?: payday?.let { Planner.nextPayday(it, today) } ?: today.withDayOfMonth(1).plusMonths(1)
        // The payday itself is not counted: its bills are paid from the new money.
        val dues = dues(subs, loans, today, until.minusDays(1), zone).filter { it.currency == currency }

        val bills = subs.mapTo(HashSet()) { SubscriptionDetector.key(it.name) } + loans.flatMap { it.loan.match }
        val past = own.filter { it.isOut && it.day(zone) in today.minusDays(60)..today.minusDays(1) }
        val span = past.minOfOrNull { it.day(zone) }?.let { ChronoUnit.DAYS.between(it, today) } ?: 0
        val perDay = if (span < 14) 0 else past.filter { it.key !in bills }.sumOf { t -> t.parts.entries.sumOf { (c, v) -> if (isNeed(c)) v else 0 } } / span
        val days = ChronoUnit.DAYS.between(today, until).coerceAtLeast(1)
        return Free(currency, mine.sumOf { it.balance ?: 0 }, until, next != null || payday != null, dues, perDay * days, today, plan, next, own.filter { it.id in pays && it.day(zone) >= today.withDayOfMonth(1) }.sumOf { it.amount })
    }
}
