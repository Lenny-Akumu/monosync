package ua.monosync.desktop

import ua.monosync.core.BankOf
import ua.monosync.core.Budgets
import ua.monosync.core.Fees
import ua.monosync.core.Limits
import ua.monosync.core.Moves
import ua.monosync.core.Finder
import ua.monosync.core.History
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import ua.monosync.core.Receipt
import ua.monosync.core.SubscriptionDetector
import ua.monosync.core.StatementException
import ua.monosync.core.StatementImport
import ua.monosync.core.StatementRow
import ua.monosync.core.ai.readLoan
import ua.monosync.core.ai.readReceipt
import ua.monosync.core.sync.Photos
import kotlinx.coroutines.swing.Swing
import ua.monosync.core.CashBox
import ua.monosync.core.CashIn
import ua.monosync.core.sync.Backup
import ua.monosync.core.sync.CloudSide
import java.io.File
import ua.monosync.core.sync.DriveStore
import ua.monosync.core.sync.Patch
import ua.monosync.core.sync.LinkServer
import ua.monosync.core.sync.Pairing
import ua.monosync.core.sync.Snapshot
import ua.monosync.core.sync.SyncReply
import ua.monosync.core.sync.SyncRequest
import ua.monosync.core.Currency
import ua.monosync.core.Jars
import ua.monosync.core.Mcc
import ua.monosync.core.ai.AiClient
import ua.monosync.core.ai.AiConfig
import ua.monosync.core.ai.AiException
import ua.monosync.core.ai.CLAUDE_MODELS
import ua.monosync.core.ai.AppAction
import ua.monosync.core.ai.FinanceChat
import ua.monosync.core.ai.SortBook
import ua.monosync.core.ai.SortTx
import java.time.LocalDate
import java.time.ZoneId

enum class Screen(val title: String) { HOME("Головна"), OPS("Операції"), ANALYTICS("Аналітика"), SUBS("Підписки"), LOANS("Кредити"), MARKS("Мітки"), CARDS("Картки"), JARS("Банки"), BANKS("Мої банки"), AI("ШІ"), SETTINGS("Налаштування") }

class AppState(private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)) {
    var prefs by mutableStateOf(Store.loadPrefs())
        private set
    var db by mutableStateOf(settled(null, fixCurrencies(Store.loadDb())))
        private set
    var screen by mutableStateOf(Screen.HOME)
    var selectedTx by mutableStateOf<String?>(null)
    private var filterOn by mutableStateOf<String?>(null)
    var accountFilter: String?
        get() = filterOn
        set(v) { filterOn = v; if (v != null && bank != null && BankOf.key(v) != bank) bankOn = null }
    private var bankOn by mutableStateOf<String?>(null)
    /** The bank whose numbers the pages show; null is all of them. */
    var bank: String?
        get() = bankOn?.takeIf { it in banks }
        set(v) { bankOn = v; if (filterOn?.let { v != null && BankOf.key(it) != v } == true) filterOn = null }
    val banks: List<String> get() = BankOf.choice(db.accounts.filter { !it.hidden }.map { it.id })
    fun bankName(key: String) = BankOf.title(key, db.accounts.filter { it.isBank }.associate { BankOf.key(it.id) to it.name.substringBefore(" •") })
    private fun ofBank(id: String) = bank.let { it == null || BankOf.key(id) == it }
    val seenTxs: List<Tx> get() = bank.let { b -> if (b == null) db.txs else db.accounts.filter { BankOf.key(it.id) == b }.mapTo(HashSet()) { it.id }.let { ids -> db.txs.filter { it.accountId in ids } } }
    var editing by mutableStateOf<Account?>(null)
    var syncStatus by mutableStateOf<String?>(null)
    /** From 0 to 1, or nothing while the amount of work is unknown. */
    var syncPart by mutableStateOf<Float?>(null)
        internal set
    var message by mutableStateOf<String?>(null)
    private var syncJob: Job? = null
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val io = Dispatchers.IO.limitedParallelism(1)

    var analyticsTab by mutableStateOf(0)
    var quit: () -> Unit = {}
    var ops by mutableStateOf(OpsFilter())
    var back by mutableStateOf<Screen?>(null)
    var draft by mutableStateOf<Tx?>(null)

    /** Opens the operations behind a number or a chart bar. */
    fun drill(f: OpsFilter, account: String? = null) {
        back = screen.takeIf { it != Screen.OPS }
        ops = f; accountFilter = account; selectedTx = null; draft = null; screen = Screen.OPS
    }

    fun open(s: Screen) {
        if (s == Screen.OPS) { ops = OpsFilter(); selectedTx = null }
        back = null; draft = null; budgetSetup = null; loanOpen = null; screen = s
    }

    fun openTx(t: Tx) {
        if (screen != Screen.OPS) { back = screen; ops = OpsFilter(); accountFilter = null }
        draft = null; selectedTx = t.id; screen = Screen.OPS
    }

    var month by mutableStateOf(java.time.YearMonth.now())
    /** The currency of the main card: every page starts with it until another one is picked. */
    val mainCur: Currency get() = homeCards.firstOrNull()?.let(::cur) ?: Currency.UAH
    private var statsPick by mutableStateOf<Pair<Currency, Currency>?>(null)
    var statsCurrency: Currency
        get() = statsPick?.takeIf { it.first == mainCur }?.second ?: mainCur
        set(v) { statsPick = mainCur to v }
    private var homePick by mutableStateOf<Pair<String?, Currency>?>(null)
    private val homeBase get() = account(accountFilter)?.takeIf { !it.isJar } ?: homeCards.firstOrNull()
    /** The same for the main page, but a card chosen there goes first. */
    var homeCur: Currency
        get() = homeBase.let { b -> homePick?.takeIf { p -> p.first == b?.id && homeCards.any { cur(it) == p.second } }?.second ?: b?.let(::cur) ?: Currency.UAH }
        set(v) { homePick = homeBase?.id to v }

    val spot get() = Spot(screen, analyticsTab, ops, accountFilter, selectedTx, back, budgetSetup, loanOpen)
    private val past = ArrayDeque<Spot>()
    private val next = ArrayDeque<Spot>()
    private var here: Spot? = null

    /** Remembers the way through the app; typing in the search is not a step of its own. */
    fun track(s: Spot) {
        val was = here
        here = s
        if (was == null || was == s || was.samePlace(s)) return
        past.addLast(was)
        if (past.size > 100) past.removeFirst()
        next.clear()
    }

    fun goBack() {
        track(spot)
        if (!closeTop()) past.removeLastOrNull()?.let { next.addLast(spot); show(it) }
    }

    /** Closes the window on top, false when there is none. */
    fun closeTop(): Boolean {
        val question = if (draft == null) cashQuestion() else null
        when {
            photoOpen != null -> photoOpen = null
            searching -> searching = false
            slipFound != null -> slipFound = null
            wrapped != null -> wrapped = null
            week != null -> week = null
            exporting -> exporting = false
            reporting -> reporting = false
            passOpen -> passOpen = false
            demoAsked -> demoAsked = false
            askCash != null -> askCash = null
            question != null && pairing == null -> cashLater(question)
            draft != null -> draft = null
            pairing != null -> pairing = null
            askPeriod -> askPeriod = false
            editingJar != null -> editingJar = null
            editingLoan != null -> editingLoan = null
            ratesOpen -> ratesOpen = false
            bankGuide != null -> bankGuide = null
            salaryOpen -> salaryOpen = false
            pickDays -> pickDays = false
            facing != null -> facing = null
            editingIcon != null -> editingIcon = null
            editingSub != null -> editingSub = null
            addSub -> addSub = false
            editing != null -> editing = null
            else -> return false
        }
        return true
    }

    /** No window is open. */
    val quiet get() = !(searching || slipFound != null || wrapped != null || week != null || exporting || reporting || passOpen || demoAsked || askCash != null || pairing != null || askPeriod || editingJar != null || editingLoan != null || salaryOpen || ratesOpen || bankGuide != null || pickDays || facing != null || editingSub != null || editingIcon != null || addSub || editing != null || draft != null)

    fun goForward() {
        track(spot)
        if (!quiet || cashQuestion() != null) return
        next.removeLastOrNull()?.let { past.addLast(spot); show(it) }
    }

    private fun show(s: Spot) {
        here = s
        analyticsTab = s.tab; ops = s.ops; accountFilter = s.account; selectedTx = s.tx; back = s.back; budgetSetup = s.setup; loanOpen = s.loan; screen = s.screen
    }

    val mode: Mode get() = Mode.byId(prefs.mode)
    val style: Style get() = Style.byId(prefs.style)
    val cards: List<Account> get() = db.accounts.filter { !it.isJar }.sortedBy { it.order }
    val homeCards: List<Account> get() = cards.filter { !it.hidden && ofBank(it.id) }
    val jars: List<Account> get() = db.accounts.filter { it.isJar }.sortedBy { it.order }
    val homeJars: List<Account> get() = jars.filter { ofBank(it.id) }
    fun account(id: String?) = db.accounts.firstOrNull { it.id == id }
    val syncing get() = syncJob?.isActive == true

    private val weakPc = runCatching { (java.lang.management.ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean).totalMemorySize }.getOrDefault(Long.MAX_VALUE) < 5_000_000_000L || Runtime.getRuntime().availableProcessors() <= 2
    val lite: Boolean get() = prefs.lite ?: weakPc

    init {
        ua.monosync.common.Lite.on = lite
        ua.monosync.common.decodePicture = { b -> org.jetbrains.skia.Image.makeFromEncoded(b).toComposeImageBitmap() }
        I18n.apply(prefs.lang)
        ua.monosync.common.Hush.on = prefs.hush
        ua.monosync.common.Hush.keep = { v -> updatePrefs { it.copy(hush = v) } }
        if (prefs.style == Style.PANES.id && screen == Screen.HOME) screen = Screen.OPS
    }

    private val lock = Any()

    fun updatePrefs(f: (Prefs) -> Prefs) = synchronized(lock) {
        prefs = f(prefs)
        ua.monosync.common.Lite.on = lite
        Store.save(prefs)
    }

    private var saved: Db? = null

    internal fun updateDb(f: (Db) -> Db) = synchronized(lock) {
        db = countCash(settled(db, f(db)))
        scope.launch(io) { if (db !== saved) db.let { Store.save(it); saved = it } }
    }

    /** Waits for queued saves and writes the latest data, e.g. before the window closes. */
    fun flush() = kotlinx.coroutines.runBlocking(io) { Store.save(db) }

    fun setStyle(s: Style) {
        updatePrefs { it.copy(style = s.id) }
        if (s == Style.PANES && screen == Screen.HOME) screen = Screen.OPS
    }
    var systemAccent by mutableStateOf<androidx.compose.ui.graphics.Color?>(null)
        private set

    var systemDark by mutableStateOf<Boolean?>(null)
        private set
    fun readSystemDark() = scope.launch(Dispatchers.IO) { systemDark = ua.monosync.desktop.systemDark() }

    /** The system does not report changes, so the colour is read again now and then. */
    fun followAccent() = scope.launch(Dispatchers.IO) { while (true) { if (systemAccent == null || prefs.accent == ua.monosync.common.Accent.SYSTEM) systemAccent = ua.monosync.desktop.systemAccent(); delay(15_000) } }

