package ua.monosync.data

import ua.monosync.data.db.withLimit
import ua.monosync.data.db.limits
import ua.monosync.data.db.limit
import ua.monosync.core.Currency
import ua.monosync.core.Budgets
import android.content.Context
import android.os.Build
import androidx.room.InvalidationTracker
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import ua.monosync.core.CashBox
import ua.monosync.core.CardKeys
import ua.monosync.core.Mcc
import ua.monosync.core.Period
import ua.monosync.core.Receipt
import ua.monosync.core.SubscriptionDetector
import ua.monosync.core.sync.EXPENSE
import ua.monosync.core.sync.Bell
import ua.monosync.core.sync.LinkClient
import ua.monosync.core.sync.SkinBox
import ua.monosync.core.sync.pictures
import ua.monosync.data.db.Tags
import ua.monosync.data.db.tagIds
import ua.monosync.core.sync.SkinPart
import ua.monosync.core.sync.Merge
import ua.monosync.core.sync.NEW
import ua.monosync.core.sync.OWN_SKIN
import ua.monosync.core.sync.Pairing
import ua.monosync.core.sync.Photos
import ua.monosync.core.sync.Patch
import ua.monosync.core.sync.SAccount
import ua.monosync.core.sync.SSub
import ua.monosync.core.sync.STx
import ua.monosync.core.sync.Snapshot
import ua.monosync.core.sync.SyncReply
import ua.monosync.core.sync.SyncRequest
import ua.monosync.core.sync.SyncState as Base
import ua.monosync.core.sync.WrongKey
import ua.monosync.core.sync.syncJson
import ua.monosync.core.sync.unzip
import ua.monosync.core.sync.zip
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.JAR_TYPE
import ua.monosync.data.db.Kind
import ua.monosync.common.Loads
import ua.monosync.data.db.Source
import ua.monosync.data.db.SyncState
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.isCash
import ua.monosync.data.db.isJar
import ua.monosync.sync.SyncScheduler
import ua.monosync.sync.afterNewCharges
import ua.monosync.widget.BalanceWidget
import java.io.File
import java.util.UUID

data class PcStatus(val busy: Boolean = false, val at: Long = 0, val error: String? = null, val changes: Int = 0)

/** Two-way exchange with the PC version over the home network. */
class PcSync(private val context: Context, private val repo: Repository) {
    private val db get() = repo.db
    private val file = File(context.filesDir, "pcsync.gz")
    private val mutex = Mutex()
    private var base: Base? = null
    private var loaded = false
    private val dirty = MutableStateFlow(true)
    private val _status = MutableStateFlow(PcStatus(at = repo.secrets.pcSeen))
    val status: StateFlow<PcStatus> = _status.asStateFlow()

    internal val skins = SkinBox { File(context.filesDir, "skins") }
    internal val own = OwnSkins(context, skins)
    private var bell: Bell? = null
    private var onChange: (() -> Unit)? = null
    fun onChange(f: () -> Unit) { onChange = f }

    fun watch(scope: CoroutineScope) = scope.launch(Dispatchers.IO) {
        launch {
            repo.secrets.pairing.map { it?.key }.distinctUntilChanged().collect { key ->
                bell?.close()
                bell = key?.let { k -> runCatching { Bell(k) { full -> rang(scope, full) } }.getOrNull() }
            }
        }
        db.invalidationTracker.addObserver(object : InvalidationTracker.Observer("transactions", "accounts", "categories", "subscriptions", "loans") {
            override fun onInvalidated(tables: Set<String>) { dirty.value = true; onChange?.invoke() }
        })
    }

    private val rings = java.util.concurrent.atomic.AtomicInteger()

    /** The PC rings again until it gets an answer: one exchange is enough for all of them. */
    private fun rang(scope: CoroutineScope, full: Boolean) {
        if (rings.getAndUpdate { maxOf(it, if (full) 2 else 1) } > 0) return
        scope.launch {
            var done = 0
            do {
                done = rings.get()
                run(done == 2, show = true)
            } while (!rings.compareAndSet(done, 0))
        }
    }

    /** Runs while the app is on the screen: right away, soon after a change and every minute. */
    suspend fun follow() {
        while (true) {
            if (repo.secrets.pairing.value == null) repo.secrets.pairing.first { it != null }
            run()
            if (_status.value.error == null) withTimeoutOrNull(45_000) { dirty.first { it }; delay(6_000) } else delay(60_000)
        }
    }

