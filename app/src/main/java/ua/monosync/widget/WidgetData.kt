package ua.monosync.widget

import ua.monosync.data.db.cost
import ua.monosync.data.db.limit
import ua.monosync.data.db.limitSum
import kotlinx.coroutines.flow.first
import ua.monosync.ai.RoomFinance
import ua.monosync.core.Currency
import ua.monosync.core.Forecast
import ua.monosync.core.Money
import ua.monosync.common.Hush
import ua.monosync.core.Plural
import ua.monosync.core.Veil
import ua.monosync.data.Repository
import ua.monosync.data.db.Kind
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.cur
import ua.monosync.data.db.spentByCategory
import ua.monosync.data.db.isJar
import ua.monosync.i18n.L10n
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

enum class WidgetMode(val title: String, val hint: String, val usesAccount: Boolean = false, val allowsAll: Boolean = false) {
    DAY_LIMIT("Можна сьогодні", "Скільки ще можна витратити, щоб вкластись у бюджет"),
    FREE("Можна витратити", "Вільні гроші до зарплати, після підписок, кредитів і звичних витрат", usesAccount = true),
    PAYDAY("До зарплати", "Скільки днів лишилось і по скільки на день", usesAccount = true, allowsAll = true),
    WEEK("Тиждень", "Стовпчики витрат по днях", usesAccount = true, allowsAll = true),
    HEAT("Календар витрат", "Що яскравіший день, то більше витрат", usesAccount = true, allowsAll = true),
    CARD("Картка зі скіном", "Твоя картка з балансом і дизайном", usesAccount = true),
    JAR("Банка", "Наповнюється до цілі", usesAccount = true),
    RATES("Курс валют", "Купівля і продаж у monobank"),
    COMPARE("Цей місяць і минулий", "Дві лінії витрат", usesAccount = true, allowsAll = true),
    ACTIONS("Швидкі дії", "Додати, чек, ШІ, оновити"),
    TIP("Порада від ШІ", "Раз на тиждень ШІ дивиться витрати й радить"),
    BUDGETS("Бюджети", "Кільця по категоріях"),
    BALANCE("Баланс картки", "Залишок і доступні кошти", usesAccount = true),
    TOTAL("Усі рахунки", "Сума по всіх картках"),
    MONTH("Витрати за місяць", "Скільки пішло з першого числа", usesAccount = true, allowsAll = true),
    TODAY("Витрати сьогодні", "Сума і покупки за день", usesAccount = true, allowsAll = true),
    RECENT("Останні операції", "Стрічка свіжих записів", usesAccount = true, allowsAll = true),
    CATEGORIES("Топ категорій", "Куди йдуть гроші цього місяця"),
    JARS("Банки", "Накопичення і прогрес до цілі"),
    SUBSCRIPTIONS("Найближчі списання", "Підписки й кредити, що скоро спишуться");

    /** Modes that need the user's cards. */
    val needsCards get() = this !in setOf(SUBSCRIPTIONS, JARS, JAR, RATES, ACTIONS, TIP)

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: BALANCE
    }
}

enum class WidgetStyle(val title: String) {
    COLOR("Кольоровий"), SURFACE("Як система"), CLEAR("Прозорий");

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: COLOR
    }
}

const val ALL_ACCOUNTS = "*"

data class WidgetRow(
    val title: String,
    val value: String,
    val sub: String? = null,
    val progress: Float? = null,
    val positive: Boolean = false,
)

data class WidgetData(
    val label: String,
    val headline: String,
    val short: String = headline,
    val caption: String? = null,
    val progress: Float? = null,
    val rows: List<WidgetRow> = emptyList(),
    val empty: String? = null,
    val art: WidgetArt? = null,
)

object WidgetLoader {
    private val dayFmt get() = DateTimeFormatter.ofPattern("d MMM", L10n.locale)
    private val timeFmt get() = DateTimeFormatter.ofPattern("HH:mm", L10n.locale)

