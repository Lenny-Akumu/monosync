package ua.monosync.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.monosync.core.Currency
import ua.monosync.core.Mcc
import ua.monosync.core.ai.AiClient
import ua.monosync.core.ai.AiConfig
import ua.monosync.core.ai.AiException
import ua.monosync.core.ai.CLAUDE_MODELS
import ua.monosync.core.ai.FinanceChat
import java.time.LocalDate
import java.time.ZoneId

enum class Screen(val title: String) { HOME("Головна"), OPS("Операції"), ANALYTICS("Аналітика"), SUBS("Підписки"), CARDS("Картки"), JARS("Банки"), AI("ШІ"), SETTINGS("Налаштування") }

class AppState(private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)) {
    var prefs by mutableStateOf(Store.loadPrefs())
        private set
    var db by mutableStateOf(Store.loadDb())
        private set
    var screen by mutableStateOf(Screen.HOME)
    var selectedTx by mutableStateOf<String?>(null)
    var accountFilter by mutableStateOf<String?>(null)
    var editing by mutableStateOf<Account?>(null)
    var syncStatus by mutableStateOf<String?>(null)
    var message by mutableStateOf<String?>(null)
    private var syncJob: Job? = null
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val io = Dispatchers.IO.limitedParallelism(1)

    val style: Style get() = Style.byId(prefs.style)
    val cards: List<Account> get() = db.accounts.filter { !it.isJar }.sortedBy { it.order }
    val homeCards: List<Account> get() = cards.filter { !it.hidden }
    val jars: List<Account> get() = db.accounts.filter { it.isJar }.sortedBy { it.order }
    fun account(id: String?) = db.accounts.firstOrNull { it.id == id }
    val syncing get() = syncJob?.isActive == true

    init {
        I18n.apply(prefs.lang)
        if (prefs.style == Style.PANES.id && screen == Screen.HOME) screen = Screen.OPS
    }

    fun updatePrefs(f: (Prefs) -> Prefs) {
        prefs = f(prefs)
        Store.save(prefs)
    }

    private val lock = Any()

    private fun updateDb(f: (Db) -> Db) = synchronized(lock) {
        db = f(db)
        val snapshot = db
        scope.launch(io) { Store.save(snapshot) }
    }

    /** Waits for queued saves and writes the latest data, e.g. before the window closes. */
    fun flush() = kotlinx.coroutines.runBlocking(io) { Store.save(db) }

    fun setStyle(s: Style) {
        updatePrefs { it.copy(style = s.id) }
        if (s == Style.PANES && screen == Screen.HOME) screen = Screen.OPS
    }
    fun setLang(l: String) { updatePrefs { it.copy(lang = l) }; I18n.apply(l) }

    // cards
    fun saveCard(a: Account) = updateDb { d -> d.copy(accounts = d.accounts.map { if (it.id == a.id) a else it }) }

    /** Editor save: blank name keeps the old one; a default name lets sync rename the card again. */
    fun editCard(id: String, name: String, color: Int) = updateDb { d ->
        d.copy(accounts = d.accounts.map { a ->
            val n = name.trim()
            when {
                a.id != id -> a
                n.isEmpty() -> a.copy(color = color)
                a.isJar -> a.copy(name = n, color = color, renamed = a.renamed || n != a.name)
                else -> a.copy(name = n, color = color, renamed = n != cardName(a.type, a.currency))
            }
        })
    }

    fun moveCard(id: String, delta: Int) {
        val list = cards.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        list.add(j, list.removeAt(i))
        reorder(list.map { it.id })
    }

    fun moveCardTo(id: String, target: Int) {
        val list = cards.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return
        list.add(target.coerceIn(0, list.size - 1), list.removeAt(i))
        reorder(list.map { it.id })
    }

    fun swapCards(a: String, b: String) {
        val ids = cards.map { it.id }.toMutableList()
        val i = ids.indexOf(a); val j = ids.indexOf(b)
        if (i < 0 || j < 0) return
        ids[i] = b; ids[j] = a
        reorder(ids)
    }

    fun makePrimary(id: String) = moveCardTo(id, 0)

    private fun reorder(ids: List<String>) = updateDb { d ->
        d.copy(accounts = d.accounts.map { a -> ids.indexOf(a.id).let { if (it >= 0) a.copy(order = it) else a } })
    }

    fun toggleHidden(id: String) = updateDb { d -> d.copy(accounts = d.accounts.map { if (it.id == id) it.copy(hidden = !it.hidden) else it }) }

    // operations
    fun setNote(txId: String, note: String) = updateDb { d -> d.copy(txs = d.txs.map { if (it.id == txId) it.copy(note = note.ifBlank { null }) else it }) }
    fun setCategory(txId: String, cat: String?) = updateDb { d -> d.copy(txs = d.txs.map { if (it.id == txId) it.copy(category = cat) else it }) }

