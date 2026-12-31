package ua.monosync.data

import ua.monosync.core.Currency
import ua.monosync.weak
import ua.monosync.core.sync.Pairing
import android.content.Context
import ua.monosync.core.ai.AI_PROVIDERS
import ua.monosync.core.ai.CLAUDE_MODELS
import android.content.SharedPreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore("settings")

@Serializable
data class NotionTarget(
    val dataSourceId: String,
    val name: String,
    val titleProp: String,
    val amountProp: String? = null,
    val dateProp: String? = null,
    val accountProp: String? = null,
    val toAccountProp: String? = null,
    val categoryProp: String? = null,
)

@Serializable
data class NotionConfig(
    val currency: String = "EUR",
    val expenses: NotionTarget? = null,
    val incomes: NotionTarget? = null,
    val transfers: NotionTarget? = null,
    val accountsDsId: String? = null,
    val accountsName: String? = null,
    val categoriesDsId: String? = null,
    val categoriesName: String? = null,
    val categoriesBudgetProp: String? = null,
    val categoriesTitleProp: String? = null,
    val subscriptionsDsId: String? = null,
)

@Serializable
data class EbConfig(
    val appId: String = "",
    val redirectUrl: String = DEFAULT_EB_REDIRECT,
    val aspspName: String = "",
    val aspspCountry: String = "",
    val validUntil: Long = 0,
    val lastSync: Long = 0,
    val lastError: String? = null,
    val pendingState: String? = null,
)

const val DEFAULT_EB_REDIRECT = "https://lenny-akumu.github.io/monosync/"

@Serializable
data class NotionAccount(val id: String, val name: String)

@Serializable
data class Rates(val at: Long, val items: List<Rate>)

@Serializable
data class Rate(val a: Int, val b: Int, val buy: Double? = null, val sell: Double? = null, val cross: Double? = null)

data class AppSettings(
    val notionEnabled: Boolean = false,
    val notionConfig: NotionConfig? = null,
    val notionAccounts: List<NotionAccount> = emptyList(),
    val notionStartAt: Long = 0,
    val notionIncludeTime: Boolean = false,
    val notionLastSync: Long = 0,
    val notionLastError: String? = null,
    val monoAutoSync: Boolean = true,
    val monoLastSync: Long = 0,
    val monoLastError: String? = null,
    val monoClientName: String? = null,
    val dynamicColor: Boolean = true,
    val primaryAccountId: String? = null,
    val notifyOnRecord: Boolean = false,
    val historyDays: Int = 7,
    val limitsChecked: Boolean = false,
    val aiProvider: String = "claude",
    val aiModels: Map<String, String> = emptyMap(),
    val aiUrl: String = "",
    val aiParse: Boolean = true,
    val aiSort: Boolean = true,
    val logos: Boolean = true,
    val askReceipt: Boolean = true,
    val subRemindersOn: Boolean = true,
    val subRemindDays: Set<Int> = setOf(3),
    val monoEnabled: Boolean = true,
    val uaBanks: Set<String> = emptySet(),
    /** Banks added by the app that posts their notifications: package to display name. */
    val customBanks: Map<String, String> = emptyMap(),
    val eb: EbConfig = EbConfig(),
    val homeStyle: String = HomeStyle.CLASSIC,
    val cardStyle: String = CardStyle.AUTO,
    /** Null until the user picks one. */
    val theme: String? = null,
    val accent: String = ua.monosync.common.Accent.STYLE,
    val cardLean: Boolean = true,
    /** Jars are drawn as jars, not as bars. */
    val jarGlass: Boolean = false,
    /** Less motion and memory; on by itself on weak phones. */
    val lite: Boolean = false,
    val snow: Boolean = true,
    val winterIcon: Boolean = false,
    /** Odd things the user has closed. */
    val calm: Set<String> = emptySet(),
    /** AI summaries: the first day of the week and the language to the text. */
    val weekNotes: Map<String, String> = emptyMap(),
    val weekNews: Boolean = true,
    /** Music in Finance Wrapped. */
    val yearMusic: Boolean = true,
    val oddNews: Boolean = true,
    /** Marks kept by the user and their days, see [ua.monosync.core.MarkDays]. */
    val marks: Map<String, String> = emptyMap(),
    /** Debts written by hand, see [ua.monosync.core.Owed]. */
    val debts: Map<String, String> = emptyMap(),
) {
    /** The currency of category limits that are shared with Notion. */
    val budgetCur: Currency get() = Currency.byCode(notionConfig?.currency) ?: Currency.UAH
    val aiModel: String get() = aiModels[aiProvider] ?: if (aiProvider == "claude") CLAUDE_MODELS.first().first else ""
}

