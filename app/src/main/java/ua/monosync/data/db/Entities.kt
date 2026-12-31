package ua.monosync.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import ua.monosync.core.CashBox
import ua.monosync.core.Currency
import ua.monosync.core.Receipt

object Kind {
    const val EXPENSE = "EXPENSE"
    const val INCOME = "INCOME"
    const val TRANSFER = "TRANSFER"
}

object Source {
    const val NOTIFICATION = "NOTIFICATION"
    const val API = "API"
    const val MANUAL = "MANUAL"
    const val IMPORT = "IMPORT"
}

object SyncState {
    const val PENDING = "PENDING"
    const val SYNCED = "SYNCED"
    const val ERROR = "ERROR"
    const val SKIPPED = "SKIPPED"
}

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    val cardKey: String,
    val type: String? = null,
    val currency: Int = Currency.UAH.iso,
    val maskedPan: String? = null,
    val iban: String? = null,
    val balance: Long? = null,
    val creditLimit: Long = 0,
    val confirmed: Boolean = false,
    val hidden: Boolean = false,
    val fromApi: Boolean = false,
    val notionAccountId: String? = null,
    val lastStatementAt: Long = 0,
    val sortOrder: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
    val goal: Long? = null,
    val skin: String? = null,
    /** Card keys of the cards merged into this one, joined by "|". */
    val aliases: String? = null,
)

@Entity(
    tableName = "transactions",
    indices = [Index(value = ["monoId"], unique = true), Index("accountId"), Index("time")],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val monoId: String? = null,
    val accountId: String,
    val time: Long,
    val amount: Long,
    val currency: Int,
    val operationAmount: Long? = null,
    val operationCurrency: Int? = null,
    val description: String,
    val genericDescription: Boolean = false,
    val mcc: Int? = null,
    val categoryId: String? = null,
    val kind: String,
    val transferAccountId: String? = null,
    val balanceAfter: Long? = null,
    val comment: String? = null,
    val source: String,
    val rawText: String? = null,
    val notionPageId: String? = null,
    val notionDb: String? = null,
    val syncState: String = SyncState.PENDING,
    val syncError: String? = null,
    val userEdited: Boolean = false,
    val deleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val receipt: String? = null,
    /** More categories next to the main one, ids joined by "|". */
    val tags: String? = null,
    /** File name of the kept receipt photo. */
    val photo: String? = null,
    /** Marks, shares and refunds, see [ua.monosync.core.Extra]. */
    val extra: String? = null,
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val budget: Long? = null,
    val groupKey: String? = null,
    val fromNotion: Boolean = false,
    val sortOrder: Int = 0,
    /** Limits in other currencies: "978:6000,840:2000". */
    val moreBudgets: String? = null,
    /** The chosen picture, see [ua.monosync.common.CatIcons]. */
    val icon: String? = null,
)

val AccountEntity.canHaveLimit: Boolean get() = !isJar && !isCash && ua.monosync.core.Limits.fits(currency, type)
val TransactionEntity.isLimit: Boolean get() = ua.monosync.core.Limits.isLimit(monoId)

fun CategoryEntity.limits(main: Currency): Map<Currency, Long> = buildMap {
    moreBudgets?.split(',')?.forEach { p -> Currency.byIso(p.substringBefore(':').toIntOrNull())?.let { c -> p.substringAfter(':').toLongOrNull()?.takeIf { it > 0 }?.let { put(c, it) } } }
    remove(main)
    budget?.takeIf { it > 0 }?.let { put(main, it) }
}

fun CategoryEntity.limit(c: Currency, main: Currency): Long = limits(main)[c] ?: 0

fun CategoryEntity.withLimit(c: Currency, v: Long, main: Currency): CategoryEntity =
    if (c == main) copy(budget = v.takeIf { it > 0 })
    else copy(moreBudgets = (limits(main) - main + (c to v)).filterValues { it > 0 }.entries.joinToString(",") { "${it.key.iso}:${it.value}" }.ifEmpty { null })

fun List<CategoryEntity>.limitSum(c: Currency, main: Currency): Long = sumOf { it.limit(c, main) }

object InboxKind {
    const val FAILED = "failed"
    const val MISSED = "missed"
    const val PRICE = "price"
    const val DUE = "due"
    const val INFO = "info"
    const val ERROR = "error"
}

