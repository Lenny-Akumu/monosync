package ua.monosync.data

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.conflate
import ua.monosync.data.db.ExtraLine
import ua.monosync.data.db.more
import android.content.Context
import kotlinx.coroutines.delay
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ua.monosync.core.Remind
import ua.monosync.core.CardKeys
import ua.monosync.core.CashBox
import ua.monosync.core.CashIn
import ua.monosync.ai.aiConfig
import ua.monosync.core.BankPush
import ua.monosync.core.ai.AiClient
import ua.monosync.core.ai.parsePush
import ua.monosync.core.Currency
import ua.monosync.core.StatementRow
import ua.monosync.core.Direction
import ua.monosync.core.Charge
import ua.monosync.core.Fees
import ua.monosync.core.Limits
import ua.monosync.core.Mcc
import ua.monosync.core.Period
import ua.monosync.core.SubscriptionDetector
import ua.monosync.core.NotificationParser
import java.util.Locale
import java.time.format.DateTimeFormatter
import ua.monosync.core.Money
import ua.monosync.core.Moves
import ua.monosync.core.Plural
import ua.monosync.sync.Notifier
import ua.monosync.data.db.canHaveLimit
import ua.monosync.data.db.InboxKind
import ua.monosync.data.db.InboxEntity
import ua.monosync.core.ParsedNotification
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.AppDatabase
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.RawNotificationEntity
import ua.monosync.data.db.RuleEntity
import ua.monosync.data.db.Source
import ua.monosync.data.db.SubscriptionEntity
import ua.monosync.data.db.Tags
import ua.monosync.data.db.tagIds
import ua.monosync.data.db.SyncState
import ua.monosync.data.db.TransactionEntity
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import ua.monosync.core.Jars
import ua.monosync.core.Loan
import ua.monosync.core.LoanOp
import ua.monosync.core.LoanState
import ua.monosync.core.Loans
import ua.monosync.data.db.LoanEntity
import ua.monosync.data.db.JAR_TYPE
import ua.monosync.data.db.cur
import ua.monosync.data.db.isCash
import ua.monosync.data.db.isLimit
import ua.monosync.data.db.isJar
import ua.monosync.data.remote.MonoAccount
import ua.monosync.data.remote.EbTransaction
import ua.monosync.data.remote.EnableBankingApi
import ua.monosync.data.remote.MonoApi
import ua.monosync.data.remote.MonoJar
import ua.monosync.data.remote.MonoStatementItem
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Monobank keeps statements for about a year; deeper history is fetched in 31-day windows. */
const val MAX_HISTORY_DAYS = 366
private const val LATE = 48 * 3600_000L