object HomeStyle {
    const val CLASSIC = "classic"
    const val BENTO = "bento"
    const val PREMIUM = "premium"
    const val GLASS = "glass"
    var glassReady = true
}

class Settings(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private object K {
        val calm = stringSetPreferencesKey("calm")
        val weekNotes = stringPreferencesKey("week_notes")
        val weekNews = booleanPreferencesKey("week_news")
        val yearMusic = booleanPreferencesKey("year_music")
        val oddNews = booleanPreferencesKey("odd_news")
        val notionEnabled = booleanPreferencesKey("notion_enabled")
        val notionConfig = stringPreferencesKey("notion_config")
        val notionAccounts = stringPreferencesKey("notion_accounts")
        val notionStartAt = longPreferencesKey("notion_start_at")
        val notionIncludeTime = booleanPreferencesKey("notion_include_time")
        val notionLastSync = longPreferencesKey("notion_last_sync")
        val notionLastError = stringPreferencesKey("notion_last_error")
        val monoAutoSync = booleanPreferencesKey("mono_auto_sync")
        val monoLastSync = longPreferencesKey("mono_last_sync")
        val monoLastError = stringPreferencesKey("mono_last_error")
        val monoClientName = stringPreferencesKey("mono_client_name")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val primaryAccount = stringPreferencesKey("primary_account")
        val notifyOnRecord = booleanPreferencesKey("notify_on_record")
        val rates = stringPreferencesKey("rates")
        val historyDays = longPreferencesKey("history_days")
        val limitsChecked = booleanPreferencesKey("limits_checked_2")
        val aiModel = stringPreferencesKey("ai_model")
        val aiProvider = stringPreferencesKey("ai_provider")
        val aiModels = stringPreferencesKey("ai_models")
        val aiUrl = stringPreferencesKey("ai_url")
        val aiParse = booleanPreferencesKey("ai_parse")
        val aiSort = booleanPreferencesKey("ai_sort")
        val logos = booleanPreferencesKey("logos")
        val askReceipt = booleanPreferencesKey("ask_receipt")
        val marks = stringPreferencesKey("marks")
        val debts = stringPreferencesKey("debts")
        val subRemindersOn = booleanPreferencesKey("sub_reminders_on")
        val subRemindDays = longPreferencesKey("sub_remind_days")
        val subRemindList = stringPreferencesKey("sub_remind_list")
        val monoEnabled = booleanPreferencesKey("mono_enabled")
        val uaBanks = stringPreferencesKey("ua_banks")
        val customBanks = stringPreferencesKey("custom_banks")
        val eb = stringPreferencesKey("eb_config")
        val homeStyle = stringPreferencesKey("home_style")
        val cardStyle = stringPreferencesKey("card_style")
        val theme = stringPreferencesKey("theme")
        val accent = stringPreferencesKey("accent")
        val notionFill = longPreferencesKey("notion_fill")
        val cardLean = booleanPreferencesKey("card_lean")
        val jarGlass = booleanPreferencesKey("jar_glass")
        val lite = booleanPreferencesKey("lite")
        val snow = booleanPreferencesKey("snow")
        val winterIcon = booleanPreferencesKey("winter_icon")
        val tip = stringPreferencesKey("ai_tip")
        val tipAt = longPreferencesKey("ai_tip_at")
        val tipTry = longPreferencesKey("ai_tip_try")
    }

    val flow: Flow<AppSettings> = context.dataStore.data.map { p -> read(p) }

    suspend fun current(): AppSettings = flow.first()

    private fun read(p: Preferences) = AppSettings(
        notionEnabled = p[K.notionEnabled] ?: false,
        notionConfig = p[K.notionConfig]?.let { runCatching { json.decodeFromString<NotionConfig>(it) }.getOrNull() },
        notionAccounts = p[K.notionAccounts]?.let { runCatching { json.decodeFromString<List<NotionAccount>>(it) }.getOrNull() }
            ?: emptyList(),
        notionStartAt = p[K.notionStartAt] ?: 0,
        notionIncludeTime = p[K.notionIncludeTime] ?: false,
        notionLastSync = p[K.notionLastSync] ?: 0,
        notionLastError = p[K.notionLastError],
        monoAutoSync = p[K.monoAutoSync] ?: true,
        monoLastSync = p[K.monoLastSync] ?: 0,
        monoLastError = p[K.monoLastError],
        monoClientName = p[K.monoClientName],
        dynamicColor = p[K.dynamicColor] ?: true,
        primaryAccountId = p[K.primaryAccount],
        notifyOnRecord = p[K.notifyOnRecord] ?: false,
        historyDays = (p[K.historyDays] ?: 7L).toInt(),
        limitsChecked = p[K.limitsChecked] ?: false,
        aiProvider = p[K.aiProvider] ?: "claude",
        aiModels = aiModels(p),
        aiUrl = p[K.aiUrl].orEmpty(),
        aiParse = p[K.aiParse] ?: true,
        aiSort = p[K.aiSort] ?: true,
        logos = p[K.logos] ?: true,
        askReceipt = p[K.askReceipt] ?: true,
        marks = map(p, K.marks),
        debts = map(p, K.debts),
        subRemindersOn = p[K.subRemindersOn] ?: true,
        subRemindDays = ua.monosync.core.Remind.load(p[K.subRemindList]) ?: setOf((p[K.subRemindDays] ?: 3L).toInt()),
        monoEnabled = p[K.monoEnabled] ?: true,
        uaBanks = p[K.uaBanks]?.split(',')?.filter { it.isNotBlank() }?.toSet().orEmpty(),
        customBanks = p[K.customBanks]?.split('\n')?.mapNotNull { l -> l.split('|', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }?.toMap().orEmpty(),
        eb = p[K.eb]?.let { runCatching { json.decodeFromString<EbConfig>(it) }.getOrNull() } ?: EbConfig(),
        homeStyle = (p[K.homeStyle] ?: HomeStyle.CLASSIC).let { if (it == HomeStyle.GLASS && !HomeStyle.glassReady) HomeStyle.CLASSIC else it },
        cardStyle = p[K.cardStyle] ?: CardStyle.AUTO,
        theme = p[K.theme],
        accent = p[K.accent] ?: ua.monosync.common.Accent.STYLE,
        lite = p[K.lite] ?: weak,
        cardLean = p[K.cardLean] ?: !(p[K.lite] ?: weak),
        jarGlass = p[K.jarGlass] ?: false,
        snow = p[K.snow] ?: !(p[K.lite] ?: weak),
        winterIcon = p[K.winterIcon] ?: false,
        calm = p[K.calm].orEmpty(),
        weekNotes = notes(p),
        weekNews = p[K.weekNews] ?: true,
        yearMusic = p[K.yearMusic] ?: true,
        oddNews = p[K.oddNews] ?: true,
    )

    private fun notes(p: Preferences): Map<String, String> = p[K.weekNotes]?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() }.orEmpty()

    suspend fun setCalm(key: String) = context.dataStore.edit { p -> p[K.calm] = (p[K.calm].orEmpty() - key).toList().takeLast(199).toSet() + key }
    suspend fun setWeekNote(key: String, text: String) = context.dataStore.edit { p ->
        p[K.weekNotes] = json.encodeToString((notes(p) + (key to text)).entries.sortedBy { it.key }.takeLast(12).associate { it.key to it.value })
    }
    suspend fun setYearMusic(v: Boolean) = context.dataStore.edit { it[K.yearMusic] = v }
    suspend fun setWeekNews(v: Boolean) = context.dataStore.edit { it[K.weekNews] = v }
    suspend fun setOddNews(v: Boolean) = context.dataStore.edit { it[K.oddNews] = v }

    suspend fun setNotionEnabled(v: Boolean) = context.dataStore.edit {
        it[K.notionEnabled] = v
        if (v && (it[K.notionStartAt] ?: 0L) == 0L) it[K.notionStartAt] = System.currentTimeMillis() - 60 * 60 * 1000L
    }

    suspend fun setNotionConfig(c: NotionConfig?) = context.dataStore.edit {
        if (c == null) it.remove(K.notionConfig) else { it[K.notionConfig] = json.encodeToString(c) }
    }

    suspend fun setNotionAccounts(list: List<NotionAccount>) = context.dataStore.edit {
        it[K.notionAccounts] = json.encodeToString(list)
    }

    suspend fun notionFillVersion(): Long = context.dataStore.data.first()[K.notionFill] ?: 0
    suspend fun setNotionFillVersion(v: Long) = context.dataStore.edit { it[K.notionFill] = v }

    suspend fun setNotionStartAt(v: Long) = context.dataStore.edit { it[K.notionStartAt] = v }
    suspend fun setNotionIncludeTime(v: Boolean) = context.dataStore.edit { it[K.notionIncludeTime] = v }
    suspend fun setNotionStatus(error: String?) = context.dataStore.edit {
        if (error == null) {
            it[K.notionLastSync] = System.currentTimeMillis()
            it.remove(K.notionLastError)
        } else { it[K.notionLastError] = error }
    }

    suspend fun setMonoAutoSync(v: Boolean) = context.dataStore.edit { it[K.monoAutoSync] = v }
    suspend fun setMonoStatus(error: String?, clientName: String? = null) = context.dataStore.edit {
        if (error == null) {
            it[K.monoLastSync] = System.currentTimeMillis()
            it.remove(K.monoLastError)
        } else { it[K.monoLastError] = error }
        if (clientName != null) it[K.monoClientName] = clientName
    }

    suspend fun clearMono() = context.dataStore.edit {
        it.remove(K.monoClientName); it.remove(K.monoLastError); it.remove(K.monoLastSync)
    }

    suspend fun setDynamicColor(v: Boolean) = context.dataStore.edit { it[K.dynamicColor] = v }
    suspend fun setPrimaryAccount(id: String?) = context.dataStore.edit {
        if (id == null) it.remove(K.primaryAccount) else { it[K.primaryAccount] = id }
    }
    suspend fun setNotifyOnRecord(v: Boolean) = context.dataStore.edit { it[K.notifyOnRecord] = v }
    suspend fun setLimitsChecked() = context.dataStore.edit { it[K.limitsChecked] = true }
    suspend fun setHistoryDays(v: Int) = context.dataStore.edit { it[K.historyDays] = v.toLong() }
    // "ai_model" is from the time when Claude was the only choice.
    private fun aiModels(p: Preferences): Map<String, String> =
        p[K.aiModels]?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() } ?: listOfNotNull(p[K.aiModel]?.let { "claude" to it }).toMap()

    suspend fun setAiProvider(v: String) = context.dataStore.edit { it[K.aiProvider] = v }
    suspend fun setAiModel(provider: String, v: String) = context.dataStore.edit { it[K.aiModels] = json.encodeToString(aiModels(it) + (provider to v.trim())) }
    suspend fun setAiUrl(v: String) = context.dataStore.edit { it[K.aiUrl] = v.trim() }
    private fun map(p: Preferences, k: Preferences.Key<String>): Map<String, String> = p[k]?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() }.orEmpty()
    suspend fun setMarks(f: (Map<String, String>) -> Map<String, String>) = context.dataStore.edit { it[K.marks] = json.encodeToString(f(map(it, K.marks))) }
    suspend fun setDebts(f: (Map<String, String>) -> Map<String, String>) = context.dataStore.edit { it[K.debts] = json.encodeToString(f(map(it, K.debts))) }
    suspend fun setAskReceipt(v: Boolean) = context.dataStore.edit { it[K.askReceipt] = v }
    suspend fun setLogos(v: Boolean) = context.dataStore.edit { it[K.logos] = v }
    suspend fun setAiSort(v: Boolean) = context.dataStore.edit { it[K.aiSort] = v }
    suspend fun setAiParse(v: Boolean) = context.dataStore.edit { it[K.aiParse] = v }

    suspend fun setHomeStyle(v: String) = context.dataStore.edit { it[K.homeStyle] = v }
    suspend fun setTheme(v: String) = context.dataStore.edit { it[K.theme] = v }
    suspend fun setAccent(v: String) = context.dataStore.edit { it[K.accent] = v }
    suspend fun setCardStyle(v: String) = context.dataStore.edit { it[K.cardStyle] = v }
    suspend fun setLite(v: Boolean) = context.dataStore.edit { it[K.lite] = v }
    suspend fun setCardLean(v: Boolean) = context.dataStore.edit { it[K.cardLean] = v }
    suspend fun setJarGlass(v: Boolean) = context.dataStore.edit { it[K.jarGlass] = v }
    suspend fun setSnow(v: Boolean) = context.dataStore.edit { it[K.snow] = v }
    suspend fun setWinterIcon(v: Boolean) = context.dataStore.edit { it[K.winterIcon] = v }

    suspend fun setMonoEnabled(v: Boolean) = context.dataStore.edit { it[K.monoEnabled] = v }
    suspend fun setUaBank(key: String, on: Boolean) = context.dataStore.edit { p ->
        val cur = p[K.uaBanks]?.split(',')?.filter { it.isNotBlank() }?.toMutableSet() ?: mutableSetOf()
        if (on) cur += key else cur -= key
        p[K.uaBanks] = cur.joinToString(",")
    }
    suspend fun setCustomBank(pkg: String, name: String?) = context.dataStore.edit { p ->
        val cur = p[K.customBanks]?.split('\n')?.mapNotNull { l -> l.split('|', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }?.toMap()?.toMutableMap() ?: mutableMapOf()
        if (name == null) cur.remove(pkg) else cur[pkg] = name.replace('\n', ' ').replace('|', ' ')
        p[K.customBanks] = cur.entries.joinToString("\n") { "${it.key}|${it.value}" }
    }

    suspend fun updateEb(change: (EbConfig) -> EbConfig) = context.dataStore.edit { p ->
        val cur = p[K.eb]?.let { runCatching { json.decodeFromString<EbConfig>(it) }.getOrNull() } ?: EbConfig()
        p[K.eb] = json.encodeToString(change(cur))
    }

    suspend fun setSubReminders(on: Boolean) = context.dataStore.edit { it[K.subRemindersOn] = on }
    suspend fun setSubRemindDays(days: Set<Int>) = context.dataStore.edit { if (days.isNotEmpty()) it[K.subRemindList] = ua.monosync.core.Remind.save(days) }

    suspend fun tip(): Pair<Long, String>? = context.dataStore.data.first().let { p -> p[K.tip]?.let { (p[K.tipAt] ?: 0L) to it } }
    suspend fun setTip(text: String) = context.dataStore.edit { it[K.tip] = text; it[K.tipAt] = System.currentTimeMillis() }
    suspend fun tipTriedAt(): Long = context.dataStore.data.first()[K.tipTry] ?: 0
    suspend fun setTipTried() = context.dataStore.edit { it[K.tipTry] = System.currentTimeMillis() }

    suspend fun rates(): Rates? = context.dataStore.data.first()[K.rates]
        ?.let { runCatching { json.decodeFromString<Rates>(it) }.getOrNull() }

    suspend fun setRates(r: Rates) = context.dataStore.edit { it[K.rates] = json.encodeToString(r) }
}