    suspend fun load(repo: Repository, mode: WidgetMode, accountId: String?, own: Long? = null): WidgetData = read(repo, mode, accountId, own).let { d ->
        if (!Hush.on || mode == WidgetMode.RATES) d
        else d.copy(headline = Veil.text(d.headline), short = Veil.text(d.short), caption = d.caption?.let(Veil::text), rows = d.rows.map { it.copy(value = Veil.text(it.value), sub = it.sub?.let(Veil::text)) })
    }

    private suspend fun read(repo: Repository, mode: WidgetMode, accountId: String?, own: Long?): WidgetData {
        val s = repo.settings.current()
        val all = repo.db.accounts().all().filter { it.confirmed && !it.hidden }
        val cards = all.filter { !it.isJar }
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val monthStart = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()

        val primary = cards.firstOrNull { it.id == s.primaryAccountId } ?: cards.firstOrNull()
        val picked = when (accountId) {
            ALL_ACCOUNTS -> null
            null, "" -> primary
            else -> (if (mode == WidgetMode.JAR) all else cards).firstOrNull { it.id == accountId } ?: primary
        }
        val base = (picked?.takeIf { !it.isJar } ?: primary)?.cur ?: Currency.UAH
        val scope: (TransactionEntity) -> Boolean = { t ->
            if (accountId == ALL_ACCOUNTS && mode.allowsAll) cards.any { it.id == t.accountId }
            else t.accountId == picked?.id
        }
        val scopeName = if (accountId == ALL_ACCOUNTS && mode.allowsAll) "Усі картки" else picked?.name ?: "monosync"

        if (cards.isEmpty() && mode.needsCards) {
            return WidgetData("monosync", "—", empty = "Додай картку в застосунку")
        }

        val weekStart = today.minusDays(6).atStartOfDay(zone).toInstant().toEpochMilli()
        val recent = repo.range(minOf(monthStart, weekStart), Long.MAX_VALUE).first()
        val month = recent.filter { it.time >= monthStart }
        val categories = repo.db.categories().all()
        val catNames = categories.associate { it.id to it.name }

        return when (mode) {
            WidgetMode.BALANCE -> {
                val a = picked ?: return WidgetData("monosync", "—", empty = "Додай картку в застосунку")
                val spent = month.filter { it.accountId == a.id && it.kind == Kind.EXPENSE }.sumOf { it.cost }
                val caption = if (a.creditLimit > 0) "Власні ${Money.formatShort(a.balance ?: 0, a.cur)} · ліміт ${Money.formatShort(a.creditLimit, a.cur)}"
                else "За місяць ${Money.formatShort(-spent, a.cur)}"
                WidgetData(
                    label = a.name,
                    headline = a.balance?.let { Money.format(it + a.creditLimit, a.cur) } ?: "—",
                    short = a.balance?.let { Money.formatShort(it + a.creditLimit, a.cur) } ?: "—",
                    caption = caption,
                    rows = month.filter { it.accountId == a.id }.take(40).map { txRow(it, catNames, zone, today) },
                )
            }

            WidgetMode.TOTAL -> {
                val sums = sums(base, cards.filter { it.balance != null }.map { it.cur to (it.balance ?: 0) + it.creditLimit })
                val main = sums.firstOrNull() ?: (Currency.UAH to 0L)
                WidgetData(
                    label = "Усі рахунки",
                    headline = Money.format(main.second, main.first),
                    short = Money.formatShort(main.second, main.first),
                    caption = sums.drop(1).joinToString(" · ") { Money.formatShort(it.second, it.first) }.ifBlank { Plural.uk(cards.size, "рахунок", "рахунки", "рахунків") },
                    rows = cards.sortedByDescending { it.balance ?: 0 }.map {
                        WidgetRow(it.name, it.balance?.let { b -> Money.formatShort(b + it.creditLimit, it.cur) } ?: "—")
                    },
                )
            }

            WidgetMode.MONTH -> {
                val ex = month.filter { scope(it) && it.kind == Kind.EXPENSE }
                val sums = sums(base, ex.map { it.cur to it.cost })
                val main = sums.firstOrNull() ?: ((picked?.cur ?: Currency.UAH) to 0L)
                val budget = categories.limitSum(main.first, s.budgetCur).takeIf { it > 0 }
                val inMain = ex.filter { it.cur == main.first }
                WidgetData(
                    label = "$scopeName · ${today.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, L10n.locale)}",
                    headline = Money.format(main.second, main.first),
                    short = Money.formatShort(main.second, main.first),
                    caption = budget?.let { "з ${Money.formatShort(it, main.first)} бюджету" } ?: Plural.uk(ex.size, "покупка", "покупки", "покупок"),
                    progress = budget?.let { main.second.toFloat() / it },
                    rows = listOf(
                        WidgetRow("Сьогодні", Money.formatShort(inMain.filter { it.time >= dayStart }.sumOf { it.cost }, main.first)),
                        WidgetRow("За 7 днів", Money.formatShort(recent.filter { scope(it) && it.kind == Kind.EXPENSE && it.cur == main.first && it.time >= weekStart }.sumOf { it.cost }, main.first)),
                        WidgetRow("В середньому за день", Money.formatShort(main.second / today.dayOfMonth, main.first)),
                    ) + sums.drop(1).map { WidgetRow("У ${it.first.code}", Money.formatShort(it.second, it.first)) } +
                        inMain.spentByCategory().mapValues { it.value.first }.toList()
                            .sortedByDescending { it.second }
                            .map { (id, v) -> WidgetRow(catNames[id] ?: "Інше", Money.formatShort(v, main.first), progress = v.toFloat() / main.second.coerceAtLeast(1)) },
                )
            }

            WidgetMode.TODAY -> {
                val tx = month.filter { scope(it) && it.time >= dayStart }
                val ex = tx.filter { it.kind == Kind.EXPENSE }
                val sums = sums(base, ex.map { it.cur to it.cost })
                val main = sums.firstOrNull() ?: ((picked?.cur ?: Currency.UAH) to 0L)
                WidgetData(
                    label = "Сьогодні · $scopeName",
                    headline = Money.format(main.second, main.first),
                    short = Money.formatShort(main.second, main.first),
                    caption = if (ex.isEmpty()) "Ще без витрат" else Plural.uk(ex.size, "покупка", "покупки", "покупок"),
                    rows = tx.map { txRow(it, catNames, zone, today) },
                )
            }

            WidgetMode.RECENT -> {
                val tx = repo.db.transactions().observeRecent(200).first().filter(scope).take(50)
                val last = tx.firstOrNull()
                WidgetData(
                    label = if (accountId == ALL_ACCOUNTS) "Останні операції" else scopeName,
                    headline = last?.let { Money.format(it.amount, it.cur, signed = true) } ?: "—",
                    short = last?.let { Money.formatShort(it.amount, it.cur) } ?: "—",
                    caption = last?.let { "${it.description} · ${whenText(it.time, zone, today)}" },
                    rows = tx.drop(1).map { txRow(it, catNames, zone, today) },
                    empty = if (tx.isEmpty()) "Операцій ще немає" else null,
                )
            }

            WidgetMode.CATEGORIES -> {
                val cur = primary?.cur ?: Currency.UAH
                val ex = month.filter { it.kind == Kind.EXPENSE && it.cur == cur && cards.any { a -> a.id == it.accountId } }
                val budgets = categories.associate { it.id to it.limit(cur, s.budgetCur) }
                val by = ex.spentByCategory().mapValues { it.value.first }.toList().sortedByDescending { it.second }
                val total = by.sumOf { it.second }
                val top = by.firstOrNull()
                WidgetData(
                    label = "Цього місяця",
                    headline = Money.format(total, cur),
                    short = top?.let { catNames[it.first] ?: "Інше" } ?: Money.formatShort(total, cur),
                    caption = top?.let { "Найбільше: ${catNames[it.first] ?: "Інше"}" },
                    rows = by.map { (id, v) ->
                        val b = budgets[id]?.takeIf { it > 0 }
                        WidgetRow(
                            catNames[id] ?: "Інше",
                            Money.formatShort(v, cur) + (b?.let { " / " + Money.formatShort(it, cur) } ?: ""),
                            progress = b?.let { v.toFloat() / it } ?: (v.toFloat() / (top?.second ?: 1).coerceAtLeast(1)),
                        )
                    },
                    empty = if (by.isEmpty()) "Витрат цього місяця ще нема" else null,
                )
            }

            WidgetMode.JARS -> {
                val jars = all.filter { it.isJar }.sortedByDescending { it.balance ?: 0 }
                val sums = sums(base, jars.map { it.cur to (it.balance ?: 0) })
                val main = sums.firstOrNull() ?: (Currency.UAH to 0L)
                val first = jars.firstOrNull()
                WidgetData(
                    label = "Банки",
                    headline = Money.format(main.second, main.first),
                    short = Money.formatShort(main.second, main.first),
                    caption = if (jars.size == 1 && first?.goal != null) "${first.name} · ціль ${Money.formatShort(first.goal, first.cur)}" else Plural.uk(jars.size, "банка", "банки", "банок"),
                    progress = first?.goal?.takeIf { jars.size == 1 && it > 0 }?.let { (first.balance ?: 0).toFloat() / it },
                    rows = jars.map { j ->
                        WidgetRow(
                            j.name,
                            Money.formatShort(j.balance ?: 0, j.cur) + (j.goal?.let { " / " + Money.formatShort(it, j.cur) } ?: ""),
                            progress = j.goal?.takeIf { it > 0 }?.let { (j.balance ?: 0).toFloat() / it },
                        )
                    },
                    empty = if (jars.isEmpty()) "Банок поки нема" else null,
                )
            }

            WidgetMode.SUBSCRIPTIONS -> {
                val f = RoomFinance(repo)
                val dues = Forecast.dues(f.subscriptions(), f.loans(), today, today.plusDays(45))
                val next = dues.firstOrNull()
                WidgetData(
                    label = "Найближче списання",
                    headline = next?.name ?: "—",
                    short = next?.let { daysLeft(it.day, today) } ?: "—",
                    caption = next?.let { "${daysLeft(it.day, today)} · ${Money.formatShort(it.sum, it.currency)}" },
                    rows = dues.drop(1).map { WidgetRow(it.name, Money.formatShort(it.sum, it.currency), sub = daysLeft(it.day, today)) },
                    empty = if (dues.isEmpty()) "Найближчим часом списань немає" else null,
                )
            }

            else -> WidgetPlans(repo, s, today, zone, cards, all.filter { it.isJar }, picked, base, categories, month, scopeName, scope).load(mode, own)
        }
    }