    fun category(t: Tx): String = when {
        t.category != null -> t.category
        t.amount > 0 -> "Надходження"
        else -> Mcc.group(t.mcc)?.title ?: Mcc.groupForMerchant(t.description)?.title ?: "Інше"
    }

    val categories: List<String> get() = (Mcc.groups.map { it.title } + "Інше").distinct()

    fun resetData() { dropChat(); updateDb { Db() }; updatePrefs { it.copy(lastSync = 0, demo = false) } }

    fun loadDemo() {
        updateDb { Demo.db() }
        updatePrefs { it.copy(demo = true) }
        message = "Завантажено демо-дані"
    }

    // sync
    fun saveToken(t: String) = updatePrefs { it.copy(token = t.trim().ifBlank { null }) }

    fun sync() {
        val token = prefs.token ?: run { message = "Спершу встав токен Monobank у налаштуваннях"; return }
        if (syncing) return
        syncJob = scope.launch {
            try {
                if (prefs.demo) { updateDb { Db() }; updatePrefs { it.copy(demo = false, lastSync = 0) } }
                val api = MonoApi(token)
                syncStatus = "Отримую рахунки"
                val client = withContext(Dispatchers.IO) { api.client() }
                mergeClient(client)
                val now = System.currentTimeMillis() / 1000
                val from = syncFrom(prefs.lastSync, now)
                val targets = cards
                targets.forEachIndexed { i, acc ->
                    if (i > 0) for (s in 60 downTo 1) { syncStatus = "Ліміт Monobank: ще $s с"; delay(1000) }
                    syncStatus = "Виписка ${acc.name} (${i + 1}/${targets.size})"
                    val items = withContext(Dispatchers.IO) { api.statement(acc.id, from, now) }
                    mergeItems(acc, items)
                }
                updatePrefs { it.copy(lastSync = now * 1000) }
                message = "Синхронізовано"
            } catch (e: MonoError) {
                message = e.message
            } catch (e: Exception) {
                message = "Немає зв'язку з Monobank"
            } finally {
                syncStatus = null
            }
        }
    }

    internal fun mergeClient(c: MonoClient) = updateDb { d ->
        val old = d.accounts.associateBy { it.id }
        val fresh = c.accounts.mapIndexed { i, m ->
            val prev = old[m.id]
            Account(
                id = m.id, name = prev?.takeIf { it.renamed }?.name ?: cardName(m.type, m.currencyCode), currency = m.currencyCode,
                balance = m.balance - m.creditLimit, creditLimit = m.creditLimit, maskedPan = m.maskedPan.firstOrNull(), type = m.type,
                color = prev?.color ?: -1, hidden = prev?.hidden ?: false, order = prev?.order ?: (100 + i), renamed = prev?.renamed ?: false,
            )
        } + c.jars.mapIndexed { i, j ->
            val prev = old[j.id]
            Account(id = j.id, name = prev?.takeIf { it.renamed }?.name ?: j.title, currency = j.currencyCode, balance = j.balance, isJar = true, goal = j.goal,
                color = prev?.color ?: -1, order = prev?.order ?: (100 + i), renamed = prev?.renamed ?: false)
        }
        d.copy(accounts = fresh)
    }

    private fun mergeItems(acc: Account, items: List<MonoItem>) = updateDb { d ->
        val known = d.txs.associateBy { it.id }
        val added = items.map { m ->
            val prev = known[m.id]
            Tx(m.id, acc.id, m.time * 1000, m.description, m.mcc, m.amount, m.currencyCode, m.balance, m.comment, prev?.note, prev?.category)
        }
        val ids = added.map { it.id }.toSet()
        d.copy(txs = (d.txs.filter { it.id !in ids } + added).sortedByDescending { it.time })
    }

    // ai
    var chatLines by mutableStateOf(listOf<ChatLine>())
        internal set
    var chatBusy by mutableStateOf(false)
        private set
    var aiModels by mutableStateOf(listOf<String>())
        private set
    var aiModelsStatus by mutableStateOf<String?>(null)
        private set
    private var chat: Pair<AiClient, FinanceChat>? = null
    private var chatJob: Job? = null
    private var modelsJob: Job? = null

    val aiConfig: AiConfig
        get() = prefs.aiProvider.let { id ->
            AiConfig(id, prefs.aiKeys[id].orEmpty(), prefs.aiModels[id] ?: if (id == "claude") CLAUDE_MODELS.first().first else "", if (id == "custom") prefs.aiUrl else "")
        }

