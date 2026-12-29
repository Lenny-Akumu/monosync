package ua.monosync.data

import androidx.room.withTransaction
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.add
import kotlinx.serialization.json.putJsonArray
import ua.monosync.core.Period
import kotlinx.serialization.json.putJsonObject
import ua.monosync.core.Currency
import ua.monosync.core.Mcc
import ua.monosync.core.Money
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.SyncState
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.cur
import ua.monosync.data.remote.ApiException
import ua.monosync.data.remote.NotionApi
import ua.monosync.data.remote.NotionDataSource
import ua.monosync.data.remote.NotionProperty
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

enum class NotionRole(val title: String, val hints: List<String>) {
    EXPENSES("Витрати", listOf("expense", "витрат", "spend")),
    INCOMES("Доходи", listOf("income", "дох", "надходж", "earning")),
    TRANSFERS("Перекази", listOf("transfer", "переказ")),
    ACCOUNTS("Рахунки", listOf("account", "рахун", "гаманц", "wallet")),
    CATEGORIES("Категорії", listOf("categor", "катег")),
    SUBSCRIPTIONS("Підписки", listOf("subscr", "підпис")),
}

private const val COVER = "https://www.notion.so/images/page-cover/texturelabs_glass_124S.jpg"
const val NOTION_TEMPLATE_URL = "https://twilight-divan-506.notion.site/monosync-d135febaabf18366a9e201eff2c1c84a"
/** Hidden-ish text column holding a stable id of the transaction, so a lost create response can't duplicate a row. */
private const val MARKER = "monosync id"
private const val FILL_VERSION = 1L
private const val OTHER = "Інше"
private val OTHER_NAMES = listOf("інше", "різне", "other", "misc")
private const val APP_ICON = "https://raw.githubusercontent.com/Lenny-Akumu/monosync/HEAD/docs/icon.png"

class NotionSync(private val repo: Repository) {
    val api = NotionApi { repo.secrets.notionToken.value }
    private val db get() = repo.db
    private val settings get() = repo.settings
    private val markers = ConcurrentHashMap<String, Boolean>()

    suspend fun discover(): List<NotionDataSource> = api.searchDataSources()

    fun guessRoles(sources: List<NotionDataSource>): Map<NotionRole, NotionDataSource> {
        val out = mutableMapOf<NotionRole, NotionDataSource>()
        for (role in NotionRole.entries) {
            sources.firstOrNull { ds ->
                ds !in out.values && role.hints.any { ds.title.lowercase().contains(it) } && fits(role, ds)
            }?.let { out[role] = it }
        }
        return out
    }

    private fun fits(role: NotionRole, ds: NotionDataSource): Boolean = when (role) {
        NotionRole.ACCOUNTS, NotionRole.CATEGORIES -> true
        NotionRole.SUBSCRIPTIONS -> ds.properties.any { it.type == "number" } && ds.properties.any { it.type == "date" }
        else -> ds.properties.any { it.type == "number" }
    }

    fun buildConfig(roles: Map<NotionRole, NotionDataSource>, currencyOverride: String?): NotionConfig {
        val accounts = roles[NotionRole.ACCOUNTS]
        val categories = roles[NotionRole.CATEGORIES]

        fun relationTo(p: NotionProperty, ds: NotionDataSource?) = ds != null && p.type == "relation" &&
            (p.relationDataSourceId?.let { sameId(it, ds.id) } == true ||
                (p.relationDatabaseId != null && ds.databaseId != null && sameId(p.relationDatabaseId, ds.databaseId)))

        fun target(ds: NotionDataSource?, transfer: Boolean = false): NotionTarget? {
            ds ?: return null
            val title = ds.properties.firstOrNull { it.type == "title" }?.name ?: return null
            val numbers = ds.properties.filter { it.type == "number" }
            val amount = numbers.firstOrNull { n -> listOf("сума", "amount", "sum", "сумма", "value").any { n.name.lowercase().contains(it) } }
                ?: numbers.firstOrNull()
            val dates = ds.properties.filter { it.type == "date" }
            val date = dates.firstOrNull { n -> listOf("дата", "date", "день").any { n.name.lowercase().contains(it) } } ?: dates.firstOrNull()
            val accRels = ds.properties.filter { relationTo(it, accounts) }
            val catRel = ds.properties.firstOrNull { relationTo(it, categories) }
            val (from, to) = if (transfer) {
                val f = accRels.firstOrNull { r -> Regex("(^з\\b|^з |from|звідки|з рах|source)", RegexOption.IGNORE_CASE).containsMatchIn(r.name) }
                    ?: accRels.getOrNull(0)
                val t = accRels.firstOrNull { r -> r != f && Regex("(^на\\b|^на |to\\b|куди|на рах|target|dest)", RegexOption.IGNORE_CASE).containsMatchIn(r.name) }
                    ?: accRels.firstOrNull { it != f }
                f to t
            } else accRels.firstOrNull() to null
            return NotionTarget(ds.id, ds.title, title, amount?.name, date?.name, from?.name, to?.name, catRel?.name)
        }

        val expenses = target(roles[NotionRole.EXPENSES])
        val format = roles[NotionRole.EXPENSES]?.properties?.firstOrNull { it.name == expenses?.amountProp }?.numberFormat
        val currency = currencyOverride ?: when (format) {
            "euro" -> "EUR"
            "dollar" -> "USD"
            "pound" -> "GBP"
            "zloty" -> "PLN"
            "hryvnia" -> "UAH"
            else -> "UAH"
        }
        return NotionConfig(
            currency = currency,
            expenses = expenses,
            incomes = target(roles[NotionRole.INCOMES]),
            transfers = target(roles[NotionRole.TRANSFERS], transfer = true),
            accountsDsId = accounts?.id,
            accountsName = accounts?.title,
            categoriesDsId = categories?.id,
            categoriesName = categories?.title,
            categoriesTitleProp = categories?.properties?.firstOrNull { it.type == "title" }?.name,
            subscriptionsDsId = roles[NotionRole.SUBSCRIPTIONS]?.id,
            categoriesBudgetProp = categories?.properties?.filter { it.type == "number" }
                ?.let { nums -> nums.firstOrNull { n -> listOf("бюджет", "budget", "ліміт", "limit").any { n.name.lowercase().contains(it) } } ?: nums.firstOrNull() }
                ?.name,
        )
    }

