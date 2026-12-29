package ua.monosync.core.ai

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ua.monosync.core.Currency
import ua.monosync.core.Payer
import ua.monosync.core.Receipt
import ua.monosync.core.ReceiptParts

/** A choice in the app's settings; [values] maps codes to labels. */
class AiOption(val key: String, val title: String, val now: String, val values: Map<String, String>)

/** Turns what the model asks for into checked steps for the user to confirm. There is no way here to delete an account. */
internal class Commands(private val data: FinanceData, private val zone: ZoneId = ZoneId.systemDefault()) {
    private val seen = ArrayList<AiTx>()
    val steps = ArrayList<Step>()

    /** A short id the model can repeat without mistakes. */
    fun ref(t: AiTx): String {
        val i = seen.indexOfFirst { it.id == t.id }
        if (i >= 0) seen[i] = t else seen += t
        return "op" + if (i >= 0) i + 1 else seen.size
    }

    private fun fail(why: String): Nothing = throw IllegalArgumentException(why)
    private fun JsonObject.text(k: String, max: Int = 120) = str(k)?.trim()?.take(max)?.takeIf { it.isNotEmpty() && it != "null" }
    private fun JsonObject.sum(k: String): Long? = str(k)?.replace(',', '.')?.replace(" ", "")?.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { if (abs(it) > 1e8) fail("the amount is too big") else (it * 100).roundToLong() }

    private suspend fun find(what: String): AiTx {
        val n = what.removePrefix("#").removePrefix("op").toIntOrNull()
        val t = n?.let { seen.getOrNull(it - 1) } ?: fail("no operation with id $what: call search_transactions first and take the id from there")
        val now = data.transactions(t.time, t.time + 1).firstOrNull { it.id == t.id } ?: data.transactions(0, Long.MAX_VALUE).firstOrNull { it.id == t.id } ?: fail("this operation is already deleted")
        seen[n - 1] = now
        return now
    }

    private suspend fun account(name: String?, currency: Currency?, jars: Boolean = false): AiAccount {
        val all = data.accounts()
        val fit = all.filter { jars || it.type != "jar" }
        if (name != null) return AppAction.find(fit, name) { it.name } ?: AppAction.find(fit, name.substringBefore(" (")) { it.name } ?: AppAction.find(all, name) { it.name }?.let { fail("«${it.name}» is a jar: operations go to cards and cash") }
            ?: fail("no single account called «$name». Accounts: ${all.joinToString { it.name }}. Ask the user which one if it is not clear")
        val same = fit.filter { currency == null || it.currency == currency }
        return same.firstOrNull { it.main } ?: same.firstOrNull { it.type != "cash" } ?: same.firstOrNull() ?: fail("the user has no account in ${currency?.code ?: "any currency"}; ask which card to use or give the amount in its currency")
    }

    private suspend fun category(name: String?): String? {
        name ?: return null
        val all = data.categories().keys + steps.filter { it.verb == Step.Verb.CATEGORY }.mapNotNull { it.name }
        return AppAction.find(all.toList(), name) { it } ?: fail("no category «$name». Pick one of: ${all.joinToString()}")
    }

    /** The other categories of an operation: names through a comma, "none" for an empty list. */
    private suspend fun more(o: JsonObject, main: String?): List<String>? {
        val s = o.text("more_categories", 300) ?: return null
        if (s.equals("none", true)) return emptyList()
        return s.split(',', ';').filter { it.isNotBlank() }.mapNotNull { category(it.trim()) }.distinct() - setOfNotNull(main)
    }

