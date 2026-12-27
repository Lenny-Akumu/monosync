package ua.monosync

import android.util.Log
import ua.monosync.core.sync.*
import ua.monosync.data.db.Kind

/** Emulator check: a made-up PC inside the app itself, the exchange goes through real sockets and the real database. */
object FakePc {
    suspend fun check(app: MonoSyncApp) {
        val now = System.currentTimeMillis()
        var pc = Snapshot(
            "fake", listOf(SAccount("a", "Чорна", 980, "a", "black", live = true), SAccount("bank:privat:7777:UAH", "Приват •7777", 980, "bank:privat:7777:UAH", "bank", balance = 5_000, at = now)),
            listOf(
                STx("d0", "d0", "a", now, -48_600, 980, EXPENSE, "Сільпо", comment = "з ПК", edited = true),
                STx("pc1", "pc1", "bank:privat:7777:UAH", now - 60_000, -7_700, 980, EXPENSE, "Книгарня", category = "Книги"),
            ), categories = setOf("Книги"), budgets = mapOf("Книги" to 50_000L),
        )
        val key = Pairing.newKey()
        val server = LinkServer(key) { r ->
            val p = r.patch
            if (r.op == "pull") SyncReply(if (r.rev == pc.rev()) SyncReply.SAME else SyncReply.OK, pc)
            else if (p == null || r.rev != pc.rev()) SyncReply(SyncReply.CONFLICT)
            else {
                val fresh = p.txs.associateBy { it.id }
                pc = pc.copy(
                    accounts = pc.accounts.filter { a -> p.accounts.none { it.id == a.id } } + p.accounts,
                    txs = pc.txs.filter { it.id !in p.removed && it.id !in fresh } + fresh.values, removed = pc.removed + p.removed,
                    categories = pc.categories + p.categories - p.dropped, budgets = (pc.budgets + p.budgets).filterValues { it > 0 }, moreBudgets = (pc.moreBudgets + p.moreBudgets).filterValues { it > 0 }, subs = pc.subs + p.subs - p.unsubs, subInfo = pc.subInfo + p.subInfo,
                )
                SyncReply(SyncReply.OK, pc)
            }
        }
        val db = app.repo.db
        suspend fun step(name: String, ok: suspend () -> Boolean) {
            val ran = app.pc.run()
            val s = app.pc.status.value
            Log.i("monosync", "PC-SYNC $name ${if (ran && ok()) "OK" else "FAILED"} changes=${s.changes} error=${s.error} pc=${pc.txs.size}")
        }
        app.repo.secrets.setPairing(Pairing(listOf("127.0.0.1"), server.port, key, "DESKTOP"))
        step("first") {
            val book = db.transactions().byMonoId("pc1")
            book != null && book.accountId == "ua:privat:7777:UAH" && db.categories().all().any { it.id == book.categoryId && it.name == "Книги" && it.budget == 50_000L } &&
                db.transactions().byMonoId("d0")!!.comment == "з ПК" && pc.txs.count { it.bank?.startsWith("d") == true } == 7 && pc.accounts.any { it.id == "b" }
        }
        app.pc.run()
        step("quiet") { app.pc.status.value.changes == 0 }
        db.transactions().byMonoId("d1")!!.let { app.repo.saveTransaction(it.copy(comment = "з телефона")) }
        db.transactions().byMonoId("d2")!!.let { app.repo.deleteTransaction(it) }
        pc = pc.copy(subInfo = mapOf("netflix" to SSub("Кіно", 31_000, 980, "YEARLY", was = 29_900)))
        pc = pc.copy(txs = pc.txs.filter { it.id != "pc1" }, removed = pc.removed + "pc1")
        step("edits") {
            pc.txs.first { it.id == "d1" }.comment == "з телефона" && pc.txs.none { it.id == "d2" } && db.transactions().byMonoId("pc1")!!.deleted &&
                db.subscriptions().all().any { it.name == "Кіно" && it.amount == 31_000L && it.period == "YEARLY" } &&
                db.transactions().everything().none { it.kind == Kind.EXPENSE && !it.deleted && it.description == "Книгарня" }
        }
        if (server.port > 0) Log.i("monosync", "PC-SYNC done")
    }
}