    suspend fun pair(p: Pairing): Boolean {
        repo.secrets.setPairing(p)
        return run(show = true)
    }

    /** The last exchange is kept in a file; it is read again when needed. */
    fun rest() { if (mutex.tryLock()) try { base = null; loaded = false } finally { mutex.unlock() } }

    suspend fun unpair() = mutex.withLock {
        repo.secrets.setPairing(null)
        repo.secrets.pcSeen = 0
        base = null; loaded = true
        file.delete()
        _status.value = PcStatus()
    }

    /** In the title only when asked for or when there is something to carry over. */
    private var load: Loads.Run? = null

    suspend fun run(full: Boolean = false, show: Boolean = full): Boolean = mutex.withLock {
        val pair = repo.secrets.pairing.value ?: return false
        _status.value = _status.value.copy(busy = true)
        load = if (show) Loads.start(pc = true) else null
        try {
            val res = try {
                withContext(Dispatchers.IO) {
                    LinkClient.connect(pair).use { link ->
                        if (link.host != pair.hosts.first()) repo.secrets.setPairing(pair.copy(hosts = (listOf(link.host) + pair.hosts).distinct().take(4)))
                        Result.success(exchange(link, full))
                    }
                }
            } catch (e: CancellationException) {
                _status.value = _status.value.copy(busy = false)
                throw e
            } catch (e: WrongKey) {
                Result.failure(Exception("ПК не приймає цей код. Відскануй новий"))
            } catch (e: PcRefused) {
                Result.failure(e)
            } catch (e: java.io.IOException) {
                Result.failure(Exception("ПК не знайдено. Увімкни monosync на комп'ютері й перевір, що обидва в одній мережі Wi-Fi"))
            } catch (e: Exception) {
                repo.logError("Синхронізація з ПК", e.message ?: e.javaClass.simpleName)
                Result.failure(Exception("Не вдалося синхронізувати"))
            }
            val now = System.currentTimeMillis()
            res.onSuccess { n -> repo.secrets.pcSeen = now; _status.value = PcStatus(at = now, changes = n) }
                .onFailure { _status.value = _status.value.copy(busy = false, error = it.message) }
            load?.end(res.isSuccess)
            res.isSuccess
        } finally {
            load?.drop()
            load = null
        }
    }

    private class PcRefused(message: String) : Exception(message)

    private suspend fun exchange(link: LinkClient, full: Boolean): Int {
        if (!loaded) { base = load(); loaded = true }
        repeat(3) {
            val changed = dirty.value
            dirty.value = false
            try {
                val old = base
                val r = link.ask(SyncRequest("pull", if (full) "" else old?.rev.orEmpty(), device = Build.MODEL.orEmpty(), bell = bell?.port ?: 0, driveAt = repo.secrets.driveAt))
                load?.part(0.35f)
                shareDrive(link, r)
                val pc = when (r.status) {
                    SyncReply.SAME -> { if (!changed) return 0; old!!.pc }
                    SyncReply.DEMO -> throw PcRefused("На ПК увімкнено демо-дані. Натисни там «Стерти все»")
                    else -> r.snapshot ?: throw java.io.IOException("empty answer")
                }
                val mine = snapshot(old?.phone?.db ?: UUID.randomUUID().toString())
                val m = Merge(old, mine, pc)
                var after = pc
                if (load == null && !(m.toPc.isEmpty && m.toPhone.isEmpty)) load = Loads.start(pc = true)
                load?.part(0.5f)
                m.toPc.pictures(pc).forEach { sendSkin(link, it) }
                m.toPhone.pictures(null).forEach { fetchSkin(link, it) }
                if (!m.toPc.isEmpty) {
                    val answer = link.ask(SyncRequest("push", pc.rev(), m.toPc))
                    if (answer.status != SyncReply.OK) { dirty.value = true; return@repeat }
                    after = answer.snapshot ?: throw java.io.IOException("empty answer")
                }
                load?.part(0.75f)
                val rows = if (m.toPhone.isEmpty) emptyMap() else repo.exclusive {
                    if (snapshot(mine.db).rev() == mine.rev()) take(m.toPhone) else null
                } ?: run { dirty.value = true; return@repeat }
                m.finish(rows, after).let { base = it; save(it) }
                if (!m.toPhone.isEmpty) {
                    afterNewCharges(context)
                    BalanceWidget.refresh(context)
                    SyncScheduler.notionNow(context, 2)
                }
                return m.toPhone.size + m.toPc.size
            } catch (e: Throwable) {
                dirty.value = true
                throw e
            }
        }
        throw java.io.IOException("data keeps changing")
    }