    private fun sameId(a: String, b: String) = a.replace("-", "").equals(b.replace("-", ""), true)

    /** Pulls accounts and categories from Notion, so the app can use them. */
    suspend fun refreshLookups() {
        val config = settings.current().notionConfig ?: return
        config.accountsDsId?.let { id ->
            val rows = api.queryAll(id)
            settings.setNotionAccounts(rows.map { NotionAccount(it.id, it.title) })
            autoMapAccounts(rows.map { NotionAccount(it.id, it.title) })
        }
        config.categoriesDsId?.let { id ->
            val budgetProp = config.categoriesBudgetProp
            val rows = api.queryAll(id, listOfNotNull(budgetProp))
            val before = db.categories().all()
            val known = before.associateBy { it.id }
            val named = before.filter { it.fromNotion }.associateBy { it.name.trim().lowercase() }
            val cats = rows.mapIndexed { i, r ->
                val group = Mcc.groups.firstOrNull { g -> g.title.equals(r.title, true) || g.keywords.any { r.title.lowercase().contains(it) } }
                CategoryEntity(
                    id = r.id,
                    name = r.title,
                    budget = budgetProp?.let { r.numbers[it] }?.let { Math.round(it * 100) },
                    groupKey = known[r.id]?.groupKey ?: named[r.title.trim().lowercase()]?.groupKey ?: group?.key,
                    fromNotion = true,
                    sortOrder = i,
                    moreBudgets = known[r.id]?.moreBudgets ?: named[r.title.trim().lowercase()]?.moreBudgets,
                    icon = known[r.id]?.icon ?: named[r.title.trim().lowercase()]?.icon,
                )
            }
            if (cats.isNotEmpty()) {
                val ids = cats.map { it.id }.toSet()
                val old = before.filter { it.fromNotion && it.id !in ids }
                // Not one familiar row: this is another database, so used categories move there.
                val moved = before.none { it.id in ids }
                db.withTransaction {
                    db.categories().upsert(cats)
                    old.forEach { c ->
                        val same = cats.firstOrNull { it.name.trim().equals(c.name.trim(), true) }
                        val to = same?.id ?: if (moved && db.transactions().usesCategory(c.id)) "user:" + java.util.UUID.randomUUID() else null
                        if (same == null && to != null) db.categories().upsert(listOf(c.copy(id = to, fromNotion = false)))
                        db.transactions().remapCategory(c.id, to)
                        if (to != null) db.rules().remap(c.id, to) else db.rules().deleteByCategory(c.id)
                        db.categories().delete(c.id)
                    }
                }
                remapLocalCategories(cats)
                db.categories().deleteBuiltIn()
            }
            pushOwnCategories(cats)
        }
    }

    /** Categories made in the app before Notion was connected move into the Notion database. */
    private suspend fun pushOwnCategories(notionCats: List<CategoryEntity>) {
        db.categories().all().filter { it.id.startsWith("user:") }.forEach { pushOwn(it, notionCats) }
    }

