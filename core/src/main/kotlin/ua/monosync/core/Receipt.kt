package ua.monosync.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

data class ReceiptItem(val name: String, val amount: Long, val category: String?)

/** Purchased items of one operation; [date] is YYYY-MM-DD. */
data class Receipt(val items: List<ReceiptItem>, val total: Long, val currency: Currency?, val store: String? = null, val date: String? = null) {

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
