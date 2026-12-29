package ua.monosync.core

import ua.monosync.core.ai.AiAccount
import ua.monosync.core.ai.AiSub
import ua.monosync.core.ai.AiTx
import ua.monosync.core.ai.ShopKind
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

class YearSum(val currency: Currency, val spent: Long, val got: Long, val count: Int)
class YearPlace(val name: String, val visits: Int, val sum: Long)
class YearJar(val name: String, val saved: Long, val currency: Currency)

/** The user's year in one [currency]; the others are only in [sums]. */
class Yearly(val year: Int, val currency: Currency, val sums: List<YearSum>) {
    var months: List<Long> = emptyList(); internal set
    var dearest: Month? = null; internal set
    var thriftiest: Month? = null; internal set
    var cats: List<Pair<String?, Long>> = emptyList(); internal set
    /** The category that grew most in the second half of the year: before and after, an average month. */
    var grown: Triple<String, Long, Long>? = null; internal set
    var jars: List<YearJar> = emptyList(); internal set
    var saved: List<Pair<Currency, Long>> = emptyList(); internal set
    var places: List<YearPlace> = emptyList(); internal set
    var cups = 0; internal set
    var cupsSum = 0L; internal set
    var snacks = 0; internal set
    var snacksSum = 0L; internal set
    var hours: List<Int> = emptyList(); internal set
    var hour: Int? = null; internal set
    var weekday: DayOfWeek? = null; internal set
    var weekdays: List<Long> = emptyList(); internal set
    var streak = 0; internal set
    var streakFrom: LocalDate? = null; internal set
    var record: Pair<LocalDate, Long>? = null; internal set
    var biggest: AiTx? = null; internal set
    var smallest: AiTx? = null; internal set
    /** The largest top-up of a jar and the largest transfer to someone else. */
    var toJar: AiTx? = null; internal set
    var sent: AiTx? = null; internal set
    var subsYear = 0L; internal set
    var topSub: Pair<String, Long>? = null; internal set
    var loansPaid = 0L; internal set
    var loansClosed: List<String> = emptyList(); internal set
    var loansLeft = 0L; internal set

    /** Names worth asking the AI about: they are, or could become, a place or the biggest purchase. */
    var doubts: List<AiTx> = emptyList(); internal set

    val main get() = sums.first()