    private fun sums(base: Currency, items: List<Pair<Currency, Long>>): List<Pair<Currency, Long>> =
        items.groupBy({ it.first }, { it.second }).map { it.key to it.value.sum() }
            .sortedWith(compareBy<Pair<Currency, Long>> { it.first != base }.thenByDescending { p -> items.count { it.first == p.first } }.thenBy { it.first.ordinal })

    private fun txRow(t: TransactionEntity, cats: Map<String, String>, zone: ZoneId, today: LocalDate) = WidgetRow(
        title = t.description,
        value = Money.formatShort(t.amount, t.cur).let { if (t.amount > 0) "+$it" else it },
        sub = listOfNotNull(whenText(t.time, zone, today), t.categoryId?.let { cats[it] }.takeIf { t.kind == Kind.EXPENSE }).joinToString(" · "),
        positive = t.amount > 0 && t.kind == Kind.INCOME,
    )

    private fun whenText(time: Long, zone: ZoneId, today: LocalDate): String {
        val dt = Instant.ofEpochMilli(time).atZone(zone)
        return when (dt.toLocalDate()) {
            today -> timeFmt.format(dt)
            today.minusDays(1) -> "Вчора"
            else -> dayFmt.format(dt)
        }
    }

    internal fun daysLeft(day: LocalDate, today: LocalDate): String {
        val d = ChronoUnit.DAYS.between(today, day)
        return when {
            d < 0 -> "Мало списатись"
            d == 0L -> "Сьогодні"
            d == 1L -> "Завтра"
            else -> "Через ${Plural.uk(d, "день", "дні", "днів")}"
        }
    }
}