    val accent get() = ua.monosync.common.Accent.color(prefs.accent, systemAccent)
    fun setMode(m: Mode) = updatePrefs { it.copy(mode = m.id) }
    fun toggleSection(id: String) = updatePrefs { it.copy(closed = if (id in it.closed) it.closed - id else it.closed + id) }
    fun toggleSide(now: Boolean) = updatePrefs { it.copy(slim = !now) }
    fun budgets(c: Currency): Map<String, Long> = Budgets.of(c, prefs.budgets, prefs.moreBudgets)
    fun setBudget(cat: String, v: Long?, c: Currency = Currency.UAH) = setBudgets(mapOf(cat to (v ?: 0)), c)
    fun setBudgets(limits: Map<String, Long>, c: Currency) = updatePrefs { p ->
        if (c == Currency.UAH) p.copy(budgets = (p.budgets + limits).filterValues { it > 0 })
        else p.copy(moreBudgets = (p.moreBudgets + limits.mapKeys { Budgets.key(c, it.key) }).filterValues { it > 0 })
    }

    /** Currencies of the cards and of the limits already set. */
    val budgetCurrencies: List<Currency> get() =
        (db.accounts.filter { !it.hidden && !it.isJar }.mapNotNull { Currency.byIso(it.currency) } + Budgets.currencies(prefs.budgets, prefs.moreBudgets)).distinct().sortedBy { it.ordinal }.ifEmpty { listOf(Currency.UAH) }

    fun usualSpending(c: Currency): Map<String, Long> {
        val now = java.time.YearMonth.now()
        val from = monthStart(now.minusMonths(3))
        val by = db.txs.filter { it.time >= from && it.isOut && it.currency == c.iso }.groupBy { java.time.YearMonth.from(day(it)) }
        fun month(ym: java.time.YearMonth) = HashMap<String, Long>().also { m -> by[ym].orEmpty().forEach { t -> parts(t).forEach { (k, v) -> m.merge(k, v, Long::plus) } } }
        return Budgets.usual((1L..3L).map { month(now.minusMonths(it)) }, month(now))
    }

    /** The currency whose limits are being set up; null when the page is closed. */
    var part by mutableStateOf(Part.LINKS)
    var budgetSetup by mutableStateOf<Currency?>(null)
    fun setLang(l: String) { updatePrefs { it.copy(lang = l) }; I18n.apply(l) }

    fun setScale(n: Int) { updatePrefs { it.copy(scale = n) } }
    /** One step up or down. */
    fun zoom(by: Int) { val i = SCALES.indexOf(prefs.scale).takeIf { it >= 0 } ?: SCALES.indexOf(100); setScale(SCALES[(i + by).coerceIn(SCALES.indices)]) }

    // cards
    fun saveCard(a: Account) = updateDb { d -> d.copy(accounts = d.accounts.map { if (it.id == a.id) a else it }) }

    /** Editor save: blank name keeps the old one; a default name lets sync rename the card again. */
    fun editCard(id: String, name: String, color: Int, skin: String? = null) {
        updateDb { d ->
            d.copy(accounts = d.accounts.map { a ->
                val n = name.trim()
                val b = a.copy(color = color, skin = skin)
                when {
                    a.id != id -> a
                    n.isEmpty() -> b
                    a.isJar -> b.copy(name = n, renamed = a.renamed || n != a.name)
                    else -> b.copy(name = n, renamed = n != cardName(a.type, a.currency))
                }
            })
        }
        tidySkins()
    }

    /** The credit whose page is open. */
    var loanOpen by mutableStateOf<String?>(null)
    var editingLoan by mutableStateOf<ua.monosync.core.Loan?>(null)
    var loanBusy by mutableStateOf(false)
        private set
    var loanError by mutableStateOf<String?>(null)
    var loanShot by mutableStateOf<ua.monosync.core.LoanShot?>(null)
    private var loanJob: Job? = null

    fun closeLoan() { loanJob?.cancel(); loanBusy = false; loanError = null; loanShot = null; editingLoan = null }

