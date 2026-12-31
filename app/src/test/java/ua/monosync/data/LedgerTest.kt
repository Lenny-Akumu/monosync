package ua.monosync.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ua.monosync.core.Currency
import ua.monosync.data.db.cost
import ua.monosync.data.db.gain
import ua.monosync.data.db.more
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.AppDatabase
import ua.monosync.data.db.Kind
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.remote.MonoStatementItem
import java.util.Locale
import kotlin.random.Random

private const val MIN = 60_000L

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LedgerTest {
    private class Card(val id: String, val name: String, val from: String, val to: String, val key: String, val type: String, val cur: Int, var balance: Long)
    private data class Row(val from: String, val to: String?, val amount: Long)
    private class Push(val at: Long, val title: String, val text: String)

    private fun cards() = listOf(
        Card("b", "Чорна", "З Чорної картки", "На Чорну картку", "чорн", "black", 980, 500_000),
        Card("w", "Біла", "З Білої картки", "На Білу картку", "біл", "white", 980, 200_000),
        Card("d", "Дія", "З картки Дія", "На картку Дія", "дія", "madeInUkraine", 980, 100_000),
        Card("e", "Єврова", "З Єврової картки", "На Єврову картку", "євров", "black", 978, 30_000),
    )

    private class World(val seed: Int, val cards: List<Card>, val start: Long) {
        val rnd = Random(seed)
        val pushes = ArrayList<Push>()
        val bank = cards.associate { it.id to ArrayList<MonoStatementItem>() }
        val truth = ArrayList<Row>()
        var at = start
        private var n = 0

        private fun money(v: Long) = String.format(Locale.US, "%.2f", v / 100.0)
        private fun sign(c: Int) = if (c == 978) "€" else "₴"

        fun item(c: Card, amount: Long, title: String, op: Long = amount, cur: Int = c.cur, mcc: Int = 4829) {
            c.balance += amount
            bank.getValue(c.id) += MonoStatementItem("$seed-${n++}", at / 1000, title, mcc, amount = amount, operationAmount = op, currencyCode = cur, balance = c.balance)
        }

        fun buy(c: Card, sum: Long, shop: String, seen: Boolean = true, left: Boolean = true) {
            item(c, -sum, shop, mcc = 5411); truth += Row(c.id, null, -sum)
            if (seen) pushes += Push(at + 2000, "🛒 ${money(sum)}${sign(c.cur)}", shop + if (left) "\nБаланс ${money(c.balance)}${sign(c.cur)}" else "")
        }

        fun gift(c: Card, sum: Long, who: String, seen: Boolean = true) {
            item(c, sum, "Від: $who"); truth += Row(c.id, null, sum)
            if (seen) pushes += Push(at + 2000, "👉💳 ${money(sum)}${sign(c.cur)}", "Від: $who\nБаланс ${money(c.balance)}${sign(c.cur)}")
        }

        fun move(a: Card, b: Card, sum: Long, fee: Long = 0, seen: Boolean = true, sent: Boolean = false, rate: Double = 50.0) {
            val got = when { a.cur == b.cur -> sum; a.cur == 978 -> Math.round(sum * rate); else -> Math.round(sum / rate) }
            if (got == 0L) return
            item(a, -sum - fee, a.let { b.to }, if (a.cur == b.cur) -sum else -got, b.cur)
            truth += Row(a.id, b.id, -sum - fee)
            if (sent) pushes += Push(at + 1000, "💳👉 ${money(sum)}${sign(a.cur)}", "${b.to}\nБаланс ${money(a.balance)}${sign(a.cur)}")
            item(b, got, a.from, if (a.cur == b.cur) got else sum, a.cur)
            val course = if (a.cur != b.cur) "  Курс ${rate}₴" else ""
            if (seen) pushes += Push(at + 2000, "👉💳 ${money(got)}${sign(b.cur)}$course", "${a.from}\nБаланс ${money(b.balance)}${sign(b.cur)}")
        }

        fun random(ops: Int, all: Boolean = false) {
            val sums = listOf(10_000L, 10_000L, 20_000L, 5_000L, 12_345L)
            repeat(ops) {
                at += rnd.nextLong(20_000, 25 * MIN)
                val c = cards[rnd.nextInt(cards.size)]; val sum = sums.random(rnd).let { if (c.cur == 978) it / 50 else it }
                val seen = rnd.nextInt(6) > 0 || all
                when (rnd.nextInt(10)) {
                    in 0..4 -> buy(c, sum, listOf("АТБ", "Сільпо", "Uklon").random(rnd), seen, rnd.nextInt(4) > 0 || all)
                    5 -> gift(c, sum, "Олена К.", seen)
                    else -> move(c, cards.filter { it !== c }.random(rnd), sum, if (c.cur == 980 && rnd.nextInt(5) == 0 && !all) 600 else 0, seen, rnd.nextBoolean())
                }
            }
        }
    }

    private class Phone {
        val app: Application = ApplicationProvider.getApplicationContext()
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = Repository(app, db, shared ?: Settings(app).also { shared = it }, Secrets(app))

        suspend fun add(cards: List<Card>, at: Long) = cards.forEach {
            db.accounts().upsert(AccountEntity(it.id, it.name, it.key, it.type, it.cur, balance = it.balance, confirmed = true, fromApi = true, updatedAt = at))
        }

        suspend fun push(p: Push) = repo.ingestNotification("k", p.at, p.title, p.text)

        suspend fun statement(card: Card, items: List<MonoStatementItem>, until: Long) {
            val a = db.accounts().byId(card.id)!!
            val rows = items.filter { it.time * 1000 <= until }
            rows.lastOrNull()?.balance?.let { db.accounts().setBalance(card.id, it, until) }
            rows.forEach { i -> repo.applyStatementItem(a, i, 0, repo.settings.current()) }
            db.accounts().setLastStatementAt(card.id, until)
            repo.tidy(until)
        }

        suspend fun rows() = db.transactions().range(0, Long.MAX_VALUE)
        fun close() = db.close()
        companion object { var shared: Settings? = null }
    }

    private fun same(truth: List<Row>, got: List<TransactionEntity>): List<String> {
        val want = truth.groupingBy { it }.eachCount().toMutableMap(); val extra = ArrayList<String>()
        got.forEach { t ->
            val r = Row(t.accountId, t.transferAccountId.takeIf { t.kind == Kind.TRANSFER }, t.amount)
            if ((want[r] ?: 0) > 0) want[r] = want.getValue(r) - 1 else extra += "extra $r ${t.description} ${t.source} ${t.monoId}"
        }
        return want.filterValues { it > 0 }.map { "lost ${it.key} x${it.value}" } + extra
    }

    private fun play(seed: Int, ops: Int): List<String> = runBlocking {
        val cards = cards(); val start = System.currentTimeMillis() - 5 * 24 * 60 * MIN
        val phone = Phone(); phone.add(cards, start)
        val w = World(seed, cards, start); w.random(ops)
        val r = Random(seed * 31)
        var i = 0
        while (i < w.pushes.size) {
            val until = w.pushes[i].at
            phone.push(w.pushes[i++])
            if (r.nextInt(6) == 0) cards.shuffled(r).take(r.nextInt(1, 5)).forEach { phone.statement(it, w.bank.getValue(it.id), until) }
        }
        repeat(2) { cards.shuffled(r).forEach { phone.statement(it, w.bank.getValue(it.id), w.at + 60 * MIN) } }
        same(w.truth, phone.rows()).also { phone.close() }
    }

    @Test fun `the balance tells whose push it is`() = runBlocking {
        val phone = Phone(); phone.add(cards(), 0)
        phone.push(Push(10 * MIN, "100.00₴", "З Білої картки\nБаланс 5100.00₴"))
        phone.push(Push(90 * MIN, "50.00₴", "З Білої картки\nБаланс 1850.00₴"))
        assertEquals(listOf(Row("w", null, -5_000), Row("w", "b", -10_000)), phone.rows().map { Row(it.accountId, it.transferAccountId, it.amount) })
        phone.close()
    }

    @Test fun `a top-up of a jar moves to the card the statement names`() = runBlocking {
        val phone = Phone(); val db = phone.db; val repo = phone.repo
        val at = System.currentTimeMillis() - 3 * 3600_000L
        listOf("a", "b").forEach { db.accounts().upsert(AccountEntity(it, it, it, "black", confirmed = true)) }
        db.accounts().upsert(AccountEntity("j", "Відпустка", "j", "jar", confirmed = true))
        val id = db.transactions().insert(TransactionEntity(accountId = "a", transferAccountId = "j", time = at, amount = -5_200, currency = 980, description = "Поповнення банки", kind = Kind.TRANSFER, source = ua.monosync.data.db.Source.NOTIFICATION, syncState = ua.monosync.data.db.SyncState.SKIPPED))
        repo.applyStatementItem(db.accounts().byId("b")!!, ua.monosync.data.remote.MonoStatementItem("p5", at / 1000, "Поповнення «Відпустка»", amount = -5_200), 0, repo.settings.current())
        val t = db.transactions().byId(id)!!
        assertEquals(listOf("b", "p5", "j", 1), listOf(t.accountId, t.monoId, t.transferAccountId, db.transactions().range(0, Long.MAX_VALUE).size))
    }

    @Test fun `a copy goes away and the bank still finds the real one`() = runBlocking {
        val phone = Phone(); val db = phone.db; val repo = phone.repo
        val at = System.currentTimeMillis() - 3 * 3600_000L
        db.accounts().upsert(AccountEntity("a", "Чорна", "a", "black", balance = 1000, confirmed = true))
        db.accounts().upsert(AccountEntity("d", "Дія", "d", "madeInUkraine", balance = 0, confirmed = true))
        suspend fun op(card: String, shift: Long) = db.transactions().insert(TransactionEntity(accountId = card, time = at + shift * MIN, amount = -31_700, currency = 980, description = "Фора", mcc = 5411, kind = Kind.EXPENSE, source = ua.monosync.data.db.Source.NOTIFICATION))
        val idle = op("d", 0); val main = op("a", 2); val copy = op("a", 1)
        suspend fun copies() = Copies.find(phone.rows(), db.accounts().all()).keys
        assertEquals(setOf(idle, main), copies())
        repo.answerDouble(db.transactions().byId(idle)!!, true); repo.answerDouble(db.transactions().byId(main)!!, true)
        assertEquals(emptySet<Long>(), copies())
        repo.applyStatementItem(db.accounts().byId("a")!!, MonoStatementItem("f1", (at + 2 * MIN) / 1000, "Фора", 5411, amount = -31_700), 0, repo.settings.current())
        assertEquals(listOf(copy to "f1"), phone.rows().map { it.id to it.monoId })
        val real = op("a", 3)
        assertEquals(setOf(real), copies())
        repo.answerDouble(db.transactions().byId(real)!!, false)
        assertEquals(emptySet<Long>() to 2, copies() to phone.rows().size)
        phone.close()
    }

    @Test fun `refunds, shares and written debts settle in the database`() = runBlocking {
        val phone = Phone(); val db = phone.db; val repo = phone.repo
        val at = System.currentTimeMillis() - 5 * 3600_000L
        db.accounts().upsert(AccountEntity("a", "a", "a", "black", confirmed = true))
        suspend fun op(h: Int, sum: Long, name: String, mcc: Int) = db.transactions().insert(TransactionEntity(accountId = "a", time = at + h * 600_000L, amount = sum, currency = 980, description = name, mcc = mcc, kind = if (sum < 0) Kind.EXPENSE else Kind.INCOME, source = "MANUAL"))
        val shop = op(1, -50_000, "Rozetka", 5732); op(2, 20_000, "Rozetka", 5732)
        val cafe = op(3, -90_000, "Кафе", 5812); op(4, 45_000, "Іван П.", 4829); val back = op(5, 10_000, "Оля К.", 4829)
        repo.setExtra(cafe) { it.copy(shares = ua.monosync.core.Extra.evenly(-90_000, listOf("Іван"))) }
        repo.settings.setDebts { mapOf("debt:1" to ua.monosync.core.Owed("Оля", 15_000, 980, at - 1).toJson()) }
        val today = java.time.LocalDate.now()
        repeat(2) { repo.settleExtra(db.transactions().extraLines(), mapOf("Дім" to ua.monosync.core.MarkDays(today.minusDays(2), today).toString()), repo.settings.current().debts) }
        assertEquals(30_000L, db.transactions().byId(shop)!!.cost)
        assertEquals(45_000L, db.transactions().byId(cafe)!!.cost)
        assertEquals(listOf("Дім"), db.transactions().byId(cafe)!!.more.marks)
        assertEquals(0L, db.transactions().byId(back)!!.gain)
        assertEquals(10_000L, ua.monosync.core.Owed.of(repo.settings.current().debts["debt:1"])!!.got)
        repo.changeMark("Дім", "Хата")
        assertEquals(listOf("Хата"), db.transactions().byId(shop)!!.more.marks)
        repo.settings.setDebts { emptyMap() }; repo.settings.setMarks { emptyMap() }
        phone.close()
    }

    @Test fun `pushes alone give the same ledger`() = runBlocking {
        val bad = (1..40).mapNotNull { seed ->
            val cards = cards(); val start = System.currentTimeMillis() - 5 * 24 * 60 * MIN
            val phone = Phone(); phone.add(cards, start)
            val w = World(seed, cards, start); w.random(10, all = true)
            w.pushes.forEach { phone.push(it) }
            same(w.truth.map { it.copy(amount = if (it.from == "e" || it.to == "e") 0 else it.amount) }, phone.rows().map { if (it.accountId == "e" || (it.kind == Kind.TRANSFER && it.transferAccountId == "e")) it.copy(amount = 0) else it })
                .also { phone.close() }.takeIf { it.isNotEmpty() }?.let { seed to it }
        }
        bad.forEach { (s, l) -> println("SEED push $s"); l.forEach { println("    $it") } }
        assertEquals(0, bad.size)
    }

    @Test fun `after the statements every operation is there once`() {
        val from = System.getProperty("seeds")?.toInt() ?: 1
        val bad = (from until from + (System.getProperty("count")?.toInt() ?: 60)).mapNotNull { s -> play(s, 14).takeIf { it.isNotEmpty() }?.let { s to it } }
        bad.take(12).forEach { (s, l) -> println("SEED $s"); l.forEach { println("    $it") } }
        assertEquals(0, bad.size)
    }
}
