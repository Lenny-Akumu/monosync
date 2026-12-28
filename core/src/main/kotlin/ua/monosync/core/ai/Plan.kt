package ua.monosync.core.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import ua.monosync.core.Currency
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/** One change the AI prepared. Nothing is saved until the user says yes. */
@Serializable
data class Step(
    val verb: Verb,
    val kind: String = "expense",
    val amount: Long = 0,
    val currency: Int = 980,
    val name: String? = null,
    val category: String? = null,
    val account: String? = null,
    val to: String? = null,
    val at: Long = 0,
    val comment: String? = null,
    /** Id of the operation that changes. */
    val op: String? = null,
    val main: Boolean = false,
    val key: String? = null,
    val value: String? = null,
    val receipt: String? = null,
    val rows: List<Row> = emptyList(),
    /** An operation that looks the same: its name and time. */
    val twin: Row? = null,
    /** What was there when the step was prepared, and when the changed operation took place. */
    val seen: String? = null,
    val opAt: Long = 0,
    /** Categories next to the main one; null leaves them as they are. */
    val tags: List<String>? = null,
) {
    @Serializable
    enum class Verb { ADD, EDIT, DELETE, BUDGET, CASH, ACCOUNT, CATEGORY, SUB, UNSUB, SETTING }

    /** A line of the summary; [time] says that the values are moments, [own] that they are the user's words. */
    @Serializable
    data class Row(val label: String, val value: String, val was: String? = null, val time: Boolean = false, val own: Boolean = false)

    val title: String get() = when (verb) {
        Verb.ADD -> when (kind) { "income" -> "Нове надходження"; "transfer" -> "Новий переказ"; else -> "Нова витрата" }
        Verb.EDIT -> "Змінити операцію"
        Verb.DELETE -> "Видалити операцію"
        Verb.BUDGET -> if (amount > 0) "Ліміт на місяць" else "Прибрати ліміт"
        Verb.CASH -> "Залишок готівки"
        Verb.ACCOUNT -> "Змінити картку"
        Verb.CATEGORY -> "Нова категорія"
        Verb.SUB -> "Додати в підписки"
        Verb.UNSUB -> "Прибрати з підписок"
        Verb.SETTING -> "Змінити налаштування"
    }

    /** The big figure of the summary, signed the way the user sees it in the list. */
    val sum: Long? get() = when (verb) {
        Verb.ADD, Verb.DELETE -> if (kind == "expense") -amount else amount
        Verb.BUDGET, Verb.CASH -> amount.takeIf { verb == Verb.CASH || it > 0 }
        else -> null
    }
}

@Serializable
data class Plan(val steps: List<Step>, val state: State = State.WAIT, val id: String = UUID.randomUUID().toString()) {
    /** STALE: the data has changed since the card was made. */
    @Serializable
    enum class State { WAIT, DONE, UNDONE, NO, OLD, STALE }

    /** What the user may want to correct. */
    val doubts: List<String> get() = buildList {
        val adds = steps.filter { it.verb == Step.Verb.ADD }
        if (steps.any { it.sum != null || it.verb == Step.Verb.EDIT }) add("Сума")
        if (adds.isNotEmpty()) { add("Рахунок"); if (adds.any { it.kind == "expense" }) add("Категорія"); add("Дата"); add("Назва") }
    }

    /** For the model: what the card holds. */
    fun brief(zone: ZoneId = ZoneId.systemDefault()) = steps.joinToString("; ") { s ->
        fun at(v: String) = v.toLongOrNull()?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime().toString().take(16) } ?: v
        s.title + s.sum?.let { " " + ua.monosync.core.Money.format(it, Currency.byIso(s.currency)) }.orEmpty() +
            s.rows.joinToString("") { r -> ", ${r.label}: " + (r.was?.let { (if (r.time) at(it) else it) + " → " }.orEmpty()) + if (r.time) at(r.value) else r.value }
    }
}

internal fun AiTx.print() = "$amount|${currency.iso}|$time|$description|$category|$comment" + if (tags.isEmpty()) "" else "|$tags"