    private suspend fun pushOwn(own: CategoryEntity, notionCats: List<CategoryEntity>): String? {
        val same = notionCats.firstOrNull { it.name.trim().equals(own.name.trim(), true) }
        val targetId = same?.id ?: runCatching { createCategory(own.name, own.budget) }.getOrNull() ?: return null
        db.withTransaction {
            if (same == null) db.categories().upsert(listOf(own.copy(id = targetId, fromNotion = true)))
            else db.categories().upsert(listOf(same.copy(moreBudgets = same.moreBudgets ?: own.moreBudgets, icon = same.icon ?: own.icon)))
            db.transactions().remapCategory(own.id, targetId)
            db.rules().remap(own.id, targetId)
            db.categories().delete(own.id)
        }
        return targetId
    }

    suspend fun canWriteCategories(): Boolean {
        val s = settings.current()
        return s.notionEnabled && s.notionConfig?.categoriesDsId != null && repo.secrets.notionToken.value != null
    }

    private suspend fun categoryProps(name: String, budget: Long?): Pair<String, JsonObject> {
        val config = settings.current().notionConfig ?: throw ApiException(400, "Notion не підключено")
        val dsId = config.categoriesDsId ?: throw ApiException(400, "Не вибрано базу категорій")
        val titleProp = config.categoriesTitleProp
            ?: api.dataSource(dsId)?.properties?.firstOrNull { it.type == "title" }?.name
            ?: throw ApiException(400, "У базі категорій немає колонки-назви")
        val props = buildJsonObject {
            put(titleProp, NotionApi.title(name))
            config.categoriesBudgetProp?.let { put(it, if (budget != null) NotionApi.number(budget / 100.0) else NotionApi.emptyNumber()) }
        }
        return dsId to props
    }

    suspend fun createCategory(name: String, budget: Long?): String {
        val (dsId, props) = categoryProps(name, budget)
        return api.createPage(dsId, props)
    }

    suspend fun updateCategory(id: String, name: String, budget: Long?) {
        api.updatePage(id, categoryProps(name, budget).second)
    }

    suspend fun dropCategory(id: String) = api.trashPage(id)

    private suspend fun remapLocalCategories(cats: List<CategoryEntity>) {
        db.transactions().withLocalCategory().forEach { tx ->
            val key = tx.categoryId?.removePrefix("local:")
            val group = Mcc.groups.firstOrNull { it.key == key }
            val target = cats.firstOrNull { it.groupKey == key } ?: Mcc.matchCategory(group, cats) { it.name }
            db.transactions().recategorize(tx.id, target?.id)
        }
    }

    private suspend fun autoMapAccounts(notionAccounts: List<NotionAccount>) {
        if (notionAccounts.isEmpty()) return
        db.accounts().all().filter { it.notionAccountId == null }.forEach { acc ->
            val match = guessNotionAccount(acc.name, acc.cur, notionAccounts)
            if (match != null) db.accounts().upsert(acc.copy(notionAccountId = match.id))
        }
    }

    /** A card with no row in the Notion accounts base gets one, so its operations show the account. */
    private suspend fun linkAccount(acc: AccountEntity, config: NotionConfig): AccountEntity {
        if (acc.notionAccountId != null || !acc.confirmed) return acc
        val dsId = config.accountsDsId ?: return acc
        val known = settings.current().notionAccounts.ifEmpty {
            api.queryAll(dsId).map { NotionAccount(it.id, it.title) }.also { settings.setNotionAccounts(it) }
        }
        val id = known.firstOrNull { it.name.trim().equals(acc.name.trim(), true) }?.id
            ?: guessNotionAccount(acc.name, acc.cur, known)?.id
            ?: run {
                val titleProp = api.dataSource(dsId)?.properties?.firstOrNull { it.type == "title" }?.name ?: return acc
                api.createPage(dsId, buildJsonObject { put(titleProp, NotionApi.title(acc.name)) })
                    .also { settings.setNotionAccounts(known + NotionAccount(it, acc.name)) }
            }
        db.accounts().setNotionAccount(acc.id, id)
        return acc.copy(notionAccountId = id)
    }

