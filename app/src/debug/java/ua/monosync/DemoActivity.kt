package ua.monosync

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
        if (intent.hasExtra("scale")) ua.monosync.ui.components.UiScale.save(this, intent.getIntExtra("scale", 100))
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
                upsert(AccountEntity("c", "Долар", "c", "black", currency = 840, balance = 84_210, confirmed = true, sortOrder = 2, skin = "note:usd"))
                upsert(AccountEntity("j", "Відпустка", "j", "jar", balance = 1_842_300, goal = 4_000_000, confirmed = true))
                upsert(AccountEntity("j2", "Банка «Подарунки»", "j2", "jar", currency = 978, balance = 42_000, goal = 60_000, confirmed = true, sortOrder = 1))
            }
            repo.db.categories().run {
                for (i in 0 until 50) if (all().isEmpty()) kotlinx.coroutines.delay(100)
                val all = all()
                if (all.isNotEmpty() && all.none { it.budget != null }) upsert(all.take(5).map { it.copy(budget = 350_000) })
            }
            if (intent.getBooleanExtra("marks", false) && repo.db.transactions().byMonoId("lb1") == null) {
                fun op(id: String, h: Int, sum: Long, name: String, mcc: Int, extra: ua.monosync.core.Extra = ua.monosync.core.Extra.NONE) = TransactionEntity(monoId = id, accountId = "a", time = System.currentTimeMillis() - h * 60_000L, amount = sum, currency = 980, description = name, mcc = mcc, kind = if (sum < 0) Kind.EXPENSE else Kind.INCOME, source = Source.API, syncState = SyncState.SKIPPED, extra = extra.toJson())
                listOf(
                    op("lb1", 50, -90_000, "Пузата хата", 5812, ua.monosync.core.Extra(shares = ua.monosync.core.Extra.evenly(-90_000, listOf("Іван", "Оля")))),
                    op("lb2", 40, -240_000, "Rozetka", 5732), op("lb3", 30, 60_000, "Rozetka", 5732), op("lb4", 20, 30_000, "Іван П.", 4829),
                ).forEach { repo.db.transactions().insert(it) }
                repo.settings.setMarks { mapOf("Карпати" to ua.monosync.core.MarkDays(java.time.LocalDate.now().minusDays(2), java.time.LocalDate.now().plusDays(4)).toString()) }
                repo.settings.setDebts { mapOf("debt:1" to ua.monosync.core.Owed("Максим", 200_000, 980, System.currentTimeMillis() - 40 * 86_400_000L, "Позичив на ремонт").toJson()) }
            }
            if (intent.getBooleanExtra("bank", false)) {
                val id = "ua:privat:7788:UAH"
                repo.db.accounts().upsert(AccountEntity(id, "Універсальна", "privat:7788", "bank", balance = 412_050, confirmed = true, sortOrder = 5))
                if (repo.db.transactions().byMonoId("bank0") == null) repo.db.transactions().insert(
                    TransactionEntity(monoId = "bank0", accountId = id, time = now - 3600_000L, amount = -64_000, currency = 980, description = "ОККО", mcc = 5541, kind = Kind.EXPENSE, source = Source.API, syncState = SyncState.SKIPPED),
                )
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
            if (intent.getBooleanExtra("twice", false)) listOf("a", "a", "b").forEachIndexed { i, card ->
                repo.db.transactions().insert(
                    TransactionEntity(accountId = card, time = now + 60_000L * i, amount = -31_700, currency = 980, description = "Фора", mcc = 5411, kind = Kind.EXPENSE, source = Source.NOTIFICATION, syncState = SyncState.SKIPPED),
                )
            }
            if (intent.getBooleanExtra("vape", false) && repo.db.transactions().byMonoId("v0") == null) {
                repo.addLocalCategory("Вейпи", null, null)
                repo.db.transactions().insert(TransactionEntity(monoId = "v0", accountId = "a", time = now, amount = -42_000, currency = 980, description = "VapeCity", mcc = 5993, kind = Kind.EXPENSE, source = Source.API, syncState = SyncState.SKIPPED))
                repo.sorter.update { it.with(mapOf("c|вейпи" to "vape*,картридж*")) }
            }
            if (intent.getBooleanExtra("moneygram", false)) repo.db.transactions().insert(
                TransactionEntity(
                    monoId = "mg", accountId = "a", time = System.currentTimeMillis() + 2000, amount = 200_000, currency = 980, description = "WESTERN UNION", mcc = 4829,
                    kind = Kind.INCOME, source = Source.API, syncState = SyncState.SKIPPED,
                ),
            )
            repo.db.subscriptions().insert(SubscriptionEntity(key = "netflix", name = "Netflix", amount = 29_900, currency = 980, accountId = "a", period = "MONTHLY", lastCharge = now, nextCharge = now + 20 * 86_400_000L, manual = true))
            if (intent.getBooleanExtra("insights", false)) insights(repo, now)
            if (intent.getBooleanExtra("payday", false)) {
                val day = java.time.LocalDate.now().minusDays(6).dayOfMonth
                repo.sorter.update { it.salary(ua.monosync.core.Salary(980, ua.monosync.core.PayPart(9_000_000, 9_500_000, setOf(day)))) }
                ua.monosync.sync.askSalary(this@DemoActivity)
            }
            if (intent.getBooleanExtra("files", false)) { files(); limits(repo, now) }
            if (intent.getBooleanExtra("news", false)) {
                ua.monosync.sync.tellOdd(repo)
                androidx.work.WorkManager.getInstance(this@DemoActivity).enqueue(
                    androidx.work.OneTimeWorkRequestBuilder<ua.monosync.sync.WeekWorker>().setInputData(androidx.work.workDataOf("from" to "${java.time.LocalDate.now().with(java.time.DayOfWeek.MONDAY)}")).build(),
                )
            }
            intent.getStringExtra("load")?.let { how ->
                (application as MonoSyncApp).scope.launch {
                    kotlinx.coroutines.delay(7000)
                    val run = ua.monosync.common.Loads.start(pc = how != "file", exact = true)
                    for (i in 1..60) { kotlinx.coroutines.delay(400); run.part(i / 80f) }
                    run.end(how != "bad")
                    android.util.Log.i("monosync", "TITLE $how over")
                }
            }
            if (intent.getBooleanExtra("pc", false)) runCatching { FakePc.check(application as MonoSyncApp) }.onFailure { android.util.Log.e("monosync", "PC-SYNC FAILED", it) }
        }
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    /** Four months of a usual life with one purchase charged twice. */
    private suspend fun insights(repo: ua.monosync.data.Repository, now: Long) {
        if (repo.db.transactions().byMonoId("y0") != null) return
        val groups = repo.db.categories().all().associate { it.groupKey to it.id }
        val shops = listOf(Triple("АТБ", 38_000L, 5411), Triple("Aroma Kava", 8_500L, 5814), Triple("WOG", 120_000L, 5541), Triple("Puzata Hata", 24_000L, 5812), Triple("Нова пошта", 9_000L, 4215))
        var n = 0
        suspend fun add(name: String, sum: Long, mcc: Int, time: Long, to: String? = null) = repo.db.transactions().insert(
            TransactionEntity(
                monoId = "y${n++}", accountId = "a", time = time, amount = sum, currency = 980, description = name, mcc = mcc, transferAccountId = to,
                categoryId = if (sum > 0 || to != null) null else groups[ua.monosync.core.Mcc.group(mcc)?.key],
                kind = if (to != null) Kind.TRANSFER else if (sum > 0) Kind.INCOME else Kind.EXPENSE, source = Source.API, syncState = SyncState.SKIPPED,
            ),
        )
        for (d in 0 until 125) {
            val t = now - d * 86_400_000L - 3_600_000L
            val (name, sum, mcc) = shops[d % shops.size]
            add(name, -sum - d * 31, mcc, t)
            if (d % 30 == 12) add("Зарплата", 4_250_000, 0, t)
            if (d % 30 == 20) add("Поповнення «Відпустка»", -300_000, 4829, t, "j")
        }
        add("Comfy", -249_900, 5732, now - 7_500_000L)
        add("Comfy", -249_900, 5732, now - 7_440_000L)
    }

    private suspend fun limits(repo: ua.monosync.data.Repository, now: Long) = runCatching {
        val a = repo.db.accounts().byId("a")!!
        fun item(id: String, ago: Long, sum: Long, balance: Long) = ua.monosync.data.remote.MonoStatementItem(id, now / 1000 - ago, amount = sum, balance = balance)
        val items = listOf(item("q1", 7200, -10_000, 1_460_000), item("q2", 3600, -5_000, 1_255_000))
        repeat(2) { check(repo.limitsOf(a, items) == listOf(1_200_000L, 1_000_000L)) }
        val rows = repo.db.transactions().limitRows("a")
        check(rows.size == 1 && rows[0].amount == -200_000L) { "rows ${rows.size}" }
        val told = now - 90 * 60_000L
        check(repo.ingestNotification("limit", told, "Кредитний ліміт змінено", "Тепер він 10 000₴") == ua.monosync.data.Repository.IngestResult.LimitNews)
        repo.limitsOf(a, items)
        check(repo.db.transactions().limitRows("a").single().time == told) { "time" }
        android.util.Log.i("monosync", "LIMITS OK")
        cards(repo, now - 100 * 60_000L)
    }.onFailure { android.util.Log.e("monosync", "LIMITS FAILED", it) }

    /** A transfer whose rate comes only with the statement, and a fee taken for the name. */
    private suspend fun cards(repo: ua.monosync.data.Repository, at: Long) {
        val txs = repo.db.transactions()
        val s = repo.settings.current()
        suspend fun push(acc: String, sum: Long, cur: Int, name: String, raw: String) = txs.insert(TransactionEntity(accountId = acc, time = at, amount = sum, currency = cur, description = name,
            kind = if (sum > 0) Kind.INCOME else Kind.EXPENSE, rawText = raw, source = Source.NOTIFICATION, syncState = SyncState.SKIPPED))
        val ids = listOf(
            push("c", -200, 840, "Переказ на картку", ""), push("b", 9_580, 980, "З доларової картки", ""),
            push("a", -200_635, 980, "Комісія 6,00 грн", "2 006.35₴\n💸 Комісія 6,00 грн\nBro\nЗ Чорної картки"),
        )
        suspend fun bank(acc: String, id: String, sum: Long, op: Long, cur: Int) =
            repo.applyStatementItem(repo.db.accounts().byId(acc)!!, ua.monosync.data.remote.MonoStatementItem(id, at / 1000, "Переказ", amount = sum, operationAmount = op, currencyCode = cur), 0, s)
        bank("c", "p1", -200, -9_580, 980); bank("b", "p2", 9_580, 200, 840)
        repo.tidy(at + 60_000L)
        val (out, inc, fee) = ids.map { txs.byId(it)!! }
        check(out.kind == Kind.TRANSFER && out.transferAccountId == "b" && inc.deleted) { "transfer ${out.kind} ${inc.deleted}" }
        check(fee.description == "Bro" && fee.comment == "Комісія 6,00 грн") { "fee ${fee.description} ${fee.comment}" }
        // The sum sent to a friend from one card is the same as the one moved from another.
        repo.db.accounts().upsert(AccountEntity("w", "Дія", "w", "madeInUkraine", confirmed = true))
        val sent = push("a", -10_000, 980, "Переказ на картку", ""); val got = push("c", 206, 840, "З Чорної картки", ""); val friend = push("w", -10_000, 980, "Bro", "")
        txs.update(txs.byId(sent)!!.copy(operationAmount = -206, operationCurrency = 840))
        txs.update(txs.byId(got)!!.copy(operationAmount = 10_000, operationCurrency = 980, deleted = true))
        txs.update(txs.byId(friend)!!.copy(kind = Kind.TRANSFER, transferAccountId = "c", operationAmount = -206, operationCurrency = 840))
        repeat(2) { repo.tidy(at + 60_000L) }
        val move = txs.byId(sent)!!; val gift = txs.byId(friend)!!
        check(move.transferAccountId == "c" && txs.byId(got)!!.deleted) { "right ${move.kind} ${move.transferAccountId}" }
        check(gift.kind == Kind.EXPENSE && gift.transferAccountId == null && gift.operationAmount == null) { "wrong ${gift.kind}" }
        listOf(sent, friend).forEach { txs.byId(it)?.let { t -> repo.deleteTransaction(t) } }
        // A push that named no card was put on one nobody uses; the statement knows the right one.
        repo.db.accounts().upsert(repo.db.accounts().byId("w")!!.copy(fromApi = true, lastStatementAt = at + 40 * 60_000L))
        val lost = push("w", -12_300, 980, "Bro", "")
        val real = txs.insert(TransactionEntity(monoId = "p3", accountId = "a", time = at + 5_000, amount = -12_300, currency = 980, description = "Bro", kind = Kind.EXPENSE, source = Source.API, syncState = SyncState.SKIPPED))
        repo.tidy(at + 40 * 60_000L)
        check(txs.byId(lost)?.deleted != false && txs.byId(real)?.deleted == false) { "lost ${txs.byId(lost)?.deleted}" }
        txs.byId(real)?.let { repo.deleteTransaction(it) }
        repo.db.accounts().delete("w")
        // Another bank is never guessed for a push of Mono and never gives its rows to a statement of Mono.
        repo.db.accounts().upsert(AccountEntity("ua:privat:1:UAH", "Приват", "ua:privat:1:UAH", "black", confirmed = true))
        val far = at - 3 * 3600_000L
        repeat(3) { i -> txs.insert(TransactionEntity(monoId = "imp:w$i", accountId = "ua:privat:1:UAH", time = far + i, amount = -700, currency = 980, description = "АТБ", kind = Kind.EXPENSE, source = Source.IMPORT, syncState = SyncState.SKIPPED)) }
        val other = txs.insert(TransactionEntity(accountId = "ua:privat:1:UAH", time = far, amount = -5_100, currency = 980, description = "Сільпо", kind = Kind.EXPENSE, source = Source.NOTIFICATION, syncState = SyncState.SKIPPED))
        val jar = txs.insert(TransactionEntity(accountId = "a", transferAccountId = "j", time = far, amount = -5_200, currency = 980, description = "Поповнення банки", kind = Kind.TRANSFER, source = Source.NOTIFICATION, syncState = SyncState.SKIPPED))
        suspend fun row(id: String, acc: String, name: String, sum: Long) = repo.applyStatementItem(repo.db.accounts().byId(acc)!!, ua.monosync.data.remote.MonoStatementItem(id, far / 1000, name, amount = sum), 0, s)
        row("p4", "a", "Рукавичка", -5_100); row("p5", "b", "Поповнення «Відпустка»", -5_200)
        check(txs.byId(other)!!.accountId == "ua:privat:1:UAH" && txs.byMonoId("p4") != null) { "other bank" }
        check(txs.byId(jar)!!.let { it.accountId == "b" && it.monoId == "p5" && it.transferAccountId == "j" }) { "jar ${txs.byId(jar)}" }
        listOf("p4", "p5", "imp:w0", "imp:w1", "imp:w2").forEach { id -> txs.byMonoId(id)?.let { repo.deleteTransaction(it) } }
        repo.db.accounts().delete("ua:privat:1:UAH")
        ids.forEach { txs.byId(it)?.let { t -> repo.deleteTransaction(t) } }
        android.util.Log.i("monosync", "CARDS OK")
    }

    private suspend fun files() = runCatching {
        val app = application as MonoSyncApp
        val f = java.io.File(cacheDir, "check.monosync")
        val files = ua.monosync.data.Files(this)
        files.save(android.net.Uri.fromFile(f))
        val copy = files.open(android.net.Uri.fromFile(f))
        val had = app.repo.db.transactions().range(0, Long.MAX_VALUE).size
        val gone = app.repo.db.transactions().byMonoId("y3")
        gone?.let { app.repo.deleteTransaction(it) }
        files.restore(copy)
        val now = app.repo.db.transactions().range(0, Long.MAX_VALUE).size
        val today = java.time.LocalDate.now()
        val out = listOf(false, true).map { pdf -> java.io.File(cacheDir, "check").let { o -> files.export(android.net.Uri.fromFile(o), today.minusMonths(3), today, pdf); o.length() } }
        android.util.Log.i("monosync", "FILES copy ${f.length()} rows $had -> $now of ${copy.data.txs.size}, xlsx ${out[0]}, pdf ${out[1]}")
    }.onFailure { android.util.Log.e("monosync", "FILES FAILED", it) }
}