class Repository(
    private val context: Context,
    val db: AppDatabase,
    val settings: Settings,
    val secrets: Secrets,
) {
    val mono = MonoApi { secrets.monoToken.value }
    val eb = EnableBankingApi({ ebAppId }, { secrets.ebKey.value })
    @Volatile var ebAppId: String? = null
    val sorter = Sorter(context, this)
    val faces = FaceBox(context, sorter)
    private val lock = Mutex()
    private val fetchLock = Mutex()
    private val subsLock = Mutex()
    private var lastStatementCall = 0L

    /** One transaction that nothing else that records operations can cut into. */
    internal suspend fun <T> exclusive(block: suspend () -> T): T = lock.withLock { db.withTransaction { block() } }

    val accounts: Flow<List<AccountEntity>> = db.accounts().observeAll()
    val categories: Flow<List<CategoryEntity>> = db.categories().observeAll()

    fun recent(limit: Int = 300) = db.transactions().observeRecent(limit)
    fun range(from: Long, to: Long) = db.transactions().observeRange(from, to)
    fun forAccount(id: String) = db.transactions().observeForAccount(id)
    fun observeTx(id: Long) = db.transactions().observe(id)
    val inbox = db.inbox().observe()
    val unreadInbox = db.inbox().observeUnread()

    /** Adds an entry to the in-app inbox once per key; [push] also shows a system notification. */
    suspend fun notify(key: String, kind: String, title: String, text: String, target: String? = null, push: Boolean = true) {
        val id = db.inbox().insert(InboxEntity(key = key, time = System.currentTimeMillis(), kind = kind, title = title, text = text, target = target))
        if (id != -1L && push) Notifier.alert(context, id, title, text)
    }

    val errors = db.inbox().observeErrors()
    val failedTx = db.transactions().observeFailed()

    /** Keeps a failure in the error log; the same message from one source is kept once an hour. */
    suspend fun logError(source: String, message: String?) {
        val text = message?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val now = System.currentTimeMillis()
        db.inbox().insert(
            InboxEntity(key = "err:$source:${sha(text)}:${now / 3600_000L}", time = now, kind = InboxKind.ERROR, title = source, text = text, read = true)
        )
    }

    suspend fun clearErrors() = db.inbox().clearErrors()
    suspend fun retryFailed() = db.transactions().retryErrors()

    suspend fun markInboxRead(id: Long) = db.inbox().markRead(id)
    suspend fun markInboxAllRead() = db.inbox().markAllRead()

    private fun sameService(sub: SubscriptionEntity, name: String): Boolean {
        val k = SubscriptionDetector.root(SubscriptionDetector.key(name))
        return k.length >= 3 && (SubscriptionDetector.root(SubscriptionDetector.key(sub.name)) == k ||
            SubscriptionDetector.root(SubscriptionDetector.key(sub.key.replace(suffixRx, ""))) == k)
    }

    private fun retryHint(sub: SubscriptionEntity?): String = when {
        sub == null -> ""
        sub.retryDays > 0 -> " Повторна спроба зазвичай через ~${Plural.days(sub.retryDays)}, поповни картку до того часу."
        else -> " Сервіс зазвичай пробує списати ще раз за кілька днів."
    }

    private suspend fun declined(title: String?, text: String?, postedAt: Long) {
        val p = NotificationParser.parse(title, text, allowDeclined = true)
        val name = p?.description ?: title?.takeUnless { NotificationParser.isDeclined(it) } ?: "Платіж"
        val cur = p?.currency ?: Currency.UAH
        val sub = db.subscriptions().all().firstOrNull { !it.dismissed && sameService(it, name) }
        val body = listOfNotNull(
            p?.let { "Сума ${Money.format(it.amountMinor, cur)}." },
            p?.balanceMinor?.let { "На картці ${Money.format(it, cur)}." },
        ).joinToString(" ") + retryHint(sub)
        notify(
            "failed:" + sha("$title|$text|${postedAt / 3600_000L}"), InboxKind.FAILED,
            "Платіж не пройшов: $name", body.trim().ifBlank { "Банк відхилив платіж." },
            target = if (sub != null) "subscriptions" else null,
        )
    }

    sealed interface IngestResult {
        data class Recorded(val tx: TransactionEntity, val account: AccountEntity, val newAccount: Boolean) : IngestResult
        data object Ignored : IngestResult
        data object Duplicate : IngestResult
        /** The bank says the credit limit has changed. */
        data object LimitNews : IngestResult
    }

    suspend fun ensureLocalCategories() {
        if (db.categories().all().isNotEmpty()) return
        db.categories().upsert(Mcc.groups.mapIndexed { i, g ->
            CategoryEntity(id = "local:${g.key}", name = g.title, groupKey = g.key, sortOrder = i)
        })
    }

    /** A failure must not leave the notification marked as seen. */
    private suspend inline fun <T> orForget(rawId: Long, block: () -> T): T = try {
        block()
    } catch (e: Throwable) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { db.raw().delete(rawId) }
        throw e
    }

    suspend fun ingestNotification(key: String, postedAt: Long, title: String?, text: String?): IngestResult {
        val said = clearUp(title, text)
        return lock.withLock { ingestMono(postedAt, title, text, said) }
    }

    /** The balance in the push settles most of the doubtful ones, the AI is asked about the rest. */
    private suspend fun clearUp(title: String?, text: String?): ParsedNotification? {
        val p = NotificationParser.parse(title, text)
        if (p != null && !NotificationParser.unsure(title, text, p)) return null
        val cards = db.accounts().all().filter { isMono(it) && it.confirmed }
        if (p == null) return askAi(title, text, cards)
        val named = cards.filter { sameCard(p.cardPhrase!!, it) }
        val back = p.copy(direction = if (p.direction == Direction.IN) Direction.OUT else Direction.IN, cardPhrase = null, cardKey = null, otherCard = p.cardPhrase)
        if (byBalanceLeft(named, p) != null) return null
        if (named.isNotEmpty() && byBalanceLeft(cards - named.toSet(), back) != null) return back
        val ai = askAi(title, text, cards) ?: return null
        return if (ai.amountMinor == p.amountMinor && ai.otherCard != null && named.any { it.name == ai.otherCard }) back.copy(direction = ai.direction) else null
    }

    /** Only for a text with a sum in it, and the sum has to be the bank's own. */
    private suspend fun askAi(title: String?, text: String?, cards: List<AccountEntity>): ParsedNotification? {
        val all = listOfNotNull(title, text).joinToString("\n")
        if (NotificationParser.isDeclined(all) || Limits.isNews(title, text) || !NotificationParser.sums(all).any()) return null
        val ai = kotlinx.coroutines.withTimeoutOrNull(20_000) { aiParse("monobank", title, text, settings.current(), cards.map { it.name }) } ?: return null
        return ai.takeIf { it.amountMinor in NotificationParser.sums(all) }
    }

    private suspend fun ingestMono(postedAt: Long, title: String?, text: String?, said: ParsedNotification?): IngestResult {
        val hash = sha("$title|$text|${postedAt / (6 * 3600_000L)}")
        val rawId = db.raw().insert(RawNotificationEntity(hash = hash, postedAt = postedAt, title = title, text = text, parsed = false))
        if (rawId == -1L) return IngestResult.Duplicate
        return orForget(rawId) { recordPush(rawId, postedAt, title, text, said) }
    }

    private suspend fun recordPush(rawId: Long, postedAt: Long, title: String?, text: String?, said: ParsedNotification?): IngestResult {
        if (NotificationParser.isDeclined(title) || NotificationParser.isDeclined(text)) {
            runCatching { declined(title, text, postedAt) }
            return IngestResult.Ignored
        }
        if (Limits.isNews(title, text)) return IngestResult.LimitNews
        val parsed = said ?: NotificationParser.parse(title, text) ?: return IngestResult.Ignored
        val settingsNow = settings.current()

        if (parsed.jarName != null) return ingestJar(parsed, rawId, postedAt, title, text, settingsNow)
        parsed.otherCard?.let { named -> ingestMove(parsed, named, rawId, postedAt, title, text, settingsNow)?.let { return it } }

        val (account, newAccount) = resolveCard(parsed, settingsNow)
        alreadyFromApi(account, parsed, postedAt)?.let {
            db.raw().mark(rawId, true, it.id)
            return IngestResult.Duplicate
        }

        val amountAbs = parsed.accountAmountMinor(account.cur)
            ?: byBalance(account, parsed)
            ?: convert(parsed.amountMinor, parsed.currency ?: account.cur, account.cur)
        val signed = if (parsed.direction == Direction.IN) amountAbs else -amountAbs
        val kind = if (signed > 0) Kind.INCOME else Kind.EXPENSE
        val description = parsed.description ?: if (signed > 0) "Поповнення" else "Переказ з картки"
        val operation = parsed.currency?.takeIf { it != account.cur }

        val tx = asCash(
        TransactionEntity(
            accountId = account.id,
            time = postedAt,
            amount = signed,
            currency = account.currency,
            operationAmount = operation?.let { if (signed > 0) parsed.amountMinor else -parsed.amountMinor },
            operationCurrency = operation?.iso,
            description = description,
            genericDescription = parsed.description == null,
            categoryId = if (kind == Kind.EXPENSE) pickCategory(description, null) else null,
            kind = kind,
            balanceAfter = parsed.balanceMinor,
            comment = parsed.notes.joinToString("\n").ifBlank { null },
            source = Source.NOTIFICATION,
            rawText = listOfNotNull(title, text).joinToString("\n"),
            syncState = initialSyncState(account, postedAt, settingsNow),
        ))
        val id = db.transactions().insert(tx)
        db.raw().mark(rawId, true, id)
        parsed.balanceMinor?.let { db.accounts().setBalanceIfNewer(account.id, it, postedAt) }
        val saved = db.transactions().byId(id) ?: tx.copy(id = id)
        val merged = mergeOwnTransfer(saved)
        return IngestResult.Recorded(merged, db.accounts().byId(account.id) ?: account, newAccount)
    }

    /** Push from another Ukrainian bank app (or an app the user picked as a bank). */
    suspend fun ingestBankNotification(source: String, bankName: String, key: String, postedAt: Long, title: String?, text: String?): IngestResult {
        val hash = sha("$source|$title|$text|${postedAt / (6 * 3600_000L)}")
        val rawId = db.raw().insert(RawNotificationEntity(hash = hash, postedAt = postedAt, title = title, text = text, parsed = false, source = source))
        if (rawId == -1L) return IngestResult.Duplicate
        return orForget(rawId) { recordBank(source, bankName, rawId, postedAt, title, text) }
    }

    private suspend fun recordBank(source: String, bankName: String, rawId: Long, postedAt: Long, title: String?, text: String?): IngestResult {
        val s = settings.current()
        // The AI call stays outside the lock: it can take a while and must not hold up other notifications.
        val parsed = BankPush.parse(title, text) ?: aiParse(bankName, title, text, s) ?: return IngestResult.Ignored
        return lock.withLock { recordBankPush(source, bankName, rawId, postedAt, title, text, parsed, s) }
    }

    private suspend fun recordBankPush(
        source: String, bankName: String, rawId: Long, postedAt: Long, title: String?, text: String?,
        parsed: ParsedNotification, s: AppSettings,
    ): IngestResult {
        val (account, newAccount) = bankAccount(source, bankName, parsed.cardKey, parsed.currency)
        alreadyFromApi(account, parsed, postedAt)?.let {
            db.raw().mark(rawId, true, it.id)
            return IngestResult.Duplicate
        }
        val amountAbs = parsed.accountAmountMinor(account.cur) ?: byBalance(account, parsed) ?: convert(parsed.amountMinor, parsed.currency ?: account.cur, account.cur)
        val signed = if (parsed.direction == Direction.IN) amountAbs else -amountAbs
        val kind = if (signed > 0) Kind.INCOME else Kind.EXPENSE
        val description = parsed.description ?: if (signed > 0) "Поповнення" else "Витрата"
        val operation = parsed.currency?.takeIf { it != account.cur }
        val tx = asCash(
        TransactionEntity(
            accountId = account.id,
            time = postedAt,
            amount = signed,
            currency = account.currency,
            operationAmount = operation?.let { if (signed > 0) parsed.amountMinor else -parsed.amountMinor },
            operationCurrency = operation?.iso,
            description = description,
            genericDescription = parsed.description == null,
            categoryId = if (kind == Kind.EXPENSE) pickCategory(description, null) else null,
            kind = kind,
            balanceAfter = parsed.balanceMinor,
            source = Source.NOTIFICATION,
            rawText = listOfNotNull(title, text).joinToString("\n"),
            syncState = initialSyncState(account, postedAt, s),
        ))
        val id = db.transactions().insert(tx)
        db.raw().mark(rawId, true, id)
        parsed.balanceMinor?.let { db.accounts().setBalanceIfNewer(account.id, it, postedAt) }
        val saved = db.transactions().byId(id) ?: tx.copy(id = id)
        return IngestResult.Recorded(mergeOwnTransfer(saved), db.accounts().byId(account.id) ?: account, newAccount)
    }

    private suspend fun aiParse(app: String, title: String?, text: String?, s: AppSettings, cards: List<String> = emptyList()): ua.monosync.core.ParsedNotification? {
        if (!s.aiParse || BankPush.isNoise(listOfNotNull(title, text).joinToString(" "))) return null
        val config = s.aiConfig(secrets.aiKeys.value).takeIf { it.ready } ?: return null
        var ai: AiClient? = null
        return try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { config.open().also { ai = it }.parsePush(app, title, text, cards) }
        } catch (e: Exception) {
            android.util.Log.w("monosync", "ai parse failed: ${e.message}")
            null
        } finally {
            ai?.close()
        }
    }

    private suspend fun bankAccount(source: String, bankName: String, card: String?, cur: Currency?): Pair<AccountEntity, Boolean> {
        val key = "$source:${card ?: "main"}"
        val existing = db.accounts().byKey(key)
        (existing.firstOrNull { cur == null || it.cur == cur } ?: existing.firstOrNull())?.let { return it to false }
        // "*12" in one push and "*1212" in another are one card.
        if (card != null && card.length >= 2) db.accounts().all().filter { a ->
            val other = a.cardKey.substringAfter("$source:", "")
            a.cardKey.startsWith("$source:") && other.length >= 2 && other.all(Char::isDigit) && (other.endsWith(card) || card.endsWith(other)) && (cur == null || a.cur == cur)
        }.singleOrNull()?.let { a ->
            if (a.cardKey.length >= key.length) return a to false
            val longer = a.copy(cardKey = key, aliases = Tags.add(a.aliases, a.cardKey))
            db.accounts().upsert(longer)
            return longer to false
        }
        // A push without a card number goes to the only card of that bank, when there is one.
        if (card == null) db.accounts().all().filter { it.cardKey.startsWith("$source:") && !it.hidden }.singleOrNull()?.let { return it to false }
        val currency = cur ?: Currency.UAH
        val created = AccountEntity(
            id = "ua:$key:${currency.code}",
            name = if (card != null) "$bankName •$card" else bankName,
            cardKey = key,
            type = "bank",
            currency = currency.iso,
            confirmed = true,
            sortOrder = 100 + db.accounts().all().size,
        )
        db.accounts().upsert(created)
        return created to true
    }

    data class ImportSummary(val added: Int, val linked: Int, val skipped: Int, val accounts: Int)

    /** Rows from a statement file: new ones are added, ones already recorded from pushes get linked, repeats are skipped. */
    suspend fun importStatement(source: String, bankName: String, rows: List<StatementRow>): ImportSummary = lock.withLock {
        val s = settings.current()
        var added = 0; var linked = 0; var skipped = 0
        val touched = HashSet<String>()
        val names = ua.monosync.core.ImportIds(source)
        for (r in rows.sortedBy { it.time }) {
            val ids = names.next(r)
            val importId = ids.phone
            if (ids.all.any { db.transactions().byMonoId(it) != null }) { skipped++; continue }
            val (account, _) = bankAccount(source, bankName, r.card, r.currency)
            touched += account.id
            val window = if (r.hasTime) 15 * 60_000L else 18 * 3600_000L
            val twin = unclaimed(account.id, r.time - window, r.time + window)
                .filter { sameOperation(it, r.amountMinor, r.operationMinor) }
                .minByOrNull { abs(it.time - r.time) } ?: latePush(account.id, r.time, r.amountMinor, r.operationMinor, r.balanceMinor)
            if (twin != null) {
                write(twin.copy(monoId = importId, balanceAfter = r.balanceMinor ?: twin.balanceAfter, mcc = r.mcc ?: twin.mcc))
                linked++
                continue
            }
            val kind = if (r.amountMinor > 0) Kind.INCOME else Kind.EXPENSE
            db.transactions().insert(asCash(
                TransactionEntity(
                    monoId = importId,
                    accountId = account.id,
                    time = r.time,
                    amount = r.amountMinor,
                    currency = account.currency,
                    operationAmount = r.operationMinor,
                    operationCurrency = r.operationCurrency?.iso,
                    description = r.description,
                    mcc = r.mcc,
                    categoryId = if (kind == Kind.EXPENSE) pickCategory(r.description, r.mcc) else null,
                    kind = kind,
                    balanceAfter = r.balanceMinor,
                    source = Source.IMPORT,
                    syncState = initialSyncState(account, r.time, s),
                ),
            ))
            added++
            r.balanceMinor?.let { db.accounts().setBalanceIfNewer(account.id, it, r.time) }
        }
        ImportSummary(added, linked, skipped, touched.size)
    }

    private suspend fun unclaimed(accountId: String, from: Long, to: Long) = db.transactions().unmatched(accountId, from, to).filter { !(it.deleted && it.more.twin) }

    /** The phone was off and the push came hours later: the same sum and the same balance left. */
    private suspend fun latePush(accountId: String, time: Long, amount: Long, operation: Long?, balance: Long?): TransactionEntity? =
        if (balance == null) null
        else unclaimed(accountId, time, time + LATE).filter { it.balanceAfter == balance && sameOperation(it, amount, operation) }.minByOrNull { it.time }

    /** Paid in another currency without a rate: the card's balance before and after tells the real amount. */
    private suspend fun byBalance(account: AccountEntity, parsed: ParsedNotification): Long? {
        val cur = parsed.currency ?: return null
        if (cur == account.cur) return null
        val before = account.balance ?: return null
        val after = parsed.balanceMinor ?: return null
        val delta = abs(before - after)
        if (delta == 0L) return null
        val estimate = convert(parsed.amountMinor, cur, account.cur)
        val ratio = delta.toDouble() / maxOf(estimate, 1L)
        return delta.takeIf { estimate == parsed.amountMinor || ratio in 0.7..1.3 }
    }

    /** A statement row and a notification row describe one operation, possibly recorded in another currency. */
    private fun sameOperation(c: TransactionEntity, amount: Long, operationAmount: Long?): Boolean {
        if ((c.amount > 0) != (amount > 0)) return false
        val tol = maxOf(2L, abs(amount) / 100)
        if (c.kind == Kind.TRANSFER && amount < 0 && c.source == Source.NOTIFICATION && Moves.phrase(c.description, false) != null && Moves.sameSum(-amount, -c.amount, true)) return true
        val op = operationAmount?.let { abs(it) }
        return abs(abs(c.amount) - abs(amount)) <= tol ||
            (op != null && c.operationAmount != null && abs(c.operationAmount) == op) ||
            (op != null && abs(c.amount) == op) ||
            (c.operationAmount != null && abs(c.operationAmount) == abs(amount))
    }

    /**
     * After a statement sync: a notification row that no statement row claimed while one of the synced
     * cards has the same operation is a mis-recorded copy (wrong card or currency) and goes away.
     * Cards of other banks have no statement here, and a card synced earlier may still claim its row.
     */
    private suspend fun reconcileNotifications(from: Long, to: Long) {
        val api = db.transactions().apiRowsBetween(from - 20 * 60_000L, to + 20 * 60_000L).filter { !it.accountId.startsWith("eb:") }
        if (api.isEmpty()) return
        val cards = db.accounts().all().associateBy { it.id }
        val taken = HashSet<Long>()
        db.transactions().fromNotificationsBetween(from, to - 20 * 60_000L)
            .filter { !it.userEdited && !it.more.real && (it.kind != Kind.TRANSFER || cards[it.transferAccountId]?.isJar == true) }
            .filter { n -> cards[n.accountId].let { a -> a == null || a.id.startsWith("card:") || (a.fromApi && !a.isJar && !a.id.startsWith("eb:") && a.lastStatementAt > n.time + 20 * 60_000L) } }
            .forEach { n ->
                val twin = api.filter { a ->
                    a.id !in taken && (n.kind != Kind.TRANSFER || a.transferAccountId == n.transferAccountId) && abs(a.time - n.time) <= 15 * 60_000L && sameOperation(n, a.amount, a.operationAmount) && db.raw().countFor(a.id) == 0
                }.minByOrNull { abs(it.time - n.time) } ?: return@forEach
                taken += twin.id
                deleteTransaction(n)
            }
    }

    /** Transfers read from the pushes that the statements of both cards know nothing about, or know about one side only. */
    private suspend fun dropPhantomMoves(from: Long, to: Long) {
        val cards = db.accounts().all().filter { isMono(it) && it.fromApi }.associateBy { it.id }
        val since = cards.mapValues { (id, _) -> db.transactions().statementSince(id) ?: Long.MAX_VALUE }
        fun synced(id: String?, t: TransactionEntity) = cards[id]?.let { it.lastStatementAt > t.time + 20 * 60_000L && since.getValue(it.id) <= t.time } == true
        fun move(raw: String?) = raw != null && NotificationParser.parse(null, raw)?.otherCard != null
        db.transactions().range(from, to - 20 * 60_000L).filter { it.source == Source.NOTIFICATION && !it.userEdited && synced(it.accountId, it) }.forEach { t ->
            if (t.kind != Kind.TRANSFER) {
                // Read the wrong way by the earlier versions.
                if (t.monoId == null && move(t.rawText)) deleteTransaction(t)
                return@forEach
            }
            if (!synced(t.transferAccountId, t)) return@forEach
            val h = hidden(t)
            if (!move(t.rawText) && !move(h?.rawText)) return@forEach
            if (t.monoId == null) {
                deleteTransaction(t)
                if (h?.monoId != null) unhide(h)
            } else if (h == null || h.monoId == null) {
                val name = if (Moves.phrase(t.description, false) != null || t.genericDescription) t.description else "Переказ з картки"
                write(t.copy(kind = Kind.EXPENSE, transferAccountId = null, description = name, syncState = resync(t)))
            }
        }
    }

    /** What an earlier version matched to a statement row by mistake: the time of another push, or a purchase and a gift taken for a transfer. */
    private suspend fun setRight(t: TransactionEntity, item: MonoStatementItem): TransactionEntity {
        if (t.userEdited || t.source == Source.IMPORT) return t
        val time = item.time * 1000
        if (Moves.phrase(item.description, item.amount > 0) == null && !cardWords.containsMatchIn(item.description)) {
            val out = if (t.kind == Kind.TRANSFER) t else if (!t.deleted) null else db.transactions().transfersTouching(t.accountId, t.time - 5 * 60_000L, t.time + 5 * 60_000L).firstOrNull { !it.userEdited && hidden(it)?.id == t.id }
            if (out != null && db.accounts().byId(out.accountId)?.let(::isMono) == true && db.accounts().byId(out.transferAccountId.orEmpty())?.let(::isMono) == true) {
                hidden(out)?.let { if (it.monoId != null) unhide(it) }
                write(out.copy(kind = Kind.EXPENSE, transferAccountId = null, operationAmount = null, operationCurrency = null, categoryId = pickCategory(out.description, out.mcc), syncState = resync(out)))
            }
        }
        val now = db.transactions().byId(t.id) ?: t
        if (t.source != Source.NOTIFICATION || abs(t.time - time) <= 3 * 60_000L) return now
        return now.copy(time = time, syncState = if (now.deleted) now.syncState else resync(now)).also { write(it) }
    }

    private val cardWords = Regex("переказ|поповнен|зарахуван|картк|рахун|банк[аиуі]", RegexOption.IGNORE_CASE)

    private suspend fun unhide(t: TransactionEntity) {
        val card = db.accounts().byId(t.accountId) ?: return
        write(t.copy(deleted = false, kind = Kind.INCOME, transferAccountId = null, syncState = if (inNotion(t)) SyncState.PENDING else initialSyncState(card, t.time, settings.current())))
    }

    /** The statement sync got there first: same card, same sign and amount, close in time. Includes merged and deleted rows. */
    private suspend fun alreadyFromApi(account: AccountEntity, parsed: ParsedNotification, postedAt: Long): TransactionEntity? {
        val window = 30 * 60_000L
        val incoming = parsed.direction == Direction.IN
        val own = parsed.accountAmountMinor(account.cur)
        return db.transactions().bankRowsAround(account.id, postedAt - LATE, postedAt + window)
            .sortedBy { abs(it.time - postedAt) }
            .firstOrNull { t ->
                (abs(t.time - postedAt) <= window || (parsed.balanceMinor != null && t.balanceAfter == parsed.balanceMinor)) && (t.amount > 0) == incoming &&
                    ((own != null && abs(abs(t.amount) - own) <= maxOf(2L, own / 100)) ||
                        (t.operationAmount != null && abs(t.operationAmount) == parsed.amountMinor)) &&
                    db.raw().countFor(t.id) == 0
            }
    }

    private fun isMono(a: AccountEntity) = !a.isJar && !a.isCash && !a.id.startsWith("eb:") && !a.id.startsWith("ua:")

    /** The push named no card, but the money left tells which one it was. */
    private fun byBalanceLeft(cards: List<AccountEntity>, p: ParsedNotification): AccountEntity? {
        val left = p.balanceMinor ?: return null
        // Sums converted by a rounded rate leave a balance a few kopecks off.
        fun moved(off: Long) = cards.filter { a ->
            val sum = p.accountAmountMinor(a.cur) ?: return@filter false
            a.balance?.let { abs(it + (if (p.direction == Direction.IN) sum else -sum) - left) <= off } == true
        }.singleOrNull()
        return moved(1) ?: cards.filter { it.balance == left }.singleOrNull() ?: moved(1_00)
    }

    /** Finds the card a notification talks about, or creates a placeholder for a card we have not seen. */
    private suspend fun resolveCard(parsed: ParsedNotification, s: AppSettings, guessIfUnnamed: Boolean = true): Pair<AccountEntity, Boolean> {
        val cardKey = parsed.cardKey
        val cur = parsed.currency
        val existing = cardKey?.let { db.accounts().byKey(it) }.orEmpty()
        (existing.firstOrNull { it.confirmed && it.cur == cur } ?: existing.firstOrNull { it.cur == cur }
            ?: existing.firstOrNull { it.confirmed } ?: existing.firstOrNull())?.let { return it to false }
        if (cardKey == null && guessIfUnnamed) {
            val cards = db.accounts().all().filter { isMono(it) && !it.hidden }
            val used = db.transactions().usedCards(System.currentTimeMillis() - 60 * day)
            val primary = cards.firstOrNull { it.id == s.primaryAccountId }
            val fit = cards.filter { it.confirmed && (cur == null || it.cur == cur) }
            val guess = byBalanceLeft(cards.filter { it.confirmed }, parsed)
                ?: primary?.takeIf { (cur == null || it.cur == cur) && (used.isEmpty() || it.id in used) }
                ?: used.firstNotNullOfOrNull { id -> fit.firstOrNull { it.id == id && it.cur == (cur ?: Currency.UAH) } }
                ?: primary?.takeIf { cur == null || it.cur == cur }
                ?: fit.firstOrNull { it.cur == (cur ?: Currency.UAH) }
                ?: primary
                ?: cards.firstOrNull { it.confirmed }
            if (guess != null) return guess to false
        }
        val k = cardKey ?: "картк"
        val currency = CardKeys.guessCurrency(k) ?: parsed.currency ?: Currency.UAH
        val created = AccountEntity(
            id = "card:$k",
            name = parsed.cardPhrase?.let { CardKeys.displayName(it) } ?: "Картка Mono",
            cardKey = k,
            type = CardKeys.guessType(k),
            currency = currency.iso,
            confirmed = false,
        )
        db.accounts().upsert(created)
        return created to true
    }

    private suspend fun resolveJar(parsed: ParsedNotification): Pair<AccountEntity, Boolean> {
        val key = parsed.jarKey!!
        val existing = db.accounts().byKey(key)
        existing.firstOrNull { it.confirmed }?.let { return it to false }
        existing.firstOrNull()?.let { return it to false }
        val jar = AccountEntity(
            id = key,
            name = "Банка «${parsed.jarName}»",
            cardKey = key,
            type = JAR_TYPE,
            currency = (parsed.currency ?: Currency.UAH).iso,
            confirmed = false,
        )
        db.accounts().upsert(jar)
        return jar to true
    }

    /**
     * A transfer between own cards told by one of them: [named] is the other card, and this one shows only its balance.
     * Null when the other card is not known here, then it is an operation like any other.
     */
    private suspend fun ingestMove(p: ParsedNotification, named: String, rawId: Long, postedAt: Long, title: String?, text: String?, s: AppSettings): IngestResult? {
        val all = db.accounts().all().filter(::isMono)
        val key = CardKeys.normalize(named)
        val other = all.firstOrNull { it.cardKey == key || key in it.aliases.orEmpty().split('|') }
            ?: all.firstOrNull { Moves.isCard(named, it.type, it.currency) == true }
            ?: all.firstOrNull { CardKeys.normalize(it.name).substringBefore(" карт") == key } ?: return null
        val incoming = p.direction == Direction.IN
        val sum = p.amountMinor
        val mine = all.filter { it.id != other.id && it.confirmed && it.cur == (p.currency ?: Currency.UAH) }

        val proven = byBalanceLeft(mine, p)

        // The statement has told about this side already.
        db.transactions().apiRowsBetweenAll(postedAt - 15 * 60_000L, postedAt + 3 * 60_000L).filter { r ->
            mine.any { it.id == r.accountId } && (r.amount > 0) == incoming && (if (incoming) r.amount == sum else Moves.sameSum(-r.amount, sum, true)) &&
                db.raw().countFor(r.id) == 0 && Moves.phrase(r.description, incoming)?.let { sameCard(it, other) } == true
        }.minByOrNull { abs(it.time - postedAt) }?.let {
            db.raw().mark(rawId, true, it.id)
            return IngestResult.Duplicate
        }
        // Or the push of the other card has.
        findMove(incoming, proven?.let { setOf(it.id) } ?: mine.mapTo(HashSet()) { it.id }, other, postedAt, 3 * 60_000L) { side ->
            // The sum in the other currency was only an estimate.
            side.rawText == null && (abs(side.amount) == sum || (side.currency != other.currency && side.monoId == null && convertOrNull(sum, p.currency ?: Currency.UAH, other.cur).let { it == null || abs(abs(side.amount) - sum) <= sum / 20 }) ||
                (!incoming && Moves.sameSum(-side.amount, sum, true)))
        }?.let { m ->
            val (t, h) = setMove(m, incoming, proven, other)
            val side = if (incoming) h else t
            db.raw().mark(rawId, true, side.id)
            val exact = side.monoId == null && abs(side.amount) != sum
            val now = side.copy(amount = if (exact) (if (incoming) sum else -sum) else side.amount, rawText = listOfNotNull(title, text).joinToString("\n"), balanceAfter = side.balanceAfter ?: p.balanceMinor)
            write(now)
            if (exact && t.currency != h.currency) write(if (incoming) t.copy(operationAmount = -sum, syncState = resync(t)) else h.copy(operationAmount = sum))
            p.balanceMinor?.let { db.accounts().setBalanceIfNewer(side.accountId, it, postedAt) }
            return IngestResult.Duplicate
        }

        val used = db.transactions().usedCards(System.currentTimeMillis() - 60 * day)
        val card = proven ?: mine.singleOrNull() ?: used.firstNotNullOfOrNull { id -> mine.firstOrNull { it.id == id } } ?: mine.firstOrNull() ?: return null
        val from = if (incoming) other else card
        val to = if (incoming) card else other
        val there = p.accountAmountMinor(other.cur) ?: convert(sum, card.cur, other.cur)
        val sent = if (incoming) there else sum
        val got = if (incoming) sum else there
        val foreign = from.currency != to.currency
        val raw = listOfNotNull(title, text).joinToString("\n")
        val out = TransactionEntity(
            accountId = from.id, transferAccountId = to.id, time = postedAt, amount = -sent, currency = from.currency,
            operationAmount = if (foreign) -got else null, operationCurrency = if (foreign) to.currency else null,
            description = titleOf(to, false), genericDescription = true, kind = Kind.TRANSFER, source = Source.NOTIFICATION,
            balanceAfter = p.balanceMinor.takeIf { !incoming }, comment = p.notes.joinToString("\n").ifBlank { null }, rawText = raw.takeIf { !incoming },
            syncState = if (initialSyncState(from, postedAt, s) == SyncState.PENDING || initialSyncState(to, postedAt, s) == SyncState.PENDING) SyncState.PENDING else SyncState.SKIPPED,
        )
        // The side that is kept hidden, as after two operations were put together.
        val inc = TransactionEntity(
            accountId = to.id, time = postedAt, amount = got, currency = to.currency,
            operationAmount = if (foreign) sent else null, operationCurrency = if (foreign) from.currency else null,
            description = titleOf(from, true), genericDescription = true, kind = Kind.INCOME, source = Source.NOTIFICATION,
            balanceAfter = p.balanceMinor.takeIf { incoming }, rawText = raw.takeIf { incoming }, syncState = SyncState.SKIPPED, deleted = true,
        )
        val outId = db.transactions().insert(out)
        val incId = db.transactions().insert(inc)
        db.raw().mark(rawId, true, if (incoming) incId else outId)
        p.balanceMinor?.let { db.accounts().setBalanceIfNewer(card.id, it, postedAt) }
        other.balance?.let { db.accounts().setBalanceIfNewer(other.id, if (incoming) it - there else it + there, postedAt) }
        return IngestResult.Recorded(out.copy(id = outId), db.accounts().byId(card.id) ?: card, false)
    }

    /** The words Mono itself uses for a card, so that both sides know each other later. */
    private fun titleOf(a: AccountEntity, from: Boolean): String {
        val word = when {
            a.cur == Currency.EUR -> "Євров"
            a.cur == Currency.USD -> "Доларов"
            else -> when (a.type) { "black" -> "Чорн"; "white" -> "Біл"; "iron" -> "Залізн"; "platinum" -> "Платинов"; "yellow" -> "Жовт"; else -> null }
        }
        return when {
            word != null -> if (from) "З ${word}ої картки" else "На ${word}у картку"
            else -> a.name.replace(Regex("\\s*картка$", RegexOption.IGNORE_CASE), "").let { if (from) "З картки $it" else "На картку $it" }
        }
    }

    private fun sameCard(phrase: String, a: AccountEntity): Boolean =
        Moves.isCard(phrase, a.type, a.currency) ?: CardKeys.normalize(phrase).let { it == a.cardKey || it == CardKeys.normalize(a.name).substringBefore(" карт") }

    /** Jar operations: own top-ups and withdrawals are transfers, someone else's top-up is income of the jar. */
    private suspend fun ingestJar(
        parsed: ParsedNotification,
        rawId: Long,
        postedAt: Long,
        title: String?,
        text: String?,
        s: AppSettings,
    ): IngestResult {
        val (jar, newJar) = resolveJar(parsed)
        val intoJar = parsed.jarFlow != Direction.OUT
        val amount = parsed.amountMinor

        val jarBalance = parsed.jarBalanceMinor
            ?: jar.balance?.let { if (intoJar) it + amount else it - amount }
        if (jarBalance != null) db.accounts().setBalanceIfNewer(jar.id, jarBalance, postedAt)

        val card = if (parsed.externalJarTopUp) null else resolveCard(parsed, s)
        // The statement may have brought either side already.
        db.transactions().bankRowsAround(card?.first?.id ?: jar.id, postedAt - 30 * 60_000L, postedAt + 30 * 60_000L)
            .filter { abs(it.amount) == amount && (it.amount > 0) == (if (card != null) !intoJar else intoJar) && db.raw().countFor(it.id) == 0 }
            .minByOrNull { abs(it.time - postedAt) }?.let {
                db.raw().mark(rawId, true, it.id)
                return IngestResult.Duplicate
            }
        val raw = listOfNotNull(title, text).joinToString("\n")
        val tx = if (card != null) {
            val (acc, _) = card
            TransactionEntity(
                accountId = acc.id,
                transferAccountId = jar.id,
                time = postedAt,
                amount = if (intoJar) -amount else amount,
                currency = acc.currency,
                description = parsed.description ?: if (intoJar) "Поповнення банки «${parsed.jarName}»" else "З банки «${parsed.jarName}»",
                kind = Kind.TRANSFER,
                balanceAfter = parsed.balanceMinor.takeIf { parsed.cardKey != null },
                comment = parsed.notes.joinToString("\n").ifBlank { null },
                source = Source.NOTIFICATION,
                rawText = raw,
                syncState = initialSyncState(acc, postedAt, s),
            )
        } else {
            TransactionEntity(
                accountId = jar.id,
                time = postedAt,
                amount = if (intoJar) amount else -amount,
                currency = jar.currency,
                description = parsed.counterpartPhrase?.let { "Від $it" } ?: "Поповнення банки «${parsed.jarName}»",
                kind = if (intoJar) Kind.INCOME else Kind.EXPENSE,
                balanceAfter = jarBalance,
                source = Source.NOTIFICATION,
                rawText = raw,
                syncState = initialSyncState(jar, postedAt, s),
            )
        }
        val id = db.transactions().insert(tx)
        db.raw().mark(rawId, true, id)
        card?.first?.let { acc ->
            if (parsed.cardKey != null) parsed.balanceMinor?.let { db.accounts().setBalanceIfNewer(acc.id, it, postedAt) }
        }
        val newCard = card?.second == true
        val reported = when {
            newJar -> db.accounts().byId(jar.id) ?: jar
            card != null -> db.accounts().byId(card.first.id) ?: card.first
            else -> db.accounts().byId(jar.id) ?: jar
        }
        return IngestResult.Recorded(db.transactions().byId(id) ?: tx.copy(id = id), reported, newJar || newCard)
    }

    private fun notionActive(s: AppSettings) = s.notionEnabled && s.notionStartAt > 0

    internal fun initialSyncState(account: AccountEntity, time: Long, s: AppSettings): String =
        if (!notionActive(s) || !account.confirmed || account.hidden || time < s.notionStartAt) SyncState.SKIPPED else SyncState.PENDING

    private val ownWords = Regex("^(?:з|із|зі|на|до)\\s.+\\sкарт|^переказ\\s.*карт|між своїми", RegexOption.IGNORE_CASE)

    /** Pushes about a transfer between currencies may come without the rate, so the sums are compared by today's one. */
    private suspend fun closeByRate(a: TransactionEntity, b: TransactionEntity): Boolean {
        if (a.currency == b.currency || (a.operationAmount != null && b.operationAmount != null)) return false
        if (!ownWords.containsMatchIn(a.description) && !ownWords.containsMatchIn(b.description)) return false
        val sum = convertOrNull(abs(a.amount), a.cur, b.cur) ?: return false
        return abs(sum - abs(b.amount)) <= abs(b.amount) / 25
    }

    /** The rate often comes only with the statement, after both sides were already recorded. */
    private suspend fun mergeRecentTransfers(since: Long, now: Long) =
        db.transactions().range(since, now + 1).filter { it.kind == Kind.INCOME && !it.userEdited }.forEach { t ->
            db.transactions().byId(t.id)?.takeIf { !it.deleted && it.kind == Kind.INCOME }?.let { mergeOwnTransfer(it, untouched = true) }
        }

    /** False when the bank names another card in the title of one of the sides. */
    private fun fits(t: TransactionEntity, other: AccountEntity?) =
        other == null || other.isJar || other.isCash || Moves.fits(t.description, t.amount > 0, other.type, other.currency)

    /** Takes apart transfers that were put together with a wrong card. */
    private suspend fun splitWrongTransfers(since: Long, now: Long) {
        val cards = db.accounts().all().associateBy { it.id }
        db.transactions().range(since, now + 1).filter { it.kind == Kind.TRANSFER && !it.userEdited && !it.isLimit && it.amount < 0 }.forEach { t ->
            val from = cards[t.accountId] ?: return@forEach
            val to = cards[t.transferAccountId]?.takeIf { !it.isJar && !it.isCash } ?: return@forEach
            val sides = db.transactions().withDeleted(to.id, t.time - 5 * 60_000L, t.time + 5 * 60_000L)
                .filter { it.deleted && !it.userEdited && it.amount > 0 && amountsClose(it, t) }
            val side = sides.firstOrNull { !fits(it, from) } ?: return@forEach
            if (sides.any { Moves.named(it.description, true) != null && fits(it, from) }) return@forEach
            val lent = t.description == side.description
            val name = if (lent) "Переказ з картки" else t.description
            val foreign = from.currency != to.currency && t.operationCurrency == to.currency
            write(t.copy(
                kind = Kind.EXPENSE, transferAccountId = null, description = name, genericDescription = lent || t.genericDescription, categoryId = pickCategory(name, t.mcc),
                operationAmount = t.operationAmount.takeIf { !foreign }, operationCurrency = t.operationCurrency.takeIf { !foreign }, syncState = resync(t),
            ))
            val right = db.transactions().transfersTouching(to.id, side.time - 5 * 60_000L, side.time + 5 * 60_000L).any { it.id != t.id && amountsClose(it, side) && fits(side, cards[it.accountId]) }
            if (!right) write(side.copy(deleted = false, kind = Kind.INCOME, transferAccountId = null, syncState = if (inNotion(side)) SyncState.PENDING else initialSyncState(to, side.time, settings.current())))
        }
    }

    /** Names of operations recorded as a fee. */
    private suspend fun repairFees(since: Long, now: Long) =
        db.transactions().range(since, now + 1).filter { !it.userEdited && it.source == Source.NOTIFICATION && it.kind != Kind.TRANSFER }.forEach { t ->
            val (_, fee) = Fees.name(t.description, null, t.amount)
            if (fee == null) return@forEach
            val p = NotificationParser.parse(null, t.rawText) ?: return@forEach
            val name = p.description?.takeIf { it != t.description }
            write(t.copy(
                description = name ?: if (t.amount > 0) "Поповнення" else "Переказ з картки", genericDescription = name == null,
                comment = Fees.comment(t.comment, fee), syncState = resync(t),
            ))
        }

    /** Such rows know only the day, so being close in time says nothing. */
    private fun dayOnly(t: TransactionEntity) = t.accountId.startsWith("eb:") ||
        (t.source == Source.IMPORT && java.time.Instant.ofEpochMilli(t.time).atZone(java.time.ZoneId.systemDefault()).let { it.minute == 0 && it.second == 0 && it.hour in setOf(0, 12) })

    private val moveWords = Regex("переказ|transfer|przelew|überweisung|virement|top.?up|revolut|wise|mono", RegexOption.IGNORE_CASE)
    private fun movesMoney(t: TransactionEntity) = moveWords.containsMatchIn(t.description) || ownWords.containsMatchIn(t.description)

    /** Mono always names the own card in a transfer, so a purchase and a gift of the same sum are not one. */
    private suspend fun ownPair(a: TransactionEntity, b: TransactionEntity): Boolean {
        if (listOf(a, b).any { db.accounts().byId(it.accountId)?.let(::isMono) != true }) return true
        fun own(t: TransactionEntity) = Moves.phrase(t.description, t.amount > 0) != null
        fun open(t: TransactionEntity) = own(t) || t.genericDescription || movesMoney(t)
        return open(a) && open(b) && (own(a) || own(b) || a.genericDescription || b.genericDescription)
    }

    /** Two opposite operations on two own cards within two minutes are one transfer. */
    private suspend fun mergeOwnTransfer(tx: TransactionEntity, untouched: Boolean = false): TransactionEntity {
        if (tx.kind == Kind.TRANSFER) dropMirror(tx)
        if (tx.kind == Kind.TRANSFER || CashBox.isCash(tx.accountId)) return tx
        val window = 3 * 60_000L
        val near = db.transactions().around(tx.time - window, tx.time + window).filter {
            it.id != tx.id && it.accountId != tx.accountId && !CashBox.isCash(it.accountId) && it.amount != 0L &&
                (it.amount > 0) != (tx.amount > 0) && !(untouched && it.userEdited)
        }.filter { fits(it, db.accounts().byId(tx.accountId)) && fits(tx, db.accounts().byId(it.accountId)) && ownPair(it, tx) }
            .filter { (!dayOnly(it) && !dayOnly(tx)) || movesMoney(it) || movesMoney(tx) }.sortedBy { abs(it.time - tx.time) }
        val twin = near.firstOrNull { amountsClose(it, tx) } ?: near.firstOrNull { closeByRate(it, tx) } ?: return tx
        val out = if (tx.amount < 0) tx else twin
        val inc = if (tx.amount < 0) twin else tx
        val description = when {
            !out.genericDescription -> out.description
            !inc.genericDescription -> inc.description
            else -> "Переказ між картками"
        }
        val transfer = out.copy(
            kind = Kind.TRANSFER,
            transferAccountId = inc.accountId,
            operationAmount = if (inc.currency != out.currency) -abs(inc.amount) else out.operationAmount,
            operationCurrency = if (inc.currency != out.currency) inc.currency else out.operationCurrency,
            description = description,
            categoryId = null,
            syncState = if (out.syncState == SyncState.SKIPPED && inc.syncState == SyncState.SKIPPED) SyncState.SKIPPED else SyncState.PENDING,
        )
        write(transfer)
        write(
            inc.copy(deleted = true, syncState = if (inNotion(inc)) SyncState.PENDING else SyncState.SKIPPED)
        )
        return transfer
    }

    /** The other side of this transfer was recorded earlier as an operation of its own. */
    private suspend fun dropMirror(tx: TransactionEntity) {
        val to = tx.transferAccountId?.takeIf { !CashBox.isCash(it) } ?: return
        val from = db.accounts().byId(tx.accountId)
        db.transactions().around(tx.time - 15 * 60_000L, tx.time + 15 * 60_000L)
            .filter { it.id != tx.id && it.accountId == to && fits(it, from) && !it.userEdited && (it.amount > 0) != (tx.amount > 0) && amountsClose(it, tx) }
            .minByOrNull { abs(it.time - tx.time) }
            ?.let { write(it.copy(deleted = true, syncState = if (inNotion(it)) SyncState.PENDING else SyncState.SKIPPED)) }
    }

    private fun amountsClose(a: TransactionEntity, b: TransactionEntity): Boolean {
        if (a.currency == b.currency) {
            val (sent, got) = if (a.amount < 0) a to b else b to a
            return Moves.sameSum(abs(sent.amount), abs(got.amount), Moves.phrase(sent.description, false) != null && Moves.phrase(got.description, true) != null)
        }
        val ao = a.operationAmount?.let { abs(it) }
        val bo = b.operationAmount?.let { abs(it) }
        return (ao != null && ao == abs(b.amount)) || (bo != null && bo == abs(a.amount))
    }

    suspend fun pickCategory(description: String, mcc: Int?): String? {
        val desc = description.lowercase().trim()
        db.rules().all().firstOrNull { desc.contains(it.pattern) }?.let { return it.categoryId }
        sorter.agreed(description)?.let { return it }
        val cats = db.categories().all()
        val group = Mcc.groupForMerchant(desc) ?: Mcc.group(mcc)
        return Mcc.matchCategory(group, cats) { it.name }?.id
            ?: group?.let { g -> cats.firstOrNull { it.groupKey == g.key }?.id }
    }

    suspend fun addLocalCategory(name: String, budget: Long?, groupKey: String?, icon: String? = null): String {
        val id = "user:" + java.util.UUID.randomUUID().toString()
        db.categories().upsert(listOf(CategoryEntity(id, name.trim(), budget, groupKey, fromNotion = false, sortOrder = -1, icon = icon)))
        return id
    }

    suspend fun deleteCategory(c: CategoryEntity) {
        db.transactions().remapCategory(c.id, null)
        db.rules().deleteByCategory(c.id)
        db.categories().delete(c.id)
    }

    suspend fun setCategory(tx: TransactionEntity, categoryId: String?, remember: Boolean) {
        write(cashRate(tx, db.transactions().byId(tx.id)).copy(categoryId = categoryId, tags = Tags.join(tx.tagIds - setOfNotNull(categoryId)), userEdited = true, syncState = resync(tx)))
        if (remember && categoryId != null) {
            sorter.settle(tx, categoryId)
            val pattern = tx.description.lowercase().trim()
            if (pattern.length >= 3 && !tx.genericDescription) {
                db.rules().upsert(RuleEntity(pattern, categoryId))
                db.transactions().uncategorizedByDescription(pattern).forEach {
                    write(it.copy(categoryId = categoryId, syncState = resync(it)))
                }
            }
        }
    }

    internal suspend fun write(tx: TransactionEntity) = db.withTransaction {
        val cur = db.transactions().byId(tx.id)
        val pageId = if (cur != null) cur.notionPageId else tx.notionPageId
        val dbId = if (cur != null) cur.notionDb else tx.notionDb
        val state = if (tx.syncState == SyncState.SKIPPED && (pageId != null || dbId != null)) SyncState.PENDING else tx.syncState
        db.transactions().update(tx.copy(notionPageId = pageId, notionDb = dbId, syncState = state))
    }

    private fun inNotion(tx: TransactionEntity) = tx.notionPageId != null || tx.notionDb != null

    fun resync(tx: TransactionEntity): String = when (tx.syncState) {
        SyncState.SKIPPED -> if (inNotion(tx)) SyncState.PENDING else SyncState.SKIPPED
        else -> SyncState.PENDING
    }

    suspend fun saveTransaction(tx: TransactionEntity) {
        write(cashRate(tx, db.transactions().byId(tx.id)).copy(userEdited = true, syncState = resync(tx)))
    }

    suspend fun addManual(tx: TransactionEntity): Long {
        val s = settings.current()
        val acc = db.accounts().byId(tx.accountId)
        val state = if (acc?.confirmed == true && notionActive(s) && tx.time >= s.notionStartAt) SyncState.PENDING else SyncState.SKIPPED
        return db.transactions().insert(cashRate(tx, null).copy(source = Source.MANUAL, syncState = state, userEdited = true))
    }

    suspend fun deleteTransaction(tx: TransactionEntity) {
        write(
            tx.copy(deleted = true, syncState = if (inNotion(tx)) SyncState.PENDING else SyncState.SKIPPED)
        )
    }

    /** The answer about an operation that looks like a copy of another one. */
    suspend fun answerDouble(tx: TransactionEntity, copy: Boolean) {
        val t = tx.copy(extra = tx.more.copy(real = !copy, twin = copy).toJson())
        if (copy) deleteTransaction(t) else write(t)
    }

    // Marks, shared bills and refunds

    /** Links refunds and repaid debts to their purchases and puts marks by their days after every change. */
    suspend fun keepExtra() = kotlinx.coroutines.flow.combine(db.transactions().changes(), settings.flow.map { it.marks to it.debts }.distinctUntilChanged()) { _, m -> m }
        .conflate().collect { (marks, debts) -> settleExtra(db.transactions().extraLines(), marks, debts); kotlinx.coroutines.delay(700) }

    internal suspend fun settleExtra(rows: List<ExtraLine>, marks: Map<String, String>, debts: Map<String, String> = emptyMap()) {
        val days = marks.mapNotNull { (n, v) -> ua.monosync.core.MarkDays.of(v)?.let { n to it } }.toMap()
        val got = ua.monosync.core.Extras.settle(rows.map { it.row() } + ua.monosync.core.Owed.rows(debts), days)
        if (got.isEmpty()) return
        if (got.keys.any(ua.monosync.core.Owed::isId)) settings.setDebts { ua.monosync.core.Owed.settled(it, debts, got) }
        db.withTransaction { rows.forEach { r -> got["${r.id}"]?.let { db.transactions().setExtra(r.id, r.extra, it.toJson()) } } }
    }

    suspend fun setExtra(id: Long, f: (ua.monosync.core.Extra) -> ua.monosync.core.Extra) = db.withTransaction {
        db.transactions().byId(id)?.let { t -> db.transactions().setExtra(id, t.extra, f(t.more).toJson()) }
    }

    /** [new] is null for a mark that is removed. */
    suspend fun changeMark(old: String, new: String?) {
        settings.setMarks { m ->
            val kept = new?.let { n -> m[n]?.takeIf { ua.monosync.core.MarkDays.of(it) != null } ?: m[old] ?: ua.monosync.core.MarkSum.PLAIN }
            m - old + (if (new != null && kept != null) mapOf(new to kept) else emptyMap())
        }
        db.withTransaction {
            db.transactions().everything().forEach { t -> if (old in t.more.marks) db.transactions().setExtra(t.id, t.extra, t.more.copy(marks = t.more.marks.mapNotNull { if (it == old) new else it }.distinct()).toJson()) }
        }
    }

    // Cash

    /** Keeps cash balances equal to the sum of their operations. */
    suspend fun keepCash() = kotlinx.coroutines.flow.combine(db.transactions().observeCash(), accounts) { rows, all ->
        all.filter { it.isCash }.map { it to cashSum(it, rows) }
    }.collect { list ->
        list.forEach { (a, sum) -> if (a.balance != sum) db.accounts().setBalance(a.id, sum, System.currentTimeMillis()) }
    }

    private fun cashSum(a: AccountEntity, rows: List<TransactionEntity>) = rows.sumOf {
        CashBox.effect(a.id, a.currency, it.accountId, it.transferAccountId, it.amount, it.currency, it.operationAmount, it.operationCurrency)
    }

    /** Opens the cash account when there is none yet and brings its balance to [target]. */
    suspend fun setCash(currency: Currency, target: Long): String = lock.withLock {
        val id = CashBox.id(currency)
        val old = db.accounts().byId(id)
        if (old == null) {
            val first = db.accounts().all().none { it.isCash }
            db.accounts().upsert(
                AccountEntity(
                    id = id, name = if (first) "Готівка" else "Готівка ${currency.code}", cardKey = id, type = CashBox.TYPE, currency = currency.iso,
                    balance = target, confirmed = true, skin = CashBox.skin(currency), sortOrder = 100 + db.accounts().all().size,
                )
            )
        } else if (old.hidden) db.accounts().upsert(old.copy(hidden = false))
        val acc = db.accounts().byId(id)!!
        val since = db.transactions().cashSince(id)
        val delta = target - cashSum(acc, db.transactions().touching(id))
        if (since == null || delta != 0L) db.transactions().insert(
            TransactionEntity(
                accountId = id, time = System.currentTimeMillis(), amount = delta, currency = currency.iso, kind = Kind.TRANSFER,
                description = if (since == null) "Початковий залишок" else "Уточнення залишку",
                source = Source.MANUAL, syncState = SyncState.SKIPPED, userEdited = true,
            )
        )
        id
    }

    /** Cash boxes that already existed when the operation happened. */
    suspend fun cashBoxes(tx: TransactionEntity): List<AccountEntity> =
        db.accounts().all().filter { it.isCash && !it.hidden && tx.time >= (db.transactions().cashSince(it.id) ?: Long.MAX_VALUE) }

    /** Recent top-ups that look like the user's own cash and were not answered yet. */
    suspend fun cashIns(): List<TransactionEntity> {
        if (db.accounts().all().none { it.isCash && !it.hidden }) return emptyList()
        val from = System.currentTimeMillis() - CashIn.ASK_DAYS * 86_400_000
        return db.transactions().range(from, Long.MAX_VALUE).filter {
            it.kind == Kind.INCOME && !it.deleted && !it.userEdited && !CashBox.isCash(it.accountId) && CashIn.matches(it.mcc, it.description, it.comment)
        }.filter { cashBoxes(it).isNotEmpty() }
    }

    /** The top-up becomes a move from the cash box, the fee an expense of its own. */
    suspend fun fromCash(tx: TransactionEntity, box: AccountEntity, given: Long, fee: Long, photo: String? = null) {
        val same = box.currency == tx.currency
        val paid = if (same) null else CashIn.paid(given, fee) ?: return
        write(
            tx.copy(
                kind = Kind.TRANSFER, transferAccountId = box.id, categoryId = null, userEdited = true, syncState = resync(tx), photo = photo ?: tx.photo,
                operationAmount = paid, operationCurrency = if (same) null else box.currency,
            )
        )
        if (fee > 0) addManual(
            TransactionEntity(
                accountId = box.id, time = tx.time + 1000, amount = -fee, currency = box.currency, kind = Kind.EXPENSE, description = CashIn.feeTitle(tx.description),
                categoryId = pickCategory(CashIn.feeTitle(tx.description), 6011), source = Source.MANUAL,
            )
        )
    }

    private suspend fun feeRow(tx: TransactionEntity): TransactionEntity? =
        db.transactions().range(tx.time - 60_000, tx.time + 62_000).firstOrNull { it.kind == Kind.EXPENSE && !it.deleted && it.amount < 0 && CashBox.isCash(it.accountId) && CashIn.isFee(it.description, it.time, tx.description, tx.time + 1000) }

    suspend fun feeOf(tx: TransactionEntity): Long = feeRow(tx)?.let { -it.amount } ?: 0

    /** Writes the fee of a cash top-up; [old] is the operation as it was, the way its fee can be found. */
    suspend fun setFee(old: TransactionEntity, tx: TransactionEntity, fee: Long) {
        val box = db.accounts().byId(listOfNotNull(tx.transferAccountId, tx.accountId).firstOrNull { CashBox.isCash(it) } ?: return) ?: return
        val title = CashIn.feeTitle(tx.description)
        feeRow(old)?.let { saveTransaction(it.copy(amount = -fee, accountId = box.id, currency = box.currency, description = title, time = tx.time + 1000)) }
            ?: addManual(TransactionEntity(accountId = box.id, time = tx.time + 1000, amount = -fee, currency = box.currency, kind = Kind.EXPENSE, description = title, categoryId = pickCategory(title, 6011), source = Source.MANUAL))
    }

    suspend fun notCash(tx: TransactionEntity) = write(tx.copy(userEdited = true))

    /** Money taken from an ATM moves to the cash account instead of being spent. */
    private suspend fun asCash(tx: TransactionEntity): TransactionEntity {
        if (tx.kind != Kind.EXPENSE || tx.userEdited || !CashBox.isAtm(tx.mcc, tx.description)) return tx
        val box = db.accounts().byId(CashBox.id(Currency.byIso(tx.operationCurrency ?: tx.currency) ?: return tx)) ?: return tx
        if (box.hidden || tx.time < (db.transactions().cashSince(box.id) ?: 0)) return tx
        return tx.copy(kind = Kind.TRANSFER, transferAccountId = box.id, categoryId = null)
    }

    /** A top-up of an own jar or money taken from it is a transfer. */
    private suspend fun asJar(tx: TransactionEntity): TransactionEntity {
        if (tx.kind == Kind.TRANSFER || tx.userEdited) return tx
        val jar = Jars.linked(tx.description, tx.currency, db.accounts().all().filter { it.isJar }.map { Triple(it.id, it.name, it.currency) }) ?: return tx
        return if (jar == tx.accountId) tx else tx.copy(kind = Kind.TRANSFER, transferAccountId = jar, categoryId = null)
    }

    /** Jar moves recorded before the jar was known. */
    suspend fun linkJars() = lock.withLock {
        db.transactions().range(0, Long.MAX_VALUE).filter { "«" in it.description && it.kind != Kind.TRANSFER }.forEach { t ->
            val new = asJar(t)
            if (new != t) write(new.copy(syncState = resync(t)))
        }
    }

    /** A move between a card and cash in another currency needs the sum in both. */
    private suspend fun cashRate(tx: TransactionEntity, old: TransactionEntity?): TransactionEntity {
        if (tx.kind != Kind.TRANSFER || !CashBox.isCash(tx.transferAccountId)) return tx
        val box = db.accounts().byId(tx.transferAccountId!!)?.cur ?: return tx
        if (tx.currency == box.iso) return tx.copy(operationAmount = null, operationCurrency = null)
        if (tx.operationCurrency == box.iso && old != null && old.amount == tx.amount && old.currency == tx.currency) return tx
        return tx.copy(operationAmount = convert(tx.amount, tx.cur, box), operationCurrency = box.iso)
    }

    suspend fun pushToNotion(tx: TransactionEntity) {
        write(tx.copy(syncState = SyncState.PENDING, syncError = null))
    }

    // Accounts

    suspend fun confirmAccount(account: AccountEntity, name: String, currency: Currency, notionAccountId: String?) {
        val updated = account.copy(name = name.trim().ifBlank { account.name }, currency = currency.iso, confirmed = true, notionAccountId = notionAccountId)
        db.accounts().upsert(updated)
        val s = settings.current()
        if (notionActive(s)) db.transactions().releaseForAccount(account.id, s.notionStartAt)
    }

    suspend fun updateAccount(account: AccountEntity) = db.accounts().upsert(account)

    suspend fun reorderAccounts(ids: List<String>) = db.withTransaction {
        ids.forEachIndexed { i, id -> db.accounts().setOrder(id, i + 1) }
    }

    suspend fun mergeAccounts(from: AccountEntity, into: AccountEntity) {
        db.transactions().moveAccount(from.id, into.id)
        db.transactions().moveTransferAccount(from.id, into.id)
        db.accounts().upsert(into.copy(aliases = Tags.join((Tags.of(into.aliases) + from.cardKey + Tags.of(from.aliases)).filter { it != into.cardKey }.distinct())))
        db.accounts().delete(from.id)
    }

    suspend fun deleteAccount(account: AccountEntity) = db.accounts().delete(account.id)

    // Monobank API

    /** Balances as the bank last named them, with the credit limit inside. */
    private val bankSays = java.util.concurrent.ConcurrentHashMap<String, Limits.Point>()

    /** Monobank answers this one once a minute. */
    @Volatile var lastClientInfo = 0L
        private set

    suspend fun syncClientInfo(): List<AccountEntity> {
        val asked = System.currentTimeMillis()
        val info = mono.clientInfo()
        info.accounts.forEach { bankSays[it.id] = Limits.Point(asked, 0, it.balance) }
        lastClientInfo = System.currentTimeMillis()
        settings.setMonoStatus(null, info.name)
        return lock.withLock {
            val known = db.accounts().all().toMutableList()
            val newOnes = mutableListOf<AccountEntity>()
            info.accounts.forEachIndexed { index, a -> upsertApiAccount(a, index, known)?.let(newOnes::add) }
            info.jars.forEachIndexed { index, j -> upsertApiJar(j, 100 + index, known)?.let(newOnes::add) }
            newOnes
        }
    }

    private suspend fun upsertApiJar(j: MonoJar, index: Int, known: MutableList<AccountEntity>): AccountEntity? {
        val title = j.title?.trim().orEmpty().ifBlank { "Банка" }
        val key = CardKeys.jarKey(title)
        if (known.any { it.id == j.id }) {
            db.accounts().updateJarFromMono(j.id, j.balance, j.goal, key, System.currentTimeMillis())
            return null
        }
        val placeholder = known.firstOrNull { !it.fromApi && it.cardKey == key }
        val entity = AccountEntity(
            id = j.id,
            name = placeholder?.name ?: "Банка «$title»",
            cardKey = key,
            type = JAR_TYPE,
            currency = j.currencyCode,
            balance = j.balance,
            goal = j.goal,
            confirmed = placeholder?.confirmed ?: false,
            hidden = placeholder?.hidden ?: false,
            fromApi = true,
            notionAccountId = placeholder?.notionAccountId,
            sortOrder = index,
        )
        db.accounts().upsert(entity)
        known += entity
        if (placeholder != null) {
            known.remove(placeholder)
            db.transactions().moveAccount(placeholder.id, entity.id)
            db.transactions().moveTransferAccount(placeholder.id, entity.id)
            db.accounts().delete(placeholder.id)
            return null
        }
        return entity
    }

    private suspend fun upsertApiAccount(a: MonoAccount, index: Int, known: MutableList<AccountEntity>): AccountEntity? {
        val currency = Currency.byIso(a.currencyCode)
        val key = CardKeys.keyForApi(a.type, currency)
        val own = a.balance - a.creditLimit
        known.firstOrNull { it.id == a.id }?.let { old ->
            if (old.fromApi && old.balance != null && old.creditLimit != a.creditLimit && Limits.fits(a.currencyCode, a.type)) addLimit(old, old.creditLimit, a.creditLimit, System.currentTimeMillis())
            db.accounts().updateFromMono(a.id, own, a.creditLimit, a.maskedPan.firstOrNull(), a.iban, System.currentTimeMillis())
            return null
        }
        val placeholder = known.firstOrNull { !it.fromApi && it.cardKey == key && it.currency == a.currencyCode }
        val typeName = CardKeys.typeTitle(a.type)
        val name = placeholder?.name ?: when {
            currency == Currency.EUR -> "Єврова картка"
            currency == Currency.USD -> "Доларова картка"
            typeName != null -> "$typeName картка"
            else -> "Картка ${a.maskedPan.firstOrNull()?.takeLast(4) ?: ""}".trim()
        }
        val entity = AccountEntity(
            id = a.id,
            name = name,
            cardKey = key,
            type = a.type,
            currency = a.currencyCode,
            maskedPan = a.maskedPan.firstOrNull(),
            iban = a.iban,
            balance = own,
            creditLimit = a.creditLimit,
            confirmed = placeholder?.confirmed ?: false,
            fromApi = true,
            notionAccountId = placeholder?.notionAccountId,
            sortOrder = index,
        )
        db.accounts().upsert(entity)
        known += entity
        if (placeholder != null) {
            known.remove(placeholder)
            db.transactions().moveAccount(placeholder.id, entity.id)
            db.transactions().moveTransferAccount(placeholder.id, entity.id)
            db.accounts().delete(placeholder.id)
            return null
        }
        return entity
    }

    private suspend fun addLimit(account: AccountEntity, from: Long, to: Long, time: Long) {
        db.transactions().insert(
            TransactionEntity(
                monoId = Limits.newId(account.id, from, to, db.transactions().limitRows(account.id).mapNotNull { it.monoId }),
                accountId = account.id, time = time, amount = to - from, currency = account.currency, kind = Kind.TRANSFER,
                description = Limits.title(from, to), comment = Limits.note(from, to), source = Source.API, syncState = SyncState.SKIPPED,
            )
        )
    }

    /** Notifications name a balance of their own kind, so only statement rows count. */
    private suspend fun savedOwn(id: String) = db.transactions().byMonoId(id)?.takeIf { it.source == Source.API }?.balanceAfter

    /** A change the user remembers and the statement does not show. */
    suspend fun noteLimit(account: AccountEntity, from: Long, to: Long) = lock.withLock { addLimit(account, from, to, System.currentTimeMillis()) }

    /** Takes the time of a change from the bank's notification, when one came between the same two operations. */
    private suspend fun timeLimits(account: AccountEntity) {
        val now = System.currentTimeMillis()
        val rows = db.transactions().limitRows(account.id).filter { !it.deleted && !it.userEdited && it.time > now - 45 * day }
        if (rows.isEmpty()) return
        val ops = db.transactions().range(rows.minOf { it.time } - 45 * day, now + 1).filter { !it.isLimit && (it.accountId == account.id || it.transferAccountId == account.id) }.map { it.time }
        val others = db.accounts().all().filter { it.id != account.id && !it.isJar && !it.isCash && it.cardKey.length >= 3 }.map { it.cardKey }
        rows.forEach { r ->
            val before = ops.filter { it < r.time }.maxOrNull() ?: 0L
            val news = db.raw().unread(before, ops.filter { it > r.time + 60_000L }.minOrNull() ?: now).lastOrNull { n ->
                val said = listOfNotNull(n.title, n.text).joinToString("\n")
                Limits.isNews(n.title, n.text) && (said.contains(account.cardKey, true) || others.none { said.contains(it, true) })
            }
            val (from, to) = r.monoId?.let(Limits::sums) ?: return@forEach
            val note = Limits.note(from, to)
            val new = when {
                news != null -> r.copy(time = news.postedAt, comment = note)
                ops.any { it in r.time - 120_000L..r.time + 60_000L } -> r.copy(comment = note + "\n" + Limits.ABOUT)
                else -> r
            }
            if (new != r) write(new)
        }
    }

    /** Finds the limit at each operation and writes down its changes the app has not seen itself. */
    internal suspend fun limitsOf(account: AccountEntity, items: List<MonoStatementItem>): List<Long> {
        if (!account.canHaveLimit) return items.map { account.creditLimit }
        val said = bankSays[account.id]?.takeIf { b -> items.isNotEmpty() && items.last().time * 1000 < b.time - 120_000 }
        val track = Limits.track(items.map { Limits.Point(it.time * 1000, it.amount, it.balance, savedOwn(it.id)) }, account.creditLimit, said)
        track.moves.forEach { m ->
            val known = db.transactions().limitRows(account.id).associate { it.monoId!! to it.time.takeUnless { _ -> it.deleted } }
            if (!Limits.written(account.id, m, known)) addLimit(account, m.from, m.to, m.after + 1000)
        }
        timeLimits(account)
        return track.levels
    }

    /** Network and rate-limit waits stay outside the main lock so pushes are not held up. */
    private suspend fun statement(account: AccountEntity, from: Long, now: Long, onWindow: suspend (done: Int, total: Int) -> Unit): List<MonoStatementItem> {
        val window = 31L * 24 * 3600 * 1000 - 3600_000
        val total = ((now - from + window - 1) / window).toInt().coerceAtLeast(1)
        return fetchLock.withLock {
            val list = mutableListOf<MonoStatementItem>()
            var end = now
            var done = 0
            while (end > from) {
                val start = maxOf(from, end - window)
                onWindow(done, total)
                var to = end / 1000
                for (page in 0 until 3) {
                    val wait = lastStatementCall + 61_000 - System.currentTimeMillis()
                    if (wait > 0) delay(wait)
                    lastStatementCall = System.currentTimeMillis()
                    val chunk = mono.statement(account.id, start / 1000, to)
                    list += chunk
                    if (chunk.size < 500) break
                    to = chunk.minOf { it.time } - 1
                }
                end = start
                done++
            }
            list
        }
    }

    /**
     * Pulls one account's statement and lines it up with what notifications already recorded.
     * With [limits] the whole last month is searched for cuts of the credit limit, though only operations since [sinceMillis] are taken.
     */
    suspend fun syncStatement(account: AccountEntity, sinceMillis: Long, limits: Boolean = false, onWindow: suspend (done: Int, total: Int) -> Unit = { _, _ -> }): Int {
        val now = System.currentTimeMillis()
        val from = maxOf(sinceMillis, now - MAX_HISTORY_DAYS * 24 * 3600_000L)
        val items = statement(account, if (limits) minOf(from, now - 30 * 24 * 3600_000L) else from, now, onWindow)
        return lock.withLock {
            val fresh = db.accounts().byId(account.id) ?: return@withLock 0
            val s = settings.current()
            var created = 0
            // The bank answers newest first, also within one second.
            val rows = items.distinctBy { it.id }.asReversed().sortedBy { it.time }
            val levels = limitsOf(fresh, rows)
            rows.forEachIndexed { i, item -> if (item.time * 1000 >= from && applyStatementItem(fresh, item, levels[i], s)) created++ }
            db.accounts().setLastStatementAt(account.id, now)
            tidy(now)
            created
        }
    }

    internal suspend fun tidy(now: Long) {
        runCatching { repairFees(now - 35 * day, now) }
        runCatching { splitWrongTransfers(now - 35 * day, now) }
        runCatching { reconcileNotifications(now - 35 * day, now) }
        runCatching { dropPhantomMoves(now - 35 * day, now) }
        runCatching { mergeRecentTransfers(now - 35 * day, now) }
    }

    private fun alike(a: String, b: String?): Boolean {
        val x = a.lowercase().filter(Char::isLetterOrDigit); val y = b.orEmpty().lowercase().filter(Char::isLetterOrDigit)
        return x.isEmpty() || y.isEmpty() || x in y || y in x
    }

    private class Move(val out: TransactionEntity, val inc: TransactionEntity)

    /**
     * A transfer recorded from the pushes, looked for from one of its sides. A push names the card on the other side for sure
     * and only shows its own balance, so the card it came for may be a guess, and a guess gives way here.
     */
    private suspend fun findMove(incoming: Boolean, mine: Set<String>, other: AccountEntity, time: Long, window: Long, same: suspend (TransactionEntity) -> Boolean): Move? {
        val cards = db.accounts().all().filter(::isMono).mapTo(HashSet()) { it.id }
        return db.transactions().range(time - window, time + window + 1)
            .filter { it.kind == Kind.TRANSFER && it.source == Source.NOTIFICATION && !it.userEdited && it.accountId in cards && it.transferAccountId in cards }
            .mapNotNull { t -> hidden(t)?.let { Move(t, it) } }
            .filter { m ->
                val stated = m.out.monoId != null || m.inc.monoId != null
                val fromSure = m.inc.rawText != null || stated
                val toSure = m.out.rawText != null || stated
                val (self, there) = if (incoming) m.inc.accountId to m.out.accountId else m.out.accountId to m.inc.accountId
                val (selfSure, thereSure) = if (incoming) toSure to fromSure else fromSure to toSure
                (self in mine || !selfSure) && (there == other.id || !thereSure) && same(if (incoming) m.inc else m.out)
            }
            .minWithOrNull(compareBy({ m -> (if (incoming) m.out.accountId else m.inc.accountId) != other.id }, { m -> (if (incoming) m.inc.accountId else m.out.accountId) !in mine }, { m -> abs(m.out.time - time) }))
    }

    /** A push read as one of a wrong card has left its balance there. */
    private suspend fun returnBalance(was: TransactionEntity, right: AccountEntity) {
        val left = was.balanceAfter?.takeIf { was.rawText != null && was.accountId != right.id } ?: return
        val wrong = db.accounts().byId(was.accountId) ?: return
        if (wrong.balance == left) db.transactions().withDeleted(wrong.id, was.time - 30 * day, was.time).filter { it.balanceAfter != null }.maxByOrNull { it.time }
            ?.let { db.accounts().setBalance(wrong.id, it.balanceAfter!!, it.time) }
        db.accounts().setBalanceIfNewer(right.id, left, was.time)
    }

    private suspend fun setMove(m: Move, incoming: Boolean, mine: AccountEntity?, other: AccountEntity): Pair<TransactionEntity, TransactionEntity> {
        val all = db.accounts().all().associateBy { it.id }
        val from = (if (incoming) other else mine) ?: all.getValue(m.out.accountId)
        val to = (if (incoming) mine else other) ?: all.getValue(m.inc.accountId)
        if (from.id == m.out.accountId && to.id == m.inc.accountId) return m.out to m.inc
        val out = m.out.copy(accountId = from.id, transferAccountId = to.id, description = if (m.out.genericDescription) titleOf(to, false) else m.out.description, syncState = resync(m.out))
        val inc = m.inc.copy(accountId = to.id, description = if (m.inc.genericDescription) titleOf(from, true) else m.inc.description)
        write(out); write(inc)
        returnBalance(m.out, from); returnBalance(m.inc, to)
        return out to inc
    }

    /** Such rows are found by both of their cards. */
    private suspend fun partOfMove(c: TransactionEntity): Boolean =
        c.source == Source.NOTIFICATION && !c.userEdited && c.genericDescription && Moves.phrase(c.description, c.amount > 0) != null &&
            (c.deleted || (c.kind == Kind.TRANSFER && db.accounts().byId(c.transferAccountId.orEmpty())?.let(::isMono) == true && hidden(c) != null))

    /** The receiving side of a transfer. */
    private suspend fun hidden(t: TransactionEntity): TransactionEntity? {
        val to = t.transferAccountId ?: return null
        return db.transactions().withDeleted(to, t.time - 5 * 60_000L, t.time + 5 * 60_000L)
            .filter { it.deleted && it.amount > 0 && amountsClose(it, t) }.minByOrNull { abs(it.time - t.time) }
    }

    internal suspend fun applyStatementItem(account: AccountEntity, item: MonoStatementItem, limit: Long, s: AppSettings): Boolean {
        val time = item.time * 1000
        val balanceOwn = item.balance?.let { it - limit }
        val opCurrency = item.currencyCode?.takeIf { it != account.currency }
        val existing = db.transactions().byMonoId(item.id)?.let { setRight(it, item) }
        val (apiDescription, fee) = Fees.name(item.description, item.counterName, item.amount)
        if (existing != null) {
            if (!existing.userEdited) {
                val own = Moves.phrase(item.description, item.amount > 0) != null
                val rename = apiDescription != null && existing.kind != Kind.TRANSFER && !alike(existing.description, apiDescription) && (own || Moves.phrase(existing.description, item.amount > 0) != null || Moves.phrase(existing.description, item.amount < 0) != null) ||
                    apiDescription != null && existing.kind != Kind.TRANSFER && (existing.genericDescription || (fee != null && existing.description == item.description.trim()))
                val upd = existing.copy(
                    description = if (rename) apiDescription!! else existing.description,
                    genericDescription = existing.genericDescription && !rename,
                    comment = if (fee != null) Fees.comment(existing.comment, fee) else existing.comment,
                    mcc = item.mcc ?: existing.mcc,
                    balanceAfter = balanceOwn ?: existing.balanceAfter,
                    amount = if (existing.kind == Kind.TRANSFER && (existing.amount > 0) != (item.amount > 0)) existing.amount else item.amount,
                )
                val new = asJar(upd)
                if (new != existing) write(if (rename || new.amount != existing.amount || new.kind != existing.kind) new.copy(syncState = resync(existing)) else new)
            }
            return false
        }

        val said = Moves.phrase(item.description, item.amount > 0)
        val ownTitle = said != null
        // Several operations of one sum: the one with the same words comes first.
        fun rank(c: TransactionEntity): Int = when {
            c.description.equals(apiDescription, true) -> 0
            ownTitle && (c.kind == Kind.TRANSFER || c.deleted) -> 1
            c.genericDescription -> 2
            else -> 3
        }
        val candidates = unclaimed(account.id, time - 15 * 60_000L, time + 15 * 60_000L)
            .filter { c -> sameOperation(c, item.amount, item.operationAmount) }
            .filter { c -> !partOfMove(c) && (!ownTitle || rank(c) < 3 || movesMoney(c) || alike(c.description, apiDescription)) }
            .sortedWith(compareBy({ rank(it) }, { it.deleted }, { abs(it.time - time) }))
        // A notification recorded on the wrong card (it named none, or a card of another currency).
        val elsewhere = if (candidates.isEmpty()) {
            val all = db.accounts().all()
            val jar = Jars.linked(item.description, account.currency, all.filter { it.isJar }.map { Triple(it.id, it.name, it.currency) })
            val others = all.filterNot(::isMono).mapTo(HashSet()) { it.id }
            db.transactions().fromNotificationsBetween(time - 15 * 60_000L, time + 15 * 60_000L)
                .filter { c -> c.accountId != account.id && c.accountId !in others && !c.userEdited && (c.kind != Kind.TRANSFER || (jar != null && c.transferAccountId == jar)) && sameOperation(c, item.amount, item.operationAmount) && (c.kind == Kind.TRANSFER || rank(c) < 3 || alike(c.description, apiDescription)) }
                .minWithOrNull(compareBy({ rank(it) }, { abs(it.time - time) }))
        } else null
        val move = if (said == null) null else db.accounts().all().filter { isMono(it) && it.id != account.id && sameCard(said, it) }.firstNotNullOfOrNull { other ->
            findMove(item.amount > 0, setOf(account.id), other, time, 15 * 60_000L) { it.monoId == null && it.currency == account.currency && sameOperation(it, item.amount, item.operationAmount) }
                ?.let { m ->
                    val (out, inc) = setMove(m, item.amount > 0, account, other)
                    // The bank knows the exact sum of the other side too.
                    val op = item.operationAmount?.let { abs(it) }?.takeIf { out.currency != inc.currency && item.currencyCode == other.currency }
                    if (item.amount > 0) { if (op != null && out.monoId == null) write(out.copy(amount = -op, operationAmount = -item.amount, syncState = resync(out))); inc }
                    else { if (op != null && inc.monoId == null) write(inc.copy(amount = op, operationAmount = -item.amount)); out }
                }
        }
        val late = latePush(account.id, time, item.amount, item.operationAmount, balanceOwn)?.takeIf { !partOfMove(it) && (rank(it) < 3 || alike(it.description, apiDescription)) }
        val match = move ?: candidates.firstOrNull() ?: late ?: elsewhere

        if (match == null) {
            // The other side of a transfer we already recorded on another account (card -> jar and back).
            val mirrored = db.transactions().transfersTouching(account.id, time - 15 * 60_000L, time + 15 * 60_000L)
                .filter { t -> (t.amount > 0) != (item.amount > 0) && (db.accounts().byId(t.accountId)?.let { it.isJar || it.isCash || if (said != null) sameCard(said, it) else !isMono(it) || item.description.contains("переказ", true) } ?: true) && abs(abs(t.amount) - abs(item.amount)) <= maxOf(2L, abs(item.amount) / 100) }
            // Each such transfer has one other side: when the statement has given it already, this is another operation.
            val sides = if (mirrored.isEmpty()) 0 else db.transactions().withDeleted(account.id, time - 15 * 60_000L, time + 15 * 60_000L)
                .count { d -> d.deleted && d.monoId != null && (d.amount > 0) == (item.amount > 0) && abs(abs(d.amount) - abs(item.amount)) <= maxOf(2L, abs(item.amount) / 100) }
            if (mirrored.size > sides) {
                // Kept hidden, so that the next one of the same sum is not taken for this side again.
                val t = mirrored.first()
                if (db.accounts().byId(t.accountId)?.isCash != true) db.transactions().insert(TransactionEntity(
                    monoId = item.id, accountId = account.id, time = time, amount = item.amount, currency = account.currency, description = apiDescription ?: item.description, mcc = item.mcc,
                    kind = if (item.amount > 0) Kind.INCOME else Kind.EXPENSE, balanceAfter = balanceOwn, source = Source.API, syncState = SyncState.SKIPPED, deleted = true,
                ))
                return false
            }
        }

        if (match != null) {
            val takeDescription = match.genericDescription && apiDescription != null && !match.userEdited
            val newDesc = if (takeDescription) apiDescription!! else match.description
            val category = match.categoryId
                ?: if (match.kind == Kind.EXPENSE) pickCategory(newDesc, item.mcc) else null
            val newAmount = if (match.kind == Kind.TRANSFER && (match.amount > 0) != (item.amount > 0)) match.amount else item.amount
            val moved = match.accountId != account.id
            val newOp = if (opCurrency != null || moved) item.operationAmount.takeIf { opCurrency != null } else match.operationAmount
            val moneyChanged = newAmount != match.amount || newOp != match.operationAmount ||
                match.accountId != account.id || match.currency != account.currency
            write(asCash(
                match.copy(
                    accountId = account.id,
                    currency = account.currency,
                    monoId = item.id,
                    mcc = item.mcc,
                    amount = newAmount,
                    operationAmount = newOp,
                    operationCurrency = if (moved) opCurrency else opCurrency ?: match.operationCurrency,
                    description = newDesc,
                    comment = if (fee != null) Fees.comment(match.comment, fee) else match.comment,
                    genericDescription = if (takeDescription) false else match.genericDescription,
                    balanceAfter = balanceOwn ?: match.balanceAfter,
                    categoryId = category,
                    syncState = if (takeDescription || moneyChanged || category != match.categoryId) resync(match) else match.syncState,
                )
            ))
            return false
        }

        val description = apiDescription ?: if (item.amount > 0) "Поповнення" else "Списання"
        val kind = if (item.amount > 0) Kind.INCOME else Kind.EXPENSE
        val tx = asJar(asCash(TransactionEntity(
            monoId = item.id,
            accountId = account.id,
            time = time,
            amount = item.amount,
            currency = account.currency,
            operationAmount = if (opCurrency != null) item.operationAmount else null,
            operationCurrency = opCurrency,
            description = description,
            mcc = item.mcc,
            categoryId = if (kind == Kind.EXPENSE) pickCategory(description, item.mcc) else null,
            kind = kind,
            balanceAfter = balanceOwn,
            comment = Fees.comment(item.comment, fee),
            source = Source.API,
            syncState = initialSyncState(account, time, s),
        )))
        val id = db.transactions().insert(tx)
        if (id > 0) mergeOwnTransfer(tx.copy(id = id))
        return id > 0
    }

    // Enable Banking (European banks over PSD2)

    data class EbConnectResult(val newAccounts: List<AccountEntity>)

    suspend fun ebConnect(code: String): EbConnectResult {
        val s = settings.current()
        ebAppId = s.eb.appId
        val session = eb.createSession(code)
        secrets.ebSession.value?.let { old -> if (old != session.id) eb.deleteSession(old) }
        secrets.setEbSession(session.id)
        settings.updateEb { it.copy(validUntil = session.validUntil, lastError = null, pendingState = null) }
        val known = db.accounts().all().associateBy { it.id }
        val fresh = mutableListOf<AccountEntity>()
        session.accounts.forEachIndexed { i, a ->
            val id = "eb:" + a.uid
            val currency = Currency.byCode(a.currency) ?: Currency.EUR
            val existing = known[id]
            if (existing == null) {
                val tail = a.iban?.takeLast(4)
                val entity = AccountEntity(
                    id = id,
                    name = a.name?.takeIf { it.isNotBlank() } ?: listOfNotNull(s.eb.aspspName.ifBlank { null }, tail?.let { "••$it" }).joinToString(" "),
                    cardKey = id,
                    currency = currency.iso,
                    maskedPan = tail,
                    iban = a.iban,
                    fromApi = true,
                    sortOrder = 200 + i,
                )
                db.accounts().upsert(entity)
                fresh += entity
            }
        }
        return EbConnectResult(fresh)
    }

    /** Pulls balances and booked transactions of every linked European account. */
    suspend fun ebSync(full: Boolean = false): Int {
        val s = settings.current()
        ebAppId = s.eb.appId
        if (secrets.ebSession.value == null) return 0
        if (s.eb.validUntil in 1 until System.currentTimeMillis()) {
            settings.updateEb { it.copy(lastError = "Доступ до банку закінчився, увійди ще раз через BankID") }
            return 0
        }
        val zone = ZoneId.systemDefault()
        var created = 0
        val accounts = db.accounts().all().filter { it.id.startsWith("eb:") && !it.hidden }
        for (acc in accounts) {
            val uid = acc.id.removePrefix("eb:")
            val startedAt = System.currentTimeMillis()
            val balance = eb.balance(uid)
            val since = if (full || acc.lastStatementAt == 0L) startedAt - s.historyDays * day
            else acc.lastStatementAt - 5 * day
            val dateFrom = Instant.ofEpochMilli(since).atZone(zone).toLocalDate().toString()
            val txs = eb.transactions(uid, dateFrom)
            created += lock.withLock { applyEb(acc.id, uid, balance?.amountMinor, txs, startedAt, s, zone) }
        }
        settings.updateEb { it.copy(lastSync = System.currentTimeMillis(), lastError = null) }
        return created
    }

    private suspend fun applyEb(
        accountId: String,
        uid: String,
        balance: Long?,
        txs: List<EbTransaction>,
        fetchedAt: Long,
        s: AppSettings,
        zone: ZoneId,
    ): Int {
        val acc = db.accounts().byId(accountId) ?: return 0
        if (balance != null) db.accounts().setBalance(acc.id, balance, fetchedAt)
        var created = 0
        val seen = HashMap<String, Int>()
        for (t in txs) {
            if (!t.booked) continue
            val date = t.date?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() } ?: continue
            val time = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            val description = (t.counterparty ?: t.remittance ?: if (t.credit) "Надходження" else "Списання").take(120)
            // Without a bank reference identical same-day operations share a hash, so number the repeats.
            val ref = t.id ?: sha("$uid|${t.date}|${t.amountMinor}|${t.credit}|$description").let { h ->
                val n = seen.getOrDefault(h, 0)
                seen[h] = n + 1
                if (n == 0) h else "$h#$n"
            }
            val extId = "${acc.id}:$ref"
            if (db.transactions().byMonoId(extId) != null) continue
            val foreign = t.currency?.let { Currency.byCode(it) }?.takeIf { it != acc.cur }
            val amountAbs = if (foreign != null) convert(t.amountMinor, foreign, acc.cur) else t.amountMinor
            val kind = if (t.credit) Kind.INCOME else Kind.EXPENSE
            val id = db.transactions().insert(asCash(
                TransactionEntity(
                    monoId = extId,
                    accountId = acc.id,
                    time = time,
                    amount = if (t.credit) amountAbs else -amountAbs,
                    currency = acc.currency,
                    operationAmount = foreign?.let { if (t.credit) t.amountMinor else -t.amountMinor },
                    operationCurrency = foreign?.iso,
                    description = description,
                    mcc = t.mcc,
                    categoryId = if (kind == Kind.EXPENSE) pickCategory(description, t.mcc) else null,
                    kind = kind,
                    balanceAfter = t.balanceAfterMinor,
                    comment = t.remittance?.takeIf { it != description },
                    source = Source.API,
                    syncState = initialSyncState(acc, time, s),
                )
            ))
            if (id > 0) {
                created++
                db.transactions().byId(id)?.let { mergeOwnTransfer(it) }
            }
        }
        db.accounts().setLastStatementAt(acc.id, fetchedAt)
        return created
    }

    suspend fun ebDisconnect() {
        settings.current().eb.appId.let { ebAppId = it }
        secrets.ebSession.value?.let { eb.deleteSession(it) }
        secrets.setEbSession(null)
        settings.updateEb { it.copy(validUntil = 0, lastSync = 0, lastError = null) }
    }

    // Subscriptions

    private val day = 24 * 3600_000L
    private val suffixRx = Regex(" (\\d+|#\\d+)$")

    /** Looks for regular charges in the last year and keeps the subscriptions table in step. */
    /**
     * Notification rows kept in the card currency without a real conversion (a hryvnia amount written as
     * euros): move them to the card the push really meant, or convert once rates are known.
     */
    suspend fun repairCurrencies() = lock.withLock {
        val accounts = db.accounts().all()
        val byId = accounts.associateBy { it.id }
        val s = settings.current()
        db.transactions().fromNotificationsSince(System.currentTimeMillis() - 420 * day)
            .filter { !it.userEdited && it.kind != Kind.TRANSFER && it.monoId == null }
            .forEach { tx ->
                val acc = byId[tx.accountId] ?: return@forEach
                val p = NotificationParser.parse(null, tx.rawText) ?: return@forEach
                val pc = p.currency ?: return@forEach
                if (pc == acc.cur || abs(tx.amount) != p.amountMinor) return@forEach
                if (tx.operationCurrency != null && tx.operationAmount?.let { abs(it) } != abs(tx.amount)) return@forEach
                val sign = if (tx.amount < 0) -1 else 1
                val guessed = p.cardKey == null || p.cardKey != acc.cardKey
                val target = if (!guessed) null else
                    accounts.filter { !it.isJar && !it.isCash && !it.hidden && it.cur == pc }.let { l ->
                        l.firstOrNull { p.cardKey != null && it.cardKey == p.cardKey }
                            ?: l.firstOrNull { it.id == s.primaryAccountId }
                            ?: l.firstOrNull { it.confirmed }
                    }
                val fixed = if (target != null) {
                    tx.copy(accountId = target.id, currency = target.currency, operationAmount = null, operationCurrency = null)
                } else {
                    val conv = convertOrNull(p.amountMinor, pc, acc.cur) ?: return@forEach
                    tx.copy(amount = sign * conv, operationAmount = sign * p.amountMinor, operationCurrency = pc.iso)
                }
                write(fixed.copy(syncState = resync(tx)))
            }
    }

    suspend fun refreshSubscriptions(): Unit = subsLock.withLock {
        runCatching { repairCurrencies() }
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        db.transactions().fromNotificationsSince(now - 420 * day)
            .filter { !it.userEdited && NotificationParser.isDeclined(it.rawText) }
            .forEach { deleteTransaction(it) }
        mergeDuplicateSubscriptions()
        val cats = db.categories().all().associateBy { it.id }
        val charges = db.transactions().expensesSince(now - 420 * day)
            .filter { !it.genericDescription }
            .map { tx ->
                val cat = tx.categoryId?.let { cats[it] }
                Charge(
                    name = tx.description,
                    time = tx.time,
                    amountMinor = -tx.amount,
                    currencyIso = tx.currency,
                    accountId = tx.accountId,
                    subscriptionHint = cat?.groupKey == "digital" ||
                        cat?.name?.lowercase()?.contains("підпис") == true ||
                        Mcc.group(tx.mcc)?.key == "digital",
                )
            }
        val stored = db.subscriptions().all()
        val taken = stored.map { it.key }.toMutableSet()
        val free = stored.toMutableList()
        fun base(k: String) = SubscriptionDetector.root(SubscriptionDetector.key(k.replace(suffixRx, "")))
        fun gap(a: Long, b: Long) = abs(a - b).toDouble() / maxOf(abs(a), abs(b), 1L)
        val found = SubscriptionDetector.detect(charges, now, zone)
        // same merchant and currency with the nearest price; the bare key can move between a merchant's series
        val pairs = mutableMapOf<Int, SubscriptionEntity>()
        found.forEachIndexed { i, d ->
            val b = base(d.key)
            val e = free.filter { it.currency == d.currencyIso && base(it.key) == b }
                .minWithOrNull(compareBy<SubscriptionEntity>({ gap(it.amount, d.amountMinor) }, { if (it.key == d.key) 0 else 1 }))
                ?: free.firstOrNull { it.key == d.key }
            if (e != null) { pairs[i] = e; free.remove(e) }
        }
        // Found automatically but no longer backed by charges (they were declined payments or got removed).
        free.filter { !it.manual && !it.userEdited }.forEach { e ->
            val backed = charges.any { base(it.name) == base(e.key) && it.time >= e.lastCharge - day }
            if (!backed || now - e.lastCharge > Period.byName(e.period).days * 3 * day / 2) db.subscriptions().delete(e.id)
        }
        found.forEachIndexed { i, d ->
            val e = pairs[i]
            if (e == null) {
                var key = d.key
                if (key in taken) key = "${d.key} ${d.amountMinor / 100}"
                var n = 2
                while (key in taken) key = "${d.key} #${n++}"
                taken += key
                db.subscriptions().insert(
                    SubscriptionEntity(
                        key = key, name = d.name, amount = d.amountMinor, currency = d.currencyIso,
                        accountId = d.accountId, period = d.period.name, lastCharge = d.lastCharge, nextCharge = d.nextCharge,
                        retryDays = d.retryDays,
                    )
                )
            } else if (d.lastCharge > e.lastCharge || (!e.userEdited && e.nextCharge != d.nextCharge) || d.retryDays != e.retryDays) {
                if (!e.dismissed && d.lastCharge > e.lastCharge && d.currencyIso == e.currency && d.amountMinor > e.amount + maxOf(e.amount / 100, 1)) {
                    val cur = Currency.byIso(e.currency)
                    val pct = (d.amountMinor - e.amount) * 100 / maxOf(e.amount, 1)
                    notify(
                        "price:${e.id}:${d.amountMinor}", InboxKind.PRICE, "${e.name} подорожчала",
                        "Було ${Money.format(e.amount, cur)}, тепер ${Money.format(d.amountMinor, cur)} (+$pct%).", "subscriptions",
                    )
                }
                val period = if (e.userEdited) Period.byName(e.period) else d.period
                db.subscriptions().update(
                    e.copy(
                        name = if (e.userEdited) e.name else d.name,
                        amount = if (e.userEdited) e.amount else d.amountMinor,
                        period = period.name,
                        lastCharge = maxOf(e.lastCharge, d.lastCharge),
                        retryDays = if (d.retryDays > 0) d.retryDays else e.retryDays,
                        nextCharge = if (period == d.period && d.lastCharge >= e.lastCharge) d.nextCharge
                        else rollForward(period.next(maxOf(e.lastCharge, d.lastCharge), zone), period, now),
                    )
                )
            }
        }
        val fmt = DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("uk-UA"))
        db.subscriptions().all().filter {
            !it.dismissed && it.nextCharge in (now - (5 + it.retryDays) * day)..(now - day) && it.lastCharge < it.nextCharge - 3 * day
        }.forEach {
            val date = fmt.format(Instant.ofEpochMilli(it.nextCharge).atZone(zone))
            notify(
                "missed:${it.id}:${it.nextCharge}", InboxKind.MISSED, "${it.name} не списалась вчасно",
                "Списання очікувалось $date. Якщо платіж не пройшов, перевір баланс картки." + retryHint(it), "subscriptions",
            )
        }
        db.inbox().deleteOlder(now - 120 * day)
        // A missed charge waits for its usual retry before the date moves on.
        db.subscriptions().all().filter {
            !it.dismissed && it.nextCharge < now - (5 + it.retryDays) * day &&
                (it.userEdited || now - it.lastCharge < Period.byName(it.period).days * 3 * day / 2)
        }.forEach {
            db.subscriptions().update(it.copy(nextCharge = rollForward(it.nextCharge, Period.byName(it.period), now)))
        }
    }

    /** One service found twice (a retried charge with another description): keeps one, drops the rest. */
    private suspend fun mergeDuplicateSubscriptions() {
        fun near(a: Long, b: Long) = abs(a - b) <= maxOf(maxOf(a, b) / 10, 200)
        val active = db.subscriptions().all().filter { !it.dismissed }
        val groups = active.groupBy { SubscriptionDetector.root(SubscriptionDetector.key(it.key.replace(suffixRx, ""))) to it.currency }
        for ((_, list) in groups) {
            val left = list.sortedWith(compareBy<SubscriptionEntity>({ !it.userEdited }, { !it.manual }, { it.id })).toMutableList()
            while (left.size > 1) {
                val keep = left.removeAt(0)
                val dupes = left.filter { near(it.amount, keep.amount) && Period.byName(it.period) == Period.byName(keep.period) }
                if (dupes.isEmpty()) continue
                val newest = (dupes + keep).maxBy { it.lastCharge }
                db.subscriptions().update(
                    keep.copy(
                        lastCharge = newest.lastCharge,
                        nextCharge = if (keep.userEdited) keep.nextCharge else newest.nextCharge,
                        retryDays = maxOf(keep.retryDays, dupes.maxOf { it.retryDays }),
                    )
                )
                dupes.forEach { db.subscriptions().delete(it.id); left.remove(it) }
            }
        }
    }

    private fun rollForward(from: Long, period: Period, now: Long): Long {
        var next = from
        while (next < now - 5 * day) next = period.next(next, ZoneId.systemDefault())
        return next
    }

    suspend fun markAsSubscription(tx: TransactionEntity) {
        val key = SubscriptionDetector.key(tx.description)
        val existing = db.subscriptions().all().firstOrNull { it.key == key }
        val next = rollForward(Period.MONTHLY.next(tx.time, ZoneId.systemDefault()), Period.MONTHLY, System.currentTimeMillis())
        if (existing != null) {
            db.subscriptions().update(existing.copy(dismissed = false, userEdited = existing.userEdited || existing.dismissed, lastCharge = maxOf(existing.lastCharge, tx.time)))
        } else {
            db.subscriptions().insert(
                SubscriptionEntity(
                    key = key, name = tx.description, amount = abs(tx.amount), currency = tx.currency, accountId = tx.accountId,
                    period = Period.MONTHLY.name, lastCharge = tx.time, nextCharge = next, manual = true, userEdited = true,
                )
            )
        }
    }

    // Credits and purchases in parts

    val loans = db.loans().observe().map { l -> l.mapNotNull(::loanOf) }

    private fun loanOf(e: LoanEntity): Loan? = runCatching { Json.decodeFromString<Loan>(e.data) }.getOrNull()

    suspend fun allLoans(): List<Loan> = db.loans().all().mapNotNull(::loanOf)

    suspend fun loanOf(s: SubscriptionEntity): Loan {
        val key = SubscriptionDetector.key(s.name)
        val ops = loanOps(db.transactions().range(0, Long.MAX_VALUE))
        // The stored key has the sum after it when one merchant has several subscriptions.
        val keys = ops.mapTo(HashSet()) { it.key }.filterTo(HashSet()) { it == key || it == s.key || s.key.startsWith("$it ") && it.isNotEmpty() }
        return ua.monosync.core.Loans.ofSub(s.name, keys.ifEmpty { hashSetOf(key) }, s.amount, s.currency, Instant.ofEpochMilli(s.nextCharge).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay(), ops)
    }

    suspend fun saveLoan(l: Loan) {
        db.loans().upsert(LoanEntity(l.id, Json.encodeToString(Loan.serializer(), l)))
        // A credit is not a subscription.
        if (l.match.isNotEmpty()) db.subscriptions().all().filter { !it.dismissed && SubscriptionDetector.key(it.name) in l.match }.forEach { db.subscriptions().update(it.copy(dismissed = true)) }
    }

    fun loanOps(rows: List<TransactionEntity>): List<LoanOp> = ZoneId.systemDefault().let { z ->
        rows.filter { it.kind == Kind.EXPENSE && it.amount < 0 }.map { LoanOp(Instant.ofEpochMilli(it.time).atZone(z).toLocalDate().toEpochDay(), it.description, -it.amount, it.currency) }
    }

    suspend fun loanStates(): List<LoanState> = allLoans().let { l -> if (l.none { !it.gone }) emptyList() else Loans.all(l, loanOps(db.transactions().range(0, Long.MAX_VALUE)), LocalDate.now()) }

    /** Tells about payments that are close; each date once. */
    suspend fun remindLoans() {
        val s = settings.current()
        if (!s.subRemindersOn) return
        loanStates().forEach { l ->
            val next = l.next ?: return@forEach
            val days = ChronoUnit.DAYS.between(LocalDate.now(), next).toInt()
            val step = if (days in -3..-1) 0 else Remind.step(s.subRemindDays, days) ?: return@forEach
            val time = if (days < 0) "Дата вже минула" else if (days == 0) "Сьогодні" else if (days == 1) "Завтра" else "Через ${Plural.days(days)}"
            notify("loan:${l.loan.id}:$next:${days < 0}" + if (days < 0 || step == s.subRemindDays.max()) "" else ":$step", InboxKind.DUE, "Платіж: ${l.loan.name}", "$time · ${Money.format(l.nextSum, l.cur)}", "loans")
        }
    }

    /** Subscriptions whose reminder is due now; marks them as reminded. */
    suspend fun dueReminders(): List<Pair<SubscriptionEntity, Int>> = subsLock.withLock {
        val s = settings.current()
        if (!s.subRemindersOn) return emptyList()
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        return db.subscriptions().all()
            .filter { !it.dismissed && it.remind }
            .mapNotNull { sub ->
                val dueDay = Instant.ofEpochMilli(sub.nextCharge).atZone(zone).toLocalDate()
                val daysLeft = ChronoUnit.DAYS.between(today, dueDay).toInt()
                val step = Remind.step(s.subRemindDays, daysLeft) ?: return@mapNotNull null
                if (sub.nextCharge < now - day || !Remind.isNew(sub.notifiedFor, sub.nextCharge, step)) return@mapNotNull null
                db.subscriptions().update(sub.copy(notifiedFor = Remind.mark(sub.nextCharge, step)))
                val cur = Currency.byIso(sub.currency)
                notify(
                    "due:${sub.id}:${sub.nextCharge}:$step", InboxKind.DUE, "Скоро списання: ${sub.name}",
                    (if (daysLeft == 0) "Сьогодні" else if (daysLeft == 1) "Завтра" else "Через ${Plural.days(daysLeft)}") +
                        " · ${Money.format(sub.amount, cur)}",
                    "subscriptions", push = false,
                )
                sub to daysLeft
            }
    }

    private fun sha(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    suspend fun convertOrNull(minor: Long, from: Currency, to: Currency): Long? {
        if (from == to) return minor
        val rates = runCatching { loadRates() }.getOrNull() ?: return null
        fun uahPer(c: Currency): Double? {
            if (c == Currency.UAH) return 1.0
            val r = rates.items.firstOrNull { it.a == c.iso && it.b == Currency.UAH.iso } ?: return null
            return r.cross ?: r.sell?.let { s -> r.buy?.let { b -> (s + b) / 2 } ?: s } ?: r.buy
        }
        val f = uahPer(from) ?: return null
        val t = uahPer(to) ?: return null
        return Math.round(minor * f / t)
    }

    suspend fun convert(minor: Long, from: Currency, to: Currency): Long {
        if (from == to) return minor
        val rates = loadRates()
        fun uahPer(c: Currency): Double? {
            if (c == Currency.UAH) return 1.0
            val r = rates.items.firstOrNull { it.a == c.iso && it.b == Currency.UAH.iso } ?: return null
            return r.cross ?: r.sell?.let { s -> r.buy?.let { b -> (s + b) / 2 } ?: s } ?: r.buy
        }
        val f = uahPer(from) ?: return minor
        val t = uahPer(to) ?: return minor
        return Math.round(minor * f / t)
    }

    private val _rateBook = kotlinx.coroutines.flow.MutableStateFlow(ua.monosync.core.RateBook())
    private val rateKeeper = ua.monosync.core.RateKeeper(java.io.File(context.filesDir, "rates.json"), { url ->
        ua.monosync.data.remote.Http.client.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { r -> check(r.isSuccessful) { "HTTP ${r.code}" }; r.body!!.string() }
    }) { _rateBook.value = it }.also { _rateBook.value = it.book }
    val rateBook: kotlinx.coroutines.flow.StateFlow<ua.monosync.core.RateBook> = _rateBook
    suspend fun refreshRates(bank: Boolean, asked: Boolean = false) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { rateKeeper.refresh(bank, asked) }
    suspend fun pickRates(a: String, b: String, from: ua.monosync.core.RateFrom?) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { rateKeeper.pick(a, b, from) }

    suspend fun bankRates() = loadRates().items

    private suspend fun loadRates(): Rates {
        val cached = settings.rates()
        if (cached != null && System.currentTimeMillis() - cached.at < 6 * 3600_000L) return cached
        return try {
            val fresh = mono.rates().map { Rate(it.currencyCodeA, it.currencyCodeB, it.rateBuy, it.rateSell, it.rateCross) }
            Rates(System.currentTimeMillis(), fresh).also { settings.setRates(it) }
        } catch (e: Exception) {
            cached ?: Rates(
                System.currentTimeMillis() - 5 * 3600_000L,
                listOf(
                    Rate(978, 980, cross = 48.0), Rate(840, 980, cross = 41.5), Rate(578, 980, cross = 3.9),
                    Rate(985, 980, cross = 11.3), Rate(826, 980, cross = 55.0), Rate(756, 980, cross = 51.0),
                    Rate(752, 980, cross = 4.4), Rate(208, 980, cross = 6.4),
                ),
            ).also { settings.setRates(it) }
        }
    }

}
