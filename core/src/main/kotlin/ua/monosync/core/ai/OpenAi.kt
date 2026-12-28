package ua.monosync.core.ai

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Client for OpenAI and every service that copies its Chat Completions API. */
class OpenAi(private val base: String, private val key: String, private val model: String, private val responses: Boolean, private val voice: String? = null) : AiClient {
    @Volatile private var closed = false
    private var encrypted = true

    override fun close() { closed = true }

    override fun models(): List<String> {
        val res = call("/models", null)
        val list = (res as? JsonArray ?: (res as? JsonObject)?.arr("data")).orEmpty().mapNotNull { it as? JsonObject }
        return list.sortedByDescending { it.str("created")?.toLongOrNull() ?: 0 }
            .mapNotNull { it.str("id")?.removePrefix("models/") }
            .filter { id -> NOT_CHAT.none { it in id.lowercase() } }
            .distinct()
    }

    override fun json(system: String, user: String, schema: JsonObject, jpeg: ByteArray?): String? {
        val rules = "$system Reply with one JSON object only, no Markdown, matching this JSON Schema: $schema"
        val text = if (responses) {
            answer(respond(buildJsonArray { add(question(user, listOfNotNull(jpeg))) }, rules, emptyList()).arr("output"))
        } else {
            complete(listOf(message("system", rules), question(user, listOfNotNull(jpeg))), emptyList()).second.text()
        }
        val from = text.indexOf('{')
        val to = text.lastIndexOf('}')
        return if (from in 0 until to) text.substring(from, to + 1) else null
    }

    override fun chat(system: String, tools: List<AiTool>): AiChat = object : AiChat {
        private val history = ArrayList<JsonElement>()

        override fun reset(turns: List<Pair<String, String>>) {
            history.clear()
            turns.forEach { (q, a) -> history += message("user", q); history += message("assistant", a) }
        }

        override suspend fun ask(question: String, photos: List<ByteArray>, run: ToolRunner): String {
            val start = history.size
            try {
                history += question(question, photos)
                repeat(MAX_STEPS) { (if (responses) stepResponses(run) else stepChat(run))?.let { return it.trim().ifEmpty { throw AiException(EMPTY) } } }
                throw AiException(TOO_LONG)
            } catch (e: Throwable) {
                history.cut(start)
                throw e
            }
        }

        private suspend fun stepChat(run: ToolRunner): String? {
            val (finish, msg) = complete(listOf(message("system", system)) + history, tools)
            // Sent back as received: Gemini and DeepSeek reject the next step without their extra fields.
            history += JsonObject(msg.filter { (k, v) -> v !is JsonNull && k !in DROPPED } + ("content" to (msg["content"].takeIf { it !is JsonNull } ?: JsonPrimitive(""))))
            val calls = msg.arr("tool_calls").orEmpty().mapNotNull { it as? JsonObject }
            if (calls.isEmpty()) {
                if (finish == "content_filter" || msg.str("refusal") != null) throw AiException(REFUSED)
                return msg.text()
            }
            if (finish == "length") throw AiException(TOO_LONG)
            calls.forEach { c ->
                val f = c["function"] as? JsonObject
                val out = invoke(f?.str("name"), f?.get("arguments"), run)
                history += buildJsonObject { put("role", "tool"); put("tool_call_id", c.str("id").orEmpty()); put("content", out) }
            }
            return null
        }

        private suspend fun stepResponses(run: ToolRunner): String? {
            val res = respond(JsonArray(history), system, tools)
            val output = res.arr("output").orEmpty().mapNotNull { it as? JsonObject }
            val calls = output.filter { it.str("type") == "function_call" }
            if (calls.isNotEmpty() && res.str("status") == "incomplete") throw AiException(TOO_LONG)
            // Nothing is stored on the server, so ids mean nothing there and only encrypted reasoning can be replayed.
            output.forEach {
                if (it.str("type") != "reasoning") history += JsonObject(it - "id")
                else if (it.str("encrypted_content") != null) history += it
            }
            if (calls.isEmpty()) return answer(JsonArray(output))
            calls.forEach { c ->
                val out = invoke(c.str("name"), c["arguments"], run)
                history += buildJsonObject { put("type", "function_call_output"); put("call_id", c.str("call_id").orEmpty()); put("output", out) }
            }
            return null
        }
    }

