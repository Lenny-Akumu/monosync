package ua.monosync.core

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import ua.monosync.core.sync.SSub

enum class Period(val days: Int, val title: String) {
    WEEKLY(7, "щотижня"),
    MONTHLY(30, "щомісяця"),
    YEARLY(365, "щороку");

    fun next(from: Long, zone: ZoneId, times: Long = 1): Long {
        val t = Instant.ofEpochMilli(from).atZone(zone)
        return when (this) {
            WEEKLY -> t.plusWeeks(times)
            MONTHLY -> t.plusMonths(times)
            YEARLY -> t.plusYears(times)
        }.toInstant().toEpochMilli()
    }

    fun monthly(amount: Long): Long = when (this) {
        WEEKLY -> amount * 52 / 12
        MONTHLY -> amount
        YEARLY -> amount / 12
    }

    fun yearly(amount: Long): Long = when (this) {
        WEEKLY -> amount * 52
        MONTHLY -> amount * 12
        YEARLY -> amount
    }

    /** Days of [month] with a charge: the last one made and all the expected ones. */
    fun days(last: Long, next: Long, month: YearMonth, zone: ZoneId): List<LocalDate> {
        fun day(t: Long) = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
        val start = day(next)
        val coming = generateSequence(0L) { it + 1 }.map { i -> when (this) { WEEKLY -> start.plusWeeks(i); MONTHLY -> start.plusMonths(i); YEARLY -> start.plusYears(i) } }
            .takeWhile { it <= month.atEndOfMonth() }.filter { it >= month.atDay(1) }.toList()
        return (listOf(day(last)).filter { YearMonth.from(it) == month && it < start } + coming).distinct()
    }

    internal val unit: Double get() = when (this) {
        WEEKLY -> 7.0
        MONTHLY -> 30.44
        YEARLY -> 365.25
    }

    internal val tolerance: Double get() = when (this) {
        WEEKLY -> 1.5
        MONTHLY -> 5.0
        YEARLY -> 20.0
    }

    /** How late a retried charge may come after a failed one. */
    internal val retryWindow: Double get() = when (this) {
        WEEKLY -> 1.5
        MONTHLY -> 10.0
        YEARLY -> 30.0
    }

    companion object {
        fun byName(name: String?) = entries.firstOrNull { it.name == name } ?: MONTHLY
    }
}

/** A card charge; a negative [amountMinor] is a refund. */
data class Charge(
    val name: String,
    val time: Long,
    val amountMinor: Long,
    val currencyIso: Int,
    val accountId: String,
    val subscriptionHint: Boolean,
)

data class DetectedSubscription(
    val key: String,
    val name: String,
    val period: Period,
    val amountMinor: Long,
    val currencyIso: Int,
    val accountId: String,
    val lastCharge: Long,
    val nextCharge: Long,
    val charges: Int,
    /** Typical delay of a retried charge after a failed one, 0 when never seen. */
    val retryDays: Int = 0,
)

object SubscriptionDetector {
    private const val DAY = 24 * 3600_000L

    private val knownServices = Words.matcher(listOf(
        "netflix*", "spotify*", "youtube*", "apple.com*", "icloud*", "itunes*", "google one", "google storage",
        "claude", "anthropic", "openai", "chatgpt", "discord*", "render", "render.com", "github*", "notion", "notion.so",
        "adobe*", "megogo*", "sweet.tv", "sweet tv", "kyivstar tv", "oll.tv", "takflix*", "disney*", "hbo", "hbomax*",
        "hbo max", "amazon prime", "primevideo*", "playstation*", "xbox", "nintendo*", "steam", "steampowered*",
        "steamgames*", "twitch*", "patreon*", "boosty*", "duolingo*", "figma", "canva", "dropbox*", "microsoft*",
        "office 365", "1password*", "nordvpn*", "expressvpn*", "proton", "protonmail*", "protonvpn*", "telegram premium",
        "midjourney*", "cursor", "jetbrains*", "linkedin*", "tinder*", "bumble",
    ))

    fun isKnownService(name: String): Boolean = knownServices(name)

    fun key(name: String): String =
        Words.fold(name)
            .replace(Regex("https?://|www\\."), " ")
            .replace(Regex("\\.(com|net|org|io|ua|tv|app)\\b"), " ")
            .replace(Regex("\\d{3,}"), " ")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
            .split(" ")
            .filter { it.isNotBlank() }
            .take(3)
            .joinToString(" ")

    private val twoWordRoots = setOf(
        "liqpay", "wayforpay", "portmone", "fondy", "paypal", "platon", "ipay", "easypay", "oplata", "оплата",
        "payment", "pay", "google", "apple", "amazon", "microsoft", "the",
    )

    /** Merchant part of a key: a retried charge often carries a longer or different tail. */
    fun root(key: String): String {
        val t = key.split(" ").filter { it.isNotBlank() }
        if (t.isEmpty()) return key
        return if (t.size > 1 && t[0] in twoWordRoots) "${t[0]} ${t[1]}" else t[0]
    }