    /** An expense without a Notion category gets the fitting one, made in Notion if it's missing. */
    private suspend fun fillCategory(tx: TransactionEntity, config: NotionConfig): TransactionEntity {
        if (tx.kind != Kind.EXPENSE || tx.deleted || config.categoriesDsId == null) return tx
        if (tx.categoryId == null && tx.userEdited) return tx
        val cats = db.categories().all().filter { it.fromNotion }
        if (cats.any { it.id == tx.categoryId }) return tx
        // Made here or on the PC: it goes to Notion under its own name.
        db.categories().all().firstOrNull { it.id == tx.categoryId && it.id.startsWith("user:") }?.let { own ->
            return pushOwn(own, cats)?.let { tx.copy(categoryId = it) } ?: tx
        }
        if (cats.isEmpty()) return tx
        val localKey = tx.categoryId?.takeIf { it.startsWith("local:") }?.removePrefix("local:")
        val group = Mcc.groups.firstOrNull { it.key == localKey }
            ?: Mcc.groupForMerchant(tx.description.lowercase()) ?: Mcc.group(tx.mcc)
        val title = group?.title ?: OTHER
        val target = group?.let { g -> cats.firstOrNull { it.groupKey == g.key } ?: Mcc.matchCategory(g, cats) { it.name } }
            ?: cats.firstOrNull { it.name.trim().equals(title, true) }
            ?: (if (group == null) cats.firstOrNull { c -> OTHER_NAMES.any { c.name.lowercase().contains(it) } } else null)
            ?: runCatching { createCategory(title, null) }.getOrNull()?.let { id ->
                CategoryEntity(id = id, name = title, groupKey = group?.key, fromNotion = true, sortOrder = cats.size)
                    .also { db.categories().upsert(listOf(it)) }
            }
            ?: return tx
        db.transactions().recategorize(tx.id, target.id)
        return tx.copy(categoryId = target.id)
    }

    fun guessNotionAccount(name: String, currency: Currency, list: List<NotionAccount>): NotionAccount? {
        val n = name.lowercase()
        val monoLike = list.filter { it.name.lowercase().contains("mono") || it.name.lowercase().contains("моно") }
        val bySymbol = monoLike.filter { it.name.contains(currency.symbol) || it.name.uppercase().contains(currency.code) }
        if (bySymbol.size == 1) return bySymbol.first()
        val firstWord = n.split(" ").firstOrNull()?.take(4)
        if (firstWord != null && firstWord.length >= 3) {
            list.firstOrNull { it.name.lowercase().contains(firstWord) }?.let { return it }
        }
        if (currency == Currency.UAH) {
            val plain = monoLike.filter { a -> Currency.entries.none { c -> c != Currency.UAH && (a.name.contains(c.symbol) || a.name.uppercase().contains(c.code)) } }
            if (plain.size == 1) return plain.first()
        }
        return null
    }

    // Push

    data class PushResult(val sent: Int, val failed: Int, val lastError: String?)

    suspend fun pushPending(): PushResult {
        val s = settings.current()
        val config = s.notionConfig ?: return PushResult(0, 0, null)
        if (!s.notionEnabled || repo.secrets.notionToken.value == null) return PushResult(0, 0, null)
        var sent = 0
        var failed = 0
        var lastError: String? = null
        if (settings.notionFillVersion() < FILL_VERSION) {
            db.transactions().resyncIncomplete()
            settings.setNotionFillVersion(FILL_VERSION)
        }
        for (tx in db.transactions().pendingSync()) {
            try {
                if (pushOne(tx, config, s)) sent++
            } catch (e: Exception) {
                failed++
                lastError = (if (e is IOException) "Немає зв'язку з Notion" else e.message) ?: e.javaClass.simpleName
                val now = db.transactions().byId(tx.id)
                finish(tx, now?.notionPageId, now?.notionDb, SyncState.ERROR, lastError)
                if (e is IOException || (e is ApiException && (e.code == 401 || e.code == 429))) break
            }
        }
        if (lastError == null) runCatching { pushSubscriptions(config) }.onFailure { e ->
            if (e is kotlinx.coroutines.CancellationException) throw e
            repo.logError("Notion", "Підписки: " + (e.message ?: e.javaClass.simpleName))
        }
        settings.setNotionStatus(lastError)
        repo.logError("Notion", lastError)
        return PushResult(sent, failed, lastError)
    }

