package ua.monosync.desktop

import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ua.monosync.common.ChatHost
import ua.monosync.common.Undo
import ua.monosync.core.Currency
import ua.monosync.core.SubscriptionDetector
import ua.monosync.core.ai.AiException
import ua.monosync.core.ai.AiOption
import ua.monosync.core.ai.Chat
import ua.monosync.core.ai.Device
import ua.monosync.core.ai.Step

private val onOff = mapOf("on" to "Увімкнено", "off" to "Вимкнено")
private fun Boolean.flag() = if (this) "on" else "off"

internal fun AppState.options(): List<AiOption> = listOf(
    AiOption("design", "Дизайн", prefs.style, Style.entries.associate { it.id to it.title }),
    AiOption("theme", "Тема", prefs.mode, Mode.entries.associate { it.id to it.title }),
    AiOption("language", "Мова", prefs.lang, mapOf("system" to "Як у системі", "uk" to "Українська", "en" to "English")),
    AiOption("snow", "Сніг", prefs.snow.flag(), onOff),
    AiOption("offer_receipt_photo", "Пропонувати фото чека", prefs.askReceipt.flag(), onOff),
)

private fun AppState.option(key: String, v: String) {
    when (key) {
        "design" -> setStyle(Style.byId(v))
        "theme" -> setMode(Mode.byId(v))
        "language" -> setLang(v)
        "snow" -> updatePrefs { it.copy(snow = v == "on") }
        "offer_receipt_photo" -> updatePrefs { it.copy(askReceipt = v == "on") }
        else -> throw AiException("Немає такого налаштування")
    }
}

/** What the user confirmed in the chat. */
class PcHost(private val s: AppState) : ChatHost {
    override val device = Device.PC
    override suspend fun config() = s.aiConfig
    override suspend fun finance() = LocalFinance(s)
    override suspend fun load(): List<Chat> = Store.loadChats()
    override suspend fun save(all: List<Chat>) = Store.save(all)
    override suspend fun apply(s: Step): Undo = withContext(Dispatchers.Default) { this@PcHost.s.run(s) }
}

private fun AppState.run(p: Step): Undo {
    fun tx() = db.txs.firstOrNull { it.id == p.op } ?: throw AiException("Цієї операції вже немає")
    fun acc(id: String?) = account(id) ?: throw AiException("Цього рахунку вже немає")
    val cur = Currency.byIso(p.currency) ?: Currency.UAH
    return when (p.verb) {
        Step.Verb.ADD -> {
            val a = acc(p.account)
            val t = Tx(
                "own:" + UUID.randomUUID(), a.id, p.at, p.name.orEmpty(), amount = if (p.kind == "income") p.amount else -p.amount, currency = a.currency, kind = p.kind,
                transferId = p.to?.let { acc(it).id }, category = p.category.takeIf { p.kind == "expense" }, comment = p.comment, receipt = p.receipt, edited = true, tags = p.tags.orEmpty(),
            )
            saveTx(t);
            { removeTx(t.id) }
        }
        Step.Verb.EDIT -> {
            val was = tx()
            saveTx(
                was.copy(
                    description = p.name ?: was.description, amount = if (p.amount > 0) (if (was.amount < 0) -p.amount else p.amount) else was.amount,
                    category = p.category ?: was.category, time = if (p.at > 0) p.at else was.time, comment = p.comment ?: was.comment, note = if (p.comment != null) null else was.note, edited = true,
                    tags = (p.tags ?: was.tags) - setOfNotNull(p.category ?: was.category),
                ),
            );
            {
                db.txs.firstOrNull { it.id == was.id }?.let { n ->
                    val said = p.comment != null && n.comment == p.comment
                    val old = n.copy(
                        description = if (p.name != null && n.description == p.name) was.description else n.description,
                        amount = if (p.amount > 0 && abs(n.amount) == p.amount) was.amount else n.amount,
                        category = if (p.category != null && n.category == p.category) was.category else n.category,
                        time = if (p.at > 0 && n.time == p.at) was.time else n.time, comment = if (said) was.comment else n.comment, note = if (said && n.note == null) was.note else n.note,
                        tags = if (p.tags != null && n.tags == p.tags || p.category != null) was.tags else n.tags,
                    )
                    saveTx(if (old.copy(edited = was.edited) == was) was else old)
                }
            }
        }
        Step.Verb.DELETE -> { val was = tx(); removeTx(was.id); { bringBack(was) } }
        Step.Verb.BUDGET -> {
            val c = p.category!!; val was = budgets(cur)[c]
            setBudget(c, p.amount, cur);
            { setBudget(c, was, cur) }
        }
        Step.Verb.CASH -> {
            val was = db
            val id = setCash(cur, p.amount)
            val old = was.accounts.firstOrNull { it.id == id }
            val known = was.txs.mapTo(HashSet()) { it.id }
            val added = db.txs.filter { it.accountId == id && it.id !in known }.map { it.id };
            {
                added.forEach(::removeTx)
                if (old == null) { if (db.txs.none { it.accountId == id || it.transferId == id }) removeCash(id) } else if (old.hidden && account(id)?.hidden == false) toggleHidden(id)
            }
        }
        Step.Verb.ACCOUNT -> {
            val was = acc(p.account); val order = cards.map { it.id }
            p.name?.let { editCard(was.id, it, was.color, was.skin) }
            if (p.main) makePrimary(was.id);
            {
                account(was.id)?.let { saveCard(it.copy(name = was.name, renamed = was.renamed)) }
                if (p.main) reorder(order)
            }
        }
        Step.Verb.CATEGORY -> {
            val had = p.name in categories
            val n = addCategory(p.name!!);
            { if (!had && db.txs.none { it.category == n }) updatePrefs { it.copy(categories = it.categories - n) } }
        }
        Step.Verb.SUB, Step.Verb.UNSUB -> {
            val was = db
            if (p.verb == Step.Verb.SUB) markSub(tx())
            else saveSub(subRows(db).firstOrNull { !it.hidden && it.shown.name == p.name && it.shown.currencyIso == p.currency } ?: throw AiException("Цієї підписки вже немає"), hidden = true)
            val now = db;
            { restoreSubs(was, now) }
        }
        Step.Verb.SETTING -> {
            val was = options().first { it.key == p.key }.now
            option(p.key!!, p.value!!);
            { option(p.key!!, was) }
        }
    }
}
