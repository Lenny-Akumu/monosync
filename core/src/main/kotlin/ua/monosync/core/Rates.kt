package ua.monosync.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import ua.monosync.core.sync.syncJson
import java.io.File
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class RateFrom(val title: String) { MONO("monobank"), NBU("НБУ"), WORLD("Світовий курс") }

/** One [a] costs [buy] of [b] when it is sold to the source and [sell] when it is bought there. */
@Serializable
class RatePair(val a: String, val b: String, val buy: Double, val sell: Double = buy)

/** [at] is when it was loaded, [day] the date of the source itself, [next] when new numbers are promised. */
@Serializable
class RateTable(val from: RateFrom, val at: Long, val pairs: List<RatePair>, val day: Long? = null, val next: Long = 0) {
    private val map by lazy { pairs.associateBy { it.a to it.b } }
    private val hub by lazy { (pairs.map { it.a } + pairs.map { it.b }).groupingBy { it }.eachCount().maxByOrNull { it.value }?.key }
    val codes: Set<String> by lazy { pairs.flatMapTo(LinkedHashSet()) { listOf(it.a, it.b) } }

    private fun direct(a: String, b: String) = map[a to b]?.buy ?: map[b to a]?.let { 1 / it.sell }

    /** How much [b] one [a] gives. */
    fun price(a: String, b: String): Double? {
        if (a == b) return 1.0
        direct(a, b)?.let { return it }
        val h = hub ?: return null
        return (direct(a, h) ?: return null) * (direct(h, b) ?: return null)
    }

    /** How much [b] is paid for one [a]. */
    fun cost(a: String, b: String): Double? = price(b, a)?.let { 1 / it }
}

/** What has been loaded and the pair the user looked at last. */
@Serializable
data class RateBook(val tables: List<RateTable> = emptyList(), val a: String = "EUR", val b: String = "UAH", val pick: RateFrom? = null) {
    fun table(f: RateFrom) = tables.firstOrNull { it.from == f }
    fun shown(mono: Boolean) = RateFrom.entries.filter { it != RateFrom.MONO || mono }
    /** The chosen source, otherwise the first one that has loaded. */
    fun best(mono: Boolean): RateTable? = shown(mono).let { l -> l.firstOrNull { it == pick }?.let(::table) ?: l.firstNotNullOfOrNull(::table) }
}

object Rates {
    const val MONO = "https://api.monobank.ua/bank/currency"
    const val NBU = "https://bank.gov.ua/NBUStatService/v1/statdirectory/exchangenew?json"
    const val WORLD = "https://open.er-api.com/v6/latest/USD"
    /** Asked for by the terms of the world rates. */
    const val WORLD_SITE = "https://www.exchangerate-api.com"
    val popular = listOf("UAH", "EUR", "USD", "PLN", "GBP", "CHF", "CZK", "NOK", "SEK", "DKK", "RON", "HUF", "TRY", "GEL", "MDL", "CAD", "JPY")

    private val codes by lazy { java.util.Currency.getAvailableCurrencies().associate { it.numericCode to it.currencyCode } + Currency.entries.associate { it.iso to it.code } }
    private fun JsonObject.num(k: String) = (this[k] as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0 && it.isFinite() }