    private suspend fun pushOne(tx: TransactionEntity, config: NotionConfig, s: AppSettings): Boolean {
        val target = when (tx.kind) {
            Kind.INCOME -> config.incomes
            Kind.TRANSFER -> config.transfers ?: if (tx.amount < 0) config.expenses else config.incomes
            else -> config.expenses
        }
        if (tx.deleted || target == null) {
            val page = tx.notionPageId ?: tx.notionDb?.let { ds ->
                try {
                    findCreated(ds, tx)
                } catch (e: ApiException) {
                    if (e.code != 404) throw e
                    null
                }
            }
            page?.let { api.trashPage(it) }
            finish(tx, null, null, SyncState.SKIPPED, if (target == null && !tx.deleted) "Немає бази для цього типу" else null)
            return page != null
        }
        val account = db.accounts().byId(tx.accountId)?.let { linkAccount(it, config) }
        if (account == null || !account.confirmed) {
            finish(tx, tx.notionPageId, tx.notionDb, SyncState.SKIPPED, null)
            return false
        }
        val toAccount = tx.transferAccountId?.let { db.accounts().byId(it) }?.let { linkAccount(it, config) }
        val tx = fillCategory(tx, config)
        val amount = notionAmount(tx, Currency.byCode(config.currency) ?: Currency.UAH)
        val gone = "База «${target.name}» недоступна в Notion: перевір, чи її не видалено і чи має інтеграція до неї доступ"
        val marked = try {
            hasMarker(target.dataSourceId)
        } catch (e: ApiException) {
            throw if (e.code == 404) ApiException(404, gone) else e
        }

        val knownAccounts = settings.current().notionAccounts.map { it.id }
        fun acc(id: String?) = id?.takeIf { knownAccounts.isEmpty() || knownAccounts.any { k -> sameId(k, it) } }
        val notionCats = db.categories().all().filter { it.fromNotion }.map { it.id }.toSet()
        val relations = mutableMapOf<String, String?>()
        if (tx.kind == Kind.TRANSFER && target == config.transfers) {
            val from = if (tx.amount < 0) account else toAccount
            val to = if (tx.amount < 0) toAccount else account
            target.accountProp?.let { relations[it] = acc(from?.notionAccountId) }
            target.toAccountProp?.let { relations[it] = acc(to?.notionAccountId) }
        } else {
            target.accountProp?.let { relations[it] = acc(account.notionAccountId) }
        }
        if (tx.kind == Kind.EXPENSE) {
            target.categoryProp?.let { relations[it] = tx.categoryId?.takeIf { id -> id in notionCats } }
        }

        fun props(withRelations: Boolean) = buildJsonObject {
            put(target.titleProp, NotionApi.title(tx.description))
            target.amountProp?.let { put(it, NotionApi.number(amount)) }
            target.dateProp?.let { put(it, NotionApi.date(formatDate(tx.time, s.notionIncludeTime))) }
            relations.forEach { (name, id) -> put(name, NotionApi.relation(if (withRelations) id else null)) }
            if (marked) put(MARKER, NotionApi.richText(markerOf(tx)))
        }

        // A related account or category may be gone from Notion; the row is still worth writing without it.
        suspend fun <T> send(block: suspend (JsonObject) -> T): T = try {
            block(props(true))
        } catch (e: ApiException) {
            val msg = e.message.orEmpty().replace("-", "")
            val ids = relations.values.filterNotNull()
            if (e.code != 400 || ids.isEmpty() || !(msg.contains("relation", true) || ids.any { msg.contains(it.replace("-", ""), true) })) throw e
            block(props(false))
        }

        suspend fun create(): String {
            if (tx.notionPageId == null && tx.notionDb == target.dataSourceId) {
                findCreated(target.dataSourceId, tx)?.let { found ->
                    send { api.updatePage(found, it) }
                    return found
                }
            }
            db.transactions().byId(tx.id)?.let { db.transactions().setSync(tx.id, null, target.dataSourceId, it.syncState, it.syncError) }
            return try {
                send { api.createPage(target.dataSourceId, it, details(tx)) }
            } catch (e: ApiException) {
                if (e.code == 400 && e.message.orEmpty().contains(MARKER)) markers.remove(target.dataSourceId)
                if (e.code != 404) throw e
                throw ApiException(404, gone)
            }
        }

        val oldId = tx.notionPageId
        val pageId = if (oldId != null && tx.notionDb == target.dataSourceId) {
            try {
                send { api.updatePage(oldId, it) }
                oldId
            } catch (e: ApiException) {
                if (NotionApi.isArchived(e)) {
                    finish(tx, null, null, SyncState.SKIPPED, "Видалено в Notion")
                    return false
                }
                if (e.code != 404) throw e
                create()
            }
        } else {
            if (oldId != null) runCatching { api.trashPage(oldId) }
            else tx.notionDb?.takeIf { it != target.dataSourceId }?.let { ds ->
                runCatching { findCreated(ds, tx)?.let { api.trashPage(it) } }
            }
            create()
        }
        finish(tx, pageId, target.dataSourceId, SyncState.SYNCED, null)
        return true
    }