    private suspend fun invoke(name: String?, args: JsonElement?, run: ToolRunner): String = attempt {
        val input = when (args) {
            is JsonObject -> args
            is JsonPrimitive -> args.contentOrNull?.takeIf { it.isNotBlank() }?.let { Json.parseToJsonElement(it) as JsonObject }
            else -> null
        } ?: JsonObject(emptyMap())
        run(name.orEmpty(), input)
    }.getOrElse { "error: ${it.message}" }

    private fun complete(messages: List<JsonElement>, tools: List<AiTool>): Pair<String?, JsonObject> {
        val res = call(
            "/chat/completions",
            buildJsonObject {
                put("model", model)
                put("messages", JsonArray(messages))
                if (tools.isNotEmpty()) putJsonArray("tools") {
                    tools.forEach { t ->
                        add(buildJsonObject {
                            put("type", "function")
                            putJsonObject("function") { put("name", t.name); put("description", t.description); put("parameters", t.schema) }
                        })
                    }
                }
            },
        )
        val choice = (res as? JsonObject)?.arr("choices")?.firstOrNull() as? JsonObject
        return choice?.str("finish_reason") to (choice?.get("message") as? JsonObject ?: throw AiException(EMPTY))
    }

    private fun respond(input: JsonArray, system: String, tools: List<AiTool>): JsonObject {
        fun body() = buildJsonObject {
            put("model", model)
            put("instructions", system)
            put("input", input)
            put("store", false)
            if (encrypted) putJsonArray("include") { add("reasoning.encrypted_content") }
            if (tools.isNotEmpty()) putJsonArray("tools") {
                tools.forEach { t ->
                    add(buildJsonObject { put("type", "function"); put("name", t.name); put("description", t.description); put("parameters", t.schema); put("strict", true) })
                }
            }
        }
        val res = try {
            call("/responses", body())
        } catch (e: HttpError) {
            // Models without reasoning reject the encrypted reasoning option.
            if (e.code != 400 || !encrypted || "encrypted" !in e.text.lowercase()) throw e.toAi()
            encrypted = false
            try { call("/responses", body()) } catch (e2: HttpError) { throw e2.toAi() }
        }
        return res as? JsonObject ?: throw AiException(EMPTY)
    }

    private fun answer(output: JsonArray?): String {
        val parts = output.orEmpty().mapNotNull { it as? JsonObject }.filter { it.str("type") == "message" }
            .flatMap { it.arr("content").orEmpty() }.mapNotNull { it as? JsonObject }
        if (parts.any { it.str("type") == "refusal" }) throw AiException(REFUSED)
        return parts.mapNotNull { it.str("text") }.joinToString("\n")
    }

    private fun JsonObject.text(): String = when (val c = this["content"]) {
        is JsonArray -> c.mapNotNull { (it as? JsonObject)?.takeIf { p -> p.str("type") == "text" }?.str("text") }.joinToString("\n")
        is JsonPrimitive -> c.contentOrNull.orEmpty()
        else -> ""
    }.replace(THINK, "")

    private fun message(role: String, text: String) = buildJsonObject { put("role", role); put("content", text) }

    override fun hear(wav: ByteArray, lang: String): String {
        val text = when (voice) {
            null -> throw AiException(NO_VOICE)
            "chat" -> complete(
                listOf(buildJsonObject {
                    put("role", "user")
                    putJsonArray("content") {
                        add(buildJsonObject { put("type", "text"); put("text", "Write down word for word what is said in the recording, in the language it is spoken in (most likely ${if (lang == "en") "English" else "Ukrainian"}). Write sums as digits. Reply with the words only; if nobody speaks, reply with a single dash.") })
                        add(buildJsonObject { put("type", "input_audio"); putJsonObject("input_audio") { put("data", Base64.getEncoder().encodeToString(wav)); put("format", "wav") } })
                    }
                }),
                emptyList(),
            ).second.text()
            else -> {
                val fields = buildMap {
                    put("model", voice); put("response_format", "json")
                    // OpenAI's newer models take the language only as a list.
                    if ("groq" in base || "mistral" in base) put("language", lang)
                    if ("mistral" !in base) put("prompt", if (lang == "en") "Add an expense, card, cash, hryvnias." else "Додай витрату, картка, готівка, гривні, Сільпо, кава.")
                }
                (call("/audio/transcriptions", fields, wav) as? JsonObject)?.str("text").orEmpty()
            }
        }.trim()
        return if (text.none { it.isLetterOrDigit() }) throw AiException("Не почув жодного слова, спробуй ще раз") else text
    }