@Entity(tableName = "inbox", indices = [Index(value = ["key"], unique = true)])
data class InboxEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String,
    val time: Long,
    val kind: String,
    val title: String,
    val text: String,
    val read: Boolean = false,
    val target: String? = null,
)

@Entity(tableName = "subscriptions", indices = [Index(value = ["key"], unique = true)])
data class SubscriptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String,
    val name: String,
    val amount: Long,
    val currency: Int,
    val accountId: String?,
    val period: String,
    val lastCharge: Long,
    val nextCharge: Long,
    val remind: Boolean = true,
    val dismissed: Boolean = false,
    val manual: Boolean = false,
    val userEdited: Boolean = false,
    val notifiedFor: Long = 0,
    @ColumnInfo(defaultValue = "0") val retryDays: Int = 0,
    val notionPageId: String? = null,
    val notionSig: String? = null,
    val icon: String? = null,
)

/** A credit or a purchase in parts; [data] is a core Loan. */
@Entity(tableName = "loans")
data class LoanEntity(@PrimaryKey val id: String, val data: String)

@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey val pattern: String,
    val categoryId: String,
)

@Entity(tableName = "raw_notifications", indices = [Index(value = ["hash"], unique = true)])
data class RawNotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val hash: String,
    val postedAt: Long,
    val title: String?,
    val text: String?,
    val parsed: Boolean,
    val transactionId: Long? = null,
    /** "mono", a Ukrainian bank key or "app:<package>". */
    val source: String? = null,
)

val AccountEntity.cur: Currency get() = Currency.byIso(currency) ?: Currency.UAH
val TransactionEntity.cur: Currency get() = Currency.byIso(currency) ?: Currency.UAH
val AccountEntity.available: Long? get() = balance?.let { it + creditLimit }
val AccountEntity.isJar: Boolean get() = type == JAR_TYPE
val AccountEntity.isCash: Boolean get() = CashBox.isCash(id)

const val JAR_TYPE = "jar"

private val receipts = android.util.LruCache<String, Receipt>(300)

val TransactionEntity.bill: Receipt?
    get() = receipt?.let { r -> receipts.get(r) ?: Receipt.fromJson(r)?.also { receipts.put(r, it) } }

private val extras = android.util.LruCache<String, ua.monosync.core.Extra>(500)

val TransactionEntity.more: ua.monosync.core.Extra
    get() = extra?.let { e -> extras.get(e) ?: ua.monosync.core.Extra.of(e).also { extras.put(e, it) } } ?: ua.monosync.core.Extra.NONE
val TransactionEntity.aside: Long get() = if (extra == null || kind == Kind.TRANSFER) 0 else more.aside(amount)
/** What an expense cost the user, without the parts of others and refunds. */
val TransactionEntity.cost: Long get() = -amount - aside
val TransactionEntity.gain: Long get() = amount - aside

/** What the marks and debts are counted from. */
class ExtraLine(val id: Long, val time: Long, val amount: Long, val currency: Int, val description: String, val mcc: Int?, val kind: String, val extra: String?) {
    fun row() = ua.monosync.core.ExtraRow("$id", time, amount, currency, description, mcc, kind == Kind.TRANSFER, ua.monosync.core.Extra.of(extra))
}

fun TransactionEntity.extraRow() = ua.monosync.core.ExtraRow("$id", time, amount, currency, description, mcc, kind == Kind.TRANSFER, more)

/** Expense by category, taken from the receipt when there is one. */
val TransactionEntity.parts: Map<String?, Long>
    get() = ((if (kind == Kind.EXPENSE) bill else null)?.split(-amount, categoryId, cur) ?: mapOf(categoryId to -amount)).let { if (kind == Kind.EXPENSE) ua.monosync.core.Extra.net(it, aside) else it }

/** Category to money spent and number of operations. */
fun List<TransactionEntity>.spentByCategory(): Map<String?, Pair<Long, Int>> =
    flatMap { it.parts.entries }.groupBy({ it.key }, { it.value }).mapValues { (_, l) -> l.sum() to l.size }

/** Ids kept in one column. */
object Tags {
    fun of(s: String?): List<String> = s?.split('|')?.filter { it.isNotEmpty() } ?: emptyList()
    fun join(l: List<String>): String? = l.distinct().joinToString("|").ifEmpty { null }
    fun add(s: String?, id: String) = join(of(s) + id)
}

val TransactionEntity.tagIds: List<String> get() = Tags.of(tags)