    fun parse(from: RateFrom, text: String, now: Long): RateTable = when (from) {
        RateFrom.MONO -> {
            val rows = syncJson.parseToJsonElement(text).jsonArray.map { it.jsonObject }
            val pairs = rows.mapNotNull { r ->
                val cross = r.num("rateCross")
                val buy = r.num("rateBuy") ?: cross ?: return@mapNotNull null
                RatePair(codes[r.num("currencyCodeA")?.toInt()] ?: return@mapNotNull null, codes[r.num("currencyCodeB")?.toInt()] ?: return@mapNotNull null, buy, r.num("rateSell") ?: cross ?: buy)
            }
            RateTable(from, now, pairs)
        }
        RateFrom.NBU -> {
            val rows = syncJson.parseToJsonElement(text).jsonArray.map { it.jsonObject }
            val day = rows.firstNotNullOfOrNull { r -> r["exchangedate"]?.jsonPrimitive?.contentOrNull }?.let { s -> runCatching { LocalDate.parse(s, DateTimeFormatter.ofPattern("dd.MM.yyyy")) }.getOrNull() }
            RateTable(from, now, rows.mapNotNull { r -> RatePair(r["cc"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null, "UAH", r.num("rate") ?: return@mapNotNull null) }, day?.toEpochDay())
        }
        RateFrom.WORLD -> {
            val o = syncJson.parseToJsonElement(text).jsonObject
            val base = o["base_code"]!!.jsonPrimitive.content
            val rates = o["rates"]!!.jsonObject
            val at = o.num("time_last_update_unix")?.let { java.time.Instant.ofEpochSecond(it.toLong()).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay() }
            RateTable(from, now, rates.keys.filter { it != base }.mapNotNull { c -> rates.num(c)?.let { RatePair(base, c, it) } }, at, (o.num("time_next_update_unix")?.toLong() ?: 0) * 1000)
        }
    }.also { require(it.pairs.isNotEmpty()) }

    fun symbol(code: String) = Currency.byCode(code)?.symbol?.takeIf { s -> Currency.entries.count { it.symbol == s } == 1 } ?: code

    fun name(code: String, locale: Locale): String =
        runCatching { java.util.Currency.getInstance(code).getDisplayName(locale) }.getOrDefault(code).replaceFirstChar { it.uppercase() }

    /** The rate itself: more digits for a small one. */
    fun rate(v: Double): String = text(v, if (v >= 10) 2 else 4).let { s -> if (v >= 0.01 && v < 10 && s.endsWith("00")) s.dropLast(2) else s }
    fun sum(v: Double): String = text(v, 2)

    private fun text(v: Double, digits: Int): String {
        val d = BigDecimal(v)
        val r = if (v > 0 && v < 0.01) d.round(MathContext(3)) else d.setScale(digits, RoundingMode.HALF_UP)
        val (whole, rest) = r.toPlainString().let { it.substringBefore('.') to it.substringAfter('.', "") }
        return whole.reversed().chunked(3).joinToString("\u00A0").reversed() + if (rest.isEmpty()) "" else ",$rest"
    }
}

/** Loads the rates when they get old and keeps the last ones for the time without a network. */
class RateKeeper(private val file: File, private val get: (String) -> String, private val changed: (RateBook) -> Unit = {}) {
    @Volatile var book: RateBook = runCatching { syncJson.decodeFromString<RateBook>(file.readText()) }.getOrDefault(RateBook())
        private set
    private val tried = HashMap<RateFrom, Long>()
    private val line = Any()

    @Synchronized private fun save(f: (RateBook) -> RateBook) {
        book = f(book)
        runCatching {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(syncJson.encodeToString(RateBook.serializer(), book)); tmp.copyTo(file, true); tmp.delete()
        }
        changed(book)
    }

    fun pick(a: String, b: String, from: RateFrom?) = save { it.copy(a = a, b = b, pick = from) }

    private fun old(f: RateFrom, now: Long, asked: Boolean): Boolean {
        if (now - (tried[f] ?: 0) in 0 until MINUTE) return false
        val t = book.table(f) ?: return true
        if (t.at > now) return true
        return when (f) {
            RateFrom.MONO -> now - t.at >= if (asked) MINUTE else 5 * MINUTE
            RateFrom.NBU -> now - t.at >= if (asked) MINUTE else 60 * MINUTE
            RateFrom.WORLD -> now >= t.next && now - t.at >= 60 * MINUTE
        }
    }

    /** False when something had to be loaded and could not be. */
    fun refresh(mono: Boolean, asked: Boolean = false, now: Long = System.currentTimeMillis()): Boolean = synchronized(line) {
        var ok = true
        book.shown(mono).filter { old(it, now, asked) }.forEach { f ->
            tried[f] = now
            runCatching { Rates.parse(f, get(when (f) { RateFrom.MONO -> Rates.MONO; RateFrom.NBU -> Rates.NBU; RateFrom.WORLD -> Rates.WORLD }), now) }
                .onSuccess { t -> save { b -> b.copy(tables = b.tables.filter { it.from != f } + t) } }.onFailure { ok = false }
        }
        ok
    }

    private companion object { const val MINUTE = 60_000L }
}