    private val priceTail = Regex(" (\\d+|#\\d+)$")
    private fun merchant(key: String) = root(key(key.replace(priceTail, "")))

    /** Finds what each saved change belongs to: same merchant and currency, the nearest price. */
    fun <T> match(info: Map<String, SSub>, items: List<T>, look: (T) -> Triple<String, Int, Long>): Map<String, T> {
        val near = info.entries.flatMap { (k, s) ->
            items.mapNotNull { t ->
                val (key, currency, amount) = look(t)
                val price = s.was ?: s.amount
                val gap = abs(price - amount).toDouble() / max(max(abs(price), abs(amount)), 1)
                if (currency != s.currency || merchant(key) != merchant(k) || (gap > 0.5 && key != k)) null else Triple(k, t, gap + if (key == k) 0.0 else 0.001)
            }
        }.sortedBy { it.third }
        val out = LinkedHashMap<String, T>()
        near.forEach { (k, t, _) -> if (k !in out && out.values.none { it === t }) out[k] = t }
        return out
    }

    /** Next date of a [period] counted from [last]; a late charge is still expected for five days. */
    fun nextFrom(last: Long, period: Period, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        // Counted from the first date, or a short month would move the day for good.
        return generateSequence(1L) { it + 1 }.map { period.next(last, zone, it) }.first { it >= now - 5 * DAY }
    }

