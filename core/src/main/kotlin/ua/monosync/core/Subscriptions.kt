package ua.monosync.core

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class Period(val days: Int, val title: String) {
    WEEKLY(7, "щотижня"),
    MONTHLY(30, "щомісяця"),
    YEARLY(365, "щороку");

    fun next(from: Long, zone: ZoneId): Long {
        val t = Instant.ofEpochMilli(from).atZone(zone)
        return when (this) {
            WEEKLY -> t.plusWeeks(1)
            MONTHLY -> t.plusMonths(1)
            YEARLY -> t.plusYears(1)
        }.toInstant().toEpochMilli()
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

    fun detect(charges: List<Charge>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<DetectedSubscription> =
        charges.groupBy { key(it.name) }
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
            var k = if (i == 0) key else "$key ${s.first().amountMinor / 100}"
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
                if (a.last().time < b.first().time && periodOf(a + b) != null) {
                    series[i] = a + b
                    series.removeAt(j)
                    merged = true
                    break@loop
                }
            }
        }
        return series
    }

    private fun periodOf(list: List<Charge>): Period? {
        val gaps = list.zipWithNext { a, b -> (b.time - a.time).toDouble() / DAY }.filter { it >= 3 }
        if (gaps.isEmpty()) return null
        val p = when (gaps.min()) {
            in 5.5..8.5 -> Period.WEEKLY
            in 24.0..37.0 -> Period.MONTHLY
            in 330.0..400.0 -> Period.YEARLY
            else -> return null
        }
        // A skipped period still counts: the gap is then a multiple of it.
        val regular = gaps.all { g ->
            val n = Math.round(g / p.unit).coerceAtLeast(1)
            abs(g - n * p.unit) <= p.tolerance * n
        }
        return p.takeIf { regular }
    }

    private fun detectSeries(list: List<Charge>, hint: Boolean, allowSingle: Boolean, now: Long, zone: ZoneId): DetectedSubscription? {
        val last = list.last()
        val hasGaps = list.zipWithNext().any { (a, b) -> b.time - a.time >= 3 * DAY }
        val period = when {
            list.size == 1 -> if (allowSingle) Period.MONTHLY else return null
            !hasGaps -> if (hint) Period.MONTHLY else return null
            else -> {
                val p = periodOf(list) ?: return null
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

        return DetectedSubscription(
            key = "",
            name = last.name.trim(),
            period = period,
            amountMinor = last.amountMinor,
            currencyIso = last.currencyIso,
            accountId = last.accountId,
            lastCharge = last.time,
            nextCharge = nextCharge(list, period, now, zone),
            charges = list.size,
        )
    }

    /** Next charge in local time, keeping the billing day of month (31st stays 31st after February). */
    internal fun nextCharge(list: List<Charge>, period: Period, now: Long, zone: ZoneId): Long {
        val lastAt = Instant.ofEpochMilli(list.last().time).atZone(zone)
        val lastDate = lastAt.toLocalDate()
        val dates = list.takeLast(4).map { Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate() }
        val day = billingDay(dates)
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