class Secrets(context: Context) {
    private val prefs: SharedPreferences = open(context)

    private fun get(k: String) = runCatching { prefs.getString(k, null) }.getOrNull()

    private fun put(k: String, v: String?) {
        prefs.edit().apply { if (v == null) remove(k) else putString(k, v) }.apply()
    }

    private val _monoToken = MutableStateFlow(get("mono"))
    private val _notionToken = MutableStateFlow(get("notion"))
    val monoToken: StateFlow<String?> = _monoToken.asStateFlow()
    val notionToken: StateFlow<String?> = _notionToken.asStateFlow()

    private val _ebKey = MutableStateFlow(get("eb_key"))
    private val _ebSession = MutableStateFlow(get("eb_session"))
    val ebKey: StateFlow<String?> = _ebKey.asStateFlow()
    val ebSession: StateFlow<String?> = _ebSession.asStateFlow()

    private fun aiSlot(provider: String) = if (provider == "claude") "ai_key" else "ai_key_$provider"
    private val _aiKeys = MutableStateFlow(AI_PROVIDERS.mapNotNull { p -> get(aiSlot(p.id))?.let { p.id to it } }.toMap())
    val aiKeys: StateFlow<Map<String, String>> = _aiKeys.asStateFlow()

    fun setAiKey(provider: String, v: String?) {
        val t = v?.trim()?.takeIf { it.isNotEmpty() }
        put(aiSlot(provider), t)
        _aiKeys.value = if (t == null) _aiKeys.value - provider else _aiKeys.value + (provider to t)
    }