    fun detect(charges: List<Charge>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<DetectedSubscription> =
        charges.filter { !Loans.looksLike(it.name) }.groupBy { root(key(it.name)) }
            .filterKeys { it.length >= 3 }
            .flatMap { (k, list) -> detectMerchant(k, list, now, zone) }

    private fun detectMerchant(key: String, all: List<Charge>, now: Long, zone: ZoneId): List<DetectedSubscription> {
        val charges = withoutRefunded(all)
        if (charges.isEmpty()) return emptyList()
        val hint = all.any { it.subscriptionHint || isKnownService(it.name) }
        val series = splitSeries(charges)
        val allowSingle = hint && series.all { it.size == 1 }
        val found = series.mapNotNull { s -> detectSeries(s, hint, allowSingle, now, zone)?.let { s to it } }
            .sortedBy { it.first.first().time }
        val used = mutableSetOf<String>()
        return found.mapIndexed { i, (s, d) ->
            val base = key(s.first().name).takeIf { it.length >= 3 } ?: key
            var k = if (i == 0) base else "$base ${s.first().amountMinor / 100}"
            var n = 2
            while (!used.add(k)) k = "$key #${n++}"
            d.copy(key = k)
        }
    }

    /** Drops refunds together with the charge each one returned. */
    private fun withoutRefunded(all: List<Charge>): List<Charge> {
        val left = all.filter { it.amountMinor > 0 }.sortedBy { it.time }.toMutableList()
        for (r in all.filter { it.amountMinor < 0 }.sortedBy { it.time }) {
            val amount = -r.amountMinor
            left.lastOrNull {
                it.currencyIso == r.currencyIso && it.time <= r.time && r.time - it.time <= 60 * DAY &&
                    abs(it.amountMinor - amount) <= amount / 100
            }?.let { left.remove(it) }
        }
        return left
    }

    private fun near(a: Long, b: Long) = abs(a - b) <= max(max(a, b) / 10, 200)

    /**
     * Separates parallel subscriptions of one merchant by currency and price, then joins
     * series where one stopped and another went on regularly (price change, switched card).
     */
    private fun splitSeries(charges: List<Charge>): List<List<Charge>> {
        val clusters = mutableListOf<MutableList<Charge>>()
        for (c in charges) {
            clusters.firstOrNull { it.last().currencyIso == c.currencyIso && near(it.last().amountMinor, c.amountMinor) }
                ?.add(c) ?: clusters.add(mutableListOf(c))
        }
        val series = clusters.map { it.toList() }.sortedBy { it.first().time }.toMutableList()
        var merged = true
        while (merged) {
            merged = false
            loop@ for (i in series.indices) for (j in i + 1 until series.size) {
                val a = series[i]
                val b = series[j]
                if (a.last().time < b.first().time && fit(a + b, false, ZoneId.of("UTC")) != null) {
                    series[i] = a + b
                    series.removeAt(j)
                    merged = true
                    break@loop
                }
            }
        }
        return series
    }

    private class Fit(val period: Period, val retryDays: Int, val lastLate: Boolean, val keepsDay: Boolean)

    /**
     * Period of a series. A failed charge retried a few days later counts too: that gap is late,
     * and the next one is either a full period (billing moved) or shorter (billing day kept).
     */
    private fun fit(list: List<Charge>, hint: Boolean, zone: ZoneId): Fit? {
        val pairs = list.zipWithNext().filter { (a, b) -> b.time - a.time >= 3 * DAY }
        if (pairs.isEmpty()) return null
        val gaps = pairs.map { (a, b) -> (b.time - a.time).toDouble() / DAY }
        val p = when (gaps.sorted()[(gaps.size - 1) / 2]) {
            in 5.5..8.5 -> Period.WEEKLY
            in 24.0..37.0 -> Period.MONTHLY
            in 330.0..400.0 -> Period.YEARLY
            else -> return null
        }
        var off = 0
        var lastLate = false
        var keepsDay = false
        val late = mutableListOf<Long>()
        pairs.forEachIndexed { i, (a, b) ->
            // A skipped period still counts: the gap is then a multiple of it.
            val n = Math.round(gaps[i] / p.unit).coerceAtLeast(1)
            val dev = gaps[i] - n * p.unit
            val tol = p.tolerance * n
            when {
                abs(dev) <= tol -> lastLate = false
                dev > 0 && dev <= tol + p.retryWindow -> {
                    off++
                    var expected = a.time
                    repeat(n.toInt()) { expected = p.next(expected, zone) }
                    late += Math.round((b.time - expected).toDouble() / DAY).coerceAtLeast(1)
                    lastLate = true
                }
                dev < 0 && -dev <= tol + p.retryWindow -> {
                    if (lastLate) keepsDay = true else off++
                    lastLate = false
                }
                else -> return null
            }
        }
        if (off > if (hint) max(1, (gaps.size + 1) / 2) else gaps.size / 3) return null
        val retry = late.sorted().getOrNull((late.size - 1) / 2)?.toInt() ?: 0
        return Fit(p, retry, lastLate, keepsDay)
    }

    private fun detectSeries(list: List<Charge>, hint: Boolean, allowSingle: Boolean, now: Long, zone: ZoneId): DetectedSubscription? {
        val last = list.last()
        val hasGaps = list.zipWithNext().any { (a, b) -> b.time - a.time >= 3 * DAY }
        val period = when {
            list.size == 1 -> if (allowSingle) Period.MONTHLY else return null
            !hasGaps -> if (hint) Period.MONTHLY else return null
            else -> {
                val p = (fit(list, hint, zone) ?: return null).period
                val needed = when {
                    hint -> 2
                    p == Period.WEEKLY -> 4
                    p == Period.YEARLY -> 2
                    else -> 3
                }
                if (list.size < needed) return null
                // Steady price, at most one change (a price rise).
                val jumps = list.takeLast(4).zipWithNext().count { (a, b) -> !near(a.amountMinor, b.amountMinor) }
                if (!hint && jumps > 1) return null
                p
            }
        }

        // No charge for more than one and a half periods: cancelled.
        if (now - last.time > period.unit * 1.5 * DAY) return null
        val f = if (hasGaps && list.size > 1) fit(list, hint, zone) else null
        val anchor = if (f != null && f.lastLate && !f.keepsDay) Instant.ofEpochMilli(last.time).atZone(zone).dayOfMonth else null

        return DetectedSubscription(
            key = "",
            name = last.name.trim(),
            period = period,
            amountMinor = last.amountMinor,
            currencyIso = last.currencyIso,
            accountId = last.accountId,
            lastCharge = last.time,
            nextCharge = nextCharge(list, period, now, zone, anchor),
            charges = list.size,
            retryDays = f?.retryDays ?: 0,
        )
    }

    /** Next charge in local time, keeping the billing day of month (31st stays 31st after February). */
    internal fun nextCharge(list: List<Charge>, period: Period, now: Long, zone: ZoneId, anchorDay: Int? = null): Long {
        val lastAt = Instant.ofEpochMilli(list.last().time).atZone(zone)
        val lastDate = lastAt.toLocalDate()
        val dates = list.takeLast(4).map { Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate() }
        val day = anchorDay ?: billingDay(dates)
        val candidates: Sequence<LocalDate> = when (period) {
            Period.WEEKLY -> generateSequence(lastDate.plusWeeks(1)) { it.plusWeeks(1) }
            Period.MONTHLY -> generateSequence(YearMonth.from(lastDate)) { it.plusMonths(1) }
                .map { it.atDay(min(day, it.lengthOfMonth())) }
                .filter { it.isAfter(lastDate.plusDays(14)) }
            Period.YEARLY -> generateSequence(YearMonth.from(lastDate)) { it.plusYears(1) }
                .map { it.atDay(min(day, it.lengthOfMonth())) }
                .filter { it.isAfter(lastDate.plusDays(180)) }
        }
        val grace = if (period == Period.WEEKLY) 2 * DAY else 5 * DAY
        return candidates
            .map { it.atTime(lastAt.toLocalTime()).atZone(zone).toInstant().toEpochMilli() }
            .first { it >= now - grace }
    }

    /** Charges on the last day of a short month may stand for the 29th–31st, so they only vote when nothing else does. */
    private fun billingDay(dates: List<LocalDate>): Int {
        val clamped = { d: LocalDate -> d.dayOfMonth == d.lengthOfMonth() && d.lengthOfMonth() < 31 }
        val votes = dates.filterNot(clamped).map { it.dayOfMonth }.sorted()
        if (votes.isEmpty()) return dates.maxOf { it.dayOfMonth }
        return votes[(votes.size - 1) / 2]
    }
}