    private fun question(text: String, photos: List<ByteArray>): JsonObject {
        if (photos.isEmpty()) return message("user", text)
        return buildJsonObject {
            put("role", "user")
            putJsonArray("content") {
                photos.forEach { jpeg -> add(buildJsonObject {
                    val url = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(jpeg)
                    if (responses) { put("type", "input_image"); put("image_url", url) }
                    else { put("type", "image_url"); putJsonObject("image_url") { put("url", url) } }
                }) }
                add(buildJsonObject { put("type", if (responses) "input_text" else "text"); put("text", text) })
            }
        }
    }

    private class HttpError(val code: Int, val text: String) : Exception() {
        fun toAi(): AiException {
            val t = text.lowercase()
            return AiException(
                when {
                    code == 402 || "insufficient_quota" in t || "insufficient balance" in t || "credit balance" in t -> NO_MONEY
                    code == 401 || code == 400 && "api key" in t -> BAD_KEY
                    code == 403 || code == 404 -> NO_MODEL
                    code == 429 -> TOO_MANY
                    else -> "ШІ відповів помилкою $code" + reason().let { if (it.isEmpty()) "" else ": $it" }
                },
            )
        }

        private fun reason(): String {
            val o = runCatching { Json.parseToJsonElement(text).let { (it as? JsonArray)?.firstOrNull() ?: it } as? JsonObject }.getOrNull()
            return ((o?.get("error") as? JsonObject)?.str("message") ?: o?.str("message") ?: o?.str("error")).orEmpty().take(200)
        }
    }

    private fun call(path: String, fields: Map<String, String>, wav: ByteArray): JsonElement {
        val line = "----monosync" + java.util.UUID.randomUUID().toString().replace("-", "")
        val out = java.io.ByteArrayOutputStream()
        fields.forEach { (k, v) -> out.write("--$line\r\nContent-Disposition: form-data; name=\"$k\"\r\n\r\n$v\r\n".toByteArray()) }
        out.write("--$line\r\nContent-Disposition: form-data; name=\"file\"; filename=\"voice.wav\"\r\nContent-Type: audio/wav\r\n\r\n".toByteArray())
        out.write(wav); out.write("\r\n--$line--\r\n".toByteArray())
        return call(path, "multipart/form-data; boundary=$line", out.toByteArray())
    }

    private fun call(path: String, body: JsonObject?) = call(path, "application/json", body?.toString()?.toByteArray())

    private fun call(path: String, type: String, body: ByteArray?): JsonElement {
        if (closed) throw AiException(NO_LINK)
        val (code, text) = try {
            val c = URL(base + path).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 20_000
                c.readTimeout = 180_000
                // A redirect would carry the key to another address.
                c.instanceFollowRedirects = false
                if (key.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $key")
                c.setRequestProperty("Accept", "application/json")
                if (body != null) {
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", type)
                    c.outputStream.use { it.write(body) }
                }
                c.responseCode to (if (c.responseCode < 400) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
            } finally {
                c.disconnect()
            }
        } catch (e: IOException) {
            throw AiException(NO_LINK)
        }
        if (code !in 200..299) throw HttpError(code, text).let { if (path == "/responses") it else it.toAi() }
        return runCatching { Json.parseToJsonElement(text) }.getOrNull() ?: throw AiException(EMPTY)
    }

    private companion object {
        val NOT_CHAT = listOf(
            "embed", "whisper", "tts", "audio", "image", "dall-e", "moderation", "rerank", "realtime", "transcribe",
            "sora", "veo-", "imagen", "guard", "ocr", "speech", "-live", "lyria", "aqa",
        )
        val DROPPED = setOf("annotations", "refusal", "audio", "function_call")
        val THINK = Regex("^\\s*<think>.*?</think>", RegexOption.DOT_MATCHES_ALL)
    }
}

internal fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.arr(k: String): JsonArray? = this[k] as? JsonArray
