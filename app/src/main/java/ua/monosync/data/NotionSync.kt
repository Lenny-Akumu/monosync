package ua.monosync.data

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import ua.monosync.core.Currency
import ua.monosync.core.Mcc
import ua.monosync.core.Money
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.SyncState
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.cur
import ua.monosync.data.remote.ApiException
import ua.monosync.data.remote.NotionApi
import ua.monosync.data.remote.NotionDataSource
import ua.monosync.data.remote.NotionProperty
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs

enum class NotionRole(val title: String, val hints: List<String>) {
    EXPENSES("Витрати", listOf("expense", "витрат", "spend")),
    INCOMES("Доходи", listOf("income", "дох", "надходж", "earning")),
    TRANSFERS("Перекази", listOf("transfer", "переказ")),
    ACCOUNTS("Рахунки", listOf("account", "рахун", "гаманц", "wallet")),
    CATEGORIES("Категорії", listOf("categor", "катег")),
}

private const val COVER = "https://www.notion.so/images/page-cover/texturelabs_glass_124S.jpg"
const val NOTION_TEMPLATE_URL = "https://twilight-divan-506.notion.site/monosync-d135febaabf18366a9e201eff2c1c84a"
private const val APP_ICON = "https://raw.githubusercontent.com/Lenny-Akumu/monosync/HEAD/docs/icon.png"