    private fun moment(o: JsonObject, old: Long? = null): Long? {
        val day = o.text("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() ?: fail("date must be YYYY-MM-DD") }
        val clock = o.text("time")?.let { runCatching { LocalTime.parse(it.padStart(5, '0')) }.getOrNull() ?: fail("time must be HH:MM") }
        if (day == null && clock == null) return null
        val now = Instant.now().atZone(zone)
        val base = old?.let { Instant.ofEpochMilli(it).atZone(zone) }
        val d = day ?: base?.toLocalDate() ?: now.toLocalDate()
        val t = clock ?: base?.toLocalTime() ?: if (d == now.toLocalDate()) return now.toInstant().toEpochMilli() else LocalTime.NOON
        val at = d.atTime(t).atZone(zone).toInstant().toEpochMilli()
        if (at > System.currentTimeMillis() + 10 * 60_000) fail("this moment is in the future; only what already happened can be recorded")
        if (d.isBefore(now.toLocalDate().minusYears(5))) fail("the date is too far in the past")
        return at
    }

    private fun put(s: Step): String {
        if (steps.size >= MAX) fail("no more than $MAX changes at once; tell the user to confirm these first")
        if (steps.any { it.copy(at = 0, rows = emptyList(), twin = null) == s.copy(at = 0, rows = emptyList(), twin = null) && abs(it.at - s.at) < 60_000 }) fail("exactly this is already prepared; for two equal operations give them different time")
        if (s.verb == Step.Verb.DELETE && steps.count { it.verb == Step.Verb.DELETE } >= MAX_DELETE) fail("no more than $MAX_DELETE operations can be deleted at once")
        steps += s
        return "Prepared, NOT saved yet. The app itself shows the user a card with all the details and the buttons Yes and No. Answer with one short sentence and do not repeat the details. Never say it is done."
    }

    private fun row(label: String, value: String?, was: String? = null, own: Boolean = false, time: Boolean = false) = value?.let { Step.Row(label, it, was, time, own) }

    private suspend fun twin(kind: String, amount: Long, cur: Currency, at: Long): Step.Row? {
        val t = data.twin(kind, amount, cur, at) ?: return null
        return Step.Row(t.description, t.time.toString(), time = true)
    }

    suspend fun run(tool: String, o: JsonObject): String? = when (tool) {
        "add_operation" -> {
            val kind = o.text("kind")?.lowercase().let { if (it == "income" || it == "transfer") it else "expense" }
            val amount = o.sum("amount")?.let(::abs)?.takeIf { it > 0 } ?: fail("the amount is missing; ask the user")
            val cur = o.text("currency")?.let { Currency.byCode(it) ?: Currency.bySymbol(it) ?: fail("unknown currency $it") }
            val from = account(o.text("account"), cur, jars = kind == "transfer")
            if (cur != null && from.currency != cur) fail("«${from.name}» is in ${from.currency.code}, the amount is in ${cur.code}: give the amount in ${from.currency.code} or pick another account")
            val to = if (kind != "transfer") null else account(o.text("to_account") ?: fail("a transfer needs to_account"), null, jars = true)
            if (to != null && to.id == from.id) fail("both accounts are the same")
            if (to != null && to.currency != from.currency) fail("a transfer between currencies needs both sums: offer the button \"add\" with kind transfer instead")
            val at = moment(o) ?: System.currentTimeMillis()
            val cat = if (kind == "expense") category(o.text("category")) else null
            val name = o.text("name") ?: when (kind) { "income" -> "Надходження"; "transfer" -> "Переказ"; else -> "Витрата" }
            val comment = o.text("comment", 300)
            val tags = if (kind == "expense") more(o, cat)?.takeIf { it.isNotEmpty() } else null
            put(
                Step(
                    Step.Verb.ADD, kind, amount, from.currency.iso, name, cat, from.id, to?.id, at, comment, twin = twin(kind, amount, from.currency, at), seen = "", tags = tags,
                    rows = listOfNotNull(
                        row("Назва", name, own = true), row(if (to != null) "З рахунку" else "Рахунок", from.name, own = true), row("На рахунок", to?.name, own = true),
                        row("Категорія", cat), row("Ще категорії", tags?.joinToString()), row("Дата", at.toString(), time = true), row("Коментар", comment, own = true),
                    ),
                ),
            )
        }
        "edit_operation" -> {
            val t = find(o.text("id") ?: fail("the id is missing"))
            val name = o.text("name")?.takeIf { it != t.description }
            val amount = o.sum("amount")?.let(::abs)?.takeIf { it > 0 && it != abs(t.amount) }
            val cat = o.text("category")?.let { if (t.transfer || t.amount > 0) fail("only expenses have a category") else category(it) }?.takeIf { it != t.category }
            val at = moment(o, t.time)?.takeIf { it != t.time }
            val comment = o.text("comment", 300)?.takeIf { it != t.comment }
            val tags = more(o, cat ?: t.category)?.also { if (t.transfer || t.amount > 0) fail("only expenses have a category") }?.takeIf { it != t.tags }
            if (listOf(name, amount, cat, at, comment, tags).all { it == null }) fail("nothing changes: these values are already there")
            if (t.transfer && amount != null) fail("the sum of a transfer is changed by hand: open the operation with a button")
            put(
                Step(
                    Step.Verb.EDIT, amount = amount ?: 0, currency = t.currency.iso, name = name, category = cat, at = at ?: 0, comment = comment, op = t.id, seen = t.print(), opAt = t.time, tags = tags,
                    rows = listOfNotNull(
                        row("Операція", t.description, own = true), row("Назва", name, t.description, own = true),
                        row("Сума", amount?.let { ua.monosync.core.Money.format(it, t.currency) }, ua.monosync.core.Money.format(abs(t.amount), t.currency)),
                        row("Категорія", cat, t.category), row("Ще категорії", tags?.joinToString()?.ifEmpty { "—" }, t.tags.joinToString().ifEmpty { null }), row("Дата", at?.toString(), t.time.toString(), time = true), row("Коментар", comment, t.comment, own = true),
                    ),
                ),
            )
        }
        "delete_operation" -> {
            val t = find(o.text("id") ?: fail("the id is missing"))
            put(
                Step(
                    Step.Verb.DELETE, if (t.transfer) "transfer" else if (t.amount > 0) "income" else "expense", abs(t.amount), t.currency.iso, op = t.id, seen = t.print(), opAt = t.time,
                    rows = listOfNotNull(row("Назва", t.description, own = true), row("Рахунок", t.account, own = true), row("Дата", t.time.toString(), time = true)),
                ),
            )
        }
        "add_receipt" -> {
            val r = receipt?.invoke((o.arr("photos")?.mapNotNull { (it as? JsonPrimitive)?.content } ?: listOfNotNull(o.str("photo"))).mapNotNull { it.toDoubleOrNull()?.toInt() }.distinct().take(ReceiptParts.MAX).ifEmpty { listOf(1) }) ?: fail("there is no such photo in the chat; ask the user to attach it with the paperclip")
            val all = data.accounts().filter { it.type != "jar" }
            val given = o.text("account")?.let { account(it, null) }
            val acc = given ?: all.firstOrNull { it.id == r.payer(all.map { a -> Payer(a.id, a.currency.iso, a.last4, a.type == "cash") }, all.firstOrNull { a -> a.main }?.id) } ?: account(null, r.currency)
            if (r.currency != null && r.currency != acc.currency) fail("the receipt is in ${r.currency.code}, «${acc.name}» is in ${acc.currency.code}: ask the user which card was used and how much was charged")
            val at = r.bought(java.time.LocalDateTime.now(zone))?.atZone(zone)?.toInstant()?.toEpochMilli() ?: System.currentTimeMillis()
            val names = data.categories().entries.associate { it.value to it.key }
            val cat = r.split(r.total, null, acc.currency).filterKeys { it != null }.maxByOrNull { it.value }?.key?.let(names::get)
            val name = r.store ?: "Витрата"
            put(
                Step(
                    Step.Verb.ADD, "expense", r.total, acc.currency.iso, name, cat, acc.id, at = at, receipt = r.toJson(), twin = twin("expense", r.total, acc.currency, at), seen = "",
                    rows = listOfNotNull(
                        row("Назва", name, own = true), row("Рахунок", acc.name, own = true), row("Категорія", cat), row("Дата", at.toString(), time = true),
                        row("Чек", r.items.take(4).joinToString { it.name } + if (r.items.size > 4) " +${r.items.size - 4}" else "", own = true),
                    ),
                ),
            )
        }
        "set_budget" -> {
            val cat = category(o.text("category") ?: fail("the category is missing"))!!
            val amount = o.sum("amount")?.takeIf { it >= 0 } ?: fail("the amount is missing")
            val cur = o.text("currency")?.let { Currency.byCode(it) ?: Currency.bySymbol(it) ?: fail("unknown currency $it") } ?: data.budgetCurrency()
            val was = data.budgets().firstOrNull { it.category == cat && it.currency == cur }?.limit
            if (was == amount || was == null && amount == 0L) fail("the limit is already like that")
            put(Step(Step.Verb.BUDGET, amount = amount, currency = cur.iso, category = cat, seen = was.toString(), rows = listOfNotNull(row("Категорія", cat), was?.let { row("Було", ua.monosync.core.Money.format(it, cur)) })))
        }
        "set_cash" -> {
            val cur = Currency.byCode(o.text("currency") ?: "UAH") ?: fail("unknown currency")
            val amount = o.sum("amount")?.takeIf { it >= 0 } ?: fail("the amount is missing")
            val was = data.accounts().firstOrNull { it.type == "cash" && it.currency == cur }
            if (was?.balance == amount) fail("the balance is already like that")
            put(Step(Step.Verb.CASH, amount = amount, currency = cur.iso, account = was?.id, seen = was?.balance.toString(), rows = listOfNotNull(row("Рахунок", was?.name ?: "Нова картка готівки", own = was != null), was?.balance?.let { row("Було", ua.monosync.core.Money.format(it, cur)) })))
        }
        "edit_account" -> {
            val a = account(o.text("account") ?: fail("the account is missing"), null, jars = true)
            val name = o.text("name", 40)?.takeIf { it != a.name }
            val main = o.str("main") == "true" && !a.main && a.type != "jar"
            if (name == null && !main) fail("nothing changes")
            put(Step(Step.Verb.ACCOUNT, name = name, account = a.id, main = main, rows = listOfNotNull(if (name != null) row("Назва", name, a.name, own = true) else row("Картка", a.name, own = true), if (main) row("Головна картка", "Так") else null)))
        }
        "add_category" -> {
            val name = o.text("name", 32) ?: fail("the name is missing")
            if (data.categories().keys.any { it.equals(name, true) }) fail("this category already exists")
            put(Step(Step.Verb.CATEGORY, name = name, rows = listOfNotNull(row("Назва", name, own = true))))
        }
        "mark_subscription" -> {
            val t = find(o.text("id") ?: fail("the id is missing"))
            if (t.transfer || t.amount > 0) fail("only an expense can be a subscription")
            put(Step(Step.Verb.SUB, currency = t.currency.iso, op = t.id, rows = listOfNotNull(row("Назва", t.description, own = true), row("Сума", ua.monosync.core.Money.format(-t.amount, t.currency)))))
        }
        "hide_subscription" -> {
            val all = data.subscriptions()
            val s = AppAction.find(all, o.text("name")) { it.name } ?: fail("no such subscription. There are: ${all.joinToString { it.name }}")
            put(Step(Step.Verb.UNSUB, name = s.name, currency = s.currency.iso, rows = listOfNotNull(row("Назва", s.name, own = true), row("Сума", ua.monosync.core.Money.format(s.amount, s.currency)))))
        }
        "change_setting" -> {
            val all = data.options()
            val op = all.firstOrNull { it.key == o.text("setting")?.lowercase() } ?: fail("settings: ${all.joinToString { it.key }}")
            val v = o.text("value")?.lowercase()?.takeIf { it in op.values } ?: fail("${op.key} can be: ${op.values.keys.joinToString()}")
            if (v == op.now) fail("it is already like that")
            put(Step(Step.Verb.SETTING, key = op.key, value = v, rows = listOfNotNull(row(op.title, op.values.getValue(v), op.values[op.now]))))
        }
        else -> null
    }

    /** Reads one receipt from the photos with these numbers. */
    var receipt: ((List<Int>) -> Receipt?)? = null

    companion object {
        const val MAX = 20
        const val MAX_DELETE = 5
        private const val S = """{"type":"string"}"""
        private const val N = """{"type":"number"}"""
        private const val DATE = """{"type":"string","description":"YYYY-MM-DD, empty for now"}"""
        private const val TIME = """{"type":"string","description":"HH:MM, empty if unknown"}"""
        private const val ID = """{"type":"string","description":"The id from search_transactions, like op3"}"""

        val TOOLS = listOf(
            AiTool(
                "add_operation", "Prepares a new expense, income or transfer between own accounts. Call it when the user says they paid, bought, got or moved money, once for each operation. Leave a field empty when the user did not say it.",
                schema(
                    "kind" to """{"type":"string","enum":["expense","income","transfer"]}""", "amount" to """{"type":"number","description":"Positive, in units of the currency"}""",
                    "currency" to """{"type":"string","description":"ISO code when the user named it, else empty"}""", "name" to """{"type":"string","description":"Shop or what it was for, short, as the user would write it"}""",
                    "category" to """{"type":"string","description":"The best match from the user's categories; for an expense always pick one. It is the main one, limits and analytics count it"}""", "more_categories" to """{"type":"string","description":"Other categories the user named for the same purchase, through a comma, else empty"}""", "account" to """{"type":"string","description":"Exact account name; empty for the main card"}""",
                    "to_account" to """{"type":"string","description":"Only for a transfer"}""", "date" to DATE, "time" to TIME, "comment" to S,
                ),
            ),
            AiTool("add_receipt", "Prepares an expense with all the lines from a photo of a receipt attached to this chat.", schema("photos" to """{"type":"array","items":{"type":"integer"},"description":"Number of the photo in the last message with photos, from 1. Several numbers, top to bottom, only when they are parts of one long receipt; different receipts need separate calls"}""", "account" to """{"type":"string","description":"Account name if the user said it, else empty"}""")),
            AiTool("edit_operation", "Prepares a change of an existing operation. Fields that stay as they are: empty string, amount 0.", schema("id" to ID, "name" to S, "amount" to N, "category" to S, "more_categories" to """{"type":"string","description":"The whole new list of other categories through a comma, none to clear it, empty to keep it"}""", "date" to """{"type":"string","description":"YYYY-MM-DD or empty"}""", "time" to TIME, "comment" to S)),
            AiTool("delete_operation", "Prepares deleting one operation. Only when the user directly asks to delete it.", schema("id" to ID)),
            AiTool("set_budget", "Prepares a monthly limit for a category; amount 0 removes the limit.", schema("category" to S, "amount" to N, "currency" to """{"type":"string","description":"ISO code or empty"}""")),
            AiTool("set_cash", "Prepares the balance of the cash account in this currency; creates the account when there is none.", schema("currency" to S, "amount" to N)),
            AiTool("edit_account", "Prepares a new name for a card or jar, or makes a card the main one.", schema("account" to S, "name" to """{"type":"string","description":"New name or empty"}""", "main" to """{"type":"boolean"}""")),
            AiTool("add_category", "Prepares a new spending category. Only when the user asks for it.", schema("name" to S)),
            AiTool("mark_subscription", "Prepares counting an expense as a monthly subscription.", schema("id" to ID)),
            AiTool("hide_subscription", "Prepares removing a wrongly detected or cancelled subscription from the list. It does not cancel the service itself.", schema("name" to S)),
            AiTool("change_setting", "Prepares a change of an app setting. app_status shows the settings and their possible values.", schema("setting" to S, "value" to S)),
        )
    }
}
