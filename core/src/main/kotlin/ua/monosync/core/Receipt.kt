package ua.monosync.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

data class ReceiptItem(val name: String, val amount: Long, val category: String?)

class Payer(val id: String, val currency: Int, val last4: String?, val cash: Boolean)

/** Purchased items of one operation; [date] is YYYY-MM-DD. */
data class Receipt(val items: List<ReceiptItem>, val total: Long, val currency: Currency?, val store: String? = null, val date: String? = null, val time: String? = null, val cash: Boolean? = null, val last4: String? = null) {

    /** The lines give another sum than the printed total: something is missing or read twice. */
    val uneven get() = kotlin.math.abs(total - items.sumOf { it.amount }) > 100

    /** When it was bought, if the receipt says so and it is not in the future. */
    fun bought(now: LocalDateTime): LocalDateTime? {
        val d = date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        if (d > now.toLocalDate() || d < now.toLocalDate().minusYears(1)) return null
        val t = time?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
        if (d == now.toLocalDate()) return t?.let(d::atTime)?.takeIf { it <= now }
        return d.atTime(t ?: LocalTime.NOON)
    }

    /** The account it was paid from: the card printed on it, then cash, then one in the same currency. */
    fun payer(accounts: List<Payer>, now: String?): String? {
        fun fits(a: Payer) = currency == null || a.currency == currency.iso
        val picked = accounts.firstOrNull { it.id == now }
        last4?.let { n -> accounts.filter { it.last4 == n }.let { l -> (l.firstOrNull(::fits) ?: l.firstOrNull())?.let { return it.id } } }
        if (cash == true) accounts.firstOrNull { it.cash && fits(it) }?.let { return it.id }
        if (picked != null && fits(picked) && !(cash == false && picked.cash)) return picked.id
        return (accounts.firstOrNull { !it.cash && fits(it) } ?: accounts.firstOrNull(::fits) ?: picked)?.id
    }


    /** [spent] of the operation shared between categories; the parts always add up to it. */
    fun split(spent: Long, main: String?, currency: Currency): Map<String?, Long> {
        val sums = LinkedHashMap<String?, Long>()
        items.forEach { sums.merge(it.category ?: main, it.amount, Long::plus) }
        val sum = items.sumOf { it.amount }
        // Lines the photo missed stay in the category of the operation.
        if ((this.currency == null || this.currency == currency) && sum in 1 until spent) sums.merge(main, spent - sum, Long::plus)
        val parts = sums.filterValues { it > 0 }
        val all = parts.values.sum()
        if (spent <= 0 || all <= 0) return mapOf(main to spent)
        val out = parts.mapValuesTo(LinkedHashMap()) { (_, v) -> (spent.toBigInteger() * v.toBigInteger() / all.toBigInteger()).toLong() }
        val biggest = parts.maxByOrNull { it.value }!!.key
        out[biggest] = out.getValue(biggest) + spent - out.values.sum()
        return out
    }

    fun toJson(): String = buildJsonObject {
        put("total", total)
        currency?.let { put("currency", it.iso) }
        store?.let { put("store", it) }
        date?.let { put("date", it) }
        put("items", JsonArray(items.map { i -> buildJsonObject { put("n", i.name); put("a", i.amount); put("c", i.category) } }))
    }.toString()

    companion object {
        fun fromJson(s: String?): Receipt? = runCatching {
            val o = Json.parseToJsonElement(s!!) as JsonObject
            fun JsonObject.text(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
            fun JsonObject.num(k: String) = (this[k] as? JsonPrimitive)?.longOrNull
            Receipt(
                items = (o["items"] as JsonArray).map { it as JsonObject }.map { ReceiptItem(it.text("n")!!, it.num("a")!!, it.text("c")) },
                total = o.num("total")!!,
                currency = o.num("currency")?.let { Currency.byIso(it.toInt()) },
                store = o.text("store"),
                date = o.text("date"),
            )
        }.getOrNull()
    }
}

/** "Чек АТБ 2026-12-29", safe as a file name. */
fun Receipt?.fileName(word: String, day: java.time.LocalDate): String =
    listOfNotNull(word, this?.store?.map { if (it.isLetterOrDigit() || it in " -'.") it else ' ' }?.joinToString("")?.replace(Regex(" +"), " ")?.trim(' ', '.')?.take(40)?.ifEmpty { null }, "$day").joinToString(" ")
