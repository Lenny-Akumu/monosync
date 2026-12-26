package ua.monosync.ai

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral
import com.anthropic.models.beta.messages.BetaJsonOutputFormat
import com.anthropic.models.beta.messages.BetaMessage
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.MessageCreateParams
import java.time.Duration
import org.json.JSONObject
import ua.monosync.BuildConfig
import ua.monosync.core.Currency
import ua.monosync.core.Direction
import ua.monosync.core.ParsedNotification
import ua.monosync.i18n.tr
import kotlin.math.roundToLong

class AiException(message: String) : Exception(message)

class Claude(key: String, private val model: String) {
    private val client: AnthropicClient = AnthropicOkHttpClient.builder()
        .apiKey(key)
        .timeout(Duration.ofMinutes(3))
        .apply { if (BuildConfig.SMOKE) baseUrl("http://127.0.0.1:8791") }
        .build()

    fun params(effort: BetaOutputConfig.Effort, format: BetaJsonOutputFormat? = null): MessageCreateParams.Builder {
        val b = MessageCreateParams.builder()
            .model(model)
            .maxTokens(16000L)
            .cacheControl(BetaCacheControlEphemeral.builder().build())
            .outputConfig(BetaOutputConfig.builder().effort(effort).apply { format?.let { format(it) } }.build())
        // Haiku has no server-side fallback for refusals.
        if (!model.startsWith("claude-haiku")) b.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01).fallbacksDefault()
        return b
    }

    fun send(params: MessageCreateParams): BetaMessage = try {
        client.beta().messages().create(params)
    } catch (e: UnauthorizedException) {
        throw AiException(tr("Ключ ШІ не підходить. Перевір його в налаштуваннях"))
    } catch (e: PermissionDeniedException) {
        throw AiException(tr("Цей ключ не має доступу до вибраної моделі"))
    } catch (e: RateLimitException) {
        throw AiException(tr("Забагато запитів до ШІ, спробуй за хвилину"))
    } catch (e: AnthropicServiceException) {
        throw AiException(tr("ШІ відповів помилкою ${e.statusCode()}"))
    } catch (e: AnthropicIoException) {
        throw AiException(tr("Немає зв'язку з ШІ"))
    }

    fun close() = client.close()

    /** Reads a bank notification the rule-based parser could not. Null when it is not a money movement. */
    fun parsePush(app: String, title: String?, text: String?): ParsedNotification? {
        val res = send(
            params(BetaOutputConfig.Effort.LOW, PUSH_FORMAT)
                .system(PUSH_SYSTEM)
                .addUserMessage("App: $app\nTitle: ${title.orEmpty()}\nText: ${text.orEmpty()}")
                .build(),
        )
        if (res.stopReason().orElse(null) != BetaStopReason.END_TURN) return null
        val json = res.content().mapNotNull { it.text().orElse(null)?.text() }.lastOrNull() ?: return null
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (!o.optBoolean("is_transaction")) return null
        val amount = o.optDouble("amount", Double.NaN).takeIf { it.isFinite() && it > 0 } ?: return null
        val balance = if (o.isNull("balance")) null else o.optDouble("balance", Double.NaN).takeIf { it.isFinite() }
        return ParsedNotification(
            amountMinor = (amount * 100).roundToLong(),
            currency = Currency.byCode(o.optString("currency")),
            direction = if (o.optString("direction") == "in") Direction.IN else Direction.OUT,
            description = o.optString("merchant").trim().takeIf { it.isNotEmpty() },
            cardPhrase = null,
            cardKey = o.optString("card_last4").filter { it.isDigit() }.takeLast(4).takeIf { it.length == 4 },
            jarName = null,
            jarFlow = null,
            jarBalanceMinor = null,
            counterpartPhrase = null,
            balanceMinor = balance?.let { (it * 100).roundToLong() },
            rate = null,
            notes = listOf("ai"),
        )
    }

    companion object {
        private const val PUSH_SYSTEM = "You read push notifications from banking apps (mostly Ukrainian, sometimes in Latin transliteration, Russian or English) " +
            "and extract one card transaction. Set is_transaction to false for anything that is not money that already moved: " +
            "one-time codes, login alerts, declined or pending payments, ads, limits, exchange rates, reminders. " +
            "amount is the absolute amount in the currency of the operation; currency is its ISO 4217 code. " +
            "direction is \"out\" for purchases, withdrawals, payments and transfers sent, \"in\" for top-ups, refunds and transfers received. " +
            "balance is the available balance after the operation if the text states it, else null. " +
            "merchant is the shop, payee or sender as written, or an empty string. card_last4 is the last four digits of the card or account, or an empty string."

        private val PUSH_FORMAT: BetaJsonOutputFormat = BetaJsonOutputFormat.builder()
            .schema(
                BetaJsonOutputFormat.Schema.builder()
                    .putAdditionalProperty("type", JsonValue.from("object"))
                    .putAdditionalProperty(
                        "properties",
                        JsonValue.from(
                            mapOf(
                                "is_transaction" to mapOf("type" to "boolean"),
                                "direction" to mapOf("type" to "string", "enum" to listOf("in", "out")),
                                "amount" to mapOf("type" to "number"),
                                "currency" to mapOf("type" to "string"),
                                "balance" to mapOf("type" to listOf("number", "null")),
                                "merchant" to mapOf("type" to "string"),
                                "card_last4" to mapOf("type" to "string"),
                            ),
                        ),
                    )
                    .putAdditionalProperty("required", JsonValue.from(listOf("is_transaction", "direction", "amount", "currency", "balance", "merchant", "card_last4")))
                    .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                    .build(),
            )
            .build()
    }
}
