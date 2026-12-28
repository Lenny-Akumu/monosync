package ua.monosync.core.ai

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.NotFoundException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaBase64ImageSource
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral
import com.anthropic.models.beta.messages.BetaContentBlockParam
import com.anthropic.models.beta.messages.BetaJsonOutputFormat
import com.anthropic.models.beta.messages.BetaMessage
import com.anthropic.models.beta.messages.BetaMessageParam
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.BetaTool
import com.anthropic.models.beta.messages.BetaToolResultBlockParam
import com.anthropic.models.beta.messages.BetaToolUnion
import com.anthropic.models.beta.messages.MessageCreateParams
import java.time.Duration
import java.util.Base64
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

class Claude(key: String, private val model: String, url: String) : AiClient {
    private val client: AnthropicClient = AnthropicOkHttpClient.builder()
        .apiKey(key)
        .baseUrl(url)
        .timeout(Duration.ofMinutes(3))
        .build()

    private fun params(effort: BetaOutputConfig.Effort, format: BetaJsonOutputFormat? = null): MessageCreateParams.Builder {
        val b = MessageCreateParams.builder()
            .model(model)
            .maxTokens(16000L)
            .cacheControl(BetaCacheControlEphemeral.builder().build())
            .outputConfig(BetaOutputConfig.builder().effort(effort).apply { format?.let { format(it) } }.build())
        // Haiku has no server-side fallback for refusals.
        if (!model.startsWith("claude-haiku")) b.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault()
        return b
    }

    private fun send(params: MessageCreateParams): BetaMessage = try {
        client.beta().messages().create(params)
    } catch (e: UnauthorizedException) {
        throw AiException(BAD_KEY)
    } catch (e: PermissionDeniedException) {
        throw AiException(NO_MODEL)
    } catch (e: NotFoundException) {
        throw AiException(NO_MODEL)
    } catch (e: RateLimitException) {
        throw AiException(TOO_MANY)
    } catch (e: AnthropicServiceException) {
        throw AiException(if (e.message.orEmpty().contains("credit balance")) NO_MONEY else "ШІ відповів помилкою ${e.statusCode()}")
    } catch (e: AnthropicIoException) {
        throw AiException(NO_LINK)
    }

    override fun models() = CLAUDE_MODELS.map { it.first }

    override fun close() = client.close()

    private fun photo(jpeg: ByteArray): BetaContentBlockParam = BetaContentBlockParam.ofImage(
        BetaBase64ImageSource.builder().mediaType(BetaBase64ImageSource.MediaType.IMAGE_JPEG).data(Base64.getEncoder().encodeToString(jpeg)).build(),
    )

    override fun json(system: String, user: String, schema: JsonObject, jpeg: ByteArray?): String? {
        val format = BetaJsonOutputFormat.builder()
            .schema(BetaJsonOutputFormat.Schema.builder().apply { schema.forEach { (k, v) -> putAdditionalProperty(k, JsonValue.from(v.plain())) } }.build())
            .build()
        val blocks = listOfNotNull(jpeg?.let(::photo), BetaContentBlockParam.ofText(user))
        val res = send(params(BetaOutputConfig.Effort.LOW, format).system(system).addUserMessageOfContentBlockParams(blocks).build())
        if (res.stopReason().orElse(null) != BetaStopReason.END_TURN) return null
        return res.content().mapNotNull { it.text().orElse(null)?.text() }.lastOrNull()
    }

    override fun chat(system: String, tools: List<AiTool>): AiChat = object : AiChat {
        private val history = ArrayList<BetaMessageParam>()
        private val defs = tools.map { BetaToolUnion.ofBetaTool(it.toBeta()) }

        override fun reset(turns: List<Pair<String, String>>) {
            history.clear()
            turns.forEach { (q, a) -> history += BetaMessageParam.ofUser(q); history += BetaMessageParam.ofAssistant(a) }
        }

        override suspend fun ask(question: String, photos: List<ByteArray>, run: ToolRunner): String {
            val start = history.size
            try {
                history += if (photos.isEmpty()) BetaMessageParam.ofUser(question)
                else BetaMessageParam.ofUserOfContentBlockParams(photos.map(::photo) + BetaContentBlockParam.ofText(question))
                repeat(MAX_STEPS) {
                    val res = send(params(BetaOutputConfig.Effort.MEDIUM).system(system).tools(defs).messages(history).build())
                    history += res.toParam()
                    when (res.stopReason().orElse(null)) {
                        BetaStopReason.TOOL_USE -> {
                            val results = res.content().mapNotNull { it.toolUse().orElse(null) }.map { call ->
                                val input = call._input().convert(Map::class.java)?.toJson() as? JsonObject ?: JsonObject(emptyMap())
                                val out = attempt { run(call.name(), input) }
                                BetaContentBlockParam.ofToolResult(
                                    BetaToolResultBlockParam.builder()
                                        .toolUseId(call.id())
                                        .content(out.getOrElse { "error: ${it.message}" })
                                        .isError(out.isFailure)
                                        .build(),
                                )
                            }
                            history += BetaMessageParam.ofUserOfContentBlockParams(results)
                        }
                        BetaStopReason.PAUSE_TURN -> Unit
                        BetaStopReason.REFUSAL -> throw AiException(REFUSED)
                        else -> {
                            if (res.content().any { it.isToolUse() }) throw AiException(TOO_LONG)
                            return res.content().mapNotNull { it.text().orElse(null)?.text() }.joinToString("\n").trim().ifEmpty { throw AiException(EMPTY) }
                        }
                    }
                }
                throw AiException(TOO_LONG)
            } catch (e: Throwable) {
                history.cut(start)
                throw e
            }
        }
    }

    private fun AiTool.toBeta(): BetaTool = BetaTool.builder()
        .name(name)
        .description(description)
        .strict(true)
        .inputSchema(
            BetaTool.InputSchema.builder()
                .properties(
                    BetaTool.InputSchema.Properties.builder()
                        .apply { schema["properties"]?.jsonObject?.forEach { (k, v) -> putAdditionalProperty(k, JsonValue.from(v.plain())) } }
                        .build(),
                )
                .required((schema["required"] as? JsonArray).orEmpty().map { (it as JsonPrimitive).content })
                .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                .build(),
        )
        .build()
}

/** Drops an unfinished turn so the next question starts from a valid history. */
internal fun MutableList<*>.cut(size: Int) { while (this.size > size) removeAt(this.size - 1) }

internal inline fun attempt(f: () -> String): Result<String> = try {
    Result.success(f())
} catch (e: kotlin.coroutines.cancellation.CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

private fun JsonElement.plain(): Any? = when (this) {
    is JsonNull -> null
    is JsonObject -> mapValues { it.value.plain() }
    is JsonArray -> map { it.plain() }
    is JsonPrimitive -> if (isString) content else booleanOrNull ?: longOrNull ?: doubleOrNull
}

private fun Any?.toJson(): JsonElement = when (this) {
    null -> JsonNull
    is Map<*, *> -> JsonObject(entries.associate { it.key.toString() to it.value.toJson() })
    is Iterable<*> -> JsonArray(map { it.toJson() })
    is Boolean -> JsonPrimitive(this)
    is Number -> JsonPrimitive(this)
    else -> JsonPrimitive(toString())
}
