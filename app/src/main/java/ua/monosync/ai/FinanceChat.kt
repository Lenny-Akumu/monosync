package ua.monosync.ai

import ua.monosync.BuildConfig
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.ai.AiAccount
import ua.monosync.core.ai.AiConfig
import ua.monosync.core.ai.AiSub
import ua.monosync.core.ai.AiTx
import ua.monosync.core.ai.FinanceData
import ua.monosync.data.AppSettings
import ua.monosync.data.db.AppDatabase
import ua.monosync.data.db.Kind
import ua.monosync.data.db.bill
import ua.monosync.data.db.cur
import ua.monosync.data.db.parts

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

class RoomFinance(private val db: AppDatabase) : FinanceData {
    override suspend fun accounts() = db.accounts().all().filter { !it.hidden }.map { AiAccount(it.name, it.type ?: "card", it.balance, it.creditLimit, it.cur) }

    override suspend fun transactions(from: Long, to: Long): List<AiTx> {
        val accounts = db.accounts().all().associate { it.id to it.name }
        val cats = db.categories().all().associate { it.id to it.name }
        return db.transactions().range(from, to).map {
            AiTx(
                it.time, it.amount, currency(it.currency), it.description, cats[it.categoryId], accounts[it.accountId], it.comment, it.kind == Kind.TRANSFER,
                parts = it.parts.entries.groupBy({ p -> cats[p.key] }, { p -> p.value }).mapValues { p -> p.value.sum() },
                items = it.bill?.let { b -> b.items.map { i -> "${i.name}: ${Money.format(i.amount, b.currency)}" } }.orEmpty(),
            )
        }
    }

    override suspend fun subscriptions() = db.subscriptions().all().filter { !it.dismissed }
        .map { AiSub(it.name, it.amount, currency(it.currency), it.period.lowercase(), it.nextCharge) }

    private fun currency(iso: Int) = Currency.byIso(iso) ?: Currency.UAH
}
