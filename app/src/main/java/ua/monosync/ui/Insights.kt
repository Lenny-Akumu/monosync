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
import ua.monosync.core.ai.AiTx
import java.time.LocalDate
import java.time.ZoneId

/** The data of the insights, counted away from the screen. */
class Insights(val txs: List<AiTx>, val accounts: List<AiAccount>, val subs: List<AiSub>, val loans: List<LoanState>) {
    private val today = LocalDate.now()
    val years: Set<Int> = txs.mapTo(HashSet()) { it.day(ZoneId.systemDefault()).year }
    val free: Map<Currency, Free> = accounts.map { it.currency }.distinct().mapNotNull { c -> Forecast.free(accounts, txs, subs, loans, c, today)?.let { c to it } }.toMap()
    val dues: List<Due> = Forecast.dues(subs, loans, today, today.plusDays(7)).take(4)
    val odds: List<Odd> = Oddities.find(txs, System.currentTimeMillis())
}

/** What the home pages need for their insight cards. */
class InsightDoor(val data: Insights?, val calm: Set<String>, val hide: (String) -> Unit, val open: (String) -> Unit, val openOdd: (Odd) -> Unit)

val LocalInsights = staticCompositionLocalOf<InsightDoor?> { null }