    private val _pairing = MutableStateFlow(get("pc")?.let { runCatching { Json.decodeFromString<Pairing>(it) }.getOrNull() })
    val pairing: StateFlow<Pairing?> = _pairing.asStateFlow()

    fun setPairing(p: Pairing?) {
        put("pc", p?.let { Json.encodeToString(it) }); _pairing.value = p
    }

    var pcSeen: Long
        get() = get("pc_seen")?.toLongOrNull() ?: 0
        set(v) = put("pc_seen", v.takeIf { it > 0 }?.toString())

    private val _drive = MutableStateFlow(get("drive")?.let { runCatching { Json.decodeFromString<ua.monosync.core.sync.DriveKey>(it) }.getOrNull() })
    val drive: StateFlow<ua.monosync.core.sync.DriveKey?> = _drive.asStateFlow()

    fun setDrive(k: ua.monosync.core.sync.DriveKey?) {
        put("drive", k?.let { Json.encodeToString(it) }); _drive.value = k
        if (k != null) driveAt = k.at
    }

    /** Age of the last key seen here: one that was disconnected does not come back from the PC by itself. */
    var driveAt: Long
        get() = get("drive_at")?.toLongOrNull() ?: 0
        set(v) = put("drive_at", v.takeIf { it > 0 }?.toString())