/** An operation with the same sum around the same time. */
internal suspend fun FinanceData.twin(kind: String, amount: Long, cur: Currency, at: Long): AiTx? {
    if (kind == "transfer") return null
    val signed = if (kind == "income") amount else -amount
    val gap = 36 * 3600_000L
    return transactions(at - gap, at + gap).firstOrNull { !it.transfer && it.amount == signed && it.currency == cur }
}

/** Nothing that the card relies on has changed since it was made. */
suspend fun FinanceData.fits(p: Plan): Boolean = p.steps.all { s ->
    val cur = Currency.byIso(s.currency) ?: Currency.UAH
    when (s.verb) {
        Step.Verb.ADD -> s.twin != null || s.seen == null || twin(s.kind, s.amount, cur, s.at) == null
        Step.Verb.EDIT, Step.Verb.DELETE -> s.seen == null || transactions(s.opAt, s.opAt + 1).firstOrNull { it.id == s.op }?.print() == s.seen
        Step.Verb.CASH -> s.seen == null || s.seen == accounts().firstOrNull { it.type == "cash" && it.currency == cur }?.balance.toString()
        Step.Verb.BUDGET -> s.seen == null || s.seen == budgets().firstOrNull { it.category == s.category && it.currency == cur }?.limit.toString()
        else -> true
    }
}

@Serializable
data class ChatLine(val mine: Boolean, val text: String, val error: Boolean = false, val files: List<String> = emptyList(), val plan: Plan? = null, @Transient val photos: List<ByteArray> = emptyList())

@Serializable
data class Chat(val id: String, val title: String, val at: Long, val lines: List<ChatLine>)

object Chats {
    const val MAX = 60
    private const val LINES = 200

    fun title(lines: List<ChatLine>): String {
        val l = lines.firstOrNull { it.mine } ?: return ""
        return l.text.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(60) ?: l.files.firstOrNull().orEmpty()
    }

    fun put(all: List<Chat>, id: String, lines: List<ChatLine>, now: Long): List<Chat> {
        val rest = all.filter { it.id != id }
        if (lines.none { it.mine }) return rest
        return (listOf(Chat(id, title(lines), now, lines.takeLast(LINES))) + rest).sortedByDescending { it.at }.take(MAX)
    }

    /** Question and answer pairs the model can go on from; failed questions are left out. */
    fun turns(lines: List<ChatLine>): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        lines.forEachIndexed { i, l ->
            val a = lines.getOrNull(i + 1) ?: return@forEachIndexed
            if (!l.mine || a.mine || a.error) return@forEachIndexed
            val done = when (a.plan?.state) {
                Plan.State.DONE -> "\n[The user confirmed, the changes were saved.]"
                null -> ""
                else -> "\n[These changes were not saved.]"
            }
            val card = a.plan?.let { "\n[Card: ${it.brief()}]" }.orEmpty()
            out += (l.text + l.files.joinToString("") { "\n[File: $it]" }) to (a.text + card + done).ifBlank { "…" }
        }
        return out.takeLast(12)
    }
}

/** A file given to the AI: pictures as JPEG, everything else as text. */
class AiFile(val name: String, val photos: List<ByteArray> = emptyList(), val text: String? = null) {
    companion object {
        const val MAX_FILES = 5
        const val MAX_PAGES = 5
        const val MAX_BYTES = 20 * 1024 * 1024
        private const val MAX_TEXT = 60_000

        val TEXT = setOf("csv", "txt", "tsv", "json", "xml", "md", "log", "html", "htm")
        val PHOTO = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic")

        fun ext(name: String) = name.substringAfterLast('.', "").lowercase()

        /** Tables and texts; null when it is a picture, a PDF or something unknown. */
        fun text(name: String, bytes: ByteArray): AiFile? {
            val body = when (ext(name)) {
                "xlsx" -> runCatching { ua.monosync.core.Xlsx.read(bytes) }.getOrElse { throw AiException("Не вдалося прочитати файл") }
                    .joinToString("\n") { r -> r.joinToString("\t").trimEnd() }
                in TEXT -> bytes.decodeToString().let { if ('\uFFFD' in it) String(bytes, charset("windows-1251")) else it }.removePrefix("\uFEFF")
                else -> return null
            }
            return AiFile(name, text = if (body.length > MAX_TEXT) body.take(MAX_TEXT) + "\n[the rest is cut]" else body)
        }
    }
}
