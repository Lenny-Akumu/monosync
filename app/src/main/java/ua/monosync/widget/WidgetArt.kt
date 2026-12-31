package ua.monosync.widget

import ua.monosync.data.db.cost
import ua.monosync.data.db.limit
import ua.monosync.data.db.limitSum
import ua.monosync.core.Planner
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.core.Plural
import ua.monosync.data.AppSettings
import ua.monosync.data.Repository
import ua.monosync.ai.aiConfig
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.cur
import ua.monosync.data.db.isJar
import ua.monosync.data.db.spentByCategory
import ua.monosync.i18n.L10n
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Picture part of a widget; the texts stay in [WidgetData]. */
sealed interface WidgetArt {
    data class Ring(val used: Float) : WidgetArt
    data class Bars(val values: List<Long>, val names: List<String>) : WidgetArt
    data class Heat(val levels: Map<Int, Int>, val offset: Int, val days: Int, val today: Int) : WidgetArt
    data class Card(val skin: String?, val digits: String) : WidgetArt
    data class Jar(val fill: Float) : WidgetArt
    data class Rates(val rows: List<Triple<String, String, String>>) : WidgetArt
    data class Lines(val now: List<Long>, val before: List<Long>) : WidgetArt
    data object Actions : WidgetArt
    data class Tip(val ready: Boolean) : WidgetArt
    data class Rings(val items: List<Triple<String, Float, String>>) : WidgetArt
}