    var driveSeen: Long
        get() = get("drive_seen")?.toLongOrNull() ?: 0
        set(v) = put("drive_seen", v.takeIf { it > 0 }?.toString())

    /** The last top-up the user was asked about. */
    var cashAsked: Long
        get() = get("cash_asked")?.toLongOrNull() ?: 0
        set(v) = put("cash_asked", v.toString())

    /** The payday and the day of the last question about the salary. */
    var paydayAsked: String?
        get() = get("payday_asked")
        set(v) = put("payday_asked", v)

    fun setMonoToken(v: String?) {
        val t = v?.trim()?.takeIf { it.isNotEmpty() }
        put("mono", t); _monoToken.value = t
    }

    fun setEbKey(v: String?) {
        val t = v?.trim()?.takeIf { it.isNotEmpty() }
        put("eb_key", t); _ebKey.value = t
    }

    fun setEbSession(v: String?) {
        val t = v?.takeIf { it.isNotEmpty() }
        put("eb_session", t); _ebSession.value = t
    }

    fun setNotionToken(v: String?) {
        val t = v?.trim()?.takeIf { it.isNotEmpty() }
        put("notion", t); _notionToken.value = t
    }

    private companion object {
        const val FILE = "secrets"
        const val LEGACY = "secrets_plain"

        fun create(context: Context): SharedPreferences {
            val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            return EncryptedSharedPreferences.create(
                context, FILE, key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            ).also { it.all }
        }

        private fun keyLost(e: Throwable): Boolean = generateSequence(e) { it.cause }.any {
            it is javax.crypto.AEADBadTagException || it is java.security.InvalidKeyException ||
                it is java.security.UnrecoverableKeyException || it is java.security.GeneralSecurityException &&
                it.message.orEmpty().contains("key", ignoreCase = true)
        }

        fun open(context: Context): SharedPreferences {
            val legacy = context.getSharedPreferences(LEGACY, Context.MODE_PRIVATE)
            val prefs = runCatching { create(context) }
                .recoverCatching { create(context) }
                .recoverCatching { e ->
                    if (World.demo || !keyLost(e)) throw e
                    // ключ у Keystore втрачено: старі шифровані дані вже не прочитати
                    context.deleteSharedPreferences(FILE)
                    runCatching {
                        java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                            .deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS)
                    }
                    create(context)
                }
                .getOrNull() ?: return legacy
            if (legacy.all.isNotEmpty()) {
                val e = prefs.edit()
                legacy.all.forEach { (k, v) -> if (v is String && !prefs.contains(k)) e.putString(k, v) }
                if (e.commit()) context.deleteSharedPreferences(LEGACY)
            }
            return prefs
        }
    }
}

