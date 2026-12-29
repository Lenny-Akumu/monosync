package ua.monosync.ai.device

import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.LiteRtLmJniException
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.OpenApiTool
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ToolCall
import com.google.ai.edge.litertlm.tool
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import ua.monosync.core.ai.AiChat
import ua.monosync.core.ai.AiClient
import ua.monosync.core.ai.AiException
import ua.monosync.core.ai.AiTool
import ua.monosync.core.ai.ToolRunner

class Loaded(val engine: Engine, val context: Int, val photos: Boolean)

/** One model in memory for the whole app; whoever asks waits for the turn. */
class PhoneModel(private val load: suspend () -> Loaded) {
    private val turn = Mutex()
    private var loaded: Loaded? = null
    private var open: Conversation? = null
    private var owner: Any? = null
    @Volatile var used = 0L
        private set

    val busy get() = turn.isLocked
    val inMemory get() = loaded != null

    internal suspend fun <T> use(block: suspend (Loaded) -> T): T = turn.withLock {
        withContext(Dispatchers.IO) {
            try { block(loaded ?: load().also { loaded = it }) } finally { used = System.currentTimeMillis() }
        }
    }

    /** The engine holds one conversation at a time; the last chat stays open so that it does not have to be read again. */
    internal fun conversation(who: Any, keep: Boolean, config: () -> ConversationConfig): Conversation {
        open?.takeIf { keep && owner === who && it.isAlive }?.let { return it }
        drop()
        return loaded!!.engine.createConversation(config()).also { open = it; owner = who }
    }

    internal fun tokens(who: Any) = open?.takeIf { owner === who && it.isAlive }?.getTokenCount() ?: 0

    internal fun drop() { open?.let { runCatching { it.close() } }; open = null; owner = null }

    /** Waits for the current answer and frees the memory. */
    suspend fun unload() = turn.withLock { free() }

    fun unloadIfFree(idle: Long = 0): Boolean {
        if (loaded == null || System.currentTimeMillis() - used < idle || !turn.tryLock()) return false
        try { free() } finally { turn.unlock() }
        return true
    }

    private fun free() { drop(); loaded?.let { runCatching { it.engine.close() } }; loaded = null }

    fun client(): AiClient = PhoneClient(this)
}

internal const val NO_PHOTOS = "Ця модель на телефоні не бачить фото. Вибери в налаштуваннях ШІ звичайну модель або інший сервіс"
private const val STEPS = 6
private const val ANSWER = 900

private class PhoneClient(private val model: PhoneModel) : AiClient {
    override val small get() = true
    override fun models() = emptyList<String>()
    override fun close() {}

    override fun json(system: String, user: String, schema: JsonObject, photos: List<ByteArray>): String? = runBlocking {
        model.use { m ->
            if (photos.isNotEmpty() && !m.photos) throw AiException(NO_PHOTOS)
            fun ask(strict: Boolean): String {
                val order = if (strict) "Reply with JSON only." else "Reply with JSON only, by this schema: $schema"
                val c = model.conversation(Any(), false) { ConversationConfig(systemInstruction = Contents.of("$system $order"), samplerConfig = EXACT, enableResponseFormat = strict) }
                val parts = Contents.of(photos.map(Content::ImageBytes) + Content.Text(user))
                return try { c.sendMessage(parts, maxOutputToken = m.context / 2, responseFormat = if (strict) ResponseFormat.json(schema.toString()) else null).words() } finally { model.drop() }
            }
            // Not every neural processor can hold the model to a schema.
            val text = try { ask(true) } catch (e: LiteRtLmJniException) { ask(false) }
            val from = text.indexOf('{'); val to = text.lastIndexOf('}')
            if (from in 0 until to) text.substring(from, to + 1) else null
        }
    }

    override fun chat(system: String, tools: List<AiTool>): AiChat = object : AiChat {
        private var past = emptyList<Pair<String, String>>()
        private var fresh = true

        override fun reset(turns: List<Pair<String, String>>) { past = turns; fresh = true }

        override suspend fun ask(question: String, photos: List<ByteArray>, run: ToolRunner): String = model.use { m ->
            if (photos.isNotEmpty() && !m.photos) throw AiException(NO_PHOTOS)
            val room = m.context - ANSWER - 700
            if (!fresh && model.tokens(this) + question.length / 2 + photos.size * 300 > room) fresh = true
            val c = model.conversation(this, !fresh) {
                ConversationConfig(
                    systemInstruction = Contents.of(system),
                    initialMessages = recent(m.context * 3 / 4).flatMap { (q, a) -> listOf(Message.user(q), Message.model(a)) },
                    tools = tools.map { tool(Described(it)) },
                    samplerConfig = CALM,
                    automaticToolCalling = false,
                )
            }
            fresh = false
            var done = false
            try {
                var next = Message.user(Contents.of(photos.map(Content::ImageBytes) + Content.Text(question)))
                repeat(STEPS) {
                    val said = c.say(next)
                    if (said.calls.isEmpty()) {
                        done = said.text.isNotBlank()
                        if (!done) throw AiException(SILENT)
                        past = past + (question.substringAfterLast("\n\n") to said.text)
                        return@use said.text.trim()
                    }
                    if (c.getTokenCount() > m.context - ANSWER) throw AiException(FULL)
                    next = Message.tool(Contents.of(said.calls.map { call ->
                        currentCoroutineContext().ensureActive()
                        val out = try { run(call.name, call.input()) } catch (e: CancellationException) { throw e } catch (e: Exception) { "error: ${e.message}" }
                        Content.ToolResponse(call.name, out)
                    }))
                }
                throw AiException(LOST)
            } finally {
                if (!done) { fresh = true; model.drop() }
            }
        }

        private fun recent(chars: Int): List<Pair<String, String>> {
            var left = chars
            return past.takeLastWhile { (q, a) -> left -= q.length + a.length; left > 0 }
        }
    }

    private class Said(val text: String, val calls: List<ToolCall>)

    private suspend fun Conversation.say(message: Message): Said {
        val text = StringBuilder()
        val calls = ArrayList<ToolCall>()
        try {
            sendMessageStream(message, maxOutputToken = ANSWER).collect { text.append(it.words()); calls += it.toolCalls }
        } catch (e: CancellationException) {
            runCatching { cancelProcess() }
            throw e
        }
        return Said(text.toString(), calls)
    }

    private class Described(private val t: AiTool) : OpenApiTool {
        override fun getToolDescriptionJsonString() = buildJsonObject { put("name", t.name); put("description", t.description); put("parameters", t.schema) }.toString()
        override fun execute(paramsJsonString: String) = ""
    }

    private companion object {
        val CALM = SamplerConfig(topK = 40, topP = 0.9, temperature = 0.3)
        val EXACT = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0)
        const val SILENT = "ШІ нічого не відповів"
        const val FULL = "Забагато даних для ШІ на телефоні, спитай про коротший період"
        const val LOST = "ШІ не впорався за кілька кроків, спробуй спитати простіше"
    }
}

private fun Message.words() = contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }

private fun ToolCall.input() = JsonObject(arguments.mapValues { json(it.value) })

private fun json(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is Number -> JsonPrimitive(v)
    is Boolean -> JsonPrimitive(v)
    is Map<*, *> -> JsonObject(v.entries.associate { "${it.key}" to json(it.value) })
    is Iterable<*> -> JsonArray(v.map(::json))
    else -> JsonPrimitive("$v")
}