    /** The newer Google Drive sign-in wins on both devices. */
    private fun shareDrive(link: LinkClient, r: SyncReply) {
        if (r.status == SyncReply.DEMO) return
        val mine = repo.secrets.drive.value
        if (mine?.own == true) return
        r.drive?.takeIf { it.at > repo.secrets.driveAt }?.let { repo.secrets.setDrive(it); SyncScheduler.driveNow(context) }
            ?: mine?.takeIf { it.at > r.driveAt }?.let { runCatching { link.ask(SyncRequest("drive", drive = it)) } }
    }

    private fun sendSkin(link: LinkClient, id: String?) {
        if (!SkinBox.own(id)) return
        var i = 0
        do {
            val p = skins.read(id!!, i++) ?: return
            if (link.ask(SyncRequest("skin-put", skin = p)).status != SyncReply.OK) return
        } while (i < p.parts)
    }

    private fun fetchSkin(link: LinkClient, id: String?) {
        if (!SkinBox.own(id) || skins.path(id!!) != null) return
        var i = 0
        do {
            val p = link.ask(SyncRequest("skin-get", skin = SkinPart(id, part = i++))).skin ?: return
            if (!skins.write(p)) return
        } while (i < p.parts)
    }

    /** Photos that were read but not kept, or belonged to deleted operations. */
    suspend fun tidyPhotos() {
        val used = db.transactions().photos().flatMapTo(HashSet()) { p -> Photos.ids(p).map(skins::name) }
        val cards = db.accounts().all().mapNotNullTo(HashSet()) { it.skin }
        own.keep(cards.toList())
        cards += own.shelf.value
        File(context.filesDir, "skins").listFiles()?.filter { Regex("s[0-9a-f]{32}").matches(it.nameWithoutExtension) && it.nameWithoutExtension !in used && it.path !in cards && System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
    }

    private fun load(): Base? = runCatching { unzip<Base>(file.inputStream()) }.getOrNull()

    private fun save(b: Base) {
        val tmp = File(file.path + ".tmp")
        b.zip(tmp.outputStream())
        tmp.renameTo(file)
    }

    private fun shortName(a: AccountEntity) = if (a.isJar) a.name.removePrefix("Банка «").removeSuffix("»") else a.name.removeSuffix(" картка")

    internal suspend fun snapshot(id: String): Snapshot = db.withTransaction {
        val cats = db.categories().all()
        val main = repo.settings.current().budgetCur
        val names = cats.associate { it.id to it.name.trim() }
        val rows = db.transactions().everything()
        Snapshot(
            db = id,
            accounts = db.accounts().all().filter { it.confirmed }.map { a ->
                SAccount(
                    a.id, shortName(a), a.currency, a.cardKey, a.type.takeUnless { a.isJar }, a.isJar, a.fromApi,
                    balance = a.balance.takeUnless { a.isCash }, at = if (a.isCash) 0 else a.updatedAt, credit = a.creditLimit, pan = a.maskedPan, goal = a.goal, hidden = a.hidden,
                    skin = a.skin?.let { if (!ua.monosync.common.Skins.isFile(it)) it else skins.id(it) ?: OWN_SKIN },
                )
            },
            txs = rows.map { t ->
                STx(
                    t.id.toString(), t.monoId, t.accountId, t.time, t.amount, t.currency, t.kind.lowercase(), t.description, t.transferAccountId, t.operationAmount, t.operationCurrency, t.mcc,
                    names[t.categoryId], t.comment?.takeIf { it.isNotBlank() }, t.receipt?.let { r -> named(r) { names[it] } }, t.balanceAfter, t.userEdited, t.deleted, t.tagIds.mapNotNull(names::get), t.photo, t.extra,
                )
            },
            categories = names.values.filterTo(LinkedHashSet()) { it.isNotEmpty() },
            budgets = cats.filter { it.limit(Currency.UAH, main) > 0 }.associate { it.name.trim() to it.limit(Currency.UAH, main) },
            moreBudgets = cats.flatMap { c -> c.limits(main).filterKeys { it != Currency.UAH }.map { Budgets.key(it.key, c.name.trim()) to it.value } }.toMap(),
            subs = db.subscriptions().all().filter { !it.dismissed }.mapTo(LinkedHashSet()) { it.key },
            subInfo = db.subscriptions().all().filter { it.userEdited || it.dismissed }.sortedBy { it.key }.associate { s ->
                val root = SubscriptionDetector.root(SubscriptionDetector.key(s.name))
                val charged = rows.filter { it.time == s.lastCharge && it.amount < 0 && it.currency == s.currency }
                val was = (charged.firstOrNull { SubscriptionDetector.root(SubscriptionDetector.key(it.description)) == root } ?: charged.singleOrNull())?.let { -it.amount }
                s.key to SSub(s.name, s.amount, s.currency, s.period, s.dismissed, was)
            },
            catIcons = cats.mapNotNull { c -> c.icon?.let { c.name.trim() to it } }.toMap(),
            subIcons = db.subscriptions().all().mapNotNull { s -> s.icon?.let { s.key to it } }.toMap(),
            loans = repo.allLoans().associateBy { it.id },
            sorting = repo.sorter.book.value.map,
            marks = repo.settings.current().marks,
            debts = repo.settings.current().debts,
        )
    }

    private inline fun named(json: String, name: (String) -> String?): String? =
        Receipt.fromJson(json)?.let { r -> r.copy(items = r.items.map { i -> i.copy(category = i.category?.let(name)) }).toJson() }

    /** Returns the phone's ids of the rows that came as new. */
    internal suspend fun take(p: Patch): Map<String, String> {
        val s = repo.settings.current()
        var order = 100 + db.accounts().all().size
        p.accounts.forEach { a ->
            val cur = db.accounts().byId(a.id)
            val skin = if (a.skin == OWN_SKIN) cur?.skin else if (SkinBox.own(a.skin)) skins.path(a.skin!!) ?: cur?.skin else a.skin
            val new = cur ?: AccountEntity(
                id = a.id, name = if (a.jar) "Банка «${a.name}»" else a.name,
                cardKey = when {
                    a.id.startsWith("ua:") -> a.id.removePrefix("ua:").substringBeforeLast(':')
                    a.jar -> CardKeys.jarKey(a.name)
                    else -> a.key
                },
                type = if (a.jar) JAR_TYPE else if (CashBox.isCash(a.id)) CashBox.TYPE else a.type, currency = a.currency, maskedPan = a.pan, goal = a.goal, sortOrder = order++,
            )
            db.accounts().upsert(
                new.copy(
                    name = if (cur != null && shortName(cur) != a.name) (if (cur.isJar) "Банка «${a.name}»" else a.name) else new.name,
                    hidden = a.hidden, confirmed = true, skin = skin,
                    balance = a.balance ?: new.balance, creditLimit = if (a.balance != null) a.credit else new.creditLimit, updatedAt = if (a.balance != null) a.at else new.updatedAt,
                )
            )
        }

        p.categories.forEach { n -> if (db.categories().all().none { it.name.trim().equals(n, true) }) repo.addLocalCategory(n, null, null) }
        val found = HashMap<String, String>()
        suspend fun category(name: String): String = found[name] ?: run {
            val all = db.categories().all()
            val group = Mcc.groups.firstOrNull { it.title.equals(name, true) }
            (all.firstOrNull { it.name.trim().equals(name.trim(), true) } ?: Mcc.matchCategory(group, all) { it.name } ?: group?.let { g -> all.firstOrNull { it.groupKey == g.key } })?.id
                ?: repo.addLocalCategory(name, null, null)
        }.also { found[name] = it }
        suspend fun limit(name: String, cur: Currency, v: Long) {
            val id = category(name)
            db.categories().all().firstOrNull { it.id == id }?.let { db.categories().upsert(listOf(it.withLimit(cur, v, s.budgetCur))) }
        }
        p.budgets.forEach { (n, v) -> limit(n, Currency.UAH, v) }
        p.moreBudgets.forEach { (k, v) -> Currency.byIso(k.substringBefore('|').toIntOrNull())?.let { limit(k.substringAfter('|'), it, v) } }
        p.catIcons.forEach { (n, v) -> category(n).let { id -> db.categories().all().firstOrNull { it.id == id } }?.let { db.categories().upsert(listOf(it.copy(icon = v.ifEmpty { null }))) } }

        val rows = HashMap<String, String>()
        p.txs.forEach { t ->
            val cat = t.category?.let { category(it) }
            val tags = Tags.join(t.tags.map { category(it) } - setOfNotNull(cat))
            val bill = t.receipt?.let { r -> Receipt.fromJson(r)?.let { b -> b.copy(items = b.items.map { i -> i.copy(category = i.category?.let { category(it) }) }).toJson() } }
            val cur = if (t.id.startsWith(NEW)) null else db.transactions().byId(t.id.toLong()) ?: return@forEach
            if (cur == null) {
                val acc = db.accounts().byId(t.account)
                val id = db.transactions().insert(
                    TransactionEntity(
                        monoId = t.bank, accountId = t.account, time = t.time, amount = t.amount, currency = t.currency, operationAmount = t.opAmount, operationCurrency = t.opCurrency,
                        description = t.title, mcc = t.mcc, categoryId = cat ?: if (t.kind == EXPENSE) repo.pickCategory(t.title, t.mcc) else null, kind = t.kind.uppercase(),
                        transferAccountId = t.other, balanceAfter = t.balance, comment = t.comment, receipt = bill, tags = tags, photo = t.photo, extra = t.extra, userEdited = t.edited, deleted = t.deleted,
                        source = when { t.bank == null -> Source.MANUAL; t.bank!!.startsWith("imp:") -> Source.IMPORT; else -> Source.API },
                        syncState = if (t.deleted || acc == null || ua.monosync.core.Limits.isLimit(t.bank)) SyncState.SKIPPED else repo.initialSyncState(acc, t.time, s),
                    )
                )
                if (id > 0) rows[t.id.removePrefix(NEW)] = id.toString()
            } else repo.write(
                cur.copy(
                    monoId = cur.monoId ?: t.bank?.takeIf { db.transactions().byMonoId(it) == null },
                    accountId = t.account, time = t.time, amount = t.amount, currency = t.currency, operationAmount = t.opAmount, operationCurrency = t.opCurrency,
                    description = t.title, genericDescription = cur.genericDescription && cur.description == t.title, mcc = t.mcc, categoryId = if (t.kind.uppercase() == Kind.TRANSFER) null else cat,
                    kind = t.kind.uppercase(), transferAccountId = t.other, comment = t.comment, receipt = bill, tags = tags, photo = t.photo, extra = t.extra, userEdited = cur.userEdited || t.edited, deleted = t.deleted, syncState =
                        if (cur.deleted && !t.deleted && cur.notionPageId == null) db.accounts().byId(t.account)?.let { repo.initialSyncState(it, t.time, s) } ?: SyncState.SKIPPED
                        else repo.resync(cur),
                )
            )
        }
        p.removed.forEach { id -> db.transactions().byId(id.toLong())?.let { repo.deleteTransaction(it) } }

        if (p.subs.isNotEmpty()) {
            val all = db.transactions().everything().filter { !it.deleted }.groupBy { SubscriptionDetector.key(it.description) }
            p.subs.forEach { k -> all[k]?.maxByOrNull { it.time }?.let { repo.markAsSubscription(it) } }
        }
        db.subscriptions().all().filter { it.key in p.unsubs }.forEach { db.subscriptions().update(it.copy(dismissed = true)) }
        if (p.subInfo.isNotEmpty()) takeSubs(p.subInfo)
        if (p.subIcons.isNotEmpty()) db.subscriptions().all().forEach { s -> p.subIcons[s.key]?.let { db.subscriptions().update(s.copy(icon = it.ifEmpty { null })) } }
        p.loans.values.forEach { repo.saveLoan(it) }
        if (p.marks.isNotEmpty()) repo.settings.setMarks { m -> (m + p.marks).filterValues { it.isNotEmpty() } }
        if (p.debts.isNotEmpty()) repo.settings.setDebts { m -> (m + p.debts).filterValues { it.isNotEmpty() } }
        if (p.sorting.isNotEmpty()) repo.sorter.update { it.with(p.sorting) }
        return rows
    }

    private suspend fun takeSubs(info: Map<String, SSub>) {
        val dao = db.subscriptions()
        val now = System.currentTimeMillis()
        SubscriptionDetector.match(info, dao.all()) { Triple(it.key, it.currency, it.amount) }.forEach { (k, found) ->
            val s = info.getValue(k)
            val e = dao.all().firstOrNull { it.id == found.id } ?: return@forEach
            dao.all().firstOrNull { it.key == k && it.id != e.id }?.let { other ->
                dao.update(other.copy(key = "swap:$k"))
                dao.update(e.copy(key = k))
                dao.update(other.copy(key = e.key))
            }
            dao.update(
                e.copy(
                    key = k, name = s.name, amount = s.amount, period = s.period, dismissed = s.hidden, userEdited = true,
                    nextCharge = if (s.period == e.period) e.nextCharge else SubscriptionDetector.nextFrom(e.lastCharge, Period.byName(s.period), now),
                )
            )
        }
    }
}
