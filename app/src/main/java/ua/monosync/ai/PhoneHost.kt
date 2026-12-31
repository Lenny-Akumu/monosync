package ua.monosync.ai

import android.content.Context
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ua.monosync.common.ChatHost
import ua.monosync.common.Undo
import ua.monosync.core.CashBox
import ua.monosync.core.Currency
import ua.monosync.core.ai.AiException
import ua.monosync.core.ai.AiOption
import ua.monosync.core.ai.Chat
import ua.monosync.core.ai.Device
import ua.monosync.core.ai.Step
import ua.monosync.data.AppSettings
import ua.monosync.data.HomeStyle
import ua.monosync.data.shownTheme
import ua.monosync.data.NotionSync
import ua.monosync.data.Repository
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.Source
import ua.monosync.data.db.Tags
import ua.monosync.data.db.tagIds
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.limit
import ua.monosync.data.db.withLimit

private val onOff = mapOf("on" to "Увімкнено", "off" to "Вимкнено")
private fun Boolean.flag() = if (this) "on" else "off"

fun AppSettings.options(): List<AiOption> = listOf(
    AiOption("design", "Оформлення", homeStyle, mapOf(HomeStyle.CLASSIC to "Класичний", HomeStyle.BENTO to "Бенто", HomeStyle.PREMIUM to "Cash", HomeStyle.GLASS to "Скло")),
    AiOption("theme", "Тема", shownTheme, ua.monosync.data.Theme.all.toMap()),
    AiOption("snow", "Сніг", snow.flag(), onOff),
    AiOption("offer_receipt_photo", "Пропонувати фото чека", askReceipt.flag(), onOff),
    AiOption("confirm_records", "Підтверджувати записи", notifyOnRecord.flag(), onOff),
    AiOption("subscription_reminders", "Нагадування про підписки", subRemindersOn.flag(), onOff),
)

