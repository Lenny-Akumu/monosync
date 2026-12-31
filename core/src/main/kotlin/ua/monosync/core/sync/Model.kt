package ua.monosync.core.sync

import java.io.InputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ua.monosync.core.Loan
import java.security.MessageDigest

/** An account as both devices see it; [live] ones are refreshed from the bank's API. */
@Serializable
data class SAccount(
    val id: String,
    val name: String,
    val currency: Int,
    val key: String,
    val type: String? = null,
    val jar: Boolean = false,
    val live: Boolean = false,
    val balance: Long? = null,
    /** When the balance was read. */
    val at: Long = 0,
    val credit: Long = 0,
    val pan: String? = null,
    val goal: Long? = null,
    val hidden: Boolean = false,
    /** A ready skin, "own:<hash>" for a picture (see [SkinBox]), [OWN_SKIN] when the picture is lost. */
    val skin: String? = null,
)

const val OWN_SKIN = "own"

/** [bank] is the id from the bank or a statement, the same on every device. */
@Serializable
data class STx(
    val id: String,
    val bank: String? = null,
    val account: String,
    val time: Long,
    val amount: Long,
    val currency: Int,
    val kind: String,
    val title: String,
    val other: String? = null,
    val opAmount: Long? = null,
    val opCurrency: Int? = null,
    val mcc: Int? = null,
    val category: String? = null,
    val comment: String? = null,
    val receipt: String? = null,
    val balance: Long? = null,
    val edited: Boolean = false,
    val deleted: Boolean = false,
    /** Categories next to the main one, by name. */
    val tags: List<String> = emptyList(),
    /** The receipt photo, see [SkinBox]. */
    val photo: String? = null,
    /** Marks, shares and refunds, see [ua.monosync.core.Extra]. */
    val extra: String? = null,
)

/** A subscription the user changed or dismissed. [was] is the price of its latest charge, it tells apart subscriptions of one merchant. */
@Serializable
data class SSub(val name: String, val amount: Long, val currency: Int, val period: String, val hidden: Boolean = false, val was: Long? = null)

const val EXPENSE = "expense"
const val INCOME = "income"
const val TRANSFER = "transfer"

/** Everything one device shares. A new [db] means its data was started over. */
@Serializable
data class Snapshot(
    val db: String,
    val accounts: List<SAccount> = emptyList(),
    val txs: List<STx> = emptyList(),
    val removed: Set<String> = emptySet(),
    val categories: Set<String> = emptySet(),
    val budgets: Map<String, Long> = emptyMap(),
    /** Limits in other currencies, see [ua.monosync.core.Budgets.key]. */
    val moreBudgets: Map<String, Long> = emptyMap(),
    val subs: Set<String> = emptySet(),
    val subInfo: Map<String, SSub> = emptyMap(),
    /** Pictures and colours, see [ua.monosync.core.SubIcon]; empty in a patch takes the picture away. */
    val subIcons: Map<String, String> = emptyMap(),
    val loans: Map<String, Loan> = emptyMap(),
    /** What the AI has learned about own categories, see [ua.monosync.core.ai.SortBook]. */
    val sorting: Map<String, String> = emptyMap(),
    /** Icons chosen for categories, by name; empty in a patch takes the choice away. */
    val catIcons: Map<String, String> = emptyMap(),
    /** Days of the marks, see [ua.monosync.core.MarkDays]; empty takes the days away. */
    val marks: Map<String, String> = emptyMap(),
    /** Debts written by hand, see [ua.monosync.core.Owed]; empty takes one away. */
    val debts: Map<String, String> = emptyMap(),
) {
    @OptIn(ExperimentalSerializationApi::class)
    fun rev(): String = MessageDigest.getInstance("SHA-256").also { d ->
        object : OutputStream() {
            override fun write(b: Int) = d.update(b.toByte())
            override fun write(b: ByteArray, off: Int, len: Int) = d.update(b, off, len)
        }.buffered().use { syncJson.encodeToStream(this, it) }
    }.digest().joinToString("") { "%02x".format(it) }
}

/** Straight into the file, without the whole text in memory. */
@OptIn(ExperimentalSerializationApi::class)
inline fun <reified T> T.zip(to: OutputStream) = GZIPOutputStream(to).buffered().use { syncJson.encodeToStream(this, it) }

@OptIn(ExperimentalSerializationApi::class)
inline fun <reified T> unzip(from: InputStream): T = GZIPInputStream(from).buffered().use { syncJson.decodeFromStream(it) }

/** Changes one device has to make. Zero in [budgets] takes the budget away. */
@Serializable
data class Patch(
    val accounts: List<SAccount> = emptyList(),
    val txs: List<STx> = emptyList(),
    val renamed: Map<String, String> = emptyMap(),
    val removed: Set<String> = emptySet(),
    val categories: Set<String> = emptySet(),
    val dropped: Set<String> = emptySet(),
    val budgets: Map<String, Long> = emptyMap(),
    val moreBudgets: Map<String, Long> = emptyMap(),
    val subs: Set<String> = emptySet(),
    val unsubs: Set<String> = emptySet(),
    val subInfo: Map<String, SSub> = emptyMap(),
    /** Pictures and colours, see [ua.monosync.core.SubIcon]; empty in a patch takes the picture away. */
    val subIcons: Map<String, String> = emptyMap(),
    val loans: Map<String, Loan> = emptyMap(),
    /** What the AI has learned about own categories, see [ua.monosync.core.ai.SortBook]. */
    val sorting: Map<String, String> = emptyMap(),
    /** Icons chosen for categories, by name; empty in a patch takes the choice away. */
    val catIcons: Map<String, String> = emptyMap(),
    /** Days of the marks, see [ua.monosync.core.MarkDays]; empty takes the days away. */
    val marks: Map<String, String> = emptyMap(),
    /** Debts written by hand, see [ua.monosync.core.Owed]; empty takes one away. */
    val debts: Map<String, String> = emptyMap(),
) {
    val isEmpty get() = this == Patch()
    val size get() = txs.size + removed.size + accounts.size + categories.size + dropped.size + budgets.size + moreBudgets.size + subs.size + unsubs.size + subInfo.size + subIcons.size + loans.size + sorting.size + catIcons.size + marks.size + debts.size
}

/** What the phone remembers of the last sync: which rows are the same and how both sides looked. */
@Serializable
data class SyncState(
    val accounts: Map<String, String>,
    val txs: Map<String, String>,
    val phone: Snapshot,
    val pc: Snapshot,
    val rev: String,
)

val syncJson = Json { ignoreUnknownKeys = true; encodeDefaults = false }