    /** Reads a credit from a screenshot into the open form. */
    fun readLoan(picture: () -> ByteArray?) {
        val config = aiConfig
        loanJob?.cancel(); loanBusy = true; loanError = null
        loanJob = scope.launch {
            try {
                if (!config.ready) throw AiException("Щоб читати скріншоти, підключи ШІ на його вкладці")
                loanShot = withContext(Dispatchers.IO) {
                    val jpeg = picture() ?: throw AiException("У буфері немає зображення")
                    config.open().run { try { readLoan(jpeg, java.time.LocalDate.now()) } finally { close() } }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loanError = e.message ?: e.javaClass.simpleName
            }
            loanBusy = false
        }
    }
    private var loanSub: Pair<String, SubRow>? = null

    /** The payment turned out to be a credit; the subscription goes away once the credit is saved. */
    fun subToLoan(r: SubRow) {
        val s = r.shown
        val l = ua.monosync.core.Loans.ofSub(s.name, setOf(r.found.key), s.amountMinor, s.currencyIso, r.due.toEpochDay(), loanOps(db))
        loanSub = l.id to r
        editingLoan = l
    }
    fun saveLoan(l: ua.monosync.core.Loan) {
        updateDb { it.copy(loans = it.loans + (l.id to l)) }
        loanSub?.takeIf { it.first == l.id }?.let { saveSub(it.second, hidden = true); loanSub = null }
    }
    fun newLoan(title: String = "", payment: Long = 0, currency: Int = mainCur.iso, first: Long = java.time.LocalDate.now().plusMonths(1).toEpochDay(), parts: Boolean = true) {
        val key = ua.monosync.core.SubscriptionDetector.key(title)
        editingLoan = ua.monosync.core.Loan("loan:" + java.util.UUID.randomUUID(), title.take(40), currency, 0, payment, 0, first, parts, match = setOf(key).filterTo(HashSet()) { it.isNotEmpty() })
    }
    fun payLoan(s: ua.monosync.core.LoanState) = saveLoan(s.loan.copy(marks = s.loan.marks + ua.monosync.core.LoanMark(java.time.LocalDate.now().toEpochDay(), s.nextSum)))

    var editingJar by mutableStateOf<String?>(null)
    fun setJarColor(id: String, c: androidx.compose.ui.graphics.Color?) = updateDb { d -> d.copy(accounts = d.accounts.map { if (it.id == id) it.copy(skin = c?.let { ua.monosync.common.jarSkin(it) }) else it }) }

    /** [fresh] was just picked and may not be on a card yet. */
    fun shelve(fresh: String? = null): String? {
        val used = db.accounts.mapNotNull { it.skin }.filter { ua.monosync.common.Skins.isFile(it) }
        fresh?.let { f -> ua.monosync.core.sync.OwnShelf.same(prefs.ownSkins, f, Pictures.box::id) }?.let { return it }
        val list = ua.monosync.core.sync.OwnShelf.put(prefs.ownSkins.filter { java.io.File(it).isFile }, listOfNotNull(fresh) + used, used.toSet() + listOfNotNull(fresh), Pictures.box::id)
        if (list != prefs.ownSkins) updatePrefs { it.copy(ownSkins = list) }
        return fresh
    }

    fun forgetSkin(path: String) { updatePrefs { it.copy(ownSkins = it.ownSkins - path) }; tidySkins() }

    private fun tidySkins() = shelve().let { Pictures.keepOnly(db.accounts.mapNotNull { it.skin }.toSet() + prefs.ownSkins, db.txs.flatMapTo(HashSet()) { t -> Photos.ids(t.photo).map(Pictures.box::name) }) }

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

    internal fun reorder(ids: List<String>) = updateDb { d ->
        d.copy(accounts = d.accounts.map { a -> ids.indexOf(a.id).let { if (it >= 0) a.copy(order = it) else a } })
    }

    fun toggleHidden(id: String) = updateDb { d -> d.copy(accounts = d.accounts.map { if (it.id == id) it.copy(hidden = !it.hidden) else it }) }

    // cash
    var askCash by mutableStateOf<String?>(null)

    /** Opens the cash account when there is none yet and brings its balance to [target]. */
    fun setCash(currency: Currency, target: Long): String {
        val id = CashBox.id(currency)
        if (prefs.demo && db.accounts.isEmpty()) updatePrefs { it.copy(demo = false) }
        updateDb { d ->
            val old = d.accounts.firstOrNull { it.id == id }
            val list = when {
                old == null -> d.accounts + Account(
                    id, if (d.accounts.any { it.isCash }) "Готівка ${currency.code}" else "Готівка", currency.iso, type = CashBox.TYPE,
                    order = (cards.maxOfOrNull { it.order } ?: 0) + 1, skin = CashBox.skin(currency),
                )
                old.hidden -> d.accounts.map { if (it.id == id) it.copy(hidden = false) else it }
                else -> d.accounts
            }
            val first = cashSince(d.txs, id) == null
            val delta = target - cashSum(d.txs, id, currency.iso)
            val fix = Tx("own:" + java.util.UUID.randomUUID(), id, System.currentTimeMillis(), if (first) "Початковий залишок" else "Уточнення залишку", amount = delta, currency = currency.iso, kind = "transfer", edited = true)
            d.copy(accounts = list, txs = if (first || delta != 0L) (d.txs + fix).sortedByDescending { it.time } else d.txs)
        }
        return id
    }

    fun removeCash(id: String) = updateDb { d -> d.copy(accounts = d.accounts.filter { it.id != id || !it.isCash }) }

    // operations
    fun setExtra(txId: String, f: (ua.monosync.core.Extra) -> ua.monosync.core.Extra) = updateDb { d -> d.copy(txs = d.txs.map { if (it.id == txId) it.copy(extra = f(it.more).toJson()) else it }) }

    val markNames get() = (db.marks.keys + db.txs.flatMap { it.more.marks }).distinct()
    /** People who were in a bill before, the latest first. */
    val people get() = (ua.monosync.core.Owed.all(db.debts).values.map { it.who } + db.txs.sortedByDescending { it.time }.flatMap { t -> t.more.shares.map { it.name } }).distinctBy { it.lowercase() }
    fun backs(t: Tx, find: String) = (rowsOf(db.txs) + ua.monosync.core.Owed.rows(db.debts)).let { l -> ua.monosync.core.Extras.choices(l, l.first { it.id == t.id }, find) }

    fun owe(id: String?, d: ua.monosync.core.Owed?) = updateDb { it.copy(debts = if (d == null) it.debts - id.orEmpty() else it.debts + ((id ?: ua.monosync.core.Owed.newId()) to d.toJson())) }
    fun paidShare(id: String, who: String, on: Boolean) = ua.monosync.core.Owed.of(db.debts[id])?.let { owe(id, it.copy(done = on)) }
        ?: setExtra(id) { e -> e.copy(shares = e.shares.map { if (it.name == who) it.copy(done = on) else it }) }

    var markOpen by mutableStateOf<String?>(null)
    var debtsOpen by mutableStateOf(false)
    var markDays by mutableStateOf<String?>(null)
    fun addMark(n: String) = updateDb { d -> if (n in d.marks) d else d.copy(marks = d.marks + (n to ua.monosync.core.MarkSum.PLAIN)) }
    fun setMarkDays(n: String, d: ua.monosync.core.MarkDays?) = updateDb { it.copy(marks = it.marks + (n to (d?.toString() ?: ua.monosync.core.MarkSum.PLAIN))) }
    private fun Db.eachMark(f: (List<String>) -> List<String>) = txs.map { t -> val l = f(t.more.marks).distinct(); if (l == t.more.marks) t else t.copy(extra = t.more.copy(marks = l).toJson()) }
    fun renameMark(old: String, new: String) = updateDb { d ->
        val days = d.marks[new]?.takeIf { ua.monosync.core.MarkDays.of(it) != null } ?: d.marks[old] ?: ua.monosync.core.MarkSum.PLAIN
        d.copy(marks = d.marks - old + (new to days), txs = d.eachMark { l -> l.map { if (it == old) new else it } })
    }
    fun removeMark(n: String) = updateDb { d -> d.copy(marks = d.marks - n, txs = d.eachMark { it - n }) }

    fun setNote(txId: String, note: String) = updateDb { d -> d.copy(txs = d.txs.map { if (it.id == txId) it.copy(note = note.ifBlank { null }) else it }) }
    /** [tags] stand next to the main category; null leaves them. */
    fun setCategory(txId: String, cat: String?, tags: List<String>? = null) {
        val t = db.txs.firstOrNull { it.id == txId } ?: return
        val shop = sortTx(t).shop
        updateDb { d ->
            d.copy(txs = d.txs.map { if (it.id == txId) it.copy(category = cat, tags = (tags ?: it.tags) - setOfNotNull(cat)) else it }, sorting = if (cat == null || cat == t.category) d.sorting else SortBook(d.sorting).settle(shop, ownCategories, cat).map)
        }
    }

    fun saveTx(t: Tx) = updateDb { d ->
        val was = d.txs.firstOrNull { it.id == t.id }
        val turned = was != null && (was.isTransfer != t.isTransfer || was.transferId != t.transferId || was.accountId != t.accountId)
        fun near(a: Tx, b: Tx) = (a.amount > 0) != (b.amount > 0) && kotlin.math.abs(a.time - b.time) <= 10 * 60_000L
        val others = if (turned) d.txs.filter { it.id != t.id && !it.edited } else emptyList()
        // The old other side is on its own again, the new one joins.
        val left = was?.takeIf { turned && it.isTransfer }?.let { w ->
            others.filter { it.isTransfer && it.accountId == w.transferId && it.transferId == w.accountId && near(it, w) }.minByOrNull { kotlin.math.abs(it.time - w.time) }
        }?.copy(kind = null, transferId = null)
        val rest = others.map { if (it.id == left?.id) left!! else it }
        val joined = t.takeIf { it.isTransfer && it.transferId != null }?.let { n ->
            rest.filter { !it.isTransfer && it.kind == null && it.category == null && it.accountId == n.transferId && it.currency == n.currency && it.amount == -n.amount && near(it, n) }
                .minByOrNull { kotlin.math.abs(it.time - n.time) }
        }?.copy(kind = "transfer", transferId = t.accountId)
        val fresh = listOfNotNull(t, joined, left?.takeIf { it.id != joined?.id })
        val ids = fresh.map { it.id }.toSet()
        d.copy(txs = (d.txs.filter { it.id !in ids } + fresh).sortedByDescending { it.time })
    }

    /** Operations that look recorded twice, and what they repeat. */
    val doubles: Map<String, Tx> by androidx.compose.runtime.derivedStateOf {
        fun bank(id: String) = !id.startsWith("own:")
        val rows = db.txs.filter { !ua.monosync.core.Limits.isLimit(it.id) }
        val used = rows.filter { bank(it.id) }.mapTo(HashSet()) { it.accountId }
        val empty = db.accounts.filter { it.id !in used && it.balance == 0L }.mapTo(HashSet()) { it.id }
        val byId = rows.associateBy { it.id }
        ua.monosync.core.Doubles.find(rows.map { ua.monosync.core.DoubleRow(it.id, it.accountId, it.time, it.amount, it.currency, it.description, it.kindNow, it.balance, bank(it.id), it.accountId in empty, it.edited, it.more.real) }).mapValues { byId.getValue(it.value) }
    }

    fun answerDouble(id: String, copy: Boolean) { if (copy) { if (selectedTx == id) selectedTx = null; removeTx(id) } else setExtra(id) { it.copy(real = true) } }

    /** The id is remembered, so that the next sync or statement does not bring the operation back. */
    fun removeTx(id: String) = updateDb { d -> d.copy(txs = d.txs.filter { it.id != id }, removed = d.removed + id) }

    fun newTx(on: Account? = null) {
        val a = on ?: account(accountFilter)?.takeIf { !it.isJar } ?: homeCards.firstOrNull() ?: cards.firstOrNull() ?: run { message = "Спершу додай картку"; return }
        stopScan(); scanned = null; receiptError = null
        asksReceipt = prefs.askReceipt
        draft = Tx("own:" + java.util.UUID.randomUUID(), a.id, System.currentTimeMillis(), "", amount = 0, currency = a.currency, kind = "expense", edited = true)
    }

    fun addCategory(name: String): String {
        val n = name.trim()
        categories.firstOrNull { it.equals(n, true) || tr(it).equals(n, true) }?.let { return it }
        updatePrefs { it.copy(categories = it.categories + n) }
        return n
    }

    fun toggleSub(t: Tx) = updateDb { d -> SubscriptionDetector.key(t.description).let { k -> d.copy(subs = if (k in d.subs) d.subs - k else d.subs + k) } }

    var editingIcon by mutableStateOf<String?>(null)
    fun setCatIcon(name: String, icon: String?) = updateDb { d -> d.copy(catIcons = if (icon == null) d.catIcons - name else d.catIcons + (name to icon)) }
    var editingSub by mutableStateOf<SubRow?>(null)
    var addSub by mutableStateOf(false)
    var cardOn by mutableStateOf<String?>(null)

    /** Counts the merchant as a subscription, bringing it back when it was hidden. */
    fun markSub(t: Tx) {
        val k = SubscriptionDetector.key(t.description)
        val r = subRows(db).firstOrNull { it.hidden && it.found.key == k }
        if (r != null) saveSub(r) else if (k !in db.subs) toggleSub(t)
    }

    /** What the operation window shows right away: "sub", "loan" or nothing. */
    internal var aboutOp = ""

    /** Whether the merchant is a subscription; it cannot be a credit at the same time. */
    fun saySub(t: Tx, on: Boolean) {
        val k = SubscriptionDetector.key(t.description)
        if (on) { if (repeats(db, t)?.loan != null) sayLoan(t, false); markSub(t); return }
        if (k in db.subs) toggleSub(t)
        subRows(db).filter { !it.hidden && it.found.key == k }.forEach { saveSub(it, hidden = true) }
    }

    /** Loans that a merchant was taken off, to put it back with one tap. */
    private val offLoan = HashMap<String, String>()

    /** Ties the merchant to a credit, asking for its details when there is none, or takes it off. */
    fun sayLoan(t: Tx, on: Boolean) {
        val k = SubscriptionDetector.key(t.description)
        if (!on) {
            db.loans.values.filter { !it.gone && k in it.match }.forEach { offLoan[k] = it.id; saveLoan(it.copy(match = it.match - k)) }
            return
        }
        val old = db.loans[offLoan.remove(k)]?.takeIf { !it.gone }
        val sub = repeats(db, t)?.sub
        when {
            old != null -> { if (sub != null) saySub(t, false); saveLoan(old.copy(match = old.match + k)) }
            sub != null -> subToLoan(sub)
            else -> newLoan(t.description, -t.amount, t.currency, day(t).toEpochDay())
        }
    }

    fun saveSub(r: SubRow, name: String = r.shown.name, amount: Long = r.shown.amountMinor, period: ua.monosync.core.Period = r.shown.period, hidden: Boolean = false) = updateDb { d ->
        val f = r.found
        val old = SubscriptionDetector.match(d.subInfo, listOf(f)) { Triple(it.key, it.currencyIso, it.amountMinor) }.keys.firstOrNull()
        val k = old ?: f.key
        d.copy(subInfo = d.subInfo + (k to ua.monosync.core.sync.SSub(name.trim(), amount, f.currencyIso, period.name, hidden, f.amountMinor)))
    }

    /** The picture or colour in the subscription's circle. */
    fun setSubIcon(r: SubRow, icon: String?) = updateDb { d -> d.copy(subIcons = if (icon == null) d.subIcons - r.found.key else d.subIcons + (r.found.key to icon)) }

    fun hideSub(r: SubRow) { saveSub(r, hidden = true); message = "«${r.shown.name}» більше не вважається підпискою" }


    fun category(t: Tx): String = when {
        Limits.isLimit(t.id) -> "Кредитний ліміт"
        t.isTransfer -> "Переказ"
        t.category != null -> t.category
        t.id in pays -> "Зарплата"
        t.amount > 0 -> "Надходження"
        else -> Mcc.group(t.mcc)?.title ?: Mcc.groupForMerchant(t.description)?.title ?: "Інше"
    }

    /** The main category and how many stand beside it. */
    fun label(t: Tx) = tr(category(t)) + if (t.tags.isEmpty()) "" else " +${t.tags.size}"
    fun labels(t: Tx) = (listOf(category(t)) + t.tags).joinToString(", ") { tr(it) }

    val ownCategories get() = prefs.categories
    private var book = SortBook()
        get() = field.takeIf { it.map === db.sorting } ?: SortBook(db.sorting).also { field = it }

    private fun sortTx(t: Tx) = SortTx(t.description, t.mcc, bill(t)?.items?.map { it.name }.orEmpty(), category(t), t.tags, t.description == "Витрата")
    private fun agreed(t: Tx) = if (t.isOut && t.category == null) book.agreed(sortTx(t).shop, ownCategories)?.let { t.copy(category = it) } ?: t else t

    /** An own category the operation looks like, for the user to confirm. */
    val salary get() = book.salary
    private var paid: Triple<Any, Any, Set<String>>? = null
    /** Ids of the operations that are the salary. */
    val pays: Set<String>
        get() {
            val d = db
            paid?.let { (t, s, l) -> if (t === d.txs && s === d.sorting) return l }
            val b = SortBook(d.sorting)
            return ua.monosync.core.Salary.find(incomes(d), b.salary, b).also { paid = Triple(d.txs, d.sorting, it) }
        }
    internal fun incomes(d: Db = db) = d.txs.filter { it.amount > 0 && !it.isTransfer }
        .map { ua.monosync.core.ai.AiTx(it.time, it.amount, cur(it), it.description, it.category, null, it.note ?: it.comment, id = it.id) }
    fun setSalary(s: ua.monosync.core.Salary?) = updateDb { it.copy(sorting = SortBook(it.sorting).salary(s).map) }
    fun paySay(t: Tx, yes: Boolean) = updateDb { it.copy(sorting = SortBook(it.sorting).paySay(SubscriptionDetector.key(t.description), yes).map) }
    private fun payday(f: (SortBook) -> SortBook) = updateDb { it.copy(sorting = f(SortBook(it.sorting)).map) }
    /** A payday that has passed with nothing like the salary, and what could be it. */
    fun missedPay(): Pair<ua.monosync.core.Missed, List<ua.monosync.core.ai.AiTx>>? {
        val s = salary ?: return null
        val all = incomes(); val ids = pays; val b = SortBook(db.sorting)
        return s.missed(all.filter { it.id in ids }, b, java.time.LocalDateTime.now())?.let { it to ua.monosync.core.Salary.like(it, all, ids, b) }
    }
    fun payThis(m: ua.monosync.core.Missed, t: ua.monosync.core.ai.AiTx) = payday { b -> (if (t.key.isEmpty()) b else b.paySay(t.key, true)).payday(m.id, true) }
    fun payLater(m: ua.monosync.core.Missed) = payday { it.paydayLater(m.id, LocalDate.now().plusDays(1)) }
    fun paySkip(m: ua.monosync.core.Missed) = payday { it.payday(m.id, false) }
    fun payAdd(m: ua.monosync.core.Missed, place: ua.monosync.common.PayPlace, sum: Long) {
        if (account(place.id) == null) setCash(place.currency, 0)
        saveTx(Tx("own:" + java.util.UUID.randomUUID(), place.id, m.time(java.time.LocalDateTime.now()), m.name, amount = sum, currency = place.currency.iso, kind = "income", edited = true))
        payday { it.payday(m.id, true) }
    }
    // The currency rates.
    var ratesOpen by mutableStateOf(false)
    var bankGuide by mutableStateOf<Pair<String, String>?>(null)
    var rateBusy by mutableStateOf(false)
        private set
    var rateBook by mutableStateOf(ua.monosync.core.RateBook())
        internal set
    val withMono get() = prefs.token != null || db.accounts.any { !it.isCash && !it.isBank }
    val rateCurs get() = cards.map(::cur).distinct()
    private val rateKeeper = ua.monosync.core.RateKeeper(java.io.File(Store.dir, "rates.json"), ::loadPage) { rateBook = it }.also { rateBook = it.book }
    fun pickRates(a: String, b: String, from: ua.monosync.core.RateFrom?) = rateKeeper.pick(a, b, from)
    suspend fun freshRates(asked: Boolean = false) {
        if (rateBusy) return
        rateBusy = true
        val ok = try { kotlinx.coroutines.withContext(Dispatchers.IO) { rateKeeper.refresh(withMono, asked) } } finally { rateBusy = false }
        if (asked) message = if (ok) "Курс оновлено" else "Не вдалося оновити курс, показую останній"
    }
    fun refreshRates() = scope.launch { freshRates(true) }

    var searching by mutableStateOf(false)
    /** The text the search opens with. */
    var searchFor = ""
    fun search(text: String = "") { if (!searching && quiet) { searchFor = text; searching = true } }
    var salaryOpen by mutableStateOf(false)
    /** The period of the operations list is being picked. */
    var pickDays by mutableStateOf(false)
    /** The name a picture is being picked for. */
    var facing by mutableStateOf<String?>(null)
    fun setFace(name: String, icon: String?) = updateDb { it.copy(sorting = SortBook(it.sorting).face(name, icon).map) }

    fun suggest(t: Tx): String? = if (!prefs.aiSort || !t.isOut || ownCategories.isEmpty() || db.sorting.isEmpty()) null else book.suggest(sortTx(t), ownCategories)

    /** Other operations of the same shop that get the same answer. */
    fun alike(t: Tx, c: String): List<Tx> {
        val shop = sortTx(t).shop
        return if (shop.isEmpty()) emptyList() else db.txs.filter { it.id != t.id && it.isOut && sortTx(it).shop == shop && suggest(it) == c }
    }

    /** What to ask about, one question for a shop, the newest first. */
    fun questions(): List<Pair<Tx, String>> {
        if (!prefs.aiSort || db.sorting.isEmpty() || ownCategories.isEmpty()) return emptyList()
        val from = System.currentTimeMillis() - 180 * 86_400_000L
        val seen = HashSet<String>()
        return db.txs.asSequence().filter { it.isOut && it.time > from }.mapNotNull { t -> suggest(t)?.let { c -> (t to c).takeIf { seen.add(sortTx(t).shop.ifEmpty { t.id } + "|" + c) } } }.toList()
    }

    fun accept(t: Tx, c: String) {
        val ids = (alike(t, c) + t).mapTo(HashSet()) { it.id }
        val own = ownCategories.toSet(); val shop = sortTx(t).shop
        updateDb { d ->
            d.copy(
                txs = d.txs.map { x -> if (x.id !in ids) x else SortBook.place(category(x), x.tags, c, own, setOf("Інше")).let { (m, l) -> x.copy(category = m, tags = l) } },
                sorting = SortBook(d.sorting).agree(shop, c).map,
            )
        }
    }

    fun refuse(t: Tx, c: String) = sortTx(t).let { s -> updateDb { d -> d.copy(sorting = SortBook(d.sorting).refuse(s, c).map) } }

    private var sortAfter = 0L

    /** Lets the AI look at new categories and shops once the data has calmed down. */
    fun followSorting() = scope.launch(Dispatchers.IO) {
        androidx.compose.runtime.snapshotFlow { listOf(db.txs, prefs.categories, prefs.aiSort, aiConfig, db.sorting[SortBook.PAY]) }.collectLatest {
            delay(4_000)
            if (System.currentTimeMillis() < sortAfter) delay(sortAfter - System.currentTimeMillis())
            if (!prefs.demo) learnSorting()
        }
    }

    /** Looks for logos of new shops. */
    fun followLogos() = scope.launch(Dispatchers.IO) {
        androidx.compose.runtime.snapshotFlow { db.txs to prefs.logos }.collectLatest { (txs, on) ->
            delay(8_000)
            if (!on || prefs.demo) return@collectLatest
            val names = txs.filter { it.isOut && !it.isTransfer && !ua.monosync.common.toPerson(it.mcc) }.sortedByDescending { it.time }.map { it.description }.distinct()
            while (true) {
                val got = ua.monosync.common.shopLogos(names, SortBook(db.sorting))
                if (got.isEmpty()) {
                    val config = aiConfig
                    if (!config.ready || !prefs.aiSort || System.currentTimeMillis() < sortAfter) break
                    val more = try { SortBook(db.sorting).sites({ config.open() }, names.filter { ua.monosync.common.brandOf(it)?.path == null }) }
                        catch (e: CancellationException) { throw e } catch (_: Exception) { sortAfter = System.currentTimeMillis() + 3600_000; break }
                    if (more.isEmpty()) break
                    updateDb { it.copy(sorting = it.sorting + more) }
                    continue
                }
                updateDb { it.copy(sorting = it.sorting + got) }
            }
        }
    }

    internal fun learnSorting() {
        val config = aiConfig
        if (config.ready) try {
            val b = SortBook(db.sorting)
            val got = b.judgePay({ config.open() }, ua.monosync.core.Salary.doubts(incomes(), b.salary, b))
            if (got.isNotEmpty()) updateDb { it.copy(sorting = it.sorting + got) }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { sortAfter = System.currentTimeMillis() + 3600_000; return }
        if (!prefs.aiSort || !config.ready || ownCategories.isEmpty()) return
        val from = System.currentTimeMillis() - 180 * 86_400_000L
        val rows = db.txs.filter { it.isOut && it.time > from }.map(::sortTx)
        try {
            while (true) { val more = SortBook(db.sorting).learn({ config.open() }, rows, ownCategories) ?: break; updateDb { it.copy(sorting = it.sorting + more) } }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { sortAfter = System.currentTimeMillis() + 3600_000 }
    }

    /** Lets the AI look at the names for the yearly recap; silent when it cannot. */
    internal fun judge(payees: List<ua.monosync.core.ai.AiTx>) {
        val config = aiConfig
        if (prefs.demo || !config.ready || payees.isEmpty()) return
        try { val got = SortBook(db.sorting).judge({ config.open() }, payees); updateDb { it.copy(sorting = it.sorting + got) } } catch (_: Exception) {}
    }
    private var judged: kotlinx.coroutines.Job? = null
    suspend fun awaitJudge(payees: List<ua.monosync.core.ai.AiTx>) = (judged?.takeIf { it.isActive } ?: scope.launch(Dispatchers.IO) { judge(payees) }.also { judged = it }).join()

    val categories: List<String> get() = (Mcc.groups.map { it.title } + "Інше" + prefs.categories).distinct()

    /** The phone and the cloud are let go first, or they would bring everything back. */
    fun resetData() {
        syncJob?.cancel()
        drive.leave(); unpair()
        desk.wipe(); updateDb { Db() }; updatePrefs { it.copy(ownSkins = emptyList()) }; tidySkins()
        updatePrefs { it.copy(lastSync = 0, demo = false, budgets = emptyMap(), moreBudgets = emptyMap(), categories = emptyList()) }
        message = "Дані на цьому комп'ютері стерто"
    }

    fun leaveDemo() { updateDb { Db() }; updatePrefs { it.copy(demo = false, lastSync = 0) } }

    fun loadDemo() {
        syncJob?.cancel()
        updateDb { Demo.db() }
        intro = false
        updatePrefs { it.copy(demo = true) }
        message = "Завантажено демо-дані"
    }

    // phone
    var pairing by mutableStateOf<Pairing?>(null)
    private var server: LinkServer? = null
    private var shared: Triple<Db, Prefs, Pair<Snapshot, String>>? = null

    /** Lets the paired phone in; nothing listens until there is a pair. */
    fun openLink() {
        val key = prefs.linkKey ?: return
        server?.close()
        server = runCatching { LinkServer(key, prefs.linkPort, ::answer) }.getOrNull()
        server?.port?.let { p -> if (p != prefs.linkPort) updatePrefs { it.copy(linkPort = p) } }
        // The data id has to survive a restart.
        updateDb { it }
    }

    /** The welcome is for an empty app only. */
    var intro by mutableStateOf(!prefs.met && !prefs.demo && prefs.token == null && prefs.phoneSeen == 0L && db.txs.isEmpty() && db.accounts.isEmpty())
    var introPage by mutableIntStateOf(0)

    /** A code for the welcome screen; null without a network. */
    fun introPair() { pair(); introCode = pairing; pairing = null; message = null }
    var introCode by mutableStateOf<Pairing?>(null)

    fun endIntro() {
        intro = false
        // Nobody scanned the code, so nothing has to listen.
        if (prefs.linkKey != null && prefs.phoneSeen == 0L) unpair()
        updatePrefs { it.copy(met = true) }
    }

    fun pair() {
        if (prefs.demo) leaveDemo()
        if (prefs.linkKey == null) updatePrefs { it.copy(linkKey = Pairing.newKey(), phoneSeen = 0) }
        if (server == null) openLink()
        val port = server?.port
        val hosts = LinkServer.addresses()
        if (port == null || hosts.isEmpty()) message = "Немає підключення до домашньої мережі"
        else pairing = Pairing(hosts, port, prefs.linkKey!!, runCatching { java.net.InetAddress.getLocalHost().hostName }.getOrDefault("ПК"))
    }

    fun unpair() { server?.close(); server = null; updatePrefs { it.copy(linkKey = null, linkPort = 0, phoneSeen = 0, phoneName = "") } }

    private fun share(): Pair<Snapshot, String> {
        shared?.let { (d, p, s) -> if (d === db && p.categories == prefs.categories && p.budgets == prefs.budgets && p.moreBudgets == prefs.moreBudgets) return s }
        val s = snapshotOf(db, prefs)
        return (s to s.rev()).also { shared = Triple(db, prefs, it) }
    }

    var phoneBusy by mutableStateOf(false)
        private set
    private var calm: Job? = null

    /** Keeps the arrows turning long enough to notice. */
    private fun phoneHere() {
        phoneBusy = true
        calm?.cancel()
        calm = scope.launch { delay(1500); phoneBusy = false }
    }

    @Volatile private var pulls = 0
    @Volatile private var phoneRev: String? = null
    private var asking: Job? = null

    private fun ring(full: Boolean) {
        val key = prefs.linkKey ?: return
        val at = prefs.phoneAt.takeIf { ':' in it } ?: return
        ua.monosync.core.sync.Bell.ring(at.substringBeforeLast(':'), at.substringAfterLast(':').toIntOrNull() ?: return, key, full)
    }

    /** Calls the phone to come and compare everything. */
    fun syncPhone() {
        if (prefs.linkKey == null || prefs.phoneSeen == 0L) { pair(); return }
        if (asking?.isActive == true) return
        if (server == null) openLink()
        calm?.cancel()
        phoneBusy = true
        val was = pulls
        asking = scope.launch(Dispatchers.IO) {
            for (i in 0 until 24) {
                if (i % 4 == 0) ring(true)
                delay(350)
                if (pulls != was) { phoneHere(); return@launch }
            }
            phoneBusy = false
            message = "Телефон не відповідає. Увімкни на ньому екран або відкрий monosync"
        }
    }

    /** Tells the phone about changes made here, a few seconds after the last one. */
    fun followChanges() = scope.launch(Dispatchers.IO) {
        androidx.compose.runtime.snapshotFlow { listOf(db, prefs.categories, prefs.budgets, prefs.moreBudgets) }.collectLatest {
            delay(3_000)
            if (prefs.linkKey != null && !prefs.demo && phoneRev != null && share().second != phoneRev) ring(false)
        }
    }

    internal fun answer(r: SyncRequest): SyncReply = synchronized(lock) {
        if (prefs.demo) return SyncReply(SyncReply.DEMO)
        val (now, rev) = share()
        when (r.op) {
            "pull" -> {
                if (System.currentTimeMillis() - prefs.phoneSeen > 60_000) updatePrefs { it.copy(phoneSeen = System.currentTimeMillis()) }
                if (r.device.isNotBlank() && r.device != prefs.phoneName) updatePrefs { it.copy(phoneName = r.device.take(40)) }
                server?.peer?.takeIf { r.bell > 0 }?.let { "$it:${r.bell}" }?.let { at -> if (at != prefs.phoneAt) updatePrefs { it.copy(phoneAt = at) } }
                pulls++; phoneRev = rev
                if (r.rev != rev) phoneHere()
                (if (r.rev == rev) SyncReply(SyncReply.SAME) else SyncReply(SyncReply.OK, now)).copy(driveAt = prefs.driveAt, drive = prefs.drive?.takeIf { it.at > r.driveAt })
            }
            "push" -> {
                val patch = r.patch
                if (r.rev != rev || patch == null) return SyncReply(SyncReply.CONFLICT)
                phoneHere()
                updateDb { it.with(patch) }
                updatePrefs { it.with(patch).copy(phoneSeen = System.currentTimeMillis()) }
                tidySkins()
                share().let { (s, v) -> phoneRev = v; SyncReply(SyncReply.OK, s) }
            }
            "drive" -> { r.drive?.let(drive::accept); SyncReply(SyncReply.OK) }
            "skin-put" -> SyncReply(if (r.skin?.let { Pictures.box.write(it) } == true) SyncReply.OK else SyncReply.CONFLICT)
            "skin-get" -> r.skin?.let { Pictures.box.read(it.id, it.part) }?.let { SyncReply(SyncReply.OK, skin = it) } ?: SyncReply(SyncReply.CONFLICT)
            else -> SyncReply(SyncReply.CONFLICT)
        }
    }

    private val side = object : CloudSide {
        override val same = true
        override fun snapshot(db: String) = synchronized(lock) { share().first }
        override fun take(p: Patch, was: Snapshot): Map<String, String>? = synchronized(lock) {
            if (prefs.demo || share().first != was) return null
            updateDb { it.with(p) }
            updatePrefs { it.with(p) }
            tidySkins()
            emptyMap()
        }
    }

    val drive = DriveLink(this, scope, side, { synchronized(lock) { share().second } }, { cloudDisk(it) })
    internal var cloudDisk: (ua.monosync.core.sync.DriveKey) -> ua.monosync.core.sync.CloudDisk = ::DriveStore

    // Cash that was put on a card through MoneyGram or a terminal.
    var cashAsked by mutableStateOf<Tx?>(null)
    private var cashLater by mutableStateOf(emptySet<String>())

    fun cashBoxes(t: Tx) = cards.filter { b -> b.isCash && !b.hidden && t.time >= (cashSince(db.txs, b.id) ?: Long.MAX_VALUE) }

    fun cashQuestion(): Tx? {
        cashAsked?.let { return it }
        if (cards.none { it.isCash }) return null
        val from = System.currentTimeMillis() - CashIn.ASK_DAYS * 86_400_000
        return db.txs.asSequence().takeWhile { it.time >= from }.firstOrNull {
            it.amount > 0 && it.kindNow == "income" && !it.edited && it.id !in cashLater && !CashBox.isCash(it.accountId) && CashIn.matches(it.mcc, it.description, it.comment) && cashBoxes(it).isNotEmpty()
        }
    }

    val cashLaterCount get() = cashLater.size
    fun cashLater(t: Tx) { cashAsked = null; cashLater = cashLater + t.id }
    fun notCash(t: Tx) { cashAsked = null; saveTx(t.copy(kind = "income", edited = true)) }

    /** The top-up becomes a move from the cash box, the fee an expense of its own. */
    fun fromCash(t: Tx, box: Account, given: Long, fee: Long, photos: List<java.io.File> = emptyList()) {
        cashAsked = null
        val same = box.currency == t.currency
        val moved = t.copy(kind = "transfer", transferId = box.id, category = null, edited = true, opAmount = if (same) null else CashIn.paid(given, fee) ?: return, opCurrency = if (same) null else box.currency)
        updateDb { d ->
            val cost = Tx("own:" + java.util.UUID.randomUUID(), box.id, t.time + 1000, CashIn.feeTitle(t.description), amount = -fee, currency = box.currency, category = "Готівка", kind = "expense", edited = true)
            d.copy(txs = (d.txs.filter { it.id != t.id } + moved + listOfNotNull(cost.takeIf { fee > 0 })).sortedByDescending { it.time })
        }
        if (photos.isNotEmpty()) addPhoto(t.id, photos)
    }

    // sync
    fun saveToken(t: String) = updatePrefs { val new = t.trim().ifBlank { null }; it.copy(token = new, lastSync = if (new == it.token) it.lastSync else 0) }

    var askPeriod by mutableStateOf(false)

    // the week, the year and files
    var week by mutableStateOf<LocalDate?>(null)
    var wrapped by mutableStateOf<Int?>(null)
    /** A page of the year to stand on, for pictures of the app. */
    internal var wrappedAt = 0
    var exporting by mutableStateOf(false)
    var passOpen by mutableStateOf(false)
    var demoAsked by mutableStateOf(false)

    fun moveDemo(on: Boolean) {
        demoAsked = false
        flush()
        Store.mark(on)
        if (Updater.restart()) quit() else message = "Відкрий застосунок знову"
    }

    var reporting by mutableStateOf(false)
    var fileBusy by mutableStateOf(false)
        private set
    var weekBusy by mutableStateOf(false)
        private set

    fun weekText(from: LocalDate) = prefs.weeks["$from ${I18n.lang}"]

    fun askWeek(from: LocalDate) {
        if (weekBusy) return
        weekBusy = true
        scope.launch(Dispatchers.IO) {
            try {
                val client = aiConfig.open()
                val text = try { ua.monosync.core.ai.FinanceChat(client, LocalFinance(this@AppState), rich = false).ask(ua.monosync.core.Week.question(from, I18n.lang == "en")) } finally { client.close() }
                if (text.isNotBlank()) updatePrefs { p -> p.copy(weeks = (p.weeks + ("$from ${I18n.lang}" to text.trim())).entries.toList().takeLast(12).associate { it.key to it.value }) }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) { message = e.message ?: "ШІ не відповів" } finally { weekBusy = false }
        }
    }

    /** Runs the work with a file away from the window and says how it ended. */
    internal fun file(done: String, work: () -> Unit) {
        if (fileBusy) return
        fileBusy = true
        scope.launch(Dispatchers.IO) {
            try { work(); message = done } catch (e: ua.monosync.core.sync.NotBackup) { message = "Це не резервна копія monosync"
            } catch (e: ua.monosync.core.sync.CloudNeedsUpdate) { message = "Копію зроблено новішою версією. Онови застосунок"
            } catch (e: Exception) { message = tr("Не вдалося записати файл") + (e.message?.let { ": $it" } ?: "") } finally { fileBusy = false }
        }
    }

    fun export(from: LocalDate, to: LocalDate, pdf: Boolean) {
        val r = report(from, to)
        val f = saveFile("Зберегти файл", r.name(if (pdf) "pdf" else "xlsx")) ?: return
        exporting = false
        file("Файл збережено") { f.writeBytes(r.bytes(pdf)) }
    }

    fun savePicture(img: androidx.compose.ui.graphics.ImageBitmap, name: String) {
        val f = saveFile("Зберегти картинку", name) ?: return
        file("Картинку збережено") { f.writeBytes(pngOf(img)) }
    }

    /** A computer has no share menu, so the picture goes to the clipboard. */
    fun copyPicture(img: androidx.compose.ui.graphics.ImageBitmap) = file("Картинку скопійовано, встав її в чат або допис") { copyImage(pngOf(img)) }

    fun saveCopy() { val f = saveFile("Зберегти копію", Backup.name()) ?: return; file("Копію збережено") { writeCopy(f) } }

    /** Written beside first, so a broken write never spoils an older copy. */
    internal fun writeCopy(f: File) {
        val tmp = File(f.path + ".tmp")
        try {
            tmp.outputStream().use { Backup.write(it, side, Pictures.box, Backup.look(prefs.run { mapOf("style" to style, "mode" to mode, "cash" to cash, "accent" to accent, "lang" to lang, "snow" to "$snow") })) }
            java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally { tmp.delete() }
    }

    fun openCopy() { val f = pickFile("Резервна копія", Backup.EXT) ?: return; file("Дані з копії на місці") { readCopy(f) } }

    /** On a new computer the look comes back too. */
    internal fun readCopy(f: File) {
        val copy = f.inputStream().buffered().use(Backup::open)
        if (prefs.demo) leaveDemo()
        val fresh = db.accounts.isEmpty() && db.txs.isEmpty()
        copy.restore(side, Pictures.box)
        if (fresh) copy.looks.let { l ->
            updatePrefs { p -> p.copy(style = l["style"]?.takeIf { s -> Style.entries.any { it.id == s } } ?: p.style, mode = l["mode"] ?: p.mode, cash = l["cash"] ?: p.cash, accent = l["accent"] ?: p.accent, snow = l["snow"]?.toBooleanStrictOrNull() ?: p.snow) }
            l["lang"]?.let(::setLang)
        }
    }

    /** [days] back, or only what is new since the last time. */
    fun sync(days: Int = 0) {
        val token = prefs.token ?: run { message = "Спершу встав токен Monobank у налаштуваннях"; return }
        if (syncing) return
        syncJob = scope.launch {
            try {
                if (prefs.demo) leaveDemo()
                val api = MonoApi(token)
                syncStatus = "Отримую рахунки"
                val asked = System.currentTimeMillis()
                val client = withContext(Dispatchers.IO) { api.client() }
                mergeClient(client)
                val now = System.currentTimeMillis() / 1000
                val from = syncFrom(prefs.lastSync, now, days)
                val mine = client.accounts.map { it.id }.toSet()
                val targets = cards.filter { it.id in mine }
                val windows = History.windows(from, now)
                var calls = 0
                fun part(more: Float) { syncPart = (calls - 1 + more).coerceAtLeast(0f) / maxOf(targets.size * windows.size, calls) }
                targets.forEachIndexed { i, acc ->
                    val got = ArrayList<MonoItem>()
                    windows.forEachIndexed { w, range ->
                        var to = range.last
                        // One answer holds 500 operations at most.
                        for (page in 0 until 5) {
                            if (calls++ > 0) for (s in 60 downTo 1) { syncStatus = "Ліміт Monobank: ще $s с"; part((60 - s) / 66f); delay(1000) }
                            syncStatus = "Виписка ${acc.name} (${i * windows.size + w + 1}/${targets.size * windows.size})"
                            val items = withContext(Dispatchers.IO) { api.statement(acc.id, range.first, to) }
                            mergeItems(acc, items)
                            got += items
                            part(1f)
                            if (items.size < 500) break
                            to = items.minOf { it.time } - 1
                        }
                    }
                    mergeLimits(acc.id, got, client.accounts.firstOrNull { it.id == acc.id }?.let { Limits.Point(asked, 0, it.balance) })
                }
                updatePrefs { it.copy(lastSync = now * 1000) }
                message = "Синхронізовано"
            } catch (e: MonoError) {
                message = e.message
            } catch (e: Exception) {
                message = "Немає зв'язку з Monobank"
            } finally {
                syncStatus = null; syncPart = null
            }
        }
    }

    internal fun mergeClient(c: MonoClient) = updateDb { d ->
        val old = d.accounts.associateBy { it.id }
        val now = System.currentTimeMillis()
        val fresh = c.accounts.mapIndexed { i, m ->
            val prev = old[m.id]
            Account(
                id = m.id, name = prev?.takeIf { it.renamed }?.name ?: cardName(m.type, m.currencyCode), currency = m.currencyCode,
                balance = m.balance - m.creditLimit, creditLimit = m.creditLimit, balanceAt = now, maskedPan = m.maskedPan.firstOrNull(), type = m.type,
                color = prev?.color ?: -1, skin = prev?.skin, hidden = prev?.hidden ?: false, order = prev?.order ?: (100 + i), renamed = prev?.renamed ?: false,
            )
        } + c.jars.mapIndexed { i, j ->
            val prev = old[j.id]
            Account(id = j.id, name = prev?.takeIf { it.renamed }?.name ?: j.title, currency = j.currencyCode, balance = j.balance, balanceAt = now, isJar = true, goal = j.goal,
                color = prev?.color ?: -1, skin = prev?.skin, order = prev?.order ?: (100 + i), renamed = prev?.renamed ?: false)
        }
        val moved = adopt(d.accounts, fresh)
        val ids = fresh.mapTo(HashSet()) { it.id }
        val limits = c.accounts.mapNotNull { m ->
            old[m.id]?.takeIf { !it.ext && it.balanceAt > 0 && it.creditLimit != m.creditLimit && Limits.fits(m.currencyCode, m.type) }?.let { limitRow(d, m.id, it.creditLimit, m.creditLimit, now) }
        }
        d.copy(
            accounts = fresh + d.accounts.filter { (it.isBank || it.isCash || it.ext) && it.id !in ids && it.id !in moved },
            txs = limits + d.txs.map { t -> asJar(fresh, if (moved.isEmpty()) t else t.copy(accountId = moved[t.accountId] ?: t.accountId, transferId = moved[t.transferId] ?: t.transferId)) },
        )
    }

    private fun limitRow(d: Db, account: String, from: Long, to: Long, time: Long) = Tx(
        Limits.newId(account, from, to, d.txs.map { it.id } + d.removed), account, time, Limits.title(from, to),
        amount = to - from, comment = Limits.note(from, to), kind = "transfer",
    )

    /** Limit changes that happened while the app was not looking. */
    internal fun mergeLimits(id: String, items: List<MonoItem>, now: Limits.Point?) = updateDb { d ->
        val acc = d.accounts.firstOrNull { it.id == id && Limits.fits(it.currency, it.type) } ?: return@updateDb d
        val rows = items.distinctBy { it.id }.asReversed().sortedBy { it.time }
        val said = now?.takeIf { rows.isNotEmpty() && rows.last().time * 1000 < it.time - 120_000 }
        Limits.track(rows.map { Limits.Point(it.time * 1000, it.amount, it.balance) }, acc.creditLimit, said).moves.fold(d) { b, m ->
            val known = b.removed.associateWith<String, Long?> { null } + b.txs.associate { it.id to it.time }
            if (Limits.written(id, m, known)) b else b.copy(txs = (b.txs + limitRow(b, id, m.from, m.to, m.after + 1000).let { it.copy(comment = it.comment + "\n" + Limits.ABOUT) }).sortedByDescending { it.time })
        }
    }

    internal fun mergeItems(acc: Account, items: List<MonoItem>) = updateDb { d ->
        val known = d.txs.associateBy { it.id }
        val added = items.filter { it.id !in d.removed }.map { m ->
            val prev = known[m.id]
            val foreign = m.currencyCode.takeIf { it != acc.currency }
            val (name, fee) = Fees.name(m.description, m.counterName, m.amount)
            if (prev?.edited == true) prev.copy(balance = m.balance)
            else Tx(m.id, acc.id, m.time * 1000, name ?: m.description, m.mcc, m.amount, acc.currency, m.balance, Fees.comment(m.comment, fee), prev?.note, prev?.category, prev?.receipt,
                prev?.kind, prev?.transferId, if (foreign != null) m.operationAmount else null, foreign, tags = prev?.tags.orEmpty(), photo = prev?.photo, extra = prev?.extra).let { asJar(d.accounts, if (prev == null) agreed(asCash(d, it)) else it) }
        }
        val ids = added.map { it.id }.toMutableSet()
        // The phone may have brought the same purchase earlier, from a notification.
        val early = d.txs.filter { it.accountId == acc.id && it.id.startsWith("own:") && !it.edited }.toMutableList()
        val fresh = added.map { t ->
            if (t.id in known) return@map t
            val e = early.filter { (it.amount == t.amount || (it.opAmount != null && it.opAmount == t.opAmount)) && kotlin.math.abs(it.time - t.time) <= 15 * 60_000L }.minByOrNull { kotlin.math.abs(it.time - t.time) } ?: return@map t
            early -= e; ids += e.id
            t.copy(note = e.note, category = e.category, tags = e.tags, photo = e.photo, extra = e.extra, receipt = e.receipt, kind = e.kind, transferId = e.transferId)
        }
        d.copy(txs = pairTransfers((d.txs.filter { it.id !in ids } + fresh).sortedByDescending { it.time }, d.accounts))
    }

    // other banks
    class Imported(val added: Int, val skipped: Int)

    /** Adds statement rows; a file that overlaps an earlier one brings no duplicates. */
    fun importRows(source: String, bank: String, rows: List<StatementRow>): Imported {
        if (prefs.demo) leaveDemo()
        var added = 0; var skipped = 0
        // Banks export both newest and oldest first; same-day rows without a time keep the file's order.
        val ordered = (if (rows.first().time > rows.last().time) rows.reversed() else rows).sortedBy { it.time }
        updateDb { d ->
            added = 0; skipped = 0
            val accounts = d.accounts.toMutableList()
            val known = d.txs.mapTo(HashSet(d.removed)) { it.id }
            val newest = d.txs.groupBy { it.accountId }.mapValues { (_, l) -> l.maxOf { it.time } }
            val names = ua.monosync.core.ImportIds(source)
            val fresh = ArrayList<Tx>()
            for (r in ordered) {
                val ids = names.next(r)
                val id = ids.pc
                if (ids.all.any { it in known }) { skipped++; continue }
                val i = bankAccount(accounts, source, bank, r.card, r.currency)
                val a = accounts[i]
                fresh += Tx(id, a.id, r.time, r.description, r.mcc ?: 0, r.amountMinor, a.currency, r.balanceMinor, opAmount = r.operationMinor, opCurrency = r.operationCurrency?.iso).let { asJar(accounts, asCash(d, it)) }
                if (r.balanceMinor != null && r.time >= (newest[a.id] ?: 0)) accounts[i] = a.copy(balance = r.balanceMinor!!, balanceAt = r.time)
                added++
            }
            d.copy(accounts = accounts, txs = pairTransfers((d.txs + fresh).sortedByDescending { it.time }, accounts))
        }
        return Imported(added, skipped)
    }

    private fun bankAccount(list: MutableList<Account>, source: String, bank: String, card: String?, cur: Currency?): Int {
        val mine = list.indices.filter { list[it].id.startsWith("bank:$source:") && (cur == null || list[it].currency == cur.iso) }
        (if (card == null) mine.singleOrNull() ?: mine.firstOrNull { list[it].id.startsWith("bank:$source:main:") }
        else mine.firstOrNull { list[it].id.startsWith("bank:$source:$card:") })?.let { return it }
        val c = cur ?: Currency.UAH
        list += Account(
            "bank:$source:${card ?: "main"}:${c.code}", if (card != null) "$bank •$card" else bank, c.iso, type = "bank",
            maskedPan = card?.takeIf { it.length == 4 && it.all(Char::isDigit) }, order = 200 + list.size,
        )
        return list.lastIndex
    }

    var importing by mutableStateOf<String?>(null)
        private set

    fun importStatement(source: String, bank: String, file: java.io.File) {
        if (importing != null) return
        importing = source
        scope.launch {
            message = try {
                val r = withContext(Dispatchers.IO) { importRows(source, bank, StatementImport.read(file.readBytes())) }
                if (r.added == 0) "Нових операцій у виписці немає" else "Додано операцій: ${r.added}, вже були: ${r.skipped}"
            } catch (e: StatementException) {
                e.message
            } catch (e: Exception) {
                "Не вдалося прочитати файл"
            } finally {
                importing = null
            }
        }
    }

    fun removeBank(source: String) = updateDb { d ->
        val ids = d.accounts.filter { it.id.startsWith("bank:$source:") }.mapTo(HashSet()) { it.id }
        d.copy(accounts = d.accounts.filter { it.id !in ids }, txs = d.txs.filter { it.accountId !in ids })
    }

    // receipts
    private val bills = java.util.concurrent.ConcurrentHashMap<String, Receipt>()
    fun bill(t: Tx): Receipt? = t.receipt?.let { r -> bills[r] ?: Receipt.fromJson(r)?.also { bills[r] = it } }

    /** Money spent in the operation by category, from the receipt when there is one. */
    fun parts(t: Tx): Map<String, Long> = category(t).let { main ->
        ua.monosync.core.Extra.net(bill(t)?.split(-t.amount, main, cur(t))?.mapKeys { it.key ?: main } ?: mapOf(main to -t.amount), if (t.isOut) t.aside else 0)
    }

    fun setReceipt(txId: String, r: Receipt?) = updateDb { d -> d.copy(txs = d.txs.map { if (it.id == txId) it.copy(receipt = r?.toJson(), photo = it.photo.takeIf { r != null }) else it }) }

    /** The pictures last read by the AI, waiting for the user to keep them. */
    var shot by mutableStateOf<Pair<String, List<ByteArray>>?>(null)
        private set
    /** Asked again for every new picture. */
    var keepPhoto by mutableStateOf(true)
    var photoOpen by mutableStateOf<String?>(null)

    fun isCashIn(t: Tx) = t.isTransfer && if (t.amount > 0) CashIn.moved(t.transferId, t.accountId) else CashIn.moved(t.accountId, t.transferId)

    fun setPhoto(txId: String, id: String?) {
        updateDb { d -> d.copy(txs = d.txs.map { if (it.id == txId) it.copy(photo = id) else it }) }
        if (shot?.first == txId) shot = null
    }
    fun dropShot() { shot = null }
    fun keepShot(txId: String): String? = shot?.takeIf { it.first == txId }?.let { Photos.join(it.second.mapNotNull(Pictures.box::keep)) }
    var slipFound by mutableStateOf<SlipFound?>(null)
    var slipBusy by mutableStateOf<String?>(null)
        private set

    /** Compares the operation with the photos of its receipt. */
    fun checkSlip(txId: String) {
        val files = Photos.ids(db.txs.firstOrNull { it.id == txId }?.photo).mapNotNull(Pictures.box::path).map { java.io.File(it) }
        if (slipBusy != null || files.isEmpty()) return
        slipBusy = txId; receiptError = null
        scope.launch {
            try {
                val s = slipOf(files)
                val op = db.txs.firstOrNull { it.id == txId }?.takeIf(::isCashIn)?.let { slipOp(it) }
                if (op != null) s.check(op).let { c -> if (c.fine) message = "Чек збігається з операцією" else slipFound = SlipFound(txId, s, op, c) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                receiptError = txId to (e.message ?: e.javaClass.simpleName)
            } finally {
                slipBusy = null
            }
        }
    }

    fun addPhoto(txId: String, files: List<java.io.File>, check: Boolean = false) = scope.launch(Dispatchers.IO) {
        try { Photos.join(files.mapNotNull { Pictures.box.keep(photoJpeg(it.readBytes())) })?.let { setPhoto(txId, it) }; if (check) withContext(Dispatchers.Main) { checkSlip(txId) } } catch (e: CancellationException) { throw e } catch (e: Exception) { receiptError = txId to (e.message ?: "Не вдалося відкрити фото") }
    }

    var reading by mutableStateOf<String?>(null)
        private set
    var receiptError by mutableStateOf<Pair<String, String>?>(null)
        private set

    // a new operation from a photo
    var asksReceipt by mutableStateOf(false)
    var scanning by mutableStateOf(false)
        private set
    var scanned by mutableStateOf<ua.monosync.core.Receipt?>(null)
    private var scanJob: Job? = null

    fun scan(files: List<java.io.File>) {
        val id = draft?.id ?: return
        shot = null
        val config = aiConfig
        asksReceipt = false; scanning = true; receiptError = null
        scanJob = scope.launch {
            try {
                if (!config.ready) throw AiException("Щоб читати чеки, підключи ШІ на його вкладці")
                val (r, jpegs) = withContext(Dispatchers.IO) { bill(config, files) }
                if (draft?.id == id) { shot = id to jpegs; keepPhoto = true; scanned = r }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                receiptError = id to (e.message ?: e.javaClass.simpleName)
            }
            scanning = false
        }
    }

    fun stopScan() { scanJob?.cancel(); scanning = false }

    /** The same purchase already brought by the bank. */
    fun twin(r: ua.monosync.core.Receipt): Tx? {
        val day = 86_400_000L
        val at = r.bought(java.time.LocalDateTime.now())?.atZone(java.time.ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: System.currentTimeMillis()
        return db.txs.filter { it.isOut && it.receipt == null && it.amount == -r.total && (r.currency == null || r.currency!!.iso == it.currency) && kotlin.math.abs(it.time - at) <= day + day / 2 }.minByOrNull { kotlin.math.abs(it.time - at) }
    }

    private fun bill(config: AiConfig, files: List<java.io.File>): Pair<ua.monosync.core.Receipt, List<ByteArray>> {
        val jpegs = files.map { photoJpeg(it.readBytes()) }
        return config.open().run { try { readReceipt(jpegs, categories.associateWith { it }) } finally { close() } } to jpegs
    }

    fun readReceipt(txId: String, files: List<java.io.File>) {
        if (reading != null) return
        reading = txId; receiptError = null
        val config = aiConfig
        scope.launch {
            try {
                if (!config.ready) throw AiException("Щоб читати чеки, підключи ШІ на його вкладці")
                val (r, jpegs) = withContext(Dispatchers.IO) { bill(config, files) }
                setReceipt(txId, r); shot = txId to jpegs
                withContext(Dispatchers.IO) { keepShot(txId) }?.let { setPhoto(txId, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                receiptError = txId to (e.message ?: e.javaClass.simpleName)
            } finally {
                reading = null
            }
        }
    }

    // updates
    var update by mutableStateOf<UpdateState>(UpdateState.Idle)
        internal set
    var updateHidden by mutableStateOf(false)

    fun checkUpdate(quiet: Boolean = false) {
        if (Updater.version == null || update is UpdateState.Busy || update is UpdateState.Checking) return
        if (!quiet) update = UpdateState.Checking
        scope.launch(Dispatchers.IO) {
            val res = runCatching { Updater.latest() }
            val r = res.getOrNull()
            if (r != null && r.code > Updater.version!!) {
                if ((update as? UpdateState.Available)?.release?.code != r.code) updateHidden = false
                update = UpdateState.Available(r)
            } else if (!quiet) update = if (res.isFailure) UpdateState.Failed("Не вдалося перевірити оновлення") else UpdateState.Latest
        }
    }

    fun installUpdate(r: Release) {
        if (update is UpdateState.Busy) return
        update = UpdateState.Busy(r, 0f)
        scope.launch(Dispatchers.IO) {
            try {
                flush()
                Updater.install(r) { update = UpdateState.Busy(r, it) }
                withContext(Dispatchers.Swing) { quit() }
            } catch (e: Exception) {
                update = UpdateState.Failed(e.message ?: "Не вдалося оновити", r)
            }
        }
    }

    // ai
    private val ui = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val desk = ua.monosync.common.ChatDesk(ui, PcHost(this))
    var aiSetup by mutableStateOf(false)
    var aiModels by mutableStateOf(listOf<String>())
        private set
    var aiModelsStatus by mutableStateOf<String?>(null)
        private set
    private var modelsJob: Job? = null

    val aiConfig: AiConfig
        get() = prefs.aiProvider.let { id ->
            AiConfig(id, prefs.aiKeys[id].orEmpty(), prefs.aiModels[id] ?: if (id == "claude") CLAUDE_MODELS.first().first else "", if (id == "custom") prefs.aiUrl else "")
        }

    fun setAiProvider(id: String) { updatePrefs { it.copy(aiProvider = id) }; desk.rewire(); loadAiModels() }
    fun setAiModel(m: String) { updatePrefs { it.copy(aiModels = it.aiModels + (it.aiProvider to m.trim())) }; desk.rewire() }
    fun setAiUrl(u: String) { updatePrefs { it.copy(aiUrl = u.trim()) }; desk.rewire(); loadAiModels() }
    fun setAiKey(k: String) {
        updatePrefs { it.copy(aiKeys = if (k.isBlank()) it.aiKeys - it.aiProvider else it.aiKeys + (it.aiProvider to k.trim())) }
        desk.rewire(); loadAiModels()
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

    // files and voice
    var mic by mutableStateOf(ua.monosync.common.MicState.OFF)
        private set
    var micLevel by mutableStateOf(0f)
        private set
    private var recorder: Recorder? = null

    fun attach(open: () -> List<ua.monosync.core.ai.AiFile>) = ui.launch {
        try {
            withContext(Dispatchers.IO) { open() }.forEach(desk::attach)
        } catch (e: AiException) {
            message = e.message
        }
    }

    /** Listens until the second press, then the words go to the box to be checked. */
    fun talk() {
        recorder?.let { it.stop(); return }
        if (mic != ua.monosync.common.MicState.OFF) return
        val config = ua.monosync.core.ai.voiceConfig(aiConfig, prefs.aiKeys, prefs.aiModels) ?: run { message = ua.monosync.core.ai.NO_VOICE; return }
        val r = Recorder { v -> micLevel = v }
        recorder = r; mic = ua.monosync.common.MicState.LISTEN
        ui.launch {
            try {
                val wav = withContext(Dispatchers.IO) { r.record() }
                recorder = null; mic = ua.monosync.common.MicState.WORK
                val text = withContext(Dispatchers.IO) { config.open().run { try { hear(wav, I18n.lang) } finally { close() } } }
                desk.draft = (desk.draft.trimEnd() + " " + text).trim()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: e.javaClass.simpleName
            } finally {
                recorder = null; mic = ua.monosync.common.MicState.OFF; micLevel = 0f
            }
        }
    }

    internal fun bringBack(t: Tx) = updateDb { d -> d.copy(txs = (d.txs.filter { it.id != t.id } + t).sortedByDescending { it.time }, removed = d.removed - t.id) }

    /** Puts back only the subscriptions that differ between two states. */
    internal fun restoreSubs(was: Db, now: Db) = updateDb { d ->
        val keys = (was.subInfo.keys + now.subInfo.keys).filter { was.subInfo[it] != now.subInfo[it] }
        d.copy(subs = d.subs - (now.subs - was.subs) + (was.subs - now.subs), subInfo = d.subInfo - keys.toSet() + keys.mapNotNull { k -> was.subInfo[k]?.let { k to it } })
    }

    /** Does what a button under an answer says; forms still wait for the user to save them. */
    fun act(a: AppAction) {
        val acc = AppAction.find(cards + jars, a.account) { it.name }
        when (a.verb) {
            AppAction.Verb.ADD -> {
                newTx(acc?.takeIf { !it.isJar })
                val d = draft ?: return
                val kind = a.kind ?: "expense"
                if (a.amount != null) asksReceipt = false
                draft = d.copy(
                    kind = kind, description = a.name.orEmpty(), amount = (a.amount ?: 0) * if (kind == "income") 1 else -1,
                    category = AppAction.find(categories, a.category) { it } ?: AppAction.find(categories, a.category) { tr(it) },
                )
            }
            AppAction.Verb.SCAN -> { newTx(acc?.takeIf { !it.isJar }); asksReceipt = draft != null }
            AppAction.Verb.OPERATIONS -> drill(OpsFilter(category = AppAction.find(categories, a.category) { it }, query = a.name.orEmpty()), acc?.id)
            AppAction.Verb.CARD -> if (acc != null) editing = acc else open(Screen.CARDS)
            AppAction.Verb.BUDGET -> AppAction.find(categories, a.category) { it }?.let { c ->
                setBudget(c, a.amount, a.currency ?: Currency.UAH); message = "Ліміт збережено"
            } ?: run { message = "Немає такої категорії" }
            AppAction.Verb.SYNC -> sync()
            AppAction.Verb.ASK -> desk.ask(a.label)
            AppAction.Verb.OPEN -> when (a.page) {
                "home" -> open(Screen.HOME)
                "operations" -> open(Screen.OPS)
                "analytics" -> open(Screen.ANALYTICS)
                "cards" -> open(Screen.CARDS)
                "jars" -> open(Screen.JARS)
                "loans" -> open(Screen.LOANS)
                "marks", "debts" -> { markOpen = null; debtsOpen = a.page == "debts"; open(Screen.MARKS) }
                "subscriptions" -> open(Screen.SUBS)
                "budgets" -> { open(Screen.ANALYTICS); budgetSetup = a.currency ?: mainCur }
                "banks" -> open(Screen.BANKS)
                "week" -> week = ua.monosync.core.Week.start(LocalDate.now())
                "year" -> wrapped = a.year ?: LocalDate.now().let { if (it.monthValue == 1) it.year - 1 else it.year }
                "export" -> exporting = true
                "salary" -> salaryOpen = true
                "rates" -> ratesOpen = true
                "backup" -> { open(Screen.SETTINGS); part = Part.APP }
                "ai" -> aiSetup = true
                "appearance" -> { open(Screen.SETTINGS); part = Part.LOOK }
                "drive", "devices" -> { open(Screen.SETTINGS); part = Part.LINKS }
                else -> open(Screen.SETTINGS)
            }
        }
    }

    // derived
    fun cur(a: Account) = Currency.byIso(a.currency) ?: Currency.UAH
    fun cur(t: Tx) = Currency.byIso(t.currency) ?: Currency.UAH

    fun txs(filter: String = "all", query: String = "", account: String? = accountFilter): List<Tx> {
        val find = Finder(query)
        return (if (account == null) seenTxs else db.txs).filter { t ->
            (account == null || t.accountId == account || t.transferId == account) &&
                when (filter) { "out" -> t.isOut; "in" -> t.isIn; "transfer" -> t.isTransfer; else -> true } &&
                (find.isEmpty || find.matches(t.amount, sequence { yield(t.description); yield(category(t)); yieldAll(t.tags); yieldAll(t.more.marks); yieldAll(t.more.shares.map { it.name }); yield(t.note); yield(t.comment); yieldAll(this@AppState.parts(t).keys); bill(t)?.items?.forEach { yield(it.name) } }) { day(t) })
        }
    }

    fun shown(): List<Tx> = ops.let { f ->
        txs(f.kind, f.query).filter { t ->
            (f.category == null || (t.isOut && (f.category in parts(t) || f.category in t.tags)) || (!t.isOut && f.category == category(t))) &&
                (f.mark == null || f.mark in t.more.marks) && (f.currency == null || t.currency == f.currency) && (f.from == null || day(t) >= f.from) && (f.to == null || day(t) <= f.to)
        }
    }

    fun monthStart(ym: java.time.YearMonth = java.time.YearMonth.now()) = ym.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** What the other side of a move between own cards got or gave, in its own currency. */
    fun otherSide(t: Tx): Long? {
        val o = account(t.transferId) ?: return null
        db.txs.filter { it.accountId == o.id && it.transferId == t.accountId && it.isTransfer && (it.amount > 0) != (t.amount > 0) && kotlin.math.abs(it.time - t.time) <= 10 * 60_000L }
            .minByOrNull { kotlin.math.abs(it.time - t.time) }?.let { return it.amount }
        if (o.currency == t.currency) return -t.amount
        return t.opAmount?.takeIf { t.opCurrency == o.currency }?.let { if (t.amount > 0) -kotlin.math.abs(it) else kotlin.math.abs(it) }
    }

    fun spentIn(ym: java.time.YearMonth, currency: Int = 980, everywhere: Boolean = false): Long {
        val a = monthStart(ym); val b = monthStart(ym.plusMonths(1))
        return (if (everywhere) db.txs else seenTxs).filter { it.time in a until b && it.isOut && it.currency == currency }.sumOf { it.cost }
    }

    fun earnedIn(ym: java.time.YearMonth, currency: Int = 980): Long {
        val a = monthStart(ym); val b = monthStart(ym.plusMonths(1))
        return seenTxs.filter { it.time in a until b && it.isIn && it.currency == currency }.sumOf { it.gain }
    }

    fun byCategory(ym: java.time.YearMonth, currency: Int = 980): List<Pair<String, Long>> {
        val a = monthStart(ym); val b = monthStart(ym.plusMonths(1))
        return seenTxs.filter { it.time in a until b && it.isOut && it.currency == currency }
            .flatMap { parts(it).entries }.groupBy({ it.key }, { it.value }).map { (k, v) -> k to v.sum() }.sortedByDescending { it.second }
    }

    fun day(t: Tx): LocalDate = java.time.Instant.ofEpochMilli(t.time).atZone(ZoneId.systemDefault()).toLocalDate()
}

data class Spot(val screen: Screen, val tab: Int, val ops: OpsFilter, val account: String?, val tx: String?, val back: Screen?, val setup: Currency? = null, val loan: String? = null) {
    fun samePlace(o: Spot) = screen == o.screen && when (screen) {
        Screen.OPS -> tx == o.tx && account == o.account && ops.copy(query = "") == o.ops.copy(query = "")
        Screen.ANALYTICS -> tab == o.tab && (setup == null) == (o.setup == null)
        Screen.LOANS -> loan == o.loan
        else -> true
    }
}

data class OpsFilter(
    val kind: String = "all", val category: String? = null, val from: LocalDate? = null, val to: LocalDate? = null,
    val query: String = "", val currency: Int? = null, val mark: String? = null,
) {
    companion object {
        fun month(ym: java.time.YearMonth, kind: String = "out", category: String? = null, currency: Int? = null, query: String = "") =
            OpsFilter(kind, category, ym.atDay(1), ym.atEndOfMonth(), query, currency)
    }
}

/** Earlier versions stored the operation's currency next to the sum in the account's one. */
internal fun fixCurrencies(d: Db): Db {
    val cur = d.accounts.associate { it.id to it.currency }
    return d.copy(txs = d.txs.map { t -> cur[t.accountId]?.takeIf { it != t.currency }?.let { t.copy(currency = it, opCurrency = t.currency) } ?: t })
}

internal fun cashSum(txs: List<Tx>, box: String, currency: Int) =
    txs.sumOf { CashBox.effect(box, currency, it.accountId, it.transferId, it.amount, it.currency, it.opAmount, it.opCurrency) }

/** When the cash account was started: its first balance entry. */
internal fun cashSince(txs: List<Tx>, box: String) = txs.filter { it.accountId == box && it.isTransfer && it.transferId == null }.minOfOrNull { it.time }

internal fun rowsOf(txs: List<Tx>) = txs.map { ua.monosync.core.ExtraRow(it.id, it.time, it.amount, it.currency, it.description, it.mcc.takeIf { m -> m > 0 }, it.isTransfer, it.more) }

/** Refunds, repaid debts and marks of a period follow every change of the operations. */
internal fun settled(old: Db?, d: Db): Db {
    if (old != null && old.txs === d.txs && old.marks == d.marks && old.debts == d.debts) return d
    val days = d.marks.mapNotNull { (n, v) -> ua.monosync.core.MarkDays.of(v)?.let { n to it } }.toMap()
    val got = ua.monosync.core.Extras.settle(rowsOf(d.txs) + ua.monosync.core.Owed.rows(d.debts), days)
    return if (got.isEmpty()) d else d.copy(debts = ua.monosync.core.Owed.settled(d.debts, d.debts, got), txs = d.txs.map { t -> got[t.id]?.let { t.copy(extra = it.toJson()) } ?: t })
}

internal fun countCash(d: Db): Db {
    if (d.accounts.none { it.isCash }) return d
    return d.copy(accounts = d.accounts.map { if (it.isCash) it.copy(balance = cashSum(d.txs, it.id, it.currency)) else it })
}

/** Money taken from an ATM moves to the cash account instead of being spent. */
internal fun asCash(d: Db, t: Tx): Tx {
    if (t.kind != null || t.amount >= 0 || !CashBox.isAtm(t.mcc, t.description)) return t
    val box = d.accounts.firstOrNull { it.isCash && !it.hidden && it.currency == (t.opCurrency ?: t.currency) } ?: return t
    return if (t.time < (cashSince(d.txs, box.id) ?: 0)) t else t.copy(kind = "transfer", transferId = box.id)
}

/** A top-up of an own jar or money taken from it is a transfer. */
internal fun asJar(accounts: List<Account>, t: Tx): Tx {
    if (t.kind != null || t.edited || t.category != null) return t
    val jar = Jars.linked(t.description, t.currency, accounts.filter { it.isJar }.map { Triple(it.id, it.name, it.currency) }) ?: return t
    return if (jar == t.accountId) t else t.copy(kind = "transfer", transferId = jar)
}

/** Marks both sides of a move between own cards, so that it is neither spending nor income. */
private val transferMcc = setOf(0, 4829, 6012, 6536, 6538, 6540)

internal fun pairTransfers(all: List<Tx>, accounts: List<Account>): List<Tx> {
    val cards = accounts.associateBy { it.id }
    fun own(t: Tx) = Moves.phrase(t.description, t.amount > 0) != null
    fun close(a: Tx, b: Tx) = if (a.currency == b.currency) (if (a.amount < 0) a to b else b to a).let { (sent, got) -> sent.amount < 0 && got.amount > 0 && Moves.sameSum(-sent.amount, got.amount, own(sent) && own(got)) }
    else (a.opCurrency == b.currency && a.opAmount?.let { kotlin.math.abs(it) } == kotlin.math.abs(b.amount)) || (b.opCurrency == a.currency && b.opAmount?.let { kotlin.math.abs(it) } == kotlin.math.abs(a.amount))
    fun fits(t: Tx, other: String?) = cards[other]?.let { it.isJar || it.isCash || Moves.fits(t.description, t.amount > 0, it.type, it.currency) } ?: true
    fun gap(a: Tx, b: Tx) = kotlin.math.abs(a.time - b.time)

    // Pairs made earlier with a wrong card are taken apart.
    val wrong = HashSet<String>()
    for (t in all) if (t.isTransfer && !t.edited && !fits(t, t.transferId)) {
        wrong += t.id
        all.filter { it.isTransfer && !it.edited && it.accountId == t.transferId && it.transferId == t.accountId && (it.amount > 0) != (t.amount > 0) && gap(it, t) <= 10 * 60_000L && close(it, t) }
            .minByOrNull { gap(it, t) }?.let { wrong += it.id }
    }
    val txs = if (wrong.isEmpty()) all else all.map { if (it.id in wrong) it.copy(kind = null, transferId = null) else it }

    val pairs = HashMap<String, String>()
    fun pair(outs: List<Tx>, ins: MutableList<Tx>) {
        for (o in outs) {
            val i = ins.filter { it.accountId != o.accountId && gap(it, o) <= 5 * 60_000L && close(o, it) && fits(o, it.accountId) && fits(it, o.accountId) }.minByOrNull { gap(it, o) } ?: continue
            ins -= i; pairs[o.id] = i.accountId; pairs[i.id] = o.accountId
        }
    }
    // The bank's own words are enough even for rows that already have a category.
    val open = txs.filter { !it.edited && !it.isTransfer }
    pair(open.filter { it.amount < 0 && (own(it) || it.mcc in transferMcc) }.sortedByDescending(::own), open.filter { it.amount > 0 && own(it) }.toMutableList())
    val free = open.filter { it.kind == null && it.category == null && it.id !in pairs }
    pair(free.filter { it.amount < 0 && (it.mcc == 4829 || it.mcc == 0) }, free.filter { it.amount > 0 }.toMutableList())
    return if (pairs.isEmpty()) txs else txs.map { t -> pairs[t.id]?.let { t.copy(kind = "transfer", transferId = it, category = null) } ?: t }
}

val SCALES = listOf(80, 90, 100, 110, 125, 150)

fun Account.available() = balance + creditLimit

/** Statement start in seconds: a day before the last sync, never past Monobank's 31-day limit. */
fun syncFrom(lastSyncMs: Long, nowSec: Long, days: Int = 0): Long {
    val asked = nowSec - days * 86400L
    if (lastSyncMs <= 0) return if (days > 0) asked else nowSec - 31 * 86400
    val fresh = (lastSyncMs / 1000 - 86400).coerceIn(nowSec - History.MAX_DAYS * 86400L, nowSec)
    return if (days > 0) minOf(asked, fresh) else fresh
}
