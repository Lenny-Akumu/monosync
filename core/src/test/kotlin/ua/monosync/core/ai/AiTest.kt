package ua.monosync.core.ai

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import ua.monosync.core.Currency
import ua.monosync.core.Direction

class AiTest {
    private class Req(val path: String, val auth: String?, val body: JsonObject)

    private val seen = ArrayList<Req>()
    private val replies = ArrayDeque<Pair<Int, String>>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { x ->
            val text = x.requestBody.readBytes().decodeToString()
            seen += Req(x.requestURI.path, x.requestHeaders.getFirst("Authorization"), if (!text.startsWith("{")) JsonObject(mapOf("raw" to kotlinx.serialization.json.JsonPrimitive(text))) else Json.parseToJsonElement(text).jsonObject)
            val (code, body) = replies.removeFirst()
            val bytes = body.toByteArray()
            x.responseHeaders.add("Content-Type", "application/json")
            x.sendResponseHeaders(code, bytes.size.toLong())
            x.responseBody.use { it.write(bytes) }
        }
        start()
    }
    private val url = "http://127.0.0.1:${server.address.port}"

    @After fun stop() = server.stop(0)

    private val data = object : FinanceData {
        override suspend fun accounts() = listOf(AiAccount("Чорна", "card", 100_00, 500_00, Currency.UAH))
        override suspend fun transactions(from: Long, to: Long) = listOf(
            AiTx(from + 1, -250_00, Currency.UAH, "Сільпо", "Продукти", "Чорна", null),
            AiTx(from, -900_00, Currency.UAH, "На іншу картку", null, "Чорна", null, transfer = true),
        )
        override suspend fun subscriptions() = emptyList<AiSub>()
    }

    private fun client(provider: String) = AiConfig(provider, "k", "m", url).open()
    private fun reply(text: String, code: Int = 200) { replies += code to text }
    private fun error(f: () -> Unit): String = try { f(); fail("no error"); "" } catch (e: AiException) { e.message!! }

    @Test fun chatCompletionsLoop() = runBlocking {
        val chat = FinanceChat(client("gemini"), data)
        reply("""{"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","content":null,"refusal":null,"reasoning_content":"hm","tool_calls":[{"id":"c1","type":"function","extra_content":{"google":{"thought_signature":"sig"}},"function":{"name":"spending_summary","arguments":"{\"from\":\"2026-01-01\",\"to\":\"2026-01-31\"}"}}]}}]}""")
        reply("""{"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":"<think>x</think>250 грн"}}]}""")
        assertEquals("250 грн", chat.ask("скільки?"))
        assertEquals("/chat/completions", seen[0].path)
        assertEquals("Bearer k", seen[0].auth)
        val sent = seen[1].body["messages"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("system", "user", "assistant", "tool"), sent.map { it.str("role") })
        assertTrue(sent[2].toString().contains("thought_signature") && sent[2].toString().contains("reasoning_content"))
        assertFalse(sent[2].containsKey("refusal"))
        assertEquals("c1", sent[3].str("tool_call_id"))
        assertTrue(sent[3].str("content")!!.contains("Сільпо") && !sent[3].str("content")!!.contains("На іншу картку"))
    }

    @Test fun badToolCallGoesBackAsError() = runBlocking {
        val chat = FinanceChat(client("groq"), data)
        reply("""{"choices":[{"message":{"role":"assistant","tool_calls":[{"id":"a","function":{"name":"nope","arguments":"{}"}},{"id":"b","function":{"name":"list_accounts","arguments":"{oops"}}]}}]}""")
        reply("""{"choices":[{"message":{"role":"assistant","content":"ok"}}]}""")
        assertEquals("ok", chat.ask("?"))
        val sent = seen[1].body["messages"]!!.jsonArray.map { it.jsonObject }.takeLast(2)
        assertTrue(sent.all { it.str("content")!!.startsWith("error:") })
    }

    @Test fun historyIsCleanAfterError() = runBlocking {
        val chat = FinanceChat(client("mistral"), data)
        reply("""{"error":{"message":"boom"}}""", 500)
        try { chat.ask("раз"); fail() } catch (e: AiException) { assertEquals("ШІ відповів помилкою 500: boom", e.message) }
        reply("""{"choices":[{"message":{"role":"assistant","content":"два"}}]}""")
        chat.ask("два")
        assertEquals(2, seen[1].body["messages"]!!.jsonArray.size)
    }

    @Test fun responsesLoop() = runBlocking {
        val chat = FinanceChat(client("openai"), data)
        reply("""{"status":"completed","output":[{"type":"reasoning","id":"r","summary":[],"encrypted_content":"e"},{"type":"function_call","id":"f","call_id":"c1","name":"list_accounts","arguments":"{}"}]}""")
        reply("""{"status":"completed","output":[{"type":"message","id":"m","role":"assistant","content":[{"type":"output_text","text":"готово"}]}]}""")
        assertEquals("готово", chat.ask("?"))
        assertEquals("/responses", seen[0].path)
        assertEquals("false", seen[0].body.str("store"))
        val input = seen[1].body["input"]!!.jsonArray.map { it.jsonObject }
        assertEquals("e", input[1].str("encrypted_content"))
        assertNull(input[2].str("id"))
        assertEquals("function_call_output", input[3].str("type"))
        assertTrue(input[3].str("output")!!.contains("Чорна"))
    }

    @Test fun responsesWithoutReasoning() = runBlocking {
        reply("""{"error":{"message":"Encrypted content is not supported with this model."}}""", 400)
        reply("""{"output":[{"type":"message","content":[{"type":"output_text","text":"ok"}]}]}""")
        assertEquals("ok", FinanceChat(client("openai"), data).ask("?"))
        assertFalse(seen[1].body.containsKey("include"))
    }

    @Test fun claudeLoop() = runBlocking {
        val chat = FinanceChat(client("claude"), data)
        fun msg(stop: String, content: String) = """{"id":"m","type":"message","role":"assistant","model":"m","content":$content,"stop_reason":"$stop","stop_sequence":null,"usage":{"input_tokens":1,"output_tokens":1}}"""
        reply(msg("tool_use", """[{"type":"thinking","thinking":"","signature":"s"},{"type":"tool_use","id":"t1","name":"search_transactions","input":{"from":"2026-01-01","to":"2026-01-31","query":"сіль","limit":5}}]"""))
        reply(msg("end_turn", """[{"type":"text","text":"знайшов"}]"""))
        assertEquals("знайшов", chat.ask("?"))
        assertEquals("/v1/messages", seen[0].path)
        val sent = seen[1].body["messages"]!!.toString()
        assertTrue(sent.contains("\"signature\":\"s\"") && sent.contains("total_found\\\":1"))
        assertEquals(7, seen[0].body["tools"]!!.jsonArray.size)
    }

    @Test fun voiceAndPhotos() = runBlocking {
        reply("""{"choices":[{"message":{"content":"додай каву 85"}}]}""")
        assertEquals("додай каву 85", client("gemini").hear(byteArrayOf(1, 2), "uk"))
        assertTrue("\"input_audio\":{\"data\":\"AQI=\",\"format\":\"wav\"}" in seen[0].body.toString())
        reply("""{"text":"привіт"}""")
        assertEquals("привіт", client("groq").hear(byteArrayOf(1, 2), "uk"))
        assertEquals("/audio/transcriptions", seen[1].path)
        assertTrue("whisper-large-v3-turbo" in seen[1].body.str("raw")!!)
        reply("""{"text":" - "}"""); error { client("openai").hear(byteArrayOf(1), "uk") }
        assertEquals(NO_VOICE, error { client("deepseek").hear(byteArrayOf(1), "uk") })
        assertEquals("groq", voiceConfig(AiConfig("claude", "k", "m"), mapOf("claude" to "k", "groq" to "g"), emptyMap())?.provider)
        assertNull(voiceConfig(AiConfig("claude", "k", "m"), mapOf("gemini" to "g"), emptyMap()))

        val chat = client("claude").chat("s", emptyList())
        chat.reset(listOf("q" to "a"))
        reply("""{"id":"m","type":"message","role":"assistant","model":"m","content":[{"type":"text","text":"бачу"}],"stop_reason":"end_turn","stop_sequence":null,"usage":{"input_tokens":1,"output_tokens":1}}""")
        assertEquals("бачу", chat.ask("що це?", listOf(byteArrayOf(1))) { _, _ -> "" })
        val sent = seen.last().body["messages"]!!.jsonArray
        assertEquals(3, sent.size); assertTrue("image/jpeg" in sent[2].toString())
    }

    @Test fun claudeNoCredit() {
        reply("""{"type":"error","error":{"type":"invalid_request_error","message":"Your credit balance is too low"}}""", 400)
        assertEquals(NO_MONEY, error { runBlocking { FinanceChat(client("claude"), data).ask("?") } })
    }

    @Test fun pushFromProse() {
        for (p in listOf("deepseek", "openai")) {
            val json = """{\"is_transaction\":true,\"direction\":\"out\",\"amount\":85.5,\"currency\":\"UAH\",\"balance\":null,\"merchant\":\"Кава\",\"card_last4\":\"*1234\"}"""
            reply(
                if (p == "openai") """{"output":[{"type":"message","content":[{"type":"output_text","text":"$json"}]}]}"""
                else """{"choices":[{"message":{"content":"Ось: ```json\n$json\n```"}}]}""",
            )
            val r = client(p).parsePush("Bank", "t", "x")!!
            assertEquals(8550L, r.amountMinor); assertEquals(Direction.OUT, r.direction); assertEquals("1234", r.cardKey); assertNull(r.balanceMinor)
        }
        reply("""{"choices":[{"message":{"content":"{\"is_transaction\":false}"}}]}""")
        assertNull(client("deepseek").parsePush("Bank", "t", "код 1234"))
    }

    @Test fun receiptPhoto() {
        val json = """{\"is_receipt\":true,\"store\":\"АТБ\",\"date\":\"2026-12-20\",\"currency\":\"UAH\",\"total\":150.5,\"items\":[{\"name\":\"Сир\",\"amount\":120.5,\"category\":\"Продукти\"},{\"name\":\"Мило\",\"amount\":40,\"category\":\"Вигадана\"},{\"name\":\"Знижка\",\"amount\":-10,\"category\":\"\"}]}"""
        for ((p, text) in mapOf(
            "claude" to """{"id":"m","type":"message","role":"assistant","model":"m","content":[{"type":"text","text":"$json"}],"stop_reason":"end_turn","stop_sequence":null,"usage":{"input_tokens":1,"output_tokens":1}}""",
            "openai" to """{"output":[{"type":"message","content":[{"type":"output_text","text":"$json"}]}]}""",
            "gemini" to """{"choices":[{"message":{"content":"$json"}}]}""",
        )) {
            reply(text)
            val r = client(p).readReceipt(byteArrayOf(1, 2, 3), mapOf("Продукти" to "id1"))
            assertEquals(listOf("id1", null, null), r.items.map { it.category })
            assertEquals(150_50L, r.total); assertEquals("АТБ", r.store); assertEquals("2026-12-20", r.date)
            assertTrue(p, seen.last().body.toString().contains("AQID"))
        }
        reply("""{"choices":[{"message":{"content":"{\"is_receipt\":false,\"items\":[]}"}}]}""")
        assertTrue(error { client("gemini").readReceipt(byteArrayOf(1), emptyMap()) }.startsWith("Не вдалося"))
    }

    @Test fun longReceiptInSeveralPhotos() {
        fun line(photo: Int, name: String, amount: Int, again: Boolean = false) = """{"photo":$photo,"again":$again,"name":"$name","amount":$amount,"category":""}"""
        class Ai(override val small: Boolean, vararg val answers: String) : AiClient {
            val asked = ArrayList<Pair<String, Int>>()
            override fun chat(system: String, tools: List<AiTool>) = error("no chat")
            override fun json(system: String, user: String, schema: kotlinx.serialization.json.JsonObject, photos: List<ByteArray>): String? { asked += system to photos.size; return answers.getOrNull(asked.size - 1) }
            override fun models() = emptyList<String>()
            override fun close() = Unit
        }
        fun sheet(store: String, total: Int, vararg lines: String) = """{"is_receipt":true,"store":"$store","currency":"UAH","total":$total,"items":[${lines.joinToString(",")}]}"""
        val photos = listOf(byteArrayOf(1), byteArrayOf(2))

        val big = Ai(false, sheet("АТБ", 100, line(1, "Сир", 40), line(1, "Хліб", 20), line(2, "Хліб", 20, true), line(2, "Хліб", 20), line(2, "Сік", 20)))
        val r = big.readReceipt(photos, emptyMap())
        assertEquals(listOf("Сир", "Хліб", "Хліб", "Сік"), r.items.map { it.name }); assertEquals(false, r.uneven)
        assertEquals(2, big.asked.single().second); assertTrue("ONE long receipt" in big.asked.single().first)

        val phone = Ai(true, sheet("АТБ", 0, line(1, "Сир", 40), line(1, "Хліб", 20)), sheet("", 80, line(1, "Хліб", 20), line(1, "Сік", 20)))
        val p = phone.readReceipt(photos, emptyMap())
        assertEquals(listOf("Сир", "Хліб", "Сік"), p.items.map { it.name }); assertEquals("АТБ" to 80_00L, p.store to p.total)
        assertEquals(listOf(1, 1), phone.asked.map { it.second }); assertTrue("part 2 of 2" in phone.asked[1].first)
        assertTrue(error { Ai(true, sheet("АТБ", 0, line(1, "Сир", 40))).readReceipt(photos, emptyMap()) }.contains("фото 2"))
    }

    @Test fun modelList() {
        reply("""{"data":[{"id":"models/old","created":1},{"id":"text-embedding-3","created":9},{"id":"new","created":5}]}""")
        assertEquals(listOf("new", "old"), client("gemini").models())
        reply("""[{"id":"a"},{"id":"b"}]""")
        assertEquals(listOf("a", "b"), client("together").models())
    }

    @Test fun errors() {
        fun e(code: Int, body: String) = error { reply(body, code); client("xai").models() }
        assertEquals(BAD_KEY, e(401, "{}"))
        assertEquals(BAD_KEY, e(400, """[{"error":{"message":"Please pass a valid API key"}}]"""))
        assertEquals(NO_MONEY, e(429, """{"error":{"code":"insufficient_quota"}}"""))
        assertEquals(TOO_MANY, e(429, "{}"))
        assertEquals(NO_LINK, error { AiConfig("custom", "", "m", "http://127.0.0.1:1").open().models() })
    }

    @Test fun urls() {
        for (ok in listOf("https://x.com/v1", "http://localhost:1", "http://192.168.1.5:11434/v1", "http://pc.local/v1")) checkUrl(ok)
        for (bad in listOf("http://x.com/v1", "http://10.evil.com", "http://192.168.1.5.evil.com", "http://8.8.8.8", "ftp://localhost", "abc", "")) error { checkUrl(bad) }
        AI_PROVIDERS.filter { !it.custom && !it.device }.forEach { checkUrl(it.url) }
        assertEquals(AI_PROVIDERS.size, AI_PROVIDERS.map { it.id }.toSet().size)
    }

    @Test fun `understands a search in plain words`() {
        val places = ua.monosync.core.SearchMap.phone
        val n = places.indexOfFirst { it.title == "Аналітика" } + 1
        reply("""{"choices":[{"message":{"role":"assistant","content":"```json\n{\"places\":[$n],\"operations\":true,\"texts\":[\"кава\",\"kava\"],\"kind\":\"expense\",\"category\":\"\",\"account\":\"\",\"from\":\"2026-06-01\",\"to\":\"2026-08-31\",\"min\":0,\"max\":0}\n```"}}]}""")
        val r = client("gemini").seek("скільки пішло на каву влітку", java.time.LocalDate.of(2026, 12, 29), places, listOf("Кафе"), listOf("Чорна"))!!
        assertEquals(listOf("Аналітика"), r.places.map { it.title })
        assertEquals("кава | kava", r.ops!!.query)
        assertTrue(r.ops!!.fits(-90_00, false, emptyList(), emptyList(), sequenceOf("Aroma Kava"), java.time.LocalDate.of(2026, 7, 5)))
        assertTrue("влітку" in seen[0].body.toString())
    }
}