/** What the user confirmed in the chat. */
class PhoneHost(
    private val context: Context, private val repo: Repository, private val notion: NotionSync,
    private val about: suspend () -> Map<String, String>, private val changed: suspend () -> Unit,
) : ChatHost {
    private val db get() = repo.db
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val file get() = File(context.filesDir, "chats.json")

    override val device = Device.PHONE
    override suspend fun config() = repo.settings.current().aiConfig(repo.secrets.aiKeys.value)
    override suspend fun finance() = RoomFinance(repo, about)
    override suspend fun load(): List<Chat> = if (!file.exists()) emptyList() else try {
        json.decodeFromString(file.readText())
    } catch (e: Exception) {
        file.renameTo(File(context.filesDir, "chats.bad"))
        emptyList()
    }

    override suspend fun save(all: List<Chat>) {
        val tmp = File(context.filesDir, "chats.tmp")
        tmp.writeText(json.encodeToString(all))
        tmp.renameTo(file)
    }

    override suspend fun apply(s: Step): Undo = withContext(Dispatchers.IO) {
        val back = run(s)
        changed();
        { withContext(Dispatchers.IO) { back(); changed() } }
    }

    private suspend fun tx(id: String?) = id?.toLongOrNull()?.let { db.transactions().byId(it) }?.takeIf { !it.deleted } ?: throw AiException("Цієї операції вже немає")
    private suspend fun acc(id: String?) = id?.let { db.accounts().byId(it) } ?: throw AiException("Цього рахунку вже немає")
    private suspend fun category(name: String?) = name?.let { n -> db.categories().all().firstOrNull { it.name == n } ?: throw AiException("Немає такої категорії") }

    private suspend fun run(p: Step): Undo = when (p.verb) {
        Step.Verb.ADD -> {
            val a = acc(p.account)
            val id = repo.addManual(
                TransactionEntity(
                    accountId = a.id, time = p.at, amount = if (p.kind == "income") p.amount else -p.amount, currency = a.currency, description = p.name.orEmpty(),
                    kind = when (p.kind) { "income" -> Kind.INCOME; "transfer" -> Kind.TRANSFER; else -> Kind.EXPENSE }, transferAccountId = p.to?.let { acc(it).id },
                    categoryId = if (p.kind == "expense") category(p.category)?.id else null, comment = p.comment, receipt = p.receipt, source = Source.MANUAL,
                    tags = Tags.join(p.tags.orEmpty().mapNotNull { category(it)?.id }),
                ),
            );
            { db.transactions().byId(id)?.let { repo.deleteTransaction(it) } }
        }
        Step.Verb.EDIT -> {
            val was = tx(p.op)
            repo.saveTransaction(
                was.copy(
                    description = p.name ?: was.description, amount = if (p.amount > 0) (if (was.amount < 0) -p.amount else p.amount) else was.amount,
                    categoryId = category(p.category)?.id ?: was.categoryId, time = if (p.at > 0) p.at else was.time, comment = p.comment ?: was.comment,
                    tags = Tags.join((p.tags?.mapNotNull { category(it)?.id } ?: was.tagIds) - setOfNotNull(category(p.category)?.id ?: was.categoryId)),
                ),
            );
            {
                // Only what this step changed, and only if nobody has changed it since.
                db.transactions().byId(was.id)?.takeIf { !it.deleted }?.let { n ->
                    val sum = p.amount > 0 && abs(n.amount) == p.amount
                    repo.saveTransaction(
                        n.copy(
                            description = if (p.name != null && n.description == p.name) was.description else n.description,
                            amount = if (sum) was.amount else n.amount, operationAmount = if (sum) was.operationAmount else n.operationAmount,
                            categoryId = if (p.category != null && category(p.category)?.id == n.categoryId) was.categoryId else n.categoryId,
                            time = if (p.at > 0 && n.time == p.at) was.time else n.time, comment = if (p.comment != null && n.comment == p.comment) was.comment else n.comment,
                            tags = if (p.tags != null || p.category != null) was.tags else n.tags,
                        ),
                    )
                }
            }
        }
        Step.Verb.DELETE -> { val was = tx(p.op); repo.deleteTransaction(was); { repo.saveTransaction(was) } }
        Step.Verb.BUDGET -> {
            val c = category(p.category)!!
            val cur = Currency.byIso(p.currency) ?: Currency.UAH
            val main = repo.settings.current().budgetCur
            val was = c.limit(cur, main)
            limit(c, cur, p.amount, main);
            { limit(c, cur, was, main) }
        }
        Step.Verb.CASH -> {
            val cur = Currency.byIso(p.currency) ?: Currency.UAH
            val id = CashBox.id(cur)
            val old = db.accounts().byId(id)
            val known = db.transactions().touching(id).mapTo(HashSet()) { it.id }
            repo.setCash(cur, p.amount)
            val added = db.transactions().touching(id).filter { it.id !in known };
            {
                added.forEach { repo.deleteTransaction(it) }
                // Only an account that this very step has opened.
                if (old == null && db.transactions().touching(id).isEmpty()) db.accounts().delete(id)
                else if (old?.hidden == true) db.accounts().byId(id)?.let { db.accounts().upsert(it.copy(hidden = true)) }
            }
        }
        Step.Verb.ACCOUNT -> {
            val was = acc(p.account); val main = repo.settings.current().primaryAccountId
            p.name?.let { repo.updateAccount(was.copy(name = it)) }
            if (p.main) repo.settings.setPrimaryAccount(was.id);
            {
                if (p.name != null) db.accounts().byId(was.id)?.let { repo.updateAccount(it.copy(name = was.name)) }
                if (p.main) repo.settings.setPrimaryAccount(main)
            }
        }
        Step.Verb.CATEGORY -> {
            val name = p.name!!.trim()
            if (db.categories().all().any { it.name.equals(name, true) }) ({ })
            else {
                val id = if (notion.canWriteCategories()) notion.createCategory(name, null).also { db.categories().upsert(listOf(CategoryEntity(it, name, null, null, fromNotion = true, sortOrder = -1))) }
                else repo.addLocalCategory(name, null, null);
                {
                    val used = db.rules().all().any { it.categoryId == id } || db.transactions().everything().any { !it.deleted && (it.categoryId == id || it.receipt?.contains(id) == true) }
                    if (!used) {
                        db.categories().all().firstOrNull { it.id == id }?.let { repo.deleteCategory(it) }
                        if (!id.startsWith("user:")) runCatching { notion.dropCategory(id) }
                    }
                }
            }
        }
        Step.Verb.SUB, Step.Verb.UNSUB -> {
            val was = db.subscriptions().all().associateBy { it.id }
            if (p.verb == Step.Verb.SUB) repo.markAsSubscription(tx(p.op))
            else db.subscriptions().update((was.values.firstOrNull { !it.dismissed && it.name == p.name && it.currency == p.currency } ?: throw AiException("Цієї підписки вже немає")).copy(dismissed = true))
            val now = db.subscriptions().all().filter { was[it.id] != it };
            { now.forEach { n -> db.subscriptions().update(was[n.id] ?: n.copy(dismissed = true)) } }
        }
        Step.Verb.SETTING -> {
            val was = repo.settings.current().options().firstOrNull { it.key == p.key }?.now ?: throw AiException("Немає такого налаштування")
            option(p.key!!, p.value!!);
            { option(p.key!!, was) }
        }
    }

    private suspend fun limit(c: CategoryEntity, cur: Currency, v: Long, main: Currency) {
        val now = db.categories().all().firstOrNull { it.id == c.id }?.withLimit(cur, v, main) ?: throw AiException("Немає такої категорії")
        db.categories().upsert(listOf(now))
        if (cur == main && now.fromNotion && notion.canWriteCategories()) runCatching { notion.updateCategory(now.id, now.name, now.budget) }
    }

    private suspend fun option(key: String, v: String) = repo.settings.run {
        when (key) {
            "design" -> setHomeStyle(v)
            "theme" -> setTheme(v)
            "snow" -> setSnow(v == "on")
            "offer_receipt_photo" -> setAskReceipt(v == "on")
            "confirm_records" -> setNotifyOnRecord(v == "on")
            "subscription_reminders" -> setSubReminders(v == "on")
            else -> throw AiException("Немає такого налаштування")
        }
    }
}