    /** Keeps the subscriptions base in step: one row per subscription, updated only when something changed. */
    private suspend fun pushSubscriptions(config: NotionConfig) {
        val dsId = config.subscriptionsDsId ?: return
        val props = api.dataSource(dsId)?.properties ?: return
        val titleProp = props.firstOrNull { it.type == "title" }?.name ?: return
        val numbers = props.filter { it.type == "number" }
        val amountProp = (numbers.firstOrNull { n -> listOf("сума", "amount", "ціна", "price").any { n.name.lowercase().contains(it) } } ?: numbers.firstOrNull())?.name
        val dateProp = props.firstOrNull { it.type == "date" }?.name
        val periodProp = props.firstOrNull { it.type == "select" }?.name
        val activeProp = props.firstOrNull { it.type == "checkbox" }?.name
        val accProp = props.firstOrNull { p -> p.type == "relation" && config.accountsDsId != null && p.relationDataSourceId?.let { sameId(it, config.accountsDsId) } == true }?.name
        val marked = hasMarker(dsId)
        val currency = Currency.byCode(config.currency) ?: Currency.UAH
        val zone = ZoneId.systemDefault()
        for (sub in db.subscriptions().all()) {
            val amount = convert(sub.amount, Currency.byIso(sub.currency) ?: currency, currency) / 100.0
            val period = Period.byName(sub.period)
            val account = sub.accountId?.let { db.accounts().byId(it) }?.notionAccountId
            val active = !sub.dismissed
            val next = Instant.ofEpochMilli(sub.nextCharge).atZone(zone).toLocalDate().toString()
            val sig = listOf(sub.name, amount, period.name, next, account, active).joinToString("|")
            if (sig == sub.notionSig && sub.notionPageId != null) continue
            if (sub.notionPageId == null && !active) continue
            val body = buildJsonObject {
                put(titleProp, NotionApi.title(sub.name))
                amountProp?.let { put(it, NotionApi.number(amount)) }
                dateProp?.let { put(it, NotionApi.date(next)) }
                periodProp?.let { put(it, NotionApi.select(period.title)) }
                activeProp?.let { put(it, NotionApi.checkbox(active)) }
                if (accProp != null && account != null) put(accProp, NotionApi.relation(account))
                if (marked) put(MARKER, NotionApi.richText("sub:${sub.id}"))
            }
            val pageId = sub.notionPageId?.let { id ->
                try {
                    api.updatePage(id, body)
                    id
                } catch (e: ApiException) {
                    if (e.code != 404 && !NotionApi.isArchived(e)) throw e
                    null
                }
            } ?: (if (marked) runCatching { api.findPage(dsId, MARKER, "sub:${sub.id}") }.getOrNull() else null)
                ?.also { api.updatePage(it, body) }
            ?: api.createPage(dsId, body)
            db.subscriptions().setNotion(sub.id, pageId, sig)
        }
    }

    private fun markerOf(tx: TransactionEntity) = "${tx.id}-${tx.createdAt}"

    /** Adds the marker column to the data source if it's missing; false if Notion doesn't let us. */
    private suspend fun hasMarker(dsId: String): Boolean {
        markers[dsId]?.let { return it }
        val existing = api.dataSource(dsId)?.properties?.firstOrNull { it.name == MARKER }
        val ok = if (existing != null) existing.type == "rich_text" else try {
            api.updateDataSource(dsId, buildJsonObject { putJsonObject(MARKER) { putJsonObject("rich_text") {} } })
            true
        } catch (e: ApiException) {
            if (e.code != 400 && e.code != 403) throw e
            false
        }
        markers[dsId] = ok
        return ok
    }

    /** A page an earlier create attempt may have made even though its response was lost. */
    private suspend fun findCreated(dsId: String, tx: TransactionEntity): String? {
        if (!hasMarker(dsId)) return null
        return try {
            api.findPage(dsId, MARKER, markerOf(tx))
        } catch (e: ApiException) {
            if (e.code != 400) throw e
            markers.remove(dsId)
            null
        }
    }

    /** Writes only the sync columns; if the row was edited while we talked to Notion it stays pending. */
    private suspend fun finish(tx: TransactionEntity, pageId: String?, dbId: String?, state: String, error: String?) {
        val now = db.transactions().byId(tx.id) ?: return
        val changed = now.deleted != tx.deleted || now.amount != tx.amount || now.description != tx.description ||
            now.categoryId != tx.categoryId || now.kind != tx.kind || now.accountId != tx.accountId ||
            now.transferAccountId != tx.transferAccountId || now.time != tx.time
        db.transactions().setSync(tx.id, pageId, dbId, if (changed) SyncState.PENDING else state, error)
    }

    private fun details(tx: TransactionEntity) = NotionApi.blocks(
        NotionApi.paragraph(
            buildString {
                append("MonoSync · ")
                append(Money.format(tx.amount, tx.cur, signed = true))
                if (tx.operationAmount != null && tx.operationCurrency != null) {
                    append(" (").append(Money.format(tx.operationAmount, Currency.byIso(tx.operationCurrency), signed = true)).append(")")
                }
                tx.mcc?.let { append(" · MCC ").append(it) }
                tx.comment?.let { append("\n").append(it) }
            }
        )
    )

