package ua.monosync.core.ai

import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.monosync.core.Currency

class CommandsTest {
    private val now = System.currentTimeMillis()
    private var txs = listOf(
        AiTx(now - 3600_000, -100_00, Currency.UAH, "Starbucks", "Кафе та ресторани", "Чорна", null, id = "a"),
        AiTx(now - 7200_000, 500_00, Currency.UAH, "Зарплата", null, "Чорна", null, id = "b"),
    )
    private val data = object : FinanceData {
        override suspend fun accounts() = listOf(
            AiAccount("Біла", "card", 1, 0, Currency.UAH, "w"), AiAccount("Чорна", "card", 1, 0, Currency.UAH, "k", main = true),
            AiAccount("Єврова", "card", 1, 0, Currency.EUR, "e"), AiAccount("Готівка", "cash", 300_00, 0, Currency.UAH, "c"), AiAccount("На авто", "jar", 1, 0, Currency.UAH, "j"),
        )
        override suspend fun transactions(from: Long, to: Long) = txs.filter { it.time in from until to }
        override suspend fun subscriptions() = listOf(AiSub("Netflix", 299_00, Currency.UAH, "monthly", now))
        override suspend fun categories() = listOf("Продукти", "Кафе та ресторани", "Інше").associateWith { it }
        override suspend fun options() = listOf(AiOption("snow", "Сніг", "on", mapOf("on" to "Увімкнено", "off" to "Вимкнено")))
        override suspend fun budgets() = listOf(AiBudget("Продукти", 1000_00, 0, Currency.UAH))
    }
    private val c = Commands(data)
    private fun args(vararg p: Pair<String, Any>) = buildJsonObject { p.forEach { (k, v) -> if (v is List<*>) put(k, kotlinx.serialization.json.JsonArray(v.map { kotlinx.serialization.json.JsonPrimitive(it as Int) })) else if (v is Number) put(k, v) else if (v is Boolean) put(k, v) else put(k, v.toString()) } }
    private fun run(tool: String, vararg p: Pair<String, Any>) = runBlocking { runCatching { c.run(tool, args(*p)) } }
    private fun why(tool: String, vararg p: Pair<String, Any>) = run(tool, *p).exceptionOrNull()?.message ?: error("no error")

    @Test fun coffee() {
        run("add_operation", "kind" to "expense", "amount" to 100, "currency" to "UAH", "name" to "Starbucks", "category" to "кафе", "account" to "", "to_account" to "", "date" to "", "time" to "", "comment" to "").getOrThrow()
        val s = c.steps.single()
        assertEquals("k", s.account); assertEquals(100_00L, s.amount); assertEquals("Кафе та ресторани", s.category); assertEquals(-100_00L, s.sum)
        assertEquals("Starbucks", s.twin?.label)
        assertTrue(kotlin.math.abs(s.at - now) < 60_000)
    }

    @Test fun picksTheAccountByCurrency() {
        run("add_operation", "amount" to "3,5", "currency" to "EUR", "name" to "Кава", "category" to "").getOrThrow()
        assertEquals("e", c.steps.single().account); assertEquals(350L, c.steps.single().amount)
        assertTrue("UAH" in why("add_operation", "amount" to 3, "currency" to "EUR", "account" to "Чорна"))
        assertTrue("jar" in why("add_operation", "amount" to 3, "account" to "На авто"))
        assertTrue("no account in USD" in why("add_operation", "amount" to 3, "currency" to "USD"))
    }

    @Test fun forgivesTheCurrencyAfterTheName() {
        run("add_operation", "kind" to "expense", "amount" to 100, "name" to "Starbucks", "account" to "Біла (UAH)").getOrThrow()
        assertEquals("w", c.steps.single().account)
    }

    @Test fun refusesNonsense() {
        why("add_operation", "amount" to 0); why("add_operation", "amount" to 1e12); why("add_operation", "amount" to "NaN")
        assertTrue("future" in why("add_operation", "amount" to 5, "date" to LocalDate.now().plusDays(3).toString()))
        assertTrue("Продукти" in why("add_operation", "amount" to 5, "category" to "Космос"))
        why("delete_operation", "id" to "op1"); why("delete_operation", "id" to "a")
        why("edit_account", "account" to "Чорна", "name" to "", "main" to true)
        assertTrue(c.steps.isEmpty())
        assertNull(run("delete_account", "account" to "Чорна").getOrThrow())
    }

    @Test fun changesByShortId() {
        assertEquals("op1", c.ref(txs[0])); assertEquals("op2", c.ref(txs[1])); assertEquals("op1", c.ref(txs[0]))
        run("edit_operation", "id" to "op1", "name" to "", "amount" to 120, "category" to "Продукти", "date" to "", "time" to "", "comment" to "").getOrThrow()
        val s = c.steps.single()
        assertEquals("a", s.op); assertEquals(120_00L, s.amount); assertNull(s.name); assertEquals(0L, s.at)
        assertEquals("Кафе та ресторани", s.rows.first { it.label == "Категорія" }.was)
        why("edit_operation", "id" to "op2", "category" to "Продукти")
        why("edit_operation", "id" to "op1", "name" to "Starbucks", "amount" to 100)
        run("delete_operation", "id" to "op2").getOrThrow()
        assertEquals(500_00L, c.steps.last().sum)
    }

