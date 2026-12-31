package ua.monosync.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ua.monosync.ai.ReceiptPhoto
import ua.monosync.core.Receipt
import ua.monosync.core.ai.readLoan
import ua.monosync.core.ai.readSlip
import ua.monosync.core.ai.seek
import ua.monosync.core.ai.readReceipt
import ua.monosync.core.sync.Photos
import ua.monosync.ai.aiConfig
import ua.monosync.core.ai.AiException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flowOn
import ua.monosync.data.db.Kind
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import ua.monosync.MonoSyncApp
import ua.monosync.core.Currency
import ua.monosync.data.AppSettings
import ua.monosync.data.NotionRole
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.withLimit
import androidx.room.withTransaction
import ua.monosync.data.remote.NotionDataSource
import ua.monosync.data.remote.NotionPage
import ua.monosync.sync.MonoListenerService
import ua.monosync.sync.SyncScheduler
import ua.monosync.widget.BalanceWidget
import java.time.YearMonth
import java.time.ZoneId

sealed interface Busy {
    data object Idle : Busy
    data class Working(val label: String) : Busy
}

data class NotionDiscovery(
    val sources: List<NotionDataSource> = emptyList(),
    val roles: Map<NotionRole, NotionDataSource> = emptyMap(),
    val currency: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MonoSyncApp
    private val repo = app.repo
    private val notion = app.notion

    val settings: StateFlow<AppSettings> = repo.settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val accounts: StateFlow<List<AccountEntity>> = repo.accounts.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val categories: StateFlow<List<CategoryEntity>> = repo.categories.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val recent: StateFlow<List<TransactionEntity>> = repo.recent(2000).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    /** The whole history, only while a page needs it. */
    val history: StateFlow<List<TransactionEntity>> = repo.recent(Int.MAX_VALUE).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000, 0), emptyList())

    /** Operations that look recorded twice, and what they repeat. */
    val doubles: StateFlow<Map<Long, TransactionEntity>> = combine(recent, repo.accounts) { all, cards -> ua.monosync.data.Copies.find(all, cards) }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** Everything the insights are counted from. */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    val insights: StateFlow<Insights?> = kotlinx.coroutines.flow.combine(kotlinx.coroutines.flow.combine(repo.db.transactions().changes(), repo.accounts, repo.categories, repo.db.subscriptions().observeActive(), repo.loans) { _, _, _, _, _ -> }, repo.sorter.book) { _, b -> b }
        .debounce(250L).map { b -> ua.monosync.ai.RoomFinance(repo).let { f -> Insights(f.transactions(0, Long.MAX_VALUE), f.accounts(), f.subscriptions(), f.loans(), b) } }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(60_000), null)
    fun calmOdd(key: String) = viewModelScope.launch { repo.settings.setCalm(key) }
    fun setYearMusic(v: Boolean) = viewModelScope.launch { repo.settings.setYearMusic(v) }
    fun setWeekNews(v: Boolean) = viewModelScope.launch { repo.settings.setWeekNews(v) }
    fun setOddNews(v: Boolean) = viewModelScope.launch { repo.settings.setOddNews(v) }

    private val _weekBusy = MutableStateFlow(false)
    val weekBusy = _weekBusy.asStateFlow()
    fun askWeek(from: java.time.LocalDate) {
        if (_weekBusy.value) return
        _weekBusy.value = true
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { ua.monosync.sync.askWeek(repo, from) } } catch (e: CancellationException) { throw e
            } catch (e: Exception) { _message.value = e.message ?: "ШІ не відповів" } finally { _weekBusy.value = false }
        }
    }

    private val files = ua.monosync.data.Files(app)
    private val _fileBusy = MutableStateFlow(false)
    val fileBusy = _fileBusy.asStateFlow()
    private val _copy = MutableStateFlow<ua.monosync.core.sync.Backup.Opened?>(null)
    /** A copy that was opened and waits for a yes. */
    val copy = _copy.asStateFlow()

    private fun file(done: String?, block: suspend () -> Unit) {
        if (_fileBusy.value) return
        _fileBusy.value = true
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { block() }; done?.let { _message.value = it } } catch (e: CancellationException) { throw e
            } catch (e: ua.monosync.core.sync.NotBackup) { _message.value = "Це не резервна копія monosync"
            } catch (e: ua.monosync.core.sync.CloudNeedsUpdate) { _message.value = "Копію зроблено новішою версією. Онови застосунок"
            } catch (e: Exception) { _message.value = ua.monosync.i18n.tr("Не вдалося записати файл") + (e.message?.let { ": $it" } ?: "") } finally { _fileBusy.value = false }
        }
    }
    fun saveCopy(to: android.net.Uri) = file("Копію збережено") { files.save(to) }
    fun openCopy(from: android.net.Uri) = file(null) { _copy.value = files.open(from) }
    fun leaveCopy() { _copy.value = null }
    fun restoreCopy() { val c = _copy.value ?: return; _copy.value = null; file("Дані з копії на місці") { files.restore(c) } }
    fun export(to: android.net.Uri, from: java.time.LocalDate, till: java.time.LocalDate, pdf: Boolean) = file("Файл збережено") { files.export(to, from, till, pdf) }

    val pendingCount: StateFlow<Int> = repo.db.transactions().observePendingCount().stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val rawLog = repo.db.raw().observe().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val rules = repo.db.rules().observeAll().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val subscriptions = repo.db.subscriptions().observeActive().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val inbox = repo.inbox.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val unreadInbox = repo.unreadInbox.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    fun markInboxRead(id: Long) = viewModelScope.launch { repo.markInboxRead(id) }
    fun markInboxAllRead() = viewModelScope.launch { repo.markInboxAllRead() }
    val errors = repo.errors.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val failedTx = repo.failedTx.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    fun clearErrors() = viewModelScope.launch { repo.clearErrors() }
    fun retryFailed() = viewModelScope.launch {
        repo.retryFailed()
        SyncScheduler.notionNow(app)
    }
    val monoToken = repo.secrets.monoToken
    val notionToken = repo.secrets.notionToken

    private var today = YearMonth.now()
    private val _month = MutableStateFlow(today)
    val month: StateFlow<YearMonth> = _month.asStateFlow()

    val monthTx: StateFlow<List<TransactionEntity>> = _month.flatMapLatest { ym ->
        val zone = ZoneId.systemDefault()
        repo.range(ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(), ym.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val prevMonthTx: StateFlow<List<TransactionEntity>> = _month.flatMapLatest { ym ->
        val zone = ZoneId.systemDefault()
        val prev = ym.minusMonths(1)
        repo.range(prev.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(), ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val monoWork = SyncScheduler.observeMono(app).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val monoRunning: StateFlow<Boolean> = monoWork
        .map { list -> list.any { it.state == WorkInfo.State.RUNNING } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Enqueued but not running: waiting for network, a delay or a retry backoff. */
    val monoQueued: StateFlow<Boolean> = monoWork
        .map { list -> list.none { it.state == WorkInfo.State.RUNNING } && list.any { it.state == WorkInfo.State.ENQUEUED } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val notionRunning: StateFlow<Boolean> = SyncScheduler.observeNotion(app)
        .map { list -> list.any { it.state == WorkInfo.State.RUNNING } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _listener = MutableStateFlow(MonoListenerService.isEnabled(app))
    val listenerEnabled: StateFlow<Boolean> = _listener.asStateFlow()

    private val _busy = MutableStateFlow<Busy>(Busy.Idle)
    val busy: StateFlow<Busy> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _discovery = MutableStateFlow<NotionDiscovery?>(null)
    val discovery: StateFlow<NotionDiscovery?> = _discovery.asStateFlow()

    fun consumeMessage() { _message.value = null }
    fun say(text: String) { _message.value = text }

    suspend fun isEmpty() = repo.db.accounts().all().isEmpty()

    fun refreshPermissions() {
        val now = YearMonth.now()
        if (now != today) { _month.compareAndSet(today, now); today = now }
        _listener.value = MonoListenerService.isEnabled(app)
        if (_listener.value) MonoListenerService.requestRebind(app)
    }

    fun setMonth(ym: YearMonth) { _month.value = ym }

    private var busyToken = 0

    private fun work(label: String, block: suspend () -> Unit): Job =
        viewModelScope.launch {
            val token = ++busyToken
            _busy.value = Busy.Working(label)
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = e.message ?: e.javaClass.simpleName
            } finally {
                if (busyToken == token) _busy.value = Busy.Idle
            }
        }

    // Monobank

    fun connectMono(token: String) = work("Перевіряю токен…") {
        repo.secrets.setMonoToken(token)
        try {
            val fresh = repo.syncClientInfo()
            _message.value = if (fresh.isEmpty()) "Monobank підключено" else "Monobank підключено, знайдено карток: ${fresh.size}"
            SyncScheduler.monoNow(app, full = true)
        } catch (e: Exception) {
            repo.secrets.setMonoToken(null)
            throw e
        }
    }

    fun disconnectMono() = work("Відключаю…") {
        repo.secrets.setMonoToken(null)
        repo.settings.clearMono()
    }

    fun syncMono(full: Boolean = false, days: Int = 0) {
        if (repo.secrets.monoToken.value == null) {
            _message.value = "Спершу додай токен Monobank у налаштуваннях"
            return
        }
        // A plain tap must not cut off a long history load.
        if (!full && days == 0 && monoRunning.value) {
            _message.value = "Синхронізація триває"
            return
        }
        SyncScheduler.monoNow(app, full = full, days = days)
        _message.value = "Синхронізація з Monobank запущена. Банк дозволяє 1 запит на хвилину, тому кілька карток займуть кілька хвилин"
    }

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** Pull on the home page: new operations from every connected place. */
    fun refresh() {
        if (_refreshing.value) return
        _refreshing.value = true
        viewModelScope.launch {
            try {
                val mono = repo.secrets.monoToken.value != null
                val eb = repo.secrets.ebSession.value != null
                val seen = recent.value.mapTo(HashSet()) { it.id }
                val started = monoRunning.value
                if (mono && !started) SyncScheduler.monoNow(app)
                // European banks allow only a few requests a day.
                if (eb && System.currentTimeMillis() - repo.settings.current().eb.lastSync > 30 * 60_000L) SyncScheduler.ebNow(app)
                launch { runCatching { app.pc.run() } }
                launch { runCatching { app.drive.run(force = true) } }
                delay(1200)
                val done = !mono || withTimeoutOrNull(9000) { monoWork.first { l -> l.none { !it.state.isFinished } } } != null
                delay(300)
                val fresh = recent.value.count { it.id !in seen }
                _message.value = when {
                    !mono && !eb -> "Спершу додай токен Monobank у налаштуваннях"
                    fresh > 0 -> "Нових операцій: $fresh"
                    !done -> "Синхронізація триває"
                    monoWork.value.any { it.state == WorkInfo.State.FAILED } -> "Не вдалося синхронізувати Monobank"
                    else -> "Нових операцій немає"
                }
            } finally {
                _refreshing.value = false
            }
        }
    }

    fun setMonoAutoSync(v: Boolean) = viewModelScope.launch { repo.settings.setMonoAutoSync(v) }
    fun setHistoryDays(v: Int) = viewModelScope.launch { repo.settings.setHistoryDays(v) }

    // Notion

    private var discoveryJob: Job? = null
    private var parentsJob: Job? = null

    fun discoverNotion(token: String) {
        discoveryJob?.cancel()
        discoveryJob = work("Шукаю бази в Notion…") { discover(token) }
    }

    private suspend fun discover(token: String) {
        if (token.isNotBlank()) repo.secrets.setNotionToken(token)
        val sources = notion.discover()
        yield() // the user may have backed out while the request was in flight
        if (sources.isEmpty()) {
            _message.value = "Інтеграція не бачить жодної бази. Відкрий сторінку з фінансами в Notion → ••• → Connections і додай інтеграцію"
        }
        val roles = notion.guessRoles(sources)
        _discovery.value = NotionDiscovery(sources, roles, null)
    }

    fun setRole(role: NotionRole, ds: NotionDataSource?) {
        val d = _discovery.value ?: return
        val roles = d.roles.toMutableMap()
        if (ds == null) roles.remove(role) else roles[role] = ds
        _discovery.value = d.copy(roles = roles)
    }

    fun setDiscoveryCurrency(code: String?) {
        _discovery.value = _discovery.value?.copy(currency = code)
    }

    fun previewConfig() = _discovery.value?.let { notion.buildConfig(it.roles, it.currency) }

    fun saveNotion(onDone: () -> Unit) = work("Зберігаю й підтягую рахунки та категорії…") {
        val d = _discovery.value ?: return@work
        notion.saveRoles(d.roles, d.currency)
        _discovery.value = null
        _message.value = "Notion підключено"
        SyncScheduler.notionNow(app)
        onDone()
    }

    fun cancelDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        _discovery.value = null
    }

    private val _notionParents = MutableStateFlow<List<NotionPage>?>(null)
    val notionParents: StateFlow<List<NotionPage>?> = _notionParents.asStateFlow()

    fun findNotionParents(token: String) {
        parentsJob?.cancel()
        parentsJob = work("Шукаю сторінки в Notion…") {
            if (token.isNotBlank()) repo.secrets.setNotionToken(token)
            val pages = notion.parentPages()
            yield()
            if (pages.isEmpty()) {
                _message.value = "Інтеграція не бачить жодної сторінки. Відкрий у Notion сторінку, куди покласти monosync → ••• → Connections → додай інтеграцію"
            } else _notionParents.value = pages
        }
    }

    fun cancelNotionParents() {
        parentsJob?.cancel()
        parentsJob = null
        _notionParents.value = null
    }

    fun createNotionTemplate(parent: NotionPage, currency: Currency) = work("Створюю сторінку monosync в Notion…") {
        _notionParents.value = null
        notion.createTemplate(parent.id, currency)
        _discovery.value = null
        _message.value = "Сторінку monosync створено в «${parent.title}» і підключено"
        SyncScheduler.notionNow(app)
    }

    fun refreshNotionLookups() = work("Оновлюю рахунки й категорії…") {
        notion.refreshLookups()
        _message.value = "Рахунки й категорії з Notion оновлено"
    }

    fun disconnectNotion() = work("Відключаю Notion…") {
        repo.secrets.setNotionToken(null)
        repo.settings.setNotionEnabled(false)
        repo.settings.setNotionConfig(null)
    }

    fun setNotionEnabled(v: Boolean) = viewModelScope.launch {
        repo.settings.setNotionEnabled(v)
        if (v) SyncScheduler.notionNow(app)
    }

    fun setNotionIncludeTime(v: Boolean) = viewModelScope.launch { repo.settings.setNotionIncludeTime(v) }
    fun setNotionStartAt(v: Long) = viewModelScope.launch {
        repo.settings.setNotionStartAt(v)
        repo.db.accounts().all().filter { it.confirmed }.forEach { repo.db.transactions().releaseForAccount(it.id, v) }
        SyncScheduler.notionNow(app)
    }

    fun pushNotion() = viewModelScope.launch {
        repo.db.transactions().retryErrors()
        SyncScheduler.notionNow(app)
    }

    // Transactions

    fun addMark(n: String) = viewModelScope.launch { repo.settings.setMarks { m -> if (n in m) m else m + (n to ua.monosync.core.MarkSum.PLAIN) } }
    fun setMarkDays(n: String, d: ua.monosync.core.MarkDays?) = viewModelScope.launch { repo.settings.setMarks { it + (n to (d?.toString() ?: ua.monosync.core.MarkSum.PLAIN)) } }
    fun changeMark(old: String, new: String?) = viewModelScope.launch { repo.changeMark(old, new); afterChange() }
    fun owe(id: String?, d: ua.monosync.core.Owed?) = viewModelScope.launch { repo.settings.setDebts { m -> if (d == null) m - id.orEmpty() else m + ((id ?: ua.monosync.core.Owed.newId()) to d.toJson()) } }
    fun paidOwed(id: String, on: Boolean) = viewModelScope.launch { repo.settings.setDebts { m -> ua.monosync.core.Owed.of(m[id])?.let { m + (id to it.copy(done = on).toJson()) } ?: m } }
    fun paidShare(id: Long, who: String, on: Boolean) = viewModelScope.launch { repo.setExtra(id) { e -> e.copy(shares = e.shares.map { if (it.name == who) it.copy(done = on) else it }) }; afterChange() }

    fun saveTransaction(tx: TransactionEntity) = viewModelScope.launch {
        repo.saveTransaction(tx)
        afterChange()
    }

    fun setCategory(tx: TransactionEntity, categoryId: String?) = viewModelScope.launch {
        repo.setCategory(tx, categoryId, remember = true)
        afterChange()
    }

    fun addManual(tx: TransactionEntity) = viewModelScope.launch {
        repo.addManual(tx)
        tx.categoryId?.let { withContext(Dispatchers.IO) { repo.sorter.settle(tx, it) } }
        afterChange()
    }

    val pairing = repo.secrets.pairing
    val pcStatus = app.pc.status
    val drive = repo.secrets.drive
    val driveStatus = app.drive.status
    suspend fun followDrive() = app.drive.follow()
    fun syncDrive() = viewModelScope.launch { app.drive.run(force = true) }
    data class DriveDoor(val busy: Boolean = false, val error: String? = null, val ask: android.app.PendingIntent? = null)
    private val _driveDoor = MutableStateFlow(DriveDoor())
    val driveDoor = _driveDoor.asStateFlow()
    private var entering: String? = null

    private fun driveStep(step: suspend () -> com.google.android.gms.auth.api.identity.AuthorizationResult) = viewModelScope.launch {
        val who = entering ?: return@launch
        try {
            val r = step()
            val ask = r.pendingIntent
            if (r.hasResolution() && ask != null) { _driveDoor.value = DriveDoor(true, ask = ask); return@launch }
            if (ua.monosync.core.sync.DriveLogin.SCOPE !in r.grantedScopes) throw ua.monosync.core.sync.DriveError(403, ua.monosync.core.sync.DriveLogin.NO_SCOPE)
            entering = null
            _driveDoor.value = DriveDoor()
            app.drive.enter(who)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _driveDoor.value = DriveDoor(error = ua.monosync.core.sync.driveProblem(e))
        }
    }

    fun enterDrive(who: String) {
        entering = who
        _driveDoor.value = DriveDoor(true)
        driveStep { ua.monosync.data.GoogleDoor.ask(app, who) }
    }
    fun driveAsked() { _driveDoor.value = DriveDoor(true) }
    fun driveAnswer(data: android.content.Intent?) = driveStep { ua.monosync.data.GoogleDoor.answer(app, data) }
    fun leaveDrive() = viewModelScope.launch { app.drive.leave() }
    fun askDrive() = viewModelScope.launch { repo.secrets.driveAt = 0; app.pc.run(full = true) }

    class CashQuestion(val tx: TransactionEntity, val boxes: List<AccountEntity>)
    private val _cash = MutableStateFlow<CashQuestion?>(null)
    val cashQuestion: StateFlow<CashQuestion?> = _cash.asStateFlow()
    private val cashLater = HashSet<Long>()

    init {
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(recent, accounts) { _, _ -> }.collect {
                val tx = repo.cashIns().firstOrNull { it.id !in cashLater }
                if (_cash.value?.tx?.id != tx?.id && (tx != null || _cash.value?.tx?.userEdited != true)) _cash.value = tx?.let { CashQuestion(it, repo.cashBoxes(it)) }
            }
        }
    }

    fun askCash(tx: TransactionEntity) = viewModelScope.launch {
        val boxes = repo.cashBoxes(tx)
        if (boxes.isEmpty()) _message.value = "Спершу додай картку готівки: на цей час її ще не було" else _cash.value = CashQuestion(tx, boxes)
    }
    fun cashLater() { _cash.value?.let { cashLater += it.tx.id }; _cash.value = null }
    fun notCash(tx: TransactionEntity) = viewModelScope.launch { repo.notCash(tx); _cash.value = null; afterChange() }
    fun fromCash(tx: TransactionEntity, box: AccountEntity, given: Long, fee: Long, photo: String? = null) = viewModelScope.launch { repo.fromCash(tx, box, given, fee, photo); _cash.value = null; afterChange() }
    suspend fun followPc() = app.pc.follow()
    fun pairPc(p: ua.monosync.core.sync.Pairing) = viewModelScope.launch { app.pc.pair(p) }
    fun syncPc() = viewModelScope.launch { app.pc.run(full = true) }
    fun unpairPc() = viewModelScope.launch { app.pc.unpair() }

    fun setCash(sums: Map<Currency, Long>, done: (String) -> Unit = {}) = viewModelScope.launch {
        sums.map { (c, v) -> repo.setCash(c, v) }.firstOrNull()?.let(done)
        BalanceWidget.refresh(app)
    }

    fun noteLimit(a: AccountEntity, from: Long, to: Long) = viewModelScope.launch {
        repo.noteLimit(a, from, to)
        _message.value = "Записано в операції"
    }

    fun deleteTransaction(tx: TransactionEntity) = viewModelScope.launch {
        repo.deleteTransaction(tx)
        afterChange()
    }

    fun answerDouble(tx: TransactionEntity, copy: Boolean) = viewModelScope.launch {
        repo.answerDouble(tx, copy)
        afterChange()
    }

    fun resend(tx: TransactionEntity) = viewModelScope.launch {
        repo.pushToNotion(tx)
        SyncScheduler.notionNow(app)
    }

    private suspend fun afterChange() {
        SyncScheduler.notionNow(app, 2)
        BalanceWidget.refresh(app)
    }

    // Accounts

    fun confirmAccount(account: AccountEntity, name: String, currency: Currency, notionAccountId: String?) = viewModelScope.launch {
        repo.confirmAccount(account, name, currency, notionAccountId)
        if (settings.value.primaryAccountId == null && currency == Currency.UAH) repo.settings.setPrimaryAccount(account.id)
        afterChange()
    }

    fun updateAccount(account: AccountEntity) = viewModelScope.launch {
        repo.updateAccount(account)
        afterChange()
    }

    fun mergeAccounts(from: AccountEntity, into: AccountEntity) = viewModelScope.launch {
        repo.mergeAccounts(from, into)
        BalanceWidget.refresh(app)
        _message.value = "«${from.name}» об'єднано з «${into.name}»"
    }

    fun deleteAccount(account: AccountEntity) = viewModelScope.launch { repo.deleteAccount(account); BalanceWidget.refresh(app) }

    fun reorderAccounts(ids: List<String>) = viewModelScope.launch {
        repo.reorderAccounts(ids)
        BalanceWidget.refresh(app)
    }

    fun setPrimary(id: String) = viewModelScope.launch {
        repo.settings.setPrimaryAccount(id)
        BalanceWidget.refresh(app)
    }

    fun guessNotionAccount(account: AccountEntity) =
        notion.guessNotionAccount(account.name, Currency.byIso(account.currency) ?: Currency.UAH, settings.value.notionAccounts)

    // Misc

    fun setHomeStyle(v: String) = viewModelScope.launch { repo.settings.setHomeStyle(v) }
    val ownSkins get() = app.pc.own.shelf
    private suspend fun cardSkins() = repo.db.accounts().all().map { it.skin }
    fun forgetSkin(path: String) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { if (path !in cardSkins()) app.pc.own.forget(path) }

    fun setCardPreset(account: AccountEntity, skin: String?) = viewModelScope.launch {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { app.pc.own.keep(cardSkins()) }
        repo.db.accounts().setSkin(account.id, skin)
    }
    fun setCardSkin(account: AccountEntity, uri: android.net.Uri) = viewModelScope.launch {
        val path = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val dir = java.io.File(app.filesDir, "skins").apply { mkdirs() }
            val type = app.contentResolver.getType(uri).orEmpty()
            val ext = when {
                type.contains("gif") -> "gif"
                type.contains("png") -> "png"
                type.contains("webp") -> "webp"
                else -> "jpg"
            }
            val file = java.io.File(dir, "${account.id.hashCode().toUInt()}-${System.currentTimeMillis()}.$ext")
            runCatching {
                app.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
                app.pc.own.same(file.path)?.also { file.delete() } ?: file.path.also { app.pc.own.keep(cardSkins(), it) }
            }.onFailure { file.delete() }.getOrNull()
        }
        if (path != null) repo.db.accounts().setSkin(account.id, path)
    }
    fun setCashLook(v: String) = viewModelScope.launch { repo.settings.setCashLook(v) }
    fun setCardStyle(v: String) = viewModelScope.launch { repo.settings.setCardStyle(v) }
    fun setAccent(v: String) = viewModelScope.launch { repo.settings.setAccent(v) }
    fun setCardLean(v: Boolean) = viewModelScope.launch { repo.settings.setCardLean(v) }
    fun setJarGlass(v: Boolean) = viewModelScope.launch { repo.settings.setJarGlass(v) }
    fun setLogos(v: Boolean) = viewModelScope.launch { repo.settings.setLogos(v) }
    fun setLite(v: Boolean) = viewModelScope.launch { repo.settings.setLite(v) }
    fun setSnow(v: Boolean) = viewModelScope.launch { repo.settings.setSnow(v) }
    fun setWinterIcon(v: Boolean) = viewModelScope.launch {
        repo.settings.setWinterIcon(v)
        ua.monosync.ui.components.AppIcon.apply(app, v)
    }
    fun accountTx(id: String) = repo.forAccount(id)
    fun observeTx(id: Long) = repo.observeTx(id)
    fun setDynamicColor(v: Boolean) = viewModelScope.launch { repo.settings.setDynamicColor(v) }
    fun setNotifyOnRecord(v: Boolean) = viewModelScope.launch { repo.settings.setNotifyOnRecord(v) }
    fun createCategory(name: String, budget: Long?, groupKey: String?, icon: String? = null, onCreated: (String) -> Unit = {}) = work("Створюю категорію…") {
        val clean = name.trim()
        val id = if (notion.canWriteCategories()) {
            val pageId = notion.createCategory(clean, budget)
            repo.db.categories().upsert(listOf(CategoryEntity(pageId, clean, budget, groupKey, fromNotion = true, sortOrder = -1, icon = icon)))
            pageId
        } else {
            repo.addLocalCategory(clean, budget, groupKey, icon)
        }
        onCreated(id)
        _message.value = "Категорію «$clean» створено"
    }

    fun updateCategory(c: CategoryEntity) = work("Зберігаю категорію…") {
        repo.db.categories().upsert(listOf(c))
        if (c.fromNotion && notion.canWriteCategories()) notion.updateCategory(c.id, c.name, c.budget)
    }

    fun setLimits(currency: Currency, limits: Map<String, Long>) = viewModelScope.launch {
        val main = repo.settings.current().budgetCur
        repo.db.withTransaction { repo.db.categories().run { upsert(all().filter { it.id in limits }.map { it.withLimit(currency, limits.getValue(it.id), main) }) } }
        BalanceWidget.refresh(app)
    }

    /** Limits changed on the budget page go to Notion when the page is left. */
    fun sendLimits(limits: Map<String, Long>) {
        if (limits.isEmpty()) return
        viewModelScope.launch {
            val changed = repo.db.categories().all().filter { it.id in limits }.map { it.copy(budget = limits.getValue(it.id).takeIf { v -> v > 0 }) }
            repo.db.categories().upsert(changed)
            if (!notion.canWriteCategories()) return@launch
            runCatching { changed.filter { it.fromNotion }.forEach { notion.updateCategory(it.id, it.name, it.budget) } }
                .onFailure { if (it is CancellationException) throw it; _message.value = "Не вдалося зберегти бюджети в Notion" }
        }
    }

    val halfYear: StateFlow<List<TransactionEntity>> = run {
        val from = YearMonth.now().minusMonths(5).atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        repo.range(from, Long.MAX_VALUE).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    fun deleteCategory(c: CategoryEntity) = viewModelScope.launch {
        repo.deleteCategory(c)
        BalanceWidget.refresh(app)
        _message.value = "Категорію «${c.name}» видалено"
    }

    fun updateSubscription(s: ua.monosync.data.db.SubscriptionEntity) = viewModelScope.launch {
        repo.db.subscriptions().update(s.copy(userEdited = true, notifiedFor = if (s.remind) s.notifiedFor else 0))
    }

    fun dismissSubscription(s: ua.monosync.data.db.SubscriptionEntity) = viewModelScope.launch {
        repo.db.subscriptions().update(s.copy(dismissed = true))
        _message.value = "«${s.name}» більше не вважається підпискою"
    }

    fun markAsSubscription(tx: TransactionEntity) = viewModelScope.launch {
        repo.markAsSubscription(tx)
        _message.value = "Додано в підписки"
    }

    fun refreshSubscriptions() = work("Шукаю підписки…") {
        repo.refreshSubscriptions()
        _message.value = "Підписки оновлено"
    }

    fun setSubReminders(on: Boolean) = viewModelScope.launch { repo.settings.setSubReminders(on) }
    fun setSubRemindDays(days: Set<Int>) = viewModelScope.launch { repo.settings.setSubRemindDays(days) }

    // Enable Banking

    val ebKey = repo.secrets.ebKey
    val ebSession = repo.secrets.ebSession
    val ebRunning: StateFlow<Boolean> = SyncScheduler.observeEb(app)
        .map { list -> list.any { it.state == WorkInfo.State.RUNNING } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _aspsps = MutableStateFlow<List<ua.monosync.data.remote.EbAspsp>>(emptyList())
    val aspsps: StateFlow<List<ua.monosync.data.remote.EbAspsp>> = _aspsps.asStateFlow()

    private val _ebAuthUrl = MutableStateFlow<String?>(null)
    val ebAuthUrl: StateFlow<String?> = _ebAuthUrl.asStateFlow()

    fun setMonoEnabled(v: Boolean) = viewModelScope.launch { repo.settings.setMonoEnabled(v) }

    fun setEbAppId(id: String) = viewModelScope.launch { repo.settings.updateEb { it.copy(appId = id.trim()) } }
    fun setEbRedirect(url: String) = viewModelScope.launch { repo.settings.updateEb { it.copy(redirectUrl = url.trim()) } }

    fun setEbBank(name: String, country: String) = viewModelScope.launch {
        repo.settings.updateEb { it.copy(aspspName = name, aspspCountry = country) }
    }

    val aiKeys = repo.secrets.aiKeys
    fun setAiProvider(v: String) = viewModelScope.launch { repo.settings.setAiProvider(v); desk.rewire(); loadAiModels() }
    fun setAiKey(provider: String, v: String?) { repo.secrets.setAiKey(provider, v); desk.rewire(); if (v != null) loadAiModels() }
    fun setAiModel(provider: String, v: String) = viewModelScope.launch { repo.settings.setAiModel(provider, v); desk.rewire() }
    fun setAskReceipt(v: Boolean) = viewModelScope.launch { repo.settings.setAskReceipt(v) }

    /** Credits with their payments, and operations that look like one. */
    val loans: StateFlow<Pair<List<ua.monosync.core.LoanState>, List<ua.monosync.core.LoanHint>>> =
        kotlinx.coroutines.flow.combine(repo.loans, repo.range(0, Long.MAX_VALUE)) { l, rows ->
            val ops = repo.loanOps(rows)
            val today = java.time.LocalDate.now()
            ua.monosync.core.Loans.all(l, ops, today) to ua.monosync.core.Loans.hints(l, ops, today)
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList<ua.monosync.core.LoanState>() to emptyList())

    /** The credit form filled in from a payment that was taken for a subscription. */
    fun loanOf(s: ua.monosync.data.db.SubscriptionEntity, done: (ua.monosync.core.Loan) -> Unit) = viewModelScope.launch { done(repo.loanOf(s)) }

    fun saveLoan(l: ua.monosync.core.Loan) = viewModelScope.launch { repo.saveLoan(l) }

    fun payLoan(s: ua.monosync.core.LoanState) =
        saveLoan(s.loan.copy(marks = s.loan.marks + ua.monosync.core.LoanMark(java.time.LocalDate.now().toEpochDay(), s.nextSum)))

    /** The same purchase already brought by the bank. */
    suspend fun twin(r: Receipt): TransactionEntity? {
        val day = 86_400_000L
        val at = r.bought(java.time.LocalDateTime.now())?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: System.currentTimeMillis()
        return repo.db.transactions().range(at - day * 3 / 2, at + day * 3 / 2)
            .filter { it.kind == Kind.EXPENSE && it.receipt == null && it.amount == -r.total && (r.currency == null || r.currency!!.iso == it.currency) }.minByOrNull { kotlin.math.abs(it.time - at) }
    }

    fun setAiParse(v: Boolean) = viewModelScope.launch { repo.settings.setAiParse(v) }

    fun setAiUrl(v: String) {
        // Android blocks plain http, even at home.
        if (!v.trim().startsWith("https://")) { _message.value = "Адреса сервісу ШІ має починатися з https://"; return }
        viewModelScope.launch { repo.settings.setAiUrl(v); desk.rewire(); loadAiModels() }
    }

    data class AiModels(val list: List<String> = emptyList(), val loading: Boolean = false, val error: String? = null)
    private val _aiModels = MutableStateFlow(AiModels())
    val aiModels: StateFlow<AiModels> = _aiModels.asStateFlow()
    private var modelsJob: Job? = null

    fun loadAiModels() {
        modelsJob?.cancel()
        modelsJob = viewModelScope.launch {
            _aiModels.value = AiModels(loading = true)
            val config = repo.settings.current().aiConfig(repo.secrets.aiKeys.value)
            // The model is not picked yet, so only the address and the key matter.
            if (config.provider == "claude" || ua.monosync.core.ai.aiProvider(config.provider).device || !config.copy(model = "-").ready) { _aiModels.value = AiModels(); return@launch }
            _aiModels.value = try {
                AiModels(withContext(Dispatchers.IO) { config.open().run { try { models() } finally { close() } } })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AiModels(error = e.message ?: e.javaClass.simpleName)
            }
        }
    }

    val desk = ua.monosync.common.ChatDesk(viewModelScope, ua.monosync.ai.PhoneHost(app, repo, notion, ::status, ::afterChange))

    fun attach(uris: List<android.net.Uri>) = viewModelScope.launch {
        try {
            withContext(Dispatchers.IO) { uris.map { ua.monosync.ai.aiFile(app, it) }.also { ReceiptPhoto.clear(app) } }.forEach(desk::attach)
        } catch (e: AiException) {
            _message.value = e.message
        }
    }

    val phoneAi get() = app.phoneAi

    private suspend fun status(): Map<String, String> = repo.settings.current().let { s ->
        fun time(ms: Long) = if (ms <= 0) "never" else java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().toString().take(16)
        fun on(v: Boolean) = if (v) "connected" else "not connected"
        mapOf(
            "version" to ua.monosync.BuildConfig.VERSION_NAME, "device" to "Android phone", "interface_language" to ua.monosync.i18n.L10n.lang, "design" to s.homeStyle,
            "monobank_api" to if (monoToken.value == null) on(false) else "connected, last sync ${time(s.monoLastSync)}" + s.monoLastError?.let { ", error: $it" }.orEmpty(),
            "notification_access" to listenerEnabled.value.toString(),
            "notion" to on(s.notionConfig != null) + s.notionLastError?.let { ", error: $it" }.orEmpty(),
            "pc" to on(pairing.value != null), "google_drive" to on(drive.value != null),
            "ai_service" to ua.monosync.core.ai.aiProvider(s.aiProvider).title, "offer_receipt_photo" to s.askReceipt.toString(),
        )
    }

    /** A limit from a button in the chat. */
    fun setLimit(category: String?, amount: Long, currency: Currency?) = viewModelScope.launch {
        val c = ua.monosync.core.ai.AppAction.find(repo.db.categories().all(), category) { it.name }
        if (c == null) { _message.value = "Немає такої категорії"; return@launch }
        val main = repo.settings.current().budgetCur
        if (currency == null || currency == main) sendLimits(mapOf(c.id to amount)) else setLimits(currency, mapOf(c.id to amount))
        _message.value = "Ліміт збережено"
    }

    /** Asks the AI what a search that found nothing meant. */
    suspend fun seek(query: String, places: List<ua.monosync.core.SearchItem>): ua.monosync.core.ai.Seek? = withContext(Dispatchers.IO) {
        val config = repo.settings.current().aiConfig(repo.secrets.aiKeys.value)
        val names = places.groupBy({ it.kind }, { it.title })
        fun of(vararg k: ua.monosync.core.SearchKind) = k.flatMap { names[it].orEmpty() }
        config.open().run { try { seek(query, java.time.LocalDate.now(), places, of(ua.monosync.core.SearchKind.CATEGORY), of(ua.monosync.core.SearchKind.CARD, ua.monosync.core.SearchKind.JAR)) } finally { close() } }
    }

    suspend fun aiReady() = repo.settings.current().aiConfig(repo.secrets.aiKeys.value).ready

    /** Answers with the receipt and its stored photos, which are dropped later unless the user keeps it. */
    fun readReceipt(photos: List<android.net.Uri>, onDone: (Result<Receipt>, String?) -> Unit) { viewModelScope.launch {
        var id: String? = null
        val res = try {
            Result.success(withContext(Dispatchers.IO) {
                val jpegs = photos.map { ReceiptPhoto.load(app, it) }
                id = Photos.join(jpegs.mapNotNull(app.pc.skins::keep))
                val config = repo.settings.current().aiConfig(repo.secrets.aiKeys.value)
                if (!config.ready) throw AiException("Щоб читати чеки, підключи ШІ в налаштуваннях")
                val cats = repo.db.categories().all().associate { it.name to it.id }
                config.open().run { try { readReceipt(jpegs, cats) } finally { close() } }
            })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        withContext(Dispatchers.IO) { ReceiptPhoto.clear(app) }
        onDone(res, id)
    } }

    fun readLoan(photo: android.net.Uri, onDone: (Result<ua.monosync.core.LoanShot>) -> Unit) { viewModelScope.launch {
        val res = try {
            Result.success(withContext(Dispatchers.IO) {
                val jpeg = ReceiptPhoto.load(app, photo)
                val config = repo.settings.current().aiConfig(repo.secrets.aiKeys.value)
                if (!config.ready) throw AiException("Щоб читати скріншоти, підключи ШІ в налаштуваннях")
                config.open().run { try { readLoan(jpeg, java.time.LocalDate.now()) } finally { close() } }
            })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        onDone(res)
    } }

    fun addPhoto(photos: List<android.net.Uri>, onDone: (String?) -> Unit) { viewModelScope.launch {
        onDone(withContext(Dispatchers.IO) { runCatching { Photos.join(photos.mapNotNull { app.pc.skins.keep(ReceiptPhoto.load(app, it)) }) }.getOrNull().also { ReceiptPhoto.clear(app) } })
    } }

    /** Reads the kept [photo] of a receipt for cash put on a card. */
    fun readSlip(photo: String, onDone: (Result<ua.monosync.core.CashSlip>) -> Unit) { viewModelScope.launch {
        val res = try {
            Result.success(withContext(Dispatchers.IO) {
                val config = repo.settings.current().aiConfig(repo.secrets.aiKeys.value)
                if (!config.ready) throw AiException("Підключи ШІ в налаштуваннях, і він сам звірить чек з операцією")
                val jpegs = Photos.ids(photo).mapNotNull { photoFile(it)?.readBytes() }
                config.open().run { try { readSlip(jpegs, java.time.LocalDate.now()) } finally { close() } }
            })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        onDone(res)
    } }

    suspend fun feeOf(tx: TransactionEntity) = repo.feeOf(tx)
    fun setFee(old: TransactionEntity, tx: TransactionEntity, fee: Long) = viewModelScope.launch { repo.setFee(old, tx, fee); afterChange() }

    fun photoFile(id: String): java.io.File? = app.pc.skins.path(id)?.let { java.io.File(it) }

    fun dropPhoto(photo: String) = viewModelScope.launch(Dispatchers.IO) {
        val used = repo.db.transactions().photos().flatMapTo(HashSet()) { Photos.ids(it) }
        Photos.ids(photo).filter { it !in used }.forEach { photoFile(it)?.delete() }
    }

    fun setAiSort(v: Boolean) = viewModelScope.launch { repo.settings.setAiSort(v) }

    val sortBook = repo.sorter.book
    private val judged = java.util.concurrent.atomic.AtomicReference<kotlinx.coroutines.Job?>()
    /** Goes on after the screen is left, so the answer is ready next time. */
    suspend fun judge(payees: List<ua.monosync.core.ai.AiTx>) {
        val job = judged.get()?.takeIf { it.isActive } ?: viewModelScope.launch(Dispatchers.IO) { repo.sorter.judge(payees) }.also(judged::set)
        job.join()
    }
    fun setSalary(s: ua.monosync.core.Salary?) { viewModelScope.launch(Dispatchers.IO) { repo.sorter.update { it.salary(s) }; afterChange() } }
    private suspend fun payday(id: String, f: (ua.monosync.core.ai.SortBook) -> ua.monosync.core.ai.SortBook) { repo.sorter.update { f(it) }; ua.monosync.sync.Notifier.dropPayday(app, id); afterChange() }
    fun payThis(m: ua.monosync.core.Missed, t: ua.monosync.core.ai.AiTx) { viewModelScope.launch(Dispatchers.IO) { payday(m.id) { b -> (if (t.key.isEmpty()) b else b.paySay(t.key, true)).payday(m.id, true) } } }
    fun payLater(m: ua.monosync.core.Missed) { viewModelScope.launch(Dispatchers.IO) { payday(m.id) { it.paydayLater(m.id, java.time.LocalDate.now().plusDays(1)) } } }
    fun paySkip(m: ua.monosync.core.Missed) { viewModelScope.launch(Dispatchers.IO) { payday(m.id) { it.payday(m.id, false) } } }
    private val paid = HashSet<String>()
    fun payAdd(m: ua.monosync.core.Missed, place: ua.monosync.common.PayPlace, sum: Long) {
        if (!paid.add(m.id)) return
        viewModelScope.launch(Dispatchers.IO) {
            if (repo.db.accounts().byId(place.id) == null) repo.setCash(place.currency, 0)
            repo.addManual(TransactionEntity(accountId = place.id, time = m.time(java.time.LocalDateTime.now()), amount = sum, currency = place.currency.iso, kind = Kind.INCOME, description = m.name, source = ua.monosync.data.db.Source.MANUAL))
            payday(m.id) { it.payday(m.id, true) }
            BalanceWidget.refresh(app)
        }
    }

    val rateBook = repo.rateBook
    private val _rateBusy = MutableStateFlow(false)
    val rateBusy: StateFlow<Boolean> = _rateBusy.asStateFlow()
    fun refreshRates(bank: Boolean, asked: Boolean = false) = viewModelScope.launch {
        if (_rateBusy.value) return@launch
        _rateBusy.value = true
        val ok = try { repo.refreshRates(bank, asked) } finally { _rateBusy.value = false }
        if (asked) _message.value = if (ok) "Курс оновлено" else "Не вдалося оновити курс, показую останній"
    }
    fun pickRates(a: String, b: String, from: ua.monosync.core.RateFrom?) = viewModelScope.launch { repo.pickRates(a, b, from) }

    /** Logos of subscriptions work for their operations too. */
    val faces: StateFlow<Map<String, String>> = combine(sortBook, subscriptions) { b, subs -> ua.monosync.common.allFaces(subs.mapNotNull { s -> s.icon?.let { s.key to it } }.toMap(), b) }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    fun setFace(name: String, icon: String?) { viewModelScope.launch(Dispatchers.IO) { repo.sorter.update { it.face(name, icon) }; app.pc.run() } }
    fun paySay(t: TransactionEntity, yes: Boolean) { viewModelScope.launch(Dispatchers.IO) { repo.sorter.update { it.paySay(ua.monosync.core.SubscriptionDetector.key(t.description), yes) }; afterChange() } }
    val questions: StateFlow<List<ua.monosync.data.Sorter.Question>> = combine(recent, repo.db.categories().observeAll(), sortBook, repo.settings.flow) { all, cats, book, s -> if (s.aiSort) ua.monosync.data.Sorter.questions(all, cats, book) else emptyList() }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun acceptSort(tx: TransactionEntity, categoryId: String) = viewModelScope.launch(Dispatchers.IO) { repo.sorter.accept(tx, categoryId); afterChange() }
    fun refuseSort(tx: TransactionEntity, c: CategoryEntity) = viewModelScope.launch(Dispatchers.IO) { repo.sorter.refuse(tx, c) }

    /** Emulator check: a drawn picture goes the whole way to a saved operation. */
    fun smokeReceipt(onSaved: (Long) -> Unit) = viewModelScope.launch {
        val files = listOf(android.graphics.Color.LTGRAY, android.graphics.Color.WHITE).map { c ->
            val bmp = android.graphics.Bitmap.createBitmap(1200, 3000, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(c) }
            java.io.File(app.cacheDir, "smoke$c.jpg").also { f -> f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) } }
        }
        readReceipt(files.map(android.net.Uri::fromFile)) { res, photo ->
            val r = res.getOrThrow()
            viewModelScope.launch {
                onSaved(repo.addManual(TransactionEntity(accountId = "", time = System.currentTimeMillis(), amount = -r.total, currency = 980, description = r.store.orEmpty(), kind = "EXPENSE", source = "MANUAL", receipt = r.toJson(), photo = photo)))
            }
        }
    }

    override fun onCleared() { desk.hangUp(); super.onCleared() }

    fun setUaBank(key: String, on: Boolean) = viewModelScope.launch { repo.settings.setUaBank(key, on) }
    fun setCustomBank(pkg: String, name: String?) = viewModelScope.launch { repo.settings.setCustomBank(pkg, name) }
    fun moneyApps(): List<Pair<String, String>> = ua.monosync.sync.MoneyApps.list(app)
    fun bankPushes(source: String) = repo.db.raw().observeBySource(source)

    fun importStatement(uri: android.net.Uri, source: String, bankName: String) = work("Читаю виписку…") {
        val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } ?: throw IllegalStateException(ua.monosync.i18n.tr("Не вдалося відкрити файл"))
        val rows = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { ua.monosync.core.StatementImport.read(bytes) }
        val r = repo.importStatement(source, bankName, rows)
        _message.value = "Додано ${r.added}, звірено зі сповіщеннями ${r.linked}, вже були ${r.skipped}"
        if (r.added > 0) ua.monosync.sync.SyncScheduler.notionNow(app, 5)
        BalanceWidget.refresh(app)
    }

    fun importEbKey(pem: String) {
        try {
            ua.monosync.data.remote.EnableBankingApi.privateKey(pem)
            repo.secrets.setEbKey(pem)
            _message.value = "Ключ завантажено"
        } catch (e: Exception) {
            _message.value = e.message ?: "Не вдалося прочитати ключ"
        }
    }

    fun loadAspsps(country: String) = work("Завантажую банки…") {
        repo.ebAppId = repo.settings.current().eb.appId
        _aspsps.value = repo.eb.aspsps(country)
    }

    fun startEbAuth(bank: String, country: String) = work("Готую вхід у банк…") {
        repo.settings.updateEb { it.copy(aspspName = bank, aspspCountry = country) }
        val cfg = repo.settings.current().eb
        repo.ebAppId = cfg.appId
        require(cfg.aspspName.isNotBlank()) { "Спершу вибери банк" }
        val max = runCatching { repo.eb.aspsps(cfg.aspspCountry).firstOrNull { it.name == cfg.aspspName }?.maxConsentSeconds }.getOrNull()
        val state = java.util.UUID.randomUUID().toString()
        repo.settings.updateEb { it.copy(pendingState = state) }
        _ebAuthUrl.value = repo.eb.startAuth(cfg.aspspName, cfg.aspspCountry, cfg.redirectUrl.ifBlank { ua.monosync.data.DEFAULT_EB_REDIRECT }, state, max)
    }

    fun closeEbAuth() { _ebAuthUrl.value = null }

    fun finishEbAuth(urlOrCode: String) = work("Підключаю рахунки…") {
        _ebAuthUrl.value = null
        val input = urlOrCode.trim()
        ua.monosync.data.remote.EnableBankingApi.errorFrom(input)?.let { throw IllegalStateException("Банк повернув помилку: $it") }
        val expected = repo.settings.current().eb.pendingState
        val returned = Regex("[?&]state=([^&#]+)").find(input)?.groupValues?.get(1)?.let { java.net.URLDecoder.decode(it, "UTF-8") }
        if (returned != null && !expected.isNullOrBlank() && returned != expected) throw IllegalStateException("Відповідь банку не від цього входу. Спробуй ще раз")
        val code = ua.monosync.data.remote.EnableBankingApi.codeFrom(input) ?: input.takeIf { !it.contains("://") && it.length > 10 }
            ?: throw IllegalStateException("У посиланні немає коду авторизації")
        val result = repo.ebConnect(code)
        result.newAccounts.forEach { ua.monosync.sync.Notifier.newAccount(app, it) }
        SyncScheduler.ebNow(app, full = true)
        _message.value = "Банк підключено, рахунків: ${result.newAccounts.size}. Підтвердь їх на головному екрані"
    }

    fun syncEb() {
        SyncScheduler.ebNow(app)
        _message.value = "Синхронізація з банком запущена"
    }

    fun disconnectEb() = work("Відключаю банк…") {
        repo.ebDisconnect()
        _message.value = "Банк відключено"
    }

    fun deleteRule(pattern: String) = viewModelScope.launch { repo.db.rules().delete(pattern) }
    fun clearLog() = viewModelScope.launch { repo.db.raw().clear() }

}