class NotionSync(private val repo: Repository) {
    val api = NotionApi { repo.secrets.notionToken.value }
    private val db get() = repo.db
    private val settings get() = repo.settings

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
            val known = db.categories().all().associateBy { it.id }
            val cats = rows.mapIndexed { i, r ->
                val group = Mcc.groups.firstOrNull { g -> g.title.equals(r.title, true) || g.keywords.any { r.title.lowercase().contains(it) } }
                CategoryEntity(
                    id = r.id,
                    name = r.title,
                    budget = budgetProp?.let { r.numbers[it] }?.let { Math.round(it * 100) },
                    groupKey = known[r.id]?.groupKey ?: group?.key,
                    fromNotion = true,
                    sortOrder = i,
                )
            }
            if (cats.isNotEmpty()) {
                val old = db.categories().all().filter { it.fromNotion }.map { it.id }.toSet() - cats.map { it.id }.toSet()
                old.forEach { db.categories().delete(it) }
                db.categories().upsert(cats)
                remapLocalCategories(cats)
                db.categories().deleteBuiltIn()
            }
            pushOwnCategories(cats)
        }
    }

    /** Categories made in the app before Notion was connected move into the Notion database. */
    private suspend fun pushOwnCategories(notionCats: List<CategoryEntity>) {
        db.categories().all().filter { it.id.startsWith("user:") }.forEach { own ->
            val same = notionCats.firstOrNull { it.name.equals(own.name, true) }
            val targetId = same?.id ?: runCatching { createCategory(own.name, own.budget) }.getOrNull() ?: return@forEach
            if (same == null) db.categories().upsert(listOf(own.copy(id = targetId, fromNotion = true)))
            db.transactions().remapCategory(own.id, targetId)
            db.rules().remap(own.id, targetId)
            db.categories().delete(own.id)
        }
    }

    suspend fun canWriteCategories(): Boolean {
        val s = settings.current()
        return s.notionEnabled && s.notionConfig?.categoriesDsId != null && repo.secrets.notionToken.value != null
    }

    private suspend fun categoryProps(name: String, budget: Long?): Pair<String, kotlinx.serialization.json.JsonObject> {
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

    private suspend fun remapLocalCategories(cats: List<CategoryEntity>) {
        db.transactions().withLocalCategory().forEach { tx ->
            val key = tx.categoryId?.removePrefix("local:")
            val group = Mcc.groups.firstOrNull { it.key == key }
            val target = cats.firstOrNull { it.groupKey == key } ?: Mcc.matchCategory(group, cats) { it.name }
            db.transactions().update(tx.copy(categoryId = target?.id))
        }
    }

    private suspend fun autoMapAccounts(notionAccounts: List<NotionAccount>) {
        if (notionAccounts.isEmpty()) return
        db.accounts().all().filter { it.notionAccountId == null }.forEach { acc ->
            val match = guessNotionAccount(acc.name, acc.cur, notionAccounts)
            if (match != null) db.accounts().upsert(acc.copy(notionAccountId = match.id))
        }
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
        for (tx in db.transactions().pendingSync()) {
            try {
                if (pushOne(tx, config, s)) sent++
            } catch (e: Exception) {
                failed++
                lastError = (e as? ApiException)?.message ?: e.message ?: e.javaClass.simpleName
                finish(tx, tx.notionPageId, tx.notionDb, SyncState.ERROR, lastError)
                if (e is ApiException && (e.code == 401 || e.code == 429)) break
            }
        }
        settings.setNotionStatus(lastError)
        return PushResult(sent, failed, lastError)
    }

    private suspend fun pushOne(tx: TransactionEntity, config: NotionConfig, s: AppSettings): Boolean {
        val target = when (tx.kind) {
            Kind.INCOME -> config.incomes
            Kind.TRANSFER -> config.transfers ?: if (tx.amount < 0) config.expenses else config.incomes
            else -> config.expenses
        }
        if (tx.deleted || target == null) {
            tx.notionPageId?.let { api.trashPage(it) }
            finish(tx, null, null, SyncState.SKIPPED, if (target == null && !tx.deleted) "Немає бази для цього типу" else null)
            return tx.notionPageId != null
        }
        val account = db.accounts().byId(tx.accountId)
        if (account == null || !account.confirmed) {
            finish(tx, tx.notionPageId, tx.notionDb, SyncState.SKIPPED, null)
            return false
        }
        val toAccount = tx.transferAccountId?.let { db.accounts().byId(it) }
        val amount = notionAmount(tx, Currency.byCode(config.currency) ?: Currency.UAH)

        val props = buildJsonObject {
            put(target.titleProp, NotionApi.title(tx.description))
            target.amountProp?.let { put(it, NotionApi.number(amount)) }
            target.dateProp?.let { put(it, NotionApi.date(formatDate(tx.time, s.notionIncludeTime))) }
            if (tx.kind == Kind.TRANSFER && target == config.transfers) {
                val from = if (tx.amount < 0) account else toAccount
                val to = if (tx.amount < 0) toAccount else account
                target.accountProp?.let { put(it, NotionApi.relation(from?.notionAccountId)) }
                target.toAccountProp?.let { put(it, NotionApi.relation(to?.notionAccountId)) }
            } else {
                target.accountProp?.let { put(it, NotionApi.relation(account.notionAccountId)) }
            }
            if (tx.kind == Kind.EXPENSE) {
                target.categoryProp?.let { put(it, NotionApi.relation(tx.categoryId?.takeIf { id -> !id.startsWith("local:") && !id.startsWith("user:") })) }
            }
        }

        val pageId = if (tx.notionPageId != null && tx.notionDb == target.dataSourceId) {
            try {
                api.updatePage(tx.notionPageId, props)
                tx.notionPageId
            } catch (e: ApiException) {
                if (NotionApi.isArchived(e)) {
                    finish(tx, null, null, SyncState.SKIPPED, "Видалено в Notion")
                    return false
                }
                if (e.code != 404) throw e
                api.createPage(target.dataSourceId, props, details(tx))
            }
        } else {
            tx.notionPageId?.let { runCatching { api.trashPage(it) } }
            api.createPage(target.dataSourceId, props, details(tx))
        }
        finish(tx, pageId, target.dataSourceId, SyncState.SYNCED, null)
        return true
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
        var fmt = when (currency) {
            Currency.UAH -> "hryvnia"
            Currency.EUR -> "euro"
            Currency.USD -> "dollar"
            Currency.GBP -> "pound"
            Currency.PLN -> "zloty"
            Currency.NOK -> "norwegian_krone"
            Currency.SEK -> "krona"
            Currency.DKK -> "danish_krone"
            Currency.CHF -> "franc"
        }
        fun icon(name: String) = NotionApi.externalIcon("https://www.notion.so/icons/${name}_gray.svg")
        fun money() = buildJsonObject { putJsonObject("number") { put("format", fmt) } }
        fun date() = buildJsonObject { putJsonObject("date") {} }
        fun title() = buildJsonObject { putJsonObject("title") {} }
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
        val accounts = try {
            api.createDatabase(page, "Accounts", icon("library"), buildJsonObject { put("Account", title()); put("Початкова Сума", money()) })
        } catch (e: ApiException) {
            if (e.code != 400) throw e
            fmt = "number_with_commas"
            api.createDatabase(page, "Accounts", icon("library"), buildJsonObject { put("Account", title()); put("Початкова Сума", money()) })
        }
        val categories = api.createDatabase(page, "Categories", icon("grid"), buildJsonObject {
            put("Category", title()); put("Місячний бюджет", money())
        })
        val expenses = api.createDatabase(page, "Expenses", icon("arrow-up-line"), buildJsonObject {
            put("Витрати", title()); put("Сума", money()); put("Дата", date())
            put("Рахунок", relation(accounts, "Expenses"))
            put("Категорія", relation(categories, "Expenses"))
            put("Expense This Month", formula("if(formatDate(prop(\"Дата\"), \"YYYY-MM\") == formatDate(now(), \"YYYY-MM\"), prop(\"Сума\"), 0)"))
        })
        val incomes = api.createDatabase(page, "Incomes", icon("arrow-down-line"), buildJsonObject {
            put("Дохід", title()); put("Сума", money()); put("Дата", date())
            put("Рахунок", relation(accounts, "Incomes"))
        })
        val transfers = api.createDatabase(page, "Transfers", icon("repeat"), buildJsonObject {
            put("Перекази", title()); put("Сума", money()); put("Дата", date())
            put("З Рахунку", relation(accounts, "TransferOut"))
            put("На Рахунок", relation(accounts, "TransferToAccount"))
        })

        val accProps = api.dataSource(accounts)?.properties.orEmpty()
        val catProps = api.dataSource(categories)?.properties.orEmpty()
        fun back(props: List<ua.monosync.data.remote.NotionProperty>, ds: String, name: String, hint: String? = null) =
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
                db.accounts().upsert(a.copy(notionAccountId = id))
            }
        }

        val roles = mapOf(
            NotionRole.EXPENSES to expenses, NotionRole.INCOMES to incomes, NotionRole.TRANSFERS to transfers,
            NotionRole.ACCOUNTS to accounts, NotionRole.CATEGORIES to categories,
        ).mapNotNull { (role, id) -> api.dataSource(id)?.let { role to it } }.toMap()
        settings.setNotionStartAt(System.currentTimeMillis())
        saveRoles(roles, currency.code)
    }

    suspend fun saveRoles(roles: Map<NotionRole, NotionDataSource>, currencyOverride: String?) {
        settings.setNotionConfig(buildConfig(roles, currencyOverride))
        settings.setNotionEnabled(true)
        refreshLookups()
        val startAt = settings.current().notionStartAt
        db.accounts().all().filter { it.confirmed }.forEach { db.transactions().releaseForAccount(it.id, startAt) }
    }
}