    companion object {
        private val coffee = Words.matcher(listOf("кава*", "каву", "кави", "кав'яр*", "coffee*", "cafe coffee", "kava", "aroma kava", "starbucks", "espresso*", "еспресо*", "лате", "латте", "latte", "капучино", "cappuccino", "флет", "американо", "americano", "раф", "costa", "one love", "blur"))
        private val snack = Words.matcher(listOf("чіпси*", "чипси*", "chips", "lays", "шоколад*", "chocolate", "цукерк*", "печив*", "круасан*", "croissant*", "морозив*", "ice cream", "снек*", "snack*", "сухарик*", "горішк*", "попкорн*", "donut*", "пончик*", "snickers", "twix", "mars", "roshen", "рошен", "енергетик*", "red bull", "monster", "mcdonald*", "макдональдз", "kfc", "burger*", "бургер*", "shaurma", "шаурма", "хот-дог*", "hot dog"))

        private val atm = setOf(6010, 6011)
        private val moves = setOf(4829, 6012, 6051, 6536, 6537, 6538, 6540) + atm
        private val jar = Regex("^(поповнення|на банку|на «|top[- ]?up).*[«\"“]|^(поповнення банки|на банку|у банку)", RegexOption.IGNORE_CASE)
        private val cash = Regex("банкомат|\\batm\\b|зняття готівки|видача готівки", RegexOption.IGNORE_CASE)
        private val move = Regex("^(грошовий |миттєвий )?(переказ|перевод|p2p|transfer|card2card)(?![\\p{L}])|^(на|з) (іншу |іншої )?(картку|карту|картки|карти)(?![\\p{L}])|\\d{4}\\*{2,}", RegexOption.IGNORE_CASE)

        private val quoted = Regex("[«\"“]([^»\"”]+)[»\"”]")
        private fun title(t: AiTx) = (quoted.find(t.description)?.groupValues?.get(1) ?: t.description).trim().lowercase()
        private fun toJar(t: AiTx) = t.amount < 0 && jar.containsMatchIn(t.description)

        /** Jars, closed ones too: a closed jar is no longer an account, only its name is left in operations. */
        private class Boxes(all: List<AiTx>, accounts: List<AiAccount>) {
            private val named = all.filter { toJar(it) }.mapTo(HashSet()) { title(it) }
            // Something can be taken only from an own jar, and only an own one collects change after every purchase.
            private val mine = accounts.filter { it.type == "jar" }.mapTo(HashSet()) { Jars.title(it.name).lowercase() } +
                all.filter { it.amount > 0 && quoted.containsMatchIn(it.description) }.map(::title) +
                all.filter { it.amount < 0 && !it.transfer }.groupBy(::title).filterValues { l -> l.size >= 10 && l.map { -it.amount }.sorted()[l.size / 2] < 500 }.keys

            fun own(t: AiTx) = t.amount < 0 && title(t) in mine
            fun any(t: AiTx) = own(t) || t.amount < 0 && title(t) in named || toJar(t)
        }

        /** Money that went to a person, a jar or into cash: neither a purchase nor a place. */
        private fun moved(t: AiTx) = t.mcc in moves || t.category == "Перекази" || move.containsMatchIn(t.description) || cash.containsMatchIn(t.description) || toJar(t)

        // Rides, deliveries and online services are bought, but nobody visits them.
        private val nowhere = setOf("taxi", "transport", "mobile", "digital", "transfers", "cash")
        private val courier = Words.matcher(listOf("glovo", "bolt food", "uber eats", "loko", "zakaz.ua"))
        private fun visited(t: AiTx, kind: String?) = (kind == null || kind == ShopKind.PLACE) && !courier(t.description) &&
            Mcc.groupForMerchant(t.description)?.key !in nowhere && Mcc.group(t.mcc)?.key !in nowhere && Mcc.groups.none { it.key in nowhere && it.title == t.category }

        /** From the middle of December to the middle of January. */
        fun season(today: LocalDate): Int? = when {
            today.month == Month.DECEMBER && today.dayOfMonth >= 15 -> today.year
            today.month == Month.JANUARY && today.dayOfMonth <= 15 -> today.year - 1
            else -> null
        }

        /** The year to show when somebody asks for it at any time: the [asked] one, or the last that is over. */
        fun pick(years: Set<Int>, asked: Int?, today: LocalDate): Int? =
            if (asked != null) asked.takeIf { it in years } else listOfNotNull(season(today), today.year - 1, today.year).firstOrNull { it in years } ?: years.maxOrNull()

        private val name = Regex("wrap+ed|вр[аеэє]п+[еі]?[дт]|рік у грошах|year in money", RegexOption.IGNORE_CASE)
        private val number = Regex("(?<!\\d)20\\d\\d(?!\\d)")

        /** Whether the question is about the year in money. */
        fun named(question: String) = name.containsMatchIn(question)
        fun yearIn(question: String): Int? = number.find(question)?.value?.toInt()

        private const val FEW = 3

        /** A year for every currency with purchases: [main] goes first, then the busiest. */
        fun all(year: Int, all: List<AiTx>, accounts: List<AiAccount>, subs: List<AiSub>, loans: List<LoanState>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault(), kinds: Map<String, String> = emptyMap(), main: Currency? = null): List<Yearly> {
            val first = of(year, all, accounts, subs, loans, today, zone, kinds) ?: return emptyList()
            val spent = all.filter { it.isOut && !it.transfer && it.day(zone).year == year }.groupingBy { it.currency }.eachCount()
            val list = first.sums.map { it.currency }.filter { it != first.currency && (spent[it] ?: 0) >= FEW }.mapNotNull { of(year, all, accounts, subs, loans, today, zone, kinds, it) }
            val years = (listOf(first) + list).sortedBy { it.currency != main }
            if (years.size > 1) {
                val used = years.map { it.currency }
                years.forEachIndexed { i, y ->
                    y.jars = y.jars.filter { it.currency == y.currency || i == 0 && it.currency !in used }
                    y.saved = y.saved.filter { (c, _) -> c == y.currency || i == 0 && c !in used }
                }
            }
            return years
        }

        fun of(year: Int, all: List<AiTx>, accounts: List<AiAccount>, subs: List<AiSub>, loans: List<LoanState>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault(), kinds: Map<String, String> = emptyMap(), currency: Currency? = null): Yearly? {
            val txs = all.filter { it.day(zone).year == year }
            val box = Boxes(all, accounts)
            val real = txs.filter { !it.transfer && !box.own(it) }
            if (real.count { it.isOut } < 10) return null
            val sums = real.groupBy { it.currency }.map { (c, l) -> YearSum(c, l.filter { it.isOut }.sumOf { -it.amount }, l.filter { it.isIn }.sumOf { it.amount }, l.size) }
                .sortedWith(compareBy({ -it.count }, { it.currency.ordinal }))
            if (currency != null && real.none { it.isOut && it.currency == currency }) return null
            val cur = currency ?: real.filter { it.isOut }.groupBy { it.currency }.maxBy { it.value.size }.key
            val out = real.filter { it.isOut && it.currency == cur }
            val y = Yearly(year, cur, sums.sortedBy { it.currency != cur })
            val end = minOf(today, LocalDate.of(year, 12, 31))

            val byMonth = out.groupBy { it.day(zone).month }.mapValues { e -> e.value.sumOf { -it.amount } }
            y.months = Month.entries.map { byMonth[it] ?: 0 }
            y.dearest = byMonth.maxByOrNull { it.value }?.key
            val first = out.minOf { it.day(zone) }
            // Months that were not lived through in full would always win.
            y.thriftiest = byMonth.filterKeys { m -> YearMonth.of(year, m).let { it.atEndOfMonth() <= end && it.atDay(1) >= first.minusDays(3) } }.minByOrNull { it.value }?.key?.takeIf { it != y.dearest }

            fun cats(l: List<AiTx>) = l.flatMap { it.parts.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.sum() }
            y.cats = cats(out).toList().filter { it.second > 0 }.sortedByDescending { it.second }.take(5)
            val firstHalf = (1..6).count { y.months[it - 1] > 0 }
            val secondHalf = (7..12).count { y.months[it - 1] > 0 }
            if (firstHalf >= 2 && secondHalf >= 2) {
                val a = cats(out.filter { it.day(zone).monthValue <= 6 })
                val b = cats(out.filter { it.day(zone).monthValue > 6 })
                y.grown = b.entries.filter { it.key != null }.map { Triple(it.key!!, (a[it.key] ?: 0) / firstHalf, it.value / secondHalf) }
                    .filter { it.second > 0 && it.third > it.second * 5 / 4 }.maxByOrNull { it.third - it.second }
            }

            y.jars = accounts.filter { it.type == "jar" }.map { j ->
                val own = txs.filter { it.accountId == j.id }
                val into = txs.filter { t -> t.otherId == j.id && t.currency == j.currency && own.none { it.amount == -t.amount && kotlin.math.abs(it.time - t.time) < 600_000 } }
                YearJar(j.name, own.sumOf { it.amount } - into.sumOf { it.amount }, j.currency)
            }.filter { it.saved > 0 }.sortedWith(compareBy({ it.currency != cur }, { -it.saved }))
            y.saved = y.jars.groupBy { it.currency }.map { (c, l) -> c to l.sumOf { it.saved } }

            val subKeys = subs.groupBy({ SubscriptionDetector.root(SubscriptionDetector.key(it.name)) }, { it.amount })
            // A shop can sell a subscription and other things too: only sums like its price count.
            fun billed(t: AiTx) = subKeys[SubscriptionDetector.root(t.key)]?.any { kotlin.math.abs(-t.amount - it) <= it / 2 } == true
            val loanKeys = loans.flatMapTo(HashSet()) { it.loan.match }
            val bought = out.filter { !moved(it) && !box.any(it) && it.key.length >= 3 && !billed(it) && it.key !in loanKeys && Mcc.groupForMerchant(it.description)?.key !in setOf("mobile", "digital") }
            val shops = bought.filter { kinds[it.key] !in ShopKind.notBought }
            y.places = shops.filter { visited(it, kinds[it.key]) }.groupBy { it.key }.values.map { l -> YearPlace(l.groupingBy { it.description }.eachCount().maxBy { it.value }.key, l.size, l.sumOf { -it.amount }) }
                .filter { it.visits > 1 && it.sum >= it.visits * 100L }.sortedWith(compareBy({ -it.visits }, { -it.sum })).take(5)

            val byKey = bought.filter { it.key !in kinds }.groupBy { it.key }
            y.doubts = (byKey.values.filter { it.size > 1 && visited(it.first(), null) }.sortedByDescending { it.size }.take(30).map { it.first() } +
                byKey.values.map { l -> l.minBy { it.amount } }.sortedBy { it.amount }.take(15) +
                byKey.values.map { l -> l.maxBy { it.amount } }.sortedByDescending { it.amount }.take(5)).distinctBy { it.key }

            shops.forEach { t ->
                val rows = t.items.map { it.substringBeforeLast(": ") to (Money.parseMinor(it.substringAfterLast(": ").filter { c -> c.isDigit() || c in ",." }) ?: 0) }
                val drinks = rows.filter { coffee(it.first) }
                val bites = rows.filter { !coffee(it.first) && snack(it.first) }
                when {
                    drinks.isNotEmpty() || bites.isNotEmpty() -> { y.cups += drinks.size; y.cupsSum += drinks.sumOf { it.second }; y.snacks += bites.size; y.snacksSum += bites.sumOf { it.second } }
                    coffee(t.description) -> { y.cups++; y.cupsSum -= t.amount }
                    snack(t.description) -> { y.snacks++; y.snacksSum -= t.amount }
                }
            }

            val timed = out.map { it to Instant.ofEpochMilli(it.time).atZone(zone) }
            // A statement without the time puts everything at midnight or noon.
            val clock = timed.filter { (_, t) -> t.toLocalTime() != LocalTime.MIDNIGHT && t.toLocalTime() != LocalTime.NOON }
            y.hours = List(24) { h -> clock.count { it.second.hour == h } }
            y.hour = y.hours.withIndex().maxByOrNull { it.value }?.takeIf { clock.size >= 10 }?.index
            y.weekdays = DayOfWeek.entries.map { d -> timed.filter { it.second.dayOfWeek == d }.sumOf { -it.first.amount } }
            y.weekday = DayOfWeek.entries[y.weekdays.withIndex().maxBy { it.value }.index]

            val anyOut = real.filter { it.isOut }.map { it.day(zone) }.distinct().sorted()
            var from = maxOf(anyOut.first(), LocalDate.of(year, 1, 1))
            (anyOut + end.plusDays(1)).forEach { d ->
                val n = ChronoUnit.DAYS.between(from, d).toInt()
                if (n > y.streak) { y.streak = n; y.streakFrom = from }
                from = d.plusDays(1)
            }
            y.record = out.groupBy { it.day(zone) }.mapValues { e -> e.value.sumOf { -it.amount } }.maxByOrNull { it.value }?.toPair()

            y.biggest = shops.minByOrNull { it.amount }
            y.toJar = txs.filter { t -> t.amount < 0 && t.currency == cur && (box.any(t) || t.transfer && accounts.any { it.id == t.otherId && it.type == "jar" }) }.minByOrNull { it.amount }
            y.sent = out.filter { moved(it) && !box.any(it) && it.mcc !in atm && !cash.containsMatchIn(it.description) }.minByOrNull { it.amount }
            y.smallest = shops.filter { it.amount <= -100 }.maxByOrNull { it.amount }?.takeIf { it !== y.biggest }

            val paid = out.filter(::billed).groupBy { SubscriptionDetector.root(it.key) }
            y.subsYear = paid.values.sumOf { l -> l.sumOf { -it.amount } }
            y.topSub = paid.values.maxByOrNull { l -> l.sumOf { -it.amount } }?.let { l -> (subs.firstOrNull { SubscriptionDetector.root(SubscriptionDetector.key(it.name)) == SubscriptionDetector.root(l.first().key) }?.name ?: l.first().description) to l.sumOf { -it.amount } }
            loans.filter { it.cur == cur }.forEach { l ->
                val marks = l.schedule.filter { it.paid && it.day.year == year }
                y.loansPaid += marks.sumOf { it.sum }
                if (l.done && l.schedule.lastOrNull { it.paid }?.day?.year == year) y.loansClosed += l.loan.name
                y.loansLeft += l.left
            }
            return y
        }
    }
}