    @Test fun limitsOnOneCard() {
        txs = (0 until 9).map { AiTx(now - it, -100, Currency.UAH, "x$it", null, "Чорна", null, id = "$it") }
        txs.forEach { c.ref(it) }
        val done = (1..9).map { run("delete_operation", "id" to "op$it").isSuccess }
        assertEquals(Commands.MAX_DELETE, done.count { it })
        assertTrue("already prepared" in why("delete_operation", "id" to "op1"))
    }

    @Test fun theRest() {
        run("set_budget", "category" to "Продукти", "amount" to 0, "currency" to "").getOrThrow()
        run("set_cash", "currency" to "EUR", "amount" to 50).getOrThrow()
        run("add_category", "name" to "Космос").getOrThrow()
        run("add_operation", "amount" to 5, "category" to "Космос").getOrThrow()
        run("hide_subscription", "name" to "netflix").getOrThrow()
        run("change_setting", "setting" to "snow", "value" to "off").getOrThrow()
        run("add_operation", "kind" to "transfer", "amount" to 5, "account" to "Чорна", "to_account" to "На авто").getOrThrow()
        why("change_setting", "setting" to "snow", "value" to "maybe"); why("set_budget", "category" to "Продукти", "amount" to 1000); why("set_cash", "currency" to "UAH", "amount" to 300)
        val p = Plan(c.steps.toList())
        assertEquals(p, Json.decodeFromString<Plan>(Json.encodeToString(p)))
        assertTrue("Сума" in p.doubts)
    }

    private class Fake : AiClient {
        val asked = ArrayList<String>(); var turns = emptyList<Pair<String, String>>(); var answer = "Перевір"
        lateinit var call: suspend (ToolRunner) -> Unit
        override fun chat(system: String, tools: List<AiTool>) = object : AiChat {
            override suspend fun ask(question: String, photos: List<ByteArray>, run: ToolRunner): String { asked += question; call(run); if (answer.isEmpty()) throw AiException(EMPTY); return answer }
            override fun reset(turns: List<Pair<String, String>>) { this@Fake.turns = turns }
        }
        override fun json(system: String, user: String, schema: JsonObject, photos: List<ByteArray>): String? =
            """{"is_receipt":true,"store":"Сільпо","date":"","time":"","paid":"cash","card_last4":"","currency":"UAH","total":20,"items":[{"name":"Сир","amount":20,"category":"Продукти"}]}"""
        override fun models() = emptyList<String>()
        override fun close() = Unit
    }

    @Test fun wholeTalk() = runBlocking {
        val f = Fake(); val chat = FinanceChat(f, data, device = Device.PC)
        f.call = { it("add_operation", args("amount" to 100, "name" to "Кава")) }
        val r = chat.talk("додай каву 100")
        assertEquals(1, r.plan!!.steps.size)
        assertTrue("Accounts: Біла" in f.asked[0])
        chat.note("App: saved")
        f.call = {}
        assertNull(chat.talk("ще").plan)
        assertTrue("App: saved" in f.asked[1] && "Accounts:" !in f.asked[1])
        f.call = { it("add_receipt", args("photos" to listOf(1), "account" to "")) }; f.answer = ""
        val p = chat.talk("", listOf(AiFile("чек.jpg", listOf(byteArrayOf(1)))))
        assertEquals("c", p.plan!!.steps.single().account); assertNotNull(p.plan!!.steps.single().receipt); assertEquals("Продукти", p.plan!!.steps.single().category)
        val names = "delete_account|remove_account|token|key".toRegex()
        assertFalse(Commands.TOOLS.any { names.containsMatchIn(it.name) })
    }

    @Test fun wrappedInChat() = runBlocking {
        val f = Fake().apply { call = {} }; val chat = FinanceChat(f, data, device = Device.PHONE)
        fun years(t: String) = Answer.parse(t).filterIsInstance<Part.Buttons>().flatMap { it.items }.filter { it.isYear }.map { it.year }
        f.answer = "Він доступний на Аналітиці"
        assertEquals(listOf<Int?>(2025), years(chat.talk("покажи мій врепт за 2025 рік").text))
        assertEquals(listOf<Int?>(null), years(chat.talk("покажи wrapped").text))
        f.answer = "Ось:\n```app\n{\"buttons\":[{\"do\":\"open\",\"page\":\"year\",\"year\":2026}]}\n```"
        assertEquals(listOf<Int?>(2026), years(chat.talk("покажи wrapped").text))
        assertEquals("Перевір", f.apply { answer = "Перевір" }.let { chat.talk("скільки я витратив за рік").text })
    }

    @Test fun history() {
        val lines = listOf(ChatLine(true, "раз"), ChatLine(false, "", error = true), ChatLine(true, "", files = listOf("чек.jpg")), ChatLine(false, "Перевір", plan = Plan(emptyList(), Plan.State.NO)))
        val t = Chats.turns(lines)
        assertEquals(1, t.size); assertTrue("чек.jpg" in t[0].first && "not saved" in t[0].second)
        val all = Chats.put(emptyList(), "1", lines, 5)
        assertEquals("раз", all.single().title)
        assertEquals(all, Json.decodeFromString<List<Chat>>(Json.encodeToString(all)))
        assertEquals(listOf("2", "1"), Chats.put(all, "2", lines, 9).map { it.id })
        assertTrue(Chats.put(all, "1", emptyList(), 9).isEmpty())
    }
}