internal class WidgetPlans(
    private val repo: Repository,
    private val s: AppSettings,
    private val today: LocalDate,
    private val zone: ZoneId,
    private val cards: List<AccountEntity>,
    private val jars: List<AccountEntity>,
    private val picked: AccountEntity?,
    private val base: Currency,
    private val categories: List<CategoryEntity>,
    private val month: List<TransactionEntity>,
    private val scopeName: String,
    private val scope: (TransactionEntity) -> Boolean,
) {
    private val uk = Locale.forLanguageTag("uk-UA")
    private val dayFmt = DateTimeFormatter.ofPattern("d MMM", L10n.locale)
    /** The chosen card's currency when it has limits, then the main one, then any other. */
    private val budgetCur = (listOf(base, s.budgetCur) + Currency.entries).firstOrNull { categories.limitSum(it, s.budgetCur) > 0 } ?: s.budgetCur
    private val limits = categories.associate { it.id to it.limit(budgetCur, s.budgetCur) }.filterValues { it > 0 }

    private val names = categories.associate { it.id to it.name }

    private fun day(t: TransactionEntity) = Instant.ofEpochMilli(t.time).atZone(zone).toLocalDate()
    private fun start(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    private fun onCards(t: TransactionEntity) = cards.any { it.id == t.accountId }

    /** Spending in the main currency, or in the one that most operations have. */
    private fun mine(tx: List<TransactionEntity>): Pair<List<TransactionEntity>, Currency> {
        val ex = tx.filter { it.kind == Kind.EXPENSE && scope(it) }
        val cur = base.takeIf { b -> ex.any { it.cur == b } } ?: ex.groupingBy { it.cur }.eachCount().maxByOrNull { it.value }?.key ?: base
        return ex.filter { it.cur == cur } to cur
    }

    private fun List<TransactionEntity>.byDate() = groupBy(::day).mapValues { (_, l) -> l.sumOf { it.cost } }

    suspend fun load(mode: WidgetMode, own: Long?): WidgetData = when (mode) {
        WidgetMode.DAY_LIMIT -> dayLimit(own)
        WidgetMode.FREE -> free()
        WidgetMode.PAYDAY -> payday(own)
        WidgetMode.WEEK -> week()
        WidgetMode.HEAT -> heat()
        WidgetMode.CARD -> card()
        WidgetMode.JAR -> jar()
        WidgetMode.RATES -> rates()
        WidgetMode.COMPARE -> compare()
        WidgetMode.ACTIONS -> WidgetData("monosync", "+", art = WidgetArt.Actions)
        WidgetMode.TIP -> tip()
        else -> budgets()
    }

    private fun dayLimit(own: Long?): WidgetData {
        val label = "Можна сьогодні"
        val limit = own?.takeIf { it > 0 }?.times(100) ?: limits.values.sum()
        if (limit <= 0) return WidgetData(label, "—", empty = "Задай бюджети категорій або свій ліміт у налаштуваннях віджета")
        val ex = month.filter { it.kind == Kind.EXPENSE && it.cur == budgetCur && onCards(it) }
        // Budgets cover only their own categories, an own limit covers everything.
        fun List<TransactionEntity>.spent() = spentByCategory().filterKeys { (own ?: 0) > 0 || it in limits }.values.sumOf { it.first }
        val (now, before) = ex.partition { day(it) == today }
        val d = Planner.dayLimit(limit, before.spent(), now.spent(), today)
        return WidgetData(
            label = if (d.left < 0) "Понад ліміт" else label,
            headline = Money.formatShort(abs(d.left), budgetCur),
            caption = "з ${Money.formatShort(d.perDay, budgetCur)} на день",
            progress = d.used,
            rows = now.map { WidgetRow(it.description, Money.formatShort(it.amount, it.cur), names[it.categoryId]) },
            art = WidgetArt.Ring(d.used),
        )
    }

    private suspend fun free(): WidgetData {
        val f = ua.monosync.ai.RoomFinance(repo)
        val cur = base
        val v = ua.monosync.core.Forecast.free(f.accounts(), f.transactions(start(today.minusDays(400)), Long.MAX_VALUE), f.subscriptions(), f.loans(), cur, today, salary = f.salary(), pays = f.salaries(emptyList()), book = repo.sorter.book.value)
            ?: return WidgetData("Можна витратити", "—", empty = "Ще замало даних")
        fun sum(x: Long) = Money.formatShort(x, cur)
        return WidgetData(
            label = if (v.payday) "Можна витратити до зарплати" else "Можна витратити до кінця місяця",
            headline = sum(v.left),
            caption = if (v.left > 0) "${sum(v.perDay)} на день · до ${dayFmt.format(v.until)}" else "Списання більші за залишок",
            progress = if (v.balance > 0) (v.left.toFloat() / v.balance).coerceIn(0f, 1f) else 0f,
            rows = v.dues.map { WidgetRow(it.name, sum(it.sum), WidgetLoader.daysLeft(it.day, today)) } + listOfNotNull(WidgetRow("Звичні витрати", sum(v.usual)).takeIf { v.usual > 0 }),
        )
    }

    private suspend fun payday(own: Long?): WidgetData {
        val label = "До зарплати"
        val incomes = repo.db.transactions().range(start(today.minusDays(100)), Long.MAX_VALUE)
            .filter { it.kind == Kind.INCOME && it.cur == base && onCards(it) }
        val f = ua.monosync.ai.RoomFinance(repo)
        val plan = f.salary()?.takeIf { own == null && it.currency == base }?.let { s -> f.salaries(emptyList()).let { ids -> s.next(f.transactions(start(today.minusDays(100)), Long.MAX_VALUE).filter { it.id in ids }, today, book = repo.sorter.book.value) } }
        val at = if (plan != null) null else own?.toInt()?.takeIf { it in 1..31 } ?: Planner.payday(incomes.map { day(it) to it.amount })
            ?: return WidgetData(label, "—", empty = "Вкажи день зарплати в налаштуваннях віджета")
        val next = plan?.day ?: Planner.nextPayday(at!!, today)
        val days = ChronoUnit.DAYS.between(today, next)
        val money = cards.filter { it.cur == base && (picked == null || it.id == picked.id) }.sumOf { it.balance ?: 0 }.coerceAtLeast(0)
        return WidgetData(
            label = label,
            headline = Plural.uk(days, "день", "дні", "днів"),
            caption = "по ${Money.formatShort(money / days, base)} на день",
            progress = if (at != null) Planner.paydayProgress(at, today) else 1f - (days / 30f).coerceIn(0f, 1f),
            rows = listOf(WidgetRow("Зарплата", dayFmt.format(next)), WidgetRow("Власні кошти", Money.formatShort(money, base))),
        )
    }

    private suspend fun week(): WidgetData {
        val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
        val (ex, cur) = mine(repo.db.transactions().range(start(days.first()), Long.MAX_VALUE))
        val by = ex.byDate()
        val total = by.values.sum()
        return WidgetData(
            label = "За 7 днів · $scopeName",
            headline = Money.formatShort(total, cur),
            caption = "≈ ${Money.formatShort(total / 7, cur)} на день",
            rows = topCategories(ex, cur),
            art = WidgetArt.Bars(days.map { by[it] ?: 0 }, days.map { weekdays[it.dayOfWeek.value - 1] }),
        )
    }

    private fun heat(): WidgetData {
        val (ex, cur) = mine(month)
        val by = ex.byDate().mapKeys { it.key.dayOfMonth }
        val top = by.maxByOrNull { it.value }
        return WidgetData(
            label = monthName(today),
            headline = Money.formatShort(by.values.sum(), cur),
            caption = top?.let { "Найбільше: ${dayFmt.format(today.withDayOfMonth(it.key))}, ${Money.formatShort(it.value, cur)}" } ?: "Ще без витрат",
            rows = by.entries.sortedByDescending { it.value }.drop(1).take(20).map { (d, v) ->
                WidgetRow(dayFmt.format(today.withDayOfMonth(d)), Money.formatShort(v, cur), ex.filter { day(it).dayOfMonth == d }.minBy { it.amount }.description)
            },
            art = WidgetArt.Heat(Planner.heat(by), today.withDayOfMonth(1).dayOfWeek.value - 1, today.lengthOfMonth(), today.dayOfMonth),
        )
    }

    private fun card(): WidgetData {
        val a = picked ?: return WidgetData("monosync", "—", empty = "Додай картку в застосунку")
        val own = a.balance ?: 0
        return WidgetData(
            label = a.name,
            headline = a.balance?.let { Money.format(it + a.creditLimit, a.cur) } ?: "—",
            short = a.balance?.let { Money.formatShort(it + a.creditLimit, a.cur) } ?: "—",
            caption = when {
                a.creditLimit <= 0 -> null
                own < 0 -> "Борг ${Money.formatShort(-own, a.cur)} · ліміт ${Money.formatShort(a.creditLimit, a.cur)}"
                else -> "Власні ${Money.formatShort(own, a.cur)} · ліміт ${Money.formatShort(a.creditLimit, a.cur)}"
            },
            rows = month.filter { it.accountId == a.id }.take(40).map {
                WidgetRow(it.description, Money.formatShort(it.amount, it.cur).let { v -> if (it.amount > 0) "+$v" else v }, dayFmt.format(day(it)), positive = it.kind == Kind.INCOME)
            },
            art = WidgetArt.Card(a.skin, a.maskedPan?.takeLast(4)?.takeIf { p -> p.all { it.isDigit() } }.orEmpty()),
        )
    }

    private fun jar(): WidgetData {
        val j = picked?.takeIf { it.isJar } ?: jars.maxByOrNull { it.balance ?: 0 } ?: return WidgetData("Банка", "—", empty = "Банок поки нема")
        val sum = j.balance ?: 0
        val goal = j.goal?.takeIf { it > 0 }
        val part = goal?.let { sum.toFloat() / it }
        return WidgetData(
            label = j.name,
            headline = Money.formatShort(sum, j.cur),
            caption = goal?.let { "${(part!! * 100).toInt()}% з ${Money.formatShort(it, j.cur)}" },
            progress = part,
            rows = jars.filter { it.id != j.id }.sortedByDescending { it.balance ?: 0 }.map { o ->
                WidgetRow(o.name, Money.formatShort(o.balance ?: 0, o.cur), progress = o.goal?.takeIf { it > 0 }?.let { (o.balance ?: 0).toFloat() / it })
            },
            art = WidgetArt.Jar(part ?: if (sum > 0) 0.5f else 0f),
        )
    }

    private suspend fun rates(): WidgetData {
        // Without both prices it is a rough stand-in, not the bank's rate.
        val rows = repo.bankRates().filter { it.b == Currency.UAH.iso && it.buy != null && it.sell != null }
            .mapNotNull { r -> Currency.byIso(r.a)?.let { it to r } }.sortedBy { (c, _) -> listOf(Currency.USD, Currency.EUR).indexOf(c).let { if (it < 0) 9 else it } }
        fun f(v: Double?) = String.format(uk, "%.2f", v)
        if (rows.isEmpty()) return WidgetData("Курс monobank", "—", empty = "Курс ще не завантажився")
        val (c, r) = rows.first()
        return WidgetData(
            "Курс monobank", "${c.symbol} ${f(r.sell)}",
            art = WidgetArt.Rates(rows.map { (cur, x) -> Triple(cur.code, f(x.buy), f(x.sell)) }),
        )
    }

    private suspend fun compare(): WidgetData {
        val prev = YearMonth.from(today).minusMonths(1)
        val (ex, cur) = mine(month)
        val now = Planner.running(ex.byDate().mapKeys { it.key.dayOfMonth }, today.dayOfMonth)
        val oldTx = repo.db.transactions().range(start(prev.atDay(1)), start(today.withDayOfMonth(1)))
            .filter { it.kind == Kind.EXPENSE && it.cur == cur && scope(it) }
        val old = oldTx.byDate().mapKeys { it.key.dayOfMonth }
        val was = oldTx.filter { day(it).dayOfMonth <= today.dayOfMonth }.spentByCategory()
        val before = Planner.running(old, prev.lengthOfMonth())
        val same = before[minOf(today.dayOfMonth, before.size) - 1]
        val diff = if (same > 0) ((now.last() - same) * 100f / same).roundToInt() else null
        return WidgetData(
            label = "Цей місяць і минулий",
            headline = Money.formatShort(now.last(), cur),
            caption = when {
                diff == null -> "Минулого місяця на цю дату витрат нема"
                diff == 0 -> "Як минулого місяця на цю дату"
                else -> "${if (diff < 0) "−" else "+"}${abs(diff)}% до минулого на цю дату"
            },
            rows = ex.spentByCategory().entries.sortedByDescending { it.value.first }.map { (id, v) ->
                WidgetRow(names[id] ?: "Інше", Money.formatShort(v.first, cur), "Було ${Money.formatShort(was[id]?.first ?: 0, cur)}")
            },
            art = WidgetArt.Lines(now, before),
        )
    }

    private suspend fun tip(): WidgetData {
        val ready = s.aiConfig(repo.secrets.aiKeys.value).ready
        val text = repo.settings.tip()?.second
        return WidgetData(
            label = "Порада від ШІ",
            headline = if (!ready) "Підключи ШІ в налаштуваннях, щоб отримувати поради" else text ?: "Порада скоро з'явиться",
            short = "ШІ",
            art = WidgetArt.Tip(ready),
        )
    }

    private fun budgets(): WidgetData {
        val spent = month.filter { it.kind == Kind.EXPENSE && it.cur == budgetCur && onCards(it) }.spentByCategory()
        val items = categories.filter { it.id in limits }.map { Triple(it, spent[it.id]?.first ?: 0L, limits.getValue(it.id)) }
            .sortedByDescending { it.second.toFloat() / it.third }
        if (items.isEmpty()) return WidgetData("Бюджети", "—", empty = "Задай бюджети категорій у застосунку")
        val used = items.sumOf { it.second }
        val limit = items.sumOf { it.third }
        return WidgetData(
            label = "Бюджети",
            headline = "${used * 100 / limit}%",
            caption = "${Money.formatShort(used, budgetCur)} / ${Money.formatShort(limit, budgetCur)}",
            progress = used.toFloat() / limit,
            rows = items.map { (c, v, b) -> WidgetRow(c.name, "${Money.formatShort(v, budgetCur)} / ${Money.formatShort(b, budgetCur)}", progress = v.toFloat() / b) },
            art = WidgetArt.Rings(items.map { (c, v, b) -> Triple(c.name, v.toFloat() / b, "${v * 100 / b}%") }),
        )
    }

    private fun topCategories(ex: List<TransactionEntity>, cur: Currency): List<WidgetRow> {
        val by = ex.spentByCategory().entries.sortedByDescending { it.value.first }
        val max = by.firstOrNull()?.value?.first?.coerceAtLeast(1) ?: 1
        return by.map { (id, v) -> WidgetRow(names[id] ?: "Інше", Money.formatShort(v.first, cur), progress = v.first.toFloat() / max) }
    }

    private fun monthName(d: LocalDate) = d.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, L10n.locale).replaceFirstChar { it.uppercase() }

    private companion object {
        val weekdays = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Нд")
    }
}