    fun setAiProvider(id: String) { updatePrefs { it.copy(aiProvider = id) }; dropChat(); loadAiModels() }
    fun setAiModel(m: String) { updatePrefs { it.copy(aiModels = it.aiModels + (it.aiProvider to m.trim())) }; dropChat() }
    fun setAiUrl(u: String) { updatePrefs { it.copy(aiUrl = u.trim()) }; dropChat(); loadAiModels() }
    fun setAiKey(k: String) {
        updatePrefs { it.copy(aiKeys = if (k.isBlank()) it.aiKeys - it.aiProvider else it.aiKeys + (it.aiProvider to k.trim())) }
        dropChat(); loadAiModels()
    }

    fun loadAiModels() {
        modelsJob?.cancel()
        aiModels = emptyList(); aiModelsStatus = null
        val config = aiConfig
        // The model is not picked yet, so only the address and the key matter.
        if (config.provider == "claude" || !config.copy(model = "-").ready) return
        aiModelsStatus = "Завантажую моделі…"
        modelsJob = scope.launch {
            val res = runCatching { withContext(Dispatchers.IO) { config.open().run { try { models() } finally { close() } } } }
            ensureActive()
            aiModels = res.getOrDefault(emptyList())
            aiModelsStatus = res.exceptionOrNull()?.let { it.message ?: "Немає зв'язку з ШІ" }
        }
    }

    fun askAi(question: String) {
        val q = question.trim()
        if (q.isEmpty() || chatBusy) return
        val config = aiConfig
        chatLines = chatLines + ChatLine(true, q)
        chatBusy = true
        chatJob = scope.launch {
            val line = try {
                if (!config.ready) throw AiException("Спершу додай ключ і вибери модель у налаштуваннях ШІ")
                val c = withContext(Dispatchers.IO) { chat ?: config.open().let { it to FinanceChat(it, LocalFinance(this@AppState)) } }.also { chat = it }
                ChatLine(false, withContext(Dispatchers.IO) { c.second.ask(q) })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ChatLine(false, e.message ?: e.javaClass.simpleName, error = true)
            }
            ensureActive()
            chatLines = chatLines + line
            chatBusy = false
        }
    }

    fun dropChat() {
        chatJob?.cancel()
        chatBusy = false
        val old = chat?.first
        chat = null
        chatLines = emptyList()
        if (old != null) scope.launch(Dispatchers.IO) { runCatching { old.close() } }
    }

    // derived
    fun cur(a: Account) = Currency.byIso(a.currency) ?: Currency.UAH
    fun cur(t: Tx) = Currency.byIso(t.currency) ?: Currency.UAH

    fun txs(filter: String = "all", query: String = "", account: String? = accountFilter): List<Tx> {
        val q = query.trim().lowercase()
        return db.txs.filter { t ->
            (account == null || t.accountId == account) &&
                when (filter) { "out" -> t.amount < 0; "in" -> t.amount > 0; else -> true } &&
                (q.isEmpty() || t.description.lowercase().contains(q) || category(t).lowercase().contains(q) || (t.note?.lowercase()?.contains(q) == true) ||
                    ua.monosync.core.Money.format(kotlin.math.abs(t.amount), cur(t)).contains(q))
        }
    }

    fun monthStart(ym: java.time.YearMonth = java.time.YearMonth.now()) = ym.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun spentIn(ym: java.time.YearMonth, currency: Int = 980): Long {
        val a = monthStart(ym); val b = monthStart(ym.plusMonths(1))
        return db.txs.filter { it.time in a until b && it.amount < 0 && it.currency == currency }.sumOf { -it.amount }
    }

    fun earnedIn(ym: java.time.YearMonth, currency: Int = 980): Long {
        val a = monthStart(ym); val b = monthStart(ym.plusMonths(1))
        return db.txs.filter { it.time in a until b && it.amount > 0 && it.currency == currency }.sumOf { it.amount }
    }

    fun byCategory(ym: java.time.YearMonth, currency: Int = 980): List<Pair<String, Long>> {
        val a = monthStart(ym); val b = monthStart(ym.plusMonths(1))
        return db.txs.filter { it.time in a until b && it.amount < 0 && it.currency == currency }
            .groupBy { category(it) }.map { (k, v) -> k to v.sumOf { -it.amount } }.sortedByDescending { it.second }
    }

    fun day(t: Tx): LocalDate = java.time.Instant.ofEpochMilli(t.time).atZone(ZoneId.systemDefault()).toLocalDate()
}

class ChatLine(val mine: Boolean, val text: String, val error: Boolean = false)

fun Account.available() = balance + creditLimit

/** Statement start in seconds: a day before the last sync, never past Monobank's 31-day limit. */
fun syncFrom(lastSyncMs: Long, nowSec: Long): Long {
    val oldest = nowSec - 31 * 86400
    return if (lastSyncMs > 0) (lastSyncMs / 1000 - 86400).coerceIn(oldest, nowSec) else oldest
}
