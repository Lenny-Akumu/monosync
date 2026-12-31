package ua.monosync.ai

import ua.monosync.data.db.more
import ua.monosync.BuildConfig
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.ai.AiAccount
import ua.monosync.core.ai.AiBudget
import ua.monosync.core.ai.AiConfig
import ua.monosync.core.ai.AiSub
import ua.monosync.core.ai.AiTx
import ua.monosync.core.ai.FinanceData
import ua.monosync.data.AppSettings
import ua.monosync.data.Repository
import ua.monosync.data.db.isCash
import ua.monosync.data.db.Kind
import ua.monosync.data.db.bill
import ua.monosync.data.db.cur
import ua.monosync.data.db.limits
import ua.monosync.data.db.parts
import ua.monosync.data.db.tagIds
import ua.monosync.data.db.spentByCategory
import java.time.LocalDate
import java.time.ZoneId

fun AppSettings.aiConfig(keys: Map<String, String>) = AiConfig(
    provider = aiProvider,
    key = keys[aiProvider].orEmpty(),
    model = aiModel,
    url = when {
        BuildConfig.SMOKE -> "http://127.0.0.1:8791"
        aiProvider == "custom" -> aiUrl
        else -> ""
    },
)

class RoomFinance(private val repo: Repository, private val about: suspend () -> Map<String, String> = { emptyMap() }) : FinanceData {
    private val db get() = repo.db
    override suspend fun status() = about() + ("categories" to db.categories().all().joinToString { it.name })

    override suspend fun salary() = repo.sorter.book.value.salary
    override suspend fun salaries(txs: List<AiTx>) = repo.sorter.book.value.let { b ->
        if (b.salary == null) emptySet() else ua.monosync.core.Salary.find(transactions(0, Long.MAX_VALUE), b.salary, b)
    }

    override suspend fun accounts() = db.accounts().all().filter { !it.hidden }.let { l ->
        val main = repo.settings.current().primaryAccountId
        l.map { AiAccount(it.name, if (it.isCash) "cash" else it.type ?: "card", it.balance, it.creditLimit, it.cur, it.id, it.id == main, it.maskedPan?.takeLast(4)) }
    }

    override suspend fun categories() = db.categories().all().associate { it.name to it.id }
    override suspend fun options() = repo.settings.current().options()
    override suspend fun budgetCurrency() = repo.settings.current().budgetCur

    override suspend fun transactions(from: Long, to: Long): List<AiTx> {
        val accounts = db.accounts().all().associate { it.id to it.name }
        val cats = db.categories().all().associate { it.id to it.name }
        return db.transactions().range(from, to).map {
            AiTx(
                it.time, it.amount, currency(it.currency), it.description, cats[it.categoryId], accounts[it.accountId], it.comment, it.kind == Kind.TRANSFER,
                parts = it.parts.entries.groupBy({ p -> cats[p.key] }, { p -> p.value }).mapValues { p -> p.value.sum() },
                items = it.bill?.let { b -> b.items.map { i -> "${i.name}: ${Money.format(i.amount, b.currency)}" } }.orEmpty(), id = it.id.toString(), tags = it.tagIds.mapNotNull(cats::get),
                accountId = it.accountId, otherId = it.transferAccountId, mcc = it.mcc, extra = it.more,
            )
        }
    }

    override suspend fun subscriptions() = db.subscriptions().all().filter { !it.dismissed }
        .map { AiSub(it.name, it.amount, currency(it.currency), it.period.lowercase(), it.nextCharge) }

    override suspend fun loans(): List<ua.monosync.core.LoanState> {
        val loans = db.loans().all().mapNotNull { runCatching { kotlinx.serialization.json.Json.decodeFromString<ua.monosync.core.Loan>(it.data) }.getOrNull() }
        if (loans.none { !it.gone }) return emptyList()
        return ua.monosync.core.Loans.all(loans,
        db.transactions().range(0, Long.MAX_VALUE).filter { it.kind == Kind.EXPENSE && it.amount < 0 }.map { ua.monosync.core.LoanOp(java.time.Instant.ofEpochMilli(it.time).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay(), it.description, -it.amount, it.currency) },
        LocalDate.now(),
    )
    }

    override suspend fun budgets(): List<AiBudget> {
        val main = repo.settings.current().budgetCur
        val from = LocalDate.now().withDayOfMonth(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val spent = db.transactions().range(from, Long.MAX_VALUE).filter { it.kind == Kind.EXPENSE }.groupBy { it.cur }.mapValues { it.value.spentByCategory() }
        return db.categories().all().flatMap { c -> c.limits(main).map { (cur, v) -> AiBudget(c.name, v, spent[cur]?.get(c.id)?.first ?: 0, cur) } }
    }

    private fun currency(iso: Int) = Currency.byIso(iso) ?: Currency.UAH
}
