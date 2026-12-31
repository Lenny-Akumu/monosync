package ua.monosync.core.ai

import kotlin.math.roundToLong
import kotlinx.serialization.json.JsonObject
import ua.monosync.core.Currency

/** A button under an answer. Nothing happens until the user taps it. */
data class AppAction(
    val verb: Verb,
    val label: String,
    val page: String? = null,
    val account: String? = null,
    val kind: String? = null,
    val amount: Long? = null,
    val name: String? = null,
    val category: String? = null,
    val currency: Currency? = null,
    val year: Int? = null,
) {
    /** The year in money is shown as its banner, not as a button. */
    val isYear get() = verb == Verb.OPEN && page == "year"

    enum class Verb { ADD, SCAN, OPERATIONS, CARD, BUDGET, SYNC, OPEN, ASK }

    companion object {
        val PAGES = mapOf(
            "home" to "Головна", "operations" to "Операції", "analytics" to "Аналітика", "cards" to "Картки", "jars" to "Банки", "loans" to "Кредити", "marks" to "Мітки", "debts" to "Мені винні",
            "subscriptions" to "Підписки", "budgets" to "Бюджети", "categories" to "Категорії та правила", "banks" to "Мої банки", "settings" to "Налаштування",
            "appearance" to "Оформлення", "drive" to "Google Drive", "devices" to "Синхронізація пристроїв", "notion" to "Notion", "ai" to "Налаштування ШІ", "errors" to "Журнал помилок",
            "week" to "Статистика за тиждень", "year" to "Рік у грошах", "export" to "Експорт у файл", "backup" to "Резервна копія", "salary" to "Зарплата", "rates" to "Конвертер валют",
        )

        fun of(o: JsonObject, card: String?): AppAction? {
            fun text(k: String, max: Int = 80) = o.str(k)?.trim()?.take(max)?.takeIf { it.isNotEmpty() }
            val verb = when (text("do")?.lowercase()) {
                "add" -> Verb.ADD
                "scan" -> Verb.SCAN
                "operations" -> Verb.OPERATIONS
                "card" -> Verb.CARD
                "budget" -> Verb.BUDGET
                "sync" -> Verb.SYNC
                "open" -> Verb.OPEN
                "ask" -> Verb.ASK
                else -> return null
            }
            val page = text("page")?.lowercase()
            val amount = o.str("amount")?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it > 0 && it < 1e10 }?.let { (it * 100).roundToLong() }
            val category = text("category")
            val account = text("account") ?: card
            when (verb) {
                Verb.OPEN -> if (page !in PAGES) return null
                Verb.BUDGET -> if (amount == null || category == null) return null
                Verb.CARD -> if (account == null) return null
                Verb.ASK -> if (text("label") == null) return null
                else -> Unit
            }
            val label = text("label", if (verb == Verb.ASK) 70 else 40) ?: when (verb) {
                Verb.ADD -> "Додати операцію"
                Verb.SCAN -> "Сканувати чек"
                Verb.OPERATIONS -> "Показати операції"
                Verb.CARD -> "Налаштувати картку"
                Verb.BUDGET -> "Поставити ліміт"
                Verb.SYNC -> "Синхронізувати"
                Verb.OPEN -> PAGES.getValue(page!!)
                Verb.ASK -> ""
            }
            return AppAction(
                verb, label, page, account, text("kind")?.lowercase()?.takeIf { it == "expense" || it == "income" || it == "transfer" }, amount, text("name", 120), category,
                text("currency")?.uppercase()?.let { c -> Currency.entries.firstOrNull { it.code == c } },
                text("year")?.toDoubleOrNull()?.toInt()?.takeIf { it in 2000..2100 },
            )
        }

        /** The exact name first, then the only one that contains it. */
        fun <T> find(list: List<T>, name: String?, title: (T) -> String): T? {
            val n = name?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return list.firstOrNull { title(it).trim().equals(n, true) } ?: list.filter { title(it).contains(n, true) }.singleOrNull()
        }
    }
}
