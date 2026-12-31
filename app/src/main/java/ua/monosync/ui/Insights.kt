package ua.monosync.ui

import androidx.compose.runtime.staticCompositionLocalOf
import ua.monosync.core.Currency
import ua.monosync.core.Due
import ua.monosync.core.Forecast
import ua.monosync.core.Free
import ua.monosync.core.LoanState
import ua.monosync.core.Odd
import ua.monosync.core.Oddities
import ua.monosync.core.ai.AiAccount
import ua.monosync.core.ai.AiSub
import ua.monosync.core.Salary
import ua.monosync.core.ai.AiTx
import ua.monosync.core.ai.SortBook
import java.time.LocalDate
import java.time.ZoneId

/** The data of the insights, counted away from the screen. */
class Insights(val txs: List<AiTx>, val accounts: List<AiAccount>, val subs: List<AiSub>, val loans: List<LoanState>, private val book: SortBook = SortBook()) {
    private val today = LocalDate.now()
    val years: Set<Int> = txs.mapTo(HashSet()) { it.day(ZoneId.systemDefault()).year }
    val salary: Salary? = book.salary
    /** Ids of the operations that are the salary. */
    val pays: Set<String> = Salary.find(txs, salary, book)
    val payday: ua.monosync.core.Payday? = salary?.next(txs.filter { it.id in pays }, today, book = book)
    /** A payday that has passed with nothing like the salary, and what could be it. */
    val missed: Pair<ua.monosync.core.Missed, List<AiTx>>? = salary?.missed(txs.filter { it.id in pays }, book, java.time.LocalDateTime.now())?.let { it to Salary.like(it, txs, pays, book) }
    /** Days left to the next salary. */
    val payIn: Long? = payday?.let { java.time.temporal.ChronoUnit.DAYS.between(today, it.day) }
    /** The salary of this month, for work that is paid after every shift. */
    val earned: Long? = salary?.takeIf { payday == null }?.let { txs.filter { it.id in pays && it.day(ZoneId.systemDefault()) >= today.withDayOfMonth(1) }.sumOf { t -> t.amount } }
    fun salariesFor(s: Salary): List<AiTx> = Salary.find(txs, s, book).let { ids -> txs.filter { it.id in ids }.sortedByDescending { it.time } }
    val free: Map<Currency, Free> = accounts.map { it.currency }.distinct().mapNotNull { c -> Forecast.free(accounts, txs, subs, loans, c, today, salary = salary, pays = pays, book = book)?.let { c to it } }.toMap()
    val dues: List<Due> = Forecast.dues(subs, loans, today, today.plusDays(7)).take(4)
    val odds: List<Odd> = Oddities.find(txs, System.currentTimeMillis())
}

/** What the home pages need for their insight cards. */
class InsightDoor(val data: Insights?, val calm: Set<String>, val hide: (String) -> Unit, val open: (String) -> Unit, val openOdd: (Odd) -> Unit)

val LocalDoubles = androidx.compose.runtime.compositionLocalOf<Set<Long>> { emptySet() }
val LocalInsights = staticCompositionLocalOf<InsightDoor?> { null }
