package ua.monosync.core.ai

import kotlinx.serialization.json.JsonObject

/** Message is in Ukrainian, the UI translates it. */
class AiException(message: String) : Exception(message)

class AiTool(val name: String, val description: String, val schema: JsonObject)

typealias ToolRunner = suspend (name: String, input: JsonObject) -> String

interface AiChat {
    suspend fun ask(question: String, photos: List<ByteArray> = emptyList(), run: ToolRunner): String

    /** Starts over, optionally from questions and answers of an older chat. */
    fun reset(turns: List<Pair<String, String>> = emptyList())
}

interface AiClient {
    /** Has little room for text: gets short instructions, fewer tools and shorter lists. */
    val small: Boolean get() = false

    fun chat(system: String, tools: List<AiTool>): AiChat

    /** One question, optionally about JPEGs, answered with a JSON object; null when the model did not finish. */
    fun json(system: String, user: String, schema: JsonObject, photos: List<ByteArray> = emptyList()): String?

    /** Words from a WAV recording. */
    fun hear(wav: ByteArray, lang: String): String = throw AiException(NO_VOICE)

    fun models(): List<String>
    fun close()
}

enum class AiApi { CLAUDE, RESPONSES, CHAT, DEVICE }

/** The model inside the phone, set by the app that has one. */
object DeviceAi {
    const val ID = "phone"
    @Volatile var open: (() -> AiClient)? = null
}

class AiProvider(
    val id: String,
    val title: String,
    val url: String,
    val keyUrl: String?,
    val api: AiApi = AiApi.CHAT,
    val local: Boolean = false,
    /** Model that turns speech into text; "chat" when the chat model does it itself. */
    val voice: String? = null,
) {
    val custom get() = id == "custom"
    val needsKey get() = !local && !custom && !device
    val device get() = api == AiApi.DEVICE
}

/** Model id to label; the first one is the default. */
val CLAUDE_MODELS = listOf(
    "claude-opus-5-6" to "Claude Opus 5.6",
    "claude-sonnet-5-6" to "Claude Sonnet 5.6",
    "claude-haiku-5-5" to "Claude Haiku 5.5",
)