    private fun formatDate(time: Long, withTime: Boolean): String {
        val zone = ZoneId.systemDefault()
        val inst = Instant.ofEpochMilli(time)
        return if (withTime) DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(inst.atZone(zone).truncatedTo(ChronoUnit.MINUTES))
        else DateTimeFormatter.ISO_LOCAL_DATE.format(inst.atZone(zone))
    }

    /** Amount in the currency the Notion workspace keeps its books in, always positive. */
    suspend fun notionAmount(tx: TransactionEntity, target: Currency): Double {
        val minor = when {
            tx.cur == target -> abs(tx.amount)
            tx.operationCurrency == target.iso && tx.operationAmount != null -> abs(tx.operationAmount)
            else -> convert(abs(tx.amount), tx.cur, target)
        }
        return minor / 100.0
    }

    suspend fun convert(minor: Long, from: Currency, to: Currency): Long = repo.convert(minor, from, to)

    suspend fun parentPages() = api.searchPages()

    /** Builds the finance planner from scratch under a page the integration can see, then connects to it. */
    suspend fun createTemplate(parentPageId: String, currency: Currency) {
        // Notion has no hryvnia format.
        val fmt = when (currency) {
            Currency.UAH -> "number_with_commas"
            Currency.EUR -> "euro"
            Currency.USD -> "dollar"
            Currency.GBP -> "pound"
            Currency.PLN -> "zloty"
            Currency.NOK -> "norwegian_krone"
            Currency.SEK -> "krona"
            Currency.DKK -> "danish_krone"
            Currency.CHF -> "franc"
            Currency.CZK -> "koruna"
        }
        fun icon(name: String) = NotionApi.externalIcon("https://www.notion.so/icons/${name}_gray.svg")
        fun money() = buildJsonObject { putJsonObject("number") { put("format", fmt) } }
        fun date() = buildJsonObject { putJsonObject("date") {} }
        fun title() = buildJsonObject { putJsonObject("title") {} }
        fun text() = buildJsonObject { putJsonObject("rich_text") {} }
        fun relation(ds: String, back: String) = buildJsonObject {
            putJsonObject("relation") {
                put("data_source_id", ds)
                put("type", "dual_property")
                putJsonObject("dual_property") { put("synced_property_name", back) }
            }
        }
        fun rollup(rel: String, prop: String) = buildJsonObject {
            putJsonObject("rollup") { put("relation_property_name", rel); put("rollup_property_name", prop); put("function", "sum") }
        }
        fun formula(expr: String) = buildJsonObject { putJsonObject("formula") { put("expression", expr) } }

        val page = api.createChildPage(
            parentPageId, "monosync", NotionApi.externalIcon(APP_ICON),
            NotionApi.blocks(NotionApi.callout("Ці бази веде monosync: витрати, доходи й перекази з телефона з'являються тут самі. Назви колонок краще не змінювати.", "📲")),
            cover = NotionApi.externalIcon(COVER),
        )
        val linked = mutableListOf<AccountEntity>()
        val roles = try {
            val accounts = api.createDatabase(page, "Рахунки", icon("library"), buildJsonObject { put("Account", title()); put("Початкова Сума", money()) })
            val categories = api.createDatabase(page, "Категорії", icon("grid"), buildJsonObject {
                put("Category", title()); put("Місячний бюджет", money())
            })
            val expenses = api.createDatabase(page, "Витрати", icon("arrow-up-line"), buildJsonObject {
                put("Витрати", title()); put("Сума", money()); put("Дата", date())
                put("Рахунок", relation(accounts, "Expenses"))
                put("Категорія", relation(categories, "Expenses"))
                put("Expense This Month", formula("if(formatDate(prop(\"Дата\"), \"YYYY-MM\") == formatDate(now(), \"YYYY-MM\"), prop(\"Сума\"), 0)"))
                put(MARKER, text())
            })
            val incomes = api.createDatabase(page, "Доходи", icon("arrow-down-line"), buildJsonObject {
                put("Дохід", title()); put("Сума", money()); put("Дата", date())
                put("Рахунок", relation(accounts, "Incomes"))
                put(MARKER, text())
            })
            val transfers = api.createDatabase(page, "Перекази", icon("repeat"), buildJsonObject {
                put("Перекази", title()); put("Сума", money()); put("Дата", date())
                put("З Рахунку", relation(accounts, "TransferOut"))
                put("На Рахунок", relation(accounts, "TransferToAccount"))
                put(MARKER, text())
            })
            val subscriptions = api.createDatabase(page, "Підписки", icon("refresh"), buildJsonObject {
                put("Підписка", title()); put("Сума", money()); put("Наступне списання", date())
                put("Період", buildJsonObject {
                    putJsonObject("select") {
                        putJsonArray("options") {
                            Period.entries.forEach { p -> add(buildJsonObject { put("name", p.title) }) }
                        }
                    }
                })
                put("Рахунок", relation(accounts, "Subscriptions"))
                put("Активна", buildJsonObject { putJsonObject("checkbox") {} })
                put("Щомісяця", formula(
                    "if(prop(\"Активна\"), if(prop(\"Період\") == \"щотижня\", prop(\"Сума\") * 52 / 12, if(prop(\"Період\") == \"щороку\", prop(\"Сума\") / 12, prop(\"Сума\"))), 0)"
                ))
                put(MARKER, text())
            })

            val accProps = api.dataSource(accounts)?.properties.orEmpty()
            val catProps = api.dataSource(categories)?.properties.orEmpty()
            fun back(props: List<NotionProperty>, ds: String, name: String, hint: String? = null) =
                props.filter { it.type == "relation" && it.relationDataSourceId?.let { id -> sameId(id, ds) } == true }
                    .let { rels -> rels.firstOrNull { it.name == name } ?: hint?.let { h -> rels.firstOrNull { it.name.contains(h) } } ?: rels.firstOrNull() }
                    ?.name ?: name

            runCatching {
                api.updateDataSource(accounts, buildJsonObject {
                    put("Total income", rollup(back(accProps, incomes, "Incomes"), "Сума"))
                    put("Total Expenses", rollup(back(accProps, expenses, "Expenses"), "Сума"))
                    put("Total TransferIn", rollup(back(accProps, transfers, "TransferToAccount", "На Рахунок"), "Сума"))
                    put("Total TransferOut", rollup(back(accProps, transfers, "TransferOut", "З Рахунку"), "Сума"))
                })
                api.updateDataSource(accounts, buildJsonObject {
                    put("Баланс", formula(
                        "if(empty(prop(\"Початкова Сума\")), 0, prop(\"Початкова Сума\")) + prop(\"Total income\") - prop(\"Total Expenses\") + prop(\"Total TransferIn\") - prop(\"Total TransferOut\")"
                    ))
                })
            }
            runCatching {
                api.updateDataSource(categories, buildJsonObject { put("Витрати цього місяця", rollup(back(catProps, expenses, "Expenses"), "Expense This Month")) })
                api.updateDataSource(categories, buildJsonObject {
                    put("Використано", formula(
                        "if(prop(\"Місячний бюджет\") > 0, format(round(prop(\"Витрати цього місяця\") / prop(\"Місячний бюджет\") * 100)) + \"%\", \"\")"
                    ))
                })
            }

            db.categories().all().forEach { c ->
                runCatching {
                    api.createPage(categories, buildJsonObject {
                        put("Category", NotionApi.title(c.name))
                        c.budget?.let { put("Місячний бюджет", NotionApi.number(it / 100.0)) }
                    })
                }
            }
            db.accounts().all().filter { it.confirmed && !it.hidden }.forEach { a ->
                runCatching {
                    val start = a.balance?.let { convert(it, a.cur, currency) / 100.0 }
                    val id = api.createPage(accounts, buildJsonObject {
                        put("Account", NotionApi.title(a.name))
                        start?.let { put("Початкова Сума", NotionApi.number(it)) }
                    })
                    linked += a.copy(notionAccountId = id)
                }
            }

            mapOf(
                NotionRole.EXPENSES to expenses, NotionRole.INCOMES to incomes, NotionRole.TRANSFERS to transfers,
                NotionRole.ACCOUNTS to accounts, NotionRole.CATEGORIES to categories, NotionRole.SUBSCRIPTIONS to subscriptions,
            ).mapValues { (_, id) -> api.dataSource(id) ?: throw ApiException(500, "Notion не повернув створену базу") }
        } catch (e: Exception) {
            // Don't leave a half-built page behind: a retry would add a second one.
            withContext(NonCancellable) { runCatching { api.trashPage(page) } }
            throw e
        }
        linked.forEach { a -> db.accounts().byId(a.id)?.let { db.accounts().upsert(it.copy(notionAccountId = a.notionAccountId)) } }
        settings.setNotionStartAt(System.currentTimeMillis())
        saveRoles(roles, currency.code)
    }

    suspend fun saveRoles(roles: Map<NotionRole, NotionDataSource>, currencyOverride: String?) {
        settings.setNotionConfig(buildConfig(roles, currencyOverride))
        settings.setNotionEnabled(true)
        runCatching { refreshLookups() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        val startAt = settings.current().notionStartAt
        db.accounts().all().filter { it.confirmed }.forEach { db.transactions().releaseForAccount(it.id, startAt) }
    }
}
