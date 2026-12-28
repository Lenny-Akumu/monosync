package ua.monosync

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.Source
import ua.monosync.data.db.SubscriptionEntity
import ua.monosync.data.db.SyncState
import ua.monosync.data.db.TransactionEntity
import ua.monosync.ui.MainActivity
import ua.monosync.ui.components.demoLean

/** Emulator check: fills the app with made-up data and opens it in the asked design. */
class DemoActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getStringExtra("lean")?.split(",")?.map { it.toFloat() }?.let { demoLean = Offset(it[0], it[1]) }
        val repo = (application as MonoSyncApp).repo
        runBlocking(Dispatchers.IO) {
            intent.getStringExtra("style")?.let { repo.settings.setHomeStyle(it) }
            intent.getStringExtra("cash")?.let { repo.settings.setCashLook(it) }
            intent.getStringExtra("accent")?.let { repo.settings.setAccent(it) }
            repo.settings.setSnow(false)
            if (intent.getBooleanExtra("token", false)) repo.secrets.setMonoToken("demo")
            repo.settings.setAiProvider("claude")
            repo.secrets.setAiKey("claude", "demo")
            val now = System.currentTimeMillis()
            repo.db.accounts().run {
                upsert(AccountEntity("a", "Чорна", "a", "black", maskedPan = "444111******4417", balance = 248_055, creditLimit = 1_000_000, confirmed = true))
                upsert(AccountEntity("b", "Біла", "b", "white", maskedPan = "444111******2048", balance = 312_400, confirmed = true, sortOrder = 1))
                upsert(AccountEntity("c", "Долар", "c", "black", currency = 840, balance = 84_210, confirmed = true, sortOrder = 2))
                upsert(AccountEntity("j", "Відпустка", "j", "jar", balance = 1_842_300, goal = 4_000_000, confirmed = true))
                upsert(AccountEntity("j2", "Банка «Подарунки»", "j2", "jar", currency = 978, balance = 42_000, goal = 60_000, confirmed = true, sortOrder = 1))
            }
            repo.db.categories().run {
                for (i in 0 until 50) if (all().isEmpty()) kotlinx.coroutines.delay(100)
                val all = all()
                if (all.isNotEmpty() && all.none { it.budget != null }) upsert(all.take(5).map { it.copy(budget = 350_000) })
            }
            if (intent.getBooleanExtra("loans", false)) {
                val day = java.time.LocalDate.now().minusMonths(3).plusDays(9).toEpochDay()
                repo.saveLoan(ua.monosync.core.Loan("l1", "Ноутбук", 980, 4_200_000, 420_000, 10, day, true, 4))
                repo.saveLoan(ua.monosync.core.Loan("l2", "Ремонт", 980, 12_000_000, 667_200, 24, day - 15, false, 3))
            }
            if (repo.db.transactions().byMonoId("d0") == null) listOf(
                Triple("Сільпо", -48_600L, 5411), Triple("Aroma Kava", -9_500L, 5814), Triple("Uklon", -17_300L, 4121),
                Triple("Зарплата", 4_250_000L, 0), Triple("Rozetka", -289_900L, 5732), Triple("Аптека 9-1-1", -36_250L, 5912), Triple("Netflix", -29_900L, 4899),
            ).forEachIndexed { i, (name, sum, mcc) ->
                repo.db.transactions().insert(
                    TransactionEntity(
                        monoId = "d$i", accountId = "a", time = now - i * 7 * 3600_000L, amount = sum, currency = 980, description = name, mcc = mcc,
                        kind = if (sum > 0) Kind.INCOME else Kind.EXPENSE, source = Source.API, syncState = SyncState.SKIPPED,
                    ),
                )
            }
            if (repo.db.transactions().byMonoId("m0") == null) listOf(
                Triple("На картку Долар", "c", -100_000L), Triple("Поповнення «Відпустка»", "j", -250_000L),
            ).forEachIndexed { i, (name, to, sum) ->
                repo.db.transactions().insert(
                    TransactionEntity(
                        monoId = "m$i", accountId = "a", time = now - (i + 1) * 1800_000L, amount = sum, currency = 980, description = name, transferAccountId = to, kind = Kind.TRANSFER,
                        operationAmount = if (to == "c") -2_050 else null, operationCurrency = if (to == "c") 840 else null, source = Source.API, syncState = SyncState.SKIPPED,
                    ),
                )
            }
            if (intent.getBooleanExtra("box", false)) {
                repo.setCash(ua.monosync.core.Currency.UAH, 125_000)
                // An ATM withdrawal has to land in the cash account: 1 250 + 500.
                repo.ingestNotification("atm", System.currentTimeMillis() + 1000, "Банкомат ПриватБанк", "−500.00₴\nБаланс 1 980.55₴")
            }
            if (intent.getBooleanExtra("vape", false) && repo.db.transactions().byMonoId("v0") == null) {
                repo.addLocalCategory("Вейпи", null, null)
                repo.db.transactions().insert(TransactionEntity(monoId = "v0", accountId = "a", time = now, amount = -42_000, currency = 980, description = "VapeCity", mcc = 5993, kind = Kind.EXPENSE, source = Source.API, syncState = SyncState.SKIPPED))
                repo.sorter.update { it.with(mapOf("c|вейпи" to "vape*,картридж*")) }
            }
            if (intent.getBooleanExtra("moneygram", false)) repo.db.transactions().insert(
                TransactionEntity(
                    monoId = "mg", accountId = "a", time = System.currentTimeMillis() + 2000, amount = 200_000, currency = 980, description = "MoneyGram", mcc = 4829,
                    kind = Kind.INCOME, source = Source.API, syncState = SyncState.SKIPPED,
                ),
            )
            repo.db.subscriptions().insert(SubscriptionEntity(key = "netflix", name = "Netflix", amount = 29_900, currency = 980, accountId = "a", period = "MONTHLY", lastCharge = now, nextCharge = now + 20 * 86_400_000L, manual = true))
            if (intent.getBooleanExtra("pc", false)) runCatching { FakePc.check(application as MonoSyncApp) }.onFailure { android.util.Log.e("monosync", "PC-SYNC FAILED", it) }
        }
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