val AI_PROVIDERS = listOf(
    AiProvider(DeviceAi.ID, "ШІ на телефоні", "", null, AiApi.DEVICE),
    AiProvider("claude", "Claude", "https://api.anthropic.com", "https://platform.claude.com/settings/keys", AiApi.CLAUDE),
    AiProvider("openai", "OpenAI (GPT)", "https://api.openai.com/v1", "https://platform.openai.com/api-keys", AiApi.RESPONSES, voice = "gpt-transcribe"),
    AiProvider("gemini", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "https://aistudio.google.com/apikey", voice = "chat"),
    AiProvider("xai", "xAI Grok", "https://api.x.ai/v1", "https://console.x.ai"),
    AiProvider("deepseek", "DeepSeek", "https://api.deepseek.com", "https://platform.deepseek.com/api_keys"),
    AiProvider("mistral", "Mistral", "https://api.mistral.ai/v1", "https://console.mistral.ai/api-keys", voice = "voxtral-mini-latest"),
    AiProvider("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "https://openrouter.ai/keys"),
    AiProvider("groq", "Groq", "https://api.groq.com/openai/v1", "https://console.groq.com/keys", voice = "whisper-large-v3-turbo"),
    AiProvider("qwen", "Qwen (Alibaba)", "https://dashscope-intl.aliyuncs.com/compatible-mode/v1", "https://www.alibabacloud.com/help/en/model-studio/get-api-key"),
    AiProvider("kimi", "Kimi (Moonshot)", "https://api.moonshot.ai/v1", "https://platform.kimi.ai"),
    AiProvider("glm", "GLM (Z.ai)", "https://api.z.ai/api/paas/v4", "https://z.ai/manage-apikey/apikey-list"),
    AiProvider("minimax", "MiniMax", "https://api.minimax.io/v1", "https://platform.minimax.io"),
    AiProvider("cohere", "Cohere", "https://api.cohere.ai/compatibility/v1", "https://dashboard.cohere.com/api-keys"),
    AiProvider("cerebras", "Cerebras", "https://api.cerebras.ai/v1", "https://cloud.cerebras.ai"),
    AiProvider("together", "Together AI", "https://api.together.ai/v1", "https://api.together.ai/settings/api-keys"),
    AiProvider("fireworks", "Fireworks AI", "https://api.fireworks.ai/inference/v1", "https://fireworks.ai"),
    AiProvider("sambanova", "SambaNova", "https://api.sambanova.ai/v1", "https://cloud.sambanova.ai"),
    AiProvider("nvidia", "NVIDIA NIM", "https://integrate.api.nvidia.com/v1", "https://build.nvidia.com"),
    AiProvider("huggingface", "Hugging Face", "https://router.huggingface.co/v1", "https://huggingface.co/settings/tokens"),
    AiProvider("nebius", "Nebius", "https://api.tokenfactory.nebius.com/v1", "https://tokenfactory.nebius.com"),
    AiProvider("siliconflow", "SiliconFlow", "https://api.siliconflow.com/v1", "https://cloud.siliconflow.com"),
    AiProvider("ollama-cloud", "Ollama Cloud", "https://ollama.com/v1", "https://ollama.com/settings/keys"),
    AiProvider("ollama", "Ollama на цьому комп'ютері", "http://127.0.0.1:11434/v1", null, local = true),
    AiProvider("lmstudio", "LM Studio на цьому комп'ютері", "http://127.0.0.1:1234/v1", null, local = true),
    AiProvider("custom", "Інший сервіс", "", null),
)

fun aiProvider(id: String) = AI_PROVIDERS.firstOrNull { it.id == id } ?: AI_PROVIDERS.first { it.api == AiApi.CLAUDE }

data class AiConfig(val provider: String, val key: String, val model: String, val url: String = "") {
    val ready: Boolean
        get() = aiProvider(provider).let { p -> model.isNotBlank() && (key.isNotBlank() || !p.needsKey) && (!p.custom || url.isNotBlank()) }

    fun open(): AiClient {
        val p = aiProvider(provider)
        if (p.device) return DeviceAi.open?.invoke() ?: throw AiException(NO_DEVICE_MODEL)
        val base = (if (p.custom || url.isNotBlank()) url else p.url).trim().trimEnd('/')
        checkUrl(base)
        return when (p.api) {
            AiApi.CLAUDE -> Claude(key, model, base)
            AiApi.RESPONSES -> OpenAi(base, key, model, responses = true, voice = p.voice)
            else -> OpenAi(base, key, model, responses = false, voice = p.voice)
        }
    }
}

/** Who listens: the chosen service, or another one the user already gave a key for. */
fun voiceConfig(now: AiConfig, keys: Map<String, String>, models: Map<String, String>): AiConfig? =
    now.takeIf { it.ready && aiProvider(it.provider).voice != null }
        ?: AI_PROVIDERS.filter { it.voice != null }.map { AiConfig(it.id, keys[it.id].orEmpty(), models[it.id] ?: if (it.voice == "chat") "" else "-") }.firstOrNull { it.ready }

/** Plain http would leak the key, so it is only allowed inside the home network. */
internal fun checkUrl(url: String) {
    val u = runCatching { java.net.URI(url) }.getOrNull()
    val host = u?.host?.lowercase() ?: throw AiException("Неправильна адреса сервісу ШІ")
    if (u.scheme == "https") return
    val ip = host.split('.').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 4 && host.count { c -> c == '.' } == 3 }
    val home = host == "localhost" || host.endsWith(".local") || host == "[::1]" ||
        ip != null && (ip[0] == 127 || ip[0] == 10 || ip[0] == 192 && ip[1] == 168 || ip[0] == 172 && ip[1] in 16..31)
    if (u.scheme != "http" || !home) throw AiException("Адреса сервісу ШІ має починатися з https://")
}

internal const val MAX_STEPS = 12
internal const val NO_LINK = "Немає зв'язку з ШІ"
internal const val BAD_KEY = "Ключ ШІ не підходить. Перевір його в налаштуваннях"
internal const val NO_MONEY = "На рахунку ШІ закінчились гроші. Поповни його або вибери інший сервіс"
internal const val TOO_MANY = "Забагато запитів до ШІ, спробуй за хвилину"
internal const val NO_MODEL = "Ця модель недоступна з твоїм ключем, вибери іншу"
internal const val REFUSED = "ШІ відмовився відповідати на це питання"
internal const val TOO_LONG = "ШІ не впорався за кілька кроків, спробуй спитати простіше"
const val NO_VOICE = "Цей сервіс ШІ не розпізнає голос. Додай ключ Gemini, OpenAI, Groq або Mistral"
const val NO_DEVICE_MODEL = "Модель ШІ ще не завантажено на цей телефон"
internal const val EMPTY = "ШІ нічого не відповів"