object CardStyle {
    const val AUTO = "auto"
    const val WALLET = "wallet"
    const val CAROUSEL = "carousel"
    const val BENTO = "bento"
    const val STRIP = "strip"
    const val BANK = "bank"
    const val SQUARE = "square"
    const val RINGS = "rings"
    const val FAN = "fan"
    val all = listOf(AUTO, WALLET, CAROUSEL, BENTO, STRIP, BANK, SQUARE, RINGS, FAN)
    fun title(id: String) = when (id) {
        WALLET -> "Повнорозмірні"
        CAROUSEL -> "Велика карусель"
        BENTO -> "Плитки бенто"
        STRIP -> "Міні-стрічка"
        BANK -> "Банківські картки"
        SQUARE -> "Квадратні плитки"
        RINGS -> "Кола з кільцем"
        FAN -> "Віяло"
        else -> "Як у стилі"
    }
    fun resolve(id: String, bento: Boolean) = if (id == AUTO) (if (bento) BENTO else WALLET) else id
}

object Theme {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"
    val all = listOf(SYSTEM to "Як у системі", LIGHT to "Світла", DARK to "Темна")
}

/** Until a theme is chosen, Bento and Cash are dark and the rest follow the phone. */
val AppSettings.shownTheme: String get() = theme ?: if (homeStyle == HomeStyle.BENTO || homeStyle == HomeStyle.PREMIUM) Theme.DARK else Theme.SYSTEM
