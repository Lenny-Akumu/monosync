package ua.monosync.core.sync

import ua.monosync.core.Limits
import ua.monosync.core.Loan
import ua.monosync.core.Mcc
import java.util.UUID
import kotlin.math.abs

const val NEW = "new:"

private const val QUARTER = 15 * 60_000L
private const val DAY_PART = 18 * 3600_000L

/**
 * Three-way merge: a field goes to the other side when it changed since the last sync, the phone wins a tie.
 * With [same] the "phone" is a PC too: both sides keep the same ids and both rows of a transfer.
 */
class Merge(
    private val old: SyncState?, private val phone: Snapshot, private val pc: Snapshot, private val same: Boolean = false,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private val state = old?.takeIf { it.pc.db == pc.db && it.phone.db == phone.db }
    private val accounts = HashMap<String, String>()
    /** Accounts deleted on one device. */
    private val accountsGone = HashMap<String, String>()
    private val links = HashMap<String, String>()

    lateinit var toPhone: Patch
        private set
    lateinit var toPc: Patch
        private set

    private class Out {
        val accounts = ArrayList<SAccount>()
        val txs = ArrayList<STx>()
        val renamed = HashMap<String, String>()
        val removed = LinkedHashSet<String>()
        val categories = LinkedHashSet<String>()
        val dropped = LinkedHashSet<String>()
        val budgets = LinkedHashMap<String, Long>()
        val moreBudgets = LinkedHashMap<String, Long>()
        val subs = LinkedHashSet<String>()
        val unsubs = LinkedHashSet<String>()
        val subInfo = LinkedHashMap<String, SSub>()
        val subIcons = LinkedHashMap<String, String>()
        val loans = LinkedHashMap<String, Loan>()
        val sorting = LinkedHashMap<String, String>()
        val catIcons = LinkedHashMap<String, String>()
        val marks = LinkedHashMap<String, String>()
        val debts = LinkedHashMap<String, String>()
        fun done() = Patch(accounts, txs, renamed, removed, categories, dropped, budgets, moreBudgets, subs, unsubs, subInfo, subIcons, loans, sorting, catIcons, marks, debts)
    }

    private val outPhone = Out()
    private val outPc = Out()

    init {
        accounts()
        txs()
        lists()
        toPhone = outPhone.done()
        toPc = outPc.done()
    }

    private fun toPcId(id: String) = if (same) id else pcId(id)
    /** What the other side calls this row when it has not been met there yet. */
    private fun idOf(t: STx) = if (same) t.id else t.bank

    /** Null keeps both sides as they are. */
    private fun <T> pick(p: T, c: T, base: Pair<T, T>?, first: () -> T?): T? = when {
        p == c -> null
        base == null -> first()
        p != base.first -> p
        c != base.second -> c
        else -> null
    }

    private fun accounts() {
        val phones = phone.accounts.associateBy { it.id }
        val pcs = pc.accounts.associateBy { it.id }
        val taken = HashSet<String>()
        fun link(p: String, c: String) { accounts[p] = c; taken += c }
        fun free(p: SAccount) = p.id !in accounts
        phone.accounts.forEach { if (it.id in pcs) link(it.id, it.id) }
        phone.accounts.filter(::free).forEach { p -> toPcId(p.id).let { if (it != p.id && it in pcs && it !in taken) link(p.id, it) } }
        phone.accounts.filter(::free).forEach { p -> state?.accounts?.get(p.id)?.let { if (it in pcs && it !in taken) link(p.id, it) } }
        phone.accounts.filter(::free).forEach { p ->
            pc.accounts.firstOrNull { c -> c.id !in taken && c.key == p.key && c.currency == p.currency && c.jar == p.jar && !(p.live && c.live) }?.let { link(p.id, it.id) }
        }

        val pBase = state?.phone?.accounts.orEmpty().associateBy { it.id }
        val cBase = state?.pc?.accounts.orEmpty().associateBy { it.id }
        accounts.forEach { (pid, cid) ->
            val p = phones.getValue(pid)
            val c = pcs.getValue(cid)
            val pb = pBase[pid]; val cb = cBase[cid]
            fun <T> base(f: (SAccount) -> T) = if (pb != null && cb != null) f(pb) to f(cb) else null
            var np = p; var nc = c
            pick(p.name, c.name, base { it.name }) { p.name }?.let { np = np.copy(name = it); nc = nc.copy(name = it) }
            pick(p.hidden, c.hidden, base { it.hidden }) { p.hidden }?.let { np = np.copy(hidden = it); nc = nc.copy(hidden = it) }
            if (p.skin != OWN_SKIN && c.skin != OWN_SKIN) {
                val s = pick(p.skin.orEmpty(), c.skin.orEmpty(), base { it.skin.orEmpty() }) { (p.skin ?: c.skin).orEmpty() }
                if (s != null) { np = np.copy(skin = s.ifEmpty { null }); nc = nc.copy(skin = s.ifEmpty { null }) }
            }
            if (p.balance != c.balance || p.credit != c.credit) {
                if (p.balance != null && (c.balance == null || p.at >= c.at)) nc = nc.copy(balance = p.balance, at = p.at, credit = p.credit)
                else if (c.balance != null) np = np.copy(balance = c.balance, at = c.at, credit = c.credit)
            }
            if (np != p) outPhone.accounts += np
            if (nc != c) outPc.accounts += nc
        }

        // An account that was deleted on one device stays on the other and is not brought back.
        val known = state?.accounts.orEmpty()
        phone.accounts.filter(::free).forEach { p ->
            if (p.id in known) return@forEach
            val id = toPcId(p.id)
            accounts[p.id] = id
            outPc.accounts += p.copy(id = id)
        }
        val gone = known.values.toSet()
        pc.accounts.forEach { c ->
            if (c.id in taken || c.id in gone) return@forEach
            val id = if (same) c.id else phoneId(c.id)
            if (id in phones) return@forEach
            accounts[id] = c.id
            outPhone.accounts += c.copy(id = id)
        }
        known.forEach { (p, c) -> if (p !in accounts && ((p in phones) != (c in pcs))) accountsGone[p] = c }
    }

    private data class Sum(val account: String, val amount: Long, val currency: Int, val opAmount: Long?, val opCurrency: Int?, val kind: String, val other: String?)

    private fun sum(t: STx) = Sum(t.account, t.amount, t.currency, t.opAmount, t.opCurrency, t.kind, t.other)
    private fun STx.with(s: Sum) = copy(account = s.account, amount = s.amount, currency = s.currency, opAmount = s.opAmount, opCurrency = s.opCurrency, kind = s.kind, other = s.other)

    private fun txs() {
        val back = accounts.entries.associate { (p, c) -> c to p }
        fun STx.forPc() = copy(account = accounts[account] ?: account, other = other?.let { accounts[it] ?: it })
        fun STx.forPhone() = copy(account = back[account] ?: account, other = other?.let { back[it] ?: it })

        val known = accounts.values.toSet()
        val dead = phone.txs.filter { it.deleted }.mapNotNullTo(HashSet()) { it.bank }
        val pcs = pc.txs.associateBy { it.id }
        val phones = phone.txs.filter { !it.deleted }.associate { it.id to it.forPc() }
        val taken = HashSet<String>()
        fun link(p: String, c: String) { links[p] = c; taken += c }

        phones.values.forEach { p -> idOf(p)?.let { if (it in pcs) link(p.id, it) } }
        val stale = LinkedHashSet<String>()
        state?.txs?.forEach { (p, c) ->
            if (p !in phones || c !in pcs) return@forEach
            if (p !in links) { if (c !in taken) link(p, c) } else if (links[p] != c && c !in taken) stale += c
        }

        // The same purchase seen by the phone in a notification and by the PC in a statement.
        val open = pc.txs.filter { it.id !in taken && it.id !in stale && it.id !in dead }
        val bySum = HashMap<Triple<String, Long, Int>, MutableList<STx>>()
        fun keys(t: STx) = listOfNotNull(Triple(t.account, t.amount, t.currency), t.opAmount?.let { Triple(t.account, it, t.opCurrency ?: 0) })
        open.forEach { c -> keys(c).forEach { bySum.getOrPut(it) { ArrayList() } += c } }
        phones.values.sortedBy { it.time }.forEach { p ->
            val now = links[p.id]
            if (now != null && (p.bank != null || pcs.getValue(now).bank != null)) return@forEach
            val c = keys(p).flatMap { bySum[it].orEmpty() }.filter { it.id !in taken && (now == null || it.bank != null) && twins(p, it) }.minByOrNull { abs(it.time - p.time) } ?: return@forEach
            if (now != null) stale += now
            link(p.id, c.id)
        }
        outPc.removed += stale

        val pBase = state?.phone?.txs.orEmpty().associateBy { it.id }
        val cBase = state?.pc?.txs.orEmpty().associateBy { it.id }
        val moves = (pc.txs + phones.values).filter { it.kind == TRANSFER && it.amount < 0 && it.other != null }.groupBy { it.other!! }
        // The phone keeps one row for a move between own cards, the PC keeps both sides.
        fun mirrored(t: STx) = !same && t.amount > 0 && moves[t.account].orEmpty().any {
            it.id != t.id && abs(it.time - t.time) <= 5 * 60_000L && (it.currency != t.currency || it.amount == -t.amount)
        }
        val removedOnPhone = HashSet<String>()
        // Deleted before the last sync and then brought back by hand.
        val backOnPc = state?.pc?.removed.orEmpty().filterTo(HashSet()) { it in pcs && it !in pc.removed }
        fun backOnPhone(p: STx) = pBase[p.id]?.deleted == true || state != null && p.id in state.phone.removed
        // The hidden side of a move that is no longer a move is an operation again, not a deletion.
        val apart = HashMap<String, String>()
        fun leftAlone(id: String) = id in cBase && pcs.getValue(id).let { t ->
            pc.txs.any {
                it.amount < 0 && it.account != t.account && (t.kind != TRANSFER || t.other == it.account) && it.id in taken &&
                    abs(it.time - t.time) <= 5 * 60_000L && (it.currency != t.currency || it.amount == -t.amount)
            }
        }
        phone.txs.filter { it.deleted && !mirrored(it.forPc()) }.forEach { p ->
            if (!same && p.bank != null && p.bank in pcs && p.bank !in taken && pBase[p.id]?.deleted == true && leftAlone(p.bank)) { apart[p.bank] = p.id; return@forEach }
            listOfNotNull(p.bank, state?.txs?.get(p.id)).forEach { id ->
                if (id !in taken && id !in pc.removed && id !in backOnPc && (id in pcs || id == p.bank)) { removedOnPhone += id; outPc.removed += id }
            }
        }

        for (p in phones.values) {
            val cid = links[p.id]
            if (cid == null) {
                val was = state?.txs?.get(p.id)
                if ((idOf(p) in pc.removed || was in pc.removed) && !backOnPhone(p)) { outPhone.removed += p.id; continue }
                if (p.account !in known) continue
                val id = idOf(p) ?: ("own:" + newId())
                links[p.id] = id
                outPc.txs += p.copy(id = id)
                continue
            }
            val c = pcs.getValue(cid)
            val pb = pBase[p.id]?.forPc(); val cb = cBase[cid]
            fun <T> base(f: (STx) -> T) = if (pb != null && cb != null) f(pb) to f(cb) else null
            var np = p; var nc = c
            fun both(f: (STx) -> STx) { np = f(np); nc = f(nc) }
            val touched = p.edited || c.edited
            val byPc = c.edited && !p.edited
            pick(sum(p), sum(c), base(::sum)) {
                if (byPc || (!touched && p.bank == null && c.bank != null && p.kind != TRANSFER)) sum(c) else sum(p)
            }?.let { s -> both { it.with(s) } }
            pick(p.time, c.time, base { it.time }) { if (!touched) null else if (byPc) c.time else p.time }?.let { v -> both { it.copy(time = v) } }
            pick(p.title, c.title, base { it.title }) { if (!touched) null else if (byPc) c.title else p.title }?.let { v -> both { it.copy(title = v) } }
            pick(p.category.orEmpty(), c.category.orEmpty(), base { it.category.orEmpty() }) { (p.category ?: c.category).orEmpty() }?.let { v -> both { it.copy(category = v.ifEmpty { null }) } }
            pick(p.comment.orEmpty(), c.comment.orEmpty(), base { it.comment.orEmpty() }) { (p.comment ?: c.comment).orEmpty() }?.let { v -> both { it.copy(comment = v.ifEmpty { null }) } }
            pick(p.receipt.orEmpty(), c.receipt.orEmpty(), base { it.receipt.orEmpty() }) { (p.receipt ?: c.receipt).orEmpty() }?.let { v -> both { it.copy(receipt = v.ifEmpty { null }) } }
            pick(p.tags, c.tags, base { it.tags }) { p.tags.ifEmpty { c.tags } }?.let { v -> both { it.copy(tags = v) } }
            pick(p.photo.orEmpty(), c.photo.orEmpty(), base { it.photo.orEmpty() }) { (p.photo ?: c.photo).orEmpty() }?.let { v -> both { it.copy(photo = v.ifEmpty { null }) } }
            pick(p.extra.orEmpty(), c.extra.orEmpty(), base { it.extra.orEmpty() }) { (p.extra ?: c.extra).orEmpty() }?.let { v -> both { it.copy(extra = v.ifEmpty { null }) } }
            if (np.category in np.tags || nc.category in nc.tags) both { t -> t.copy(tags = t.tags - setOfNotNull(t.category)) }
            // "Not my cash" is an answer too, though nothing else in the row changes.
            if (p.edited != c.edited && np.kind == INCOME && nc.kind == INCOME) both { it.copy(edited = true) }
            if (p.mcc == null && c.mcc != null) np = np.copy(mcc = c.mcc) else if (c.mcc == null && p.mcc != null) nc = nc.copy(mcc = p.mcc)
            if (p.bank == null && c.bank != null) {
                np = np.copy(bank = c.bank)
                if (same) {
                    outPhone.renamed[p.id] = c.id
                    links.remove(p.id); links[c.id] = c.id
                    np = np.copy(id = c.id)
                }
            }
            if (p.bank != null && c.bank == null) {
                // The phone has met this row in the bank's statement, the PC will meet it under the same id.
                outPc.renamed[cid] = p.bank
                links[p.id] = p.bank
                nc = nc.copy(id = p.bank, bank = p.bank)
            }
            if (np != p) outPhone.txs += np.forPhone()
            if (nc != c && (nc.id == c.id || nc.copy(id = c.id, bank = c.bank) != c)) outPc.txs += nc
        }

        for (c in pc.txs) {
            val hidden = apart[c.id]?.takeIf { c.account in back }
            if (hidden != null) {
                val alone = if (c.kind == TRANSFER) c.copy(kind = INCOME, other = null) else c
                links[hidden] = c.id
                outPhone.txs += alone.forPhone().copy(id = hidden, deleted = false)
                if (alone != c) outPc.txs += alone
                continue
            }
            val old = if (c.id in backOnPc) phone.txs.firstOrNull { it.deleted && (it.bank == c.id || it.id == c.id) }?.id else null
            if (c.id in taken || c.id in stale || c.id in removedOnPhone || c.id in dead && old == null) continue
            if (c.account !in back) continue
            val id = if (same) c.id else old ?: (NEW + c.id)
            links[id] = c.id
            outPhone.txs += c.forPhone().copy(id = id, deleted = old == null && c.bank != null && mirrored(c))
        }
    }

    private fun twins(p: STx, c: STx): Boolean {
        if (p.bank != c.bank && (Limits.isLimit(p.bank) || Limits.isLimit(c.bank))) return false
        val gap = abs(p.time - c.time)
        if (p.kind == TRANSFER && c.kind == TRANSFER && p.other != c.other) return false
        if (p.bank == null && c.bank == null) return gap == 0L
        if (p.bank != null && c.bank != null) return p.bank.startsWith("imp:") && c.bank.startsWith("imp:") && gap == 0L && p.title == c.title
        val imported = (p.bank ?: c.bank)!!.startsWith("imp:")
        return gap <= if (imported) DAY_PART else QUARTER
    }

    private fun lists() {
        fun low(s: Set<String>) = s.mapTo(HashSet()) { it.trim().lowercase() }
        // The PC knows these by itself.
        val builtIn = low(Mcc.groups.mapTo(HashSet()) { it.title } + "Інше")
        val onPhone = low(phone.categories); val onPc = low(pc.categories)
        val wasPhone = low(state?.phone?.categories.orEmpty()); val wasPc = low(state?.pc?.categories.orEmpty())
        fun norm(s: String) = s.trim().lowercase()
        val dropped = if (phone.categories.isEmpty() && !same) emptySet() else pc.categories.filterTo(LinkedHashSet()) { norm(it) in wasPhone && norm(it) !in onPhone }
        outPc.dropped += dropped
        phone.categories.filter { norm(it) !in onPc && norm(it) !in wasPc && norm(it) !in builtIn }.forEach { outPc.categories += it }
        // A PC lists only its own categories, so one that is gone from the other side was deleted there.
        val left = if (same) phone.categories.filterTo(HashSet()) { norm(it) in wasPc && norm(it) !in onPc } else emptySet()
        outPhone.dropped += left
        pc.categories.filter { norm(it) !in onPhone && it !in dropped }.forEach { outPhone.categories += it }

        loans()
        budgets({ it.budgets }, { it.budgets })
        budgets({ it.moreBudgets }, { it.moreBudgets })
        (phone.subs + pc.subs).forEach { k ->
            val p = k in phone.subs; val c = k in pc.subs
            val v = pick(p, c, state?.let { (k in it.phone.subs) to (k in it.pc.subs) }) { true } ?: return@forEach
            if (v != p) (if (v) outPhone.subs else outPhone.unsubs) += k
            if (v != c) (if (v) outPc.subs else outPc.unsubs) += k
        }
        (phone.subInfo.keys + pc.subInfo.keys).forEach { k ->
            val p = phone.subInfo[k]?.copy(was = null); val c = pc.subInfo[k]?.copy(was = null)
            val v = pick(p, c, state?.let { it.phone.subInfo[k]?.copy(was = null) to it.pc.subInfo[k]?.copy(was = null) }) { p ?: c } ?: return@forEach
            val full = if (v == p) phone.subInfo.getValue(k) else pc.subInfo.getValue(k)
            if (v != p) outPhone.subInfo[k] = full
            if (v != c) outPc.subInfo[k] = full
        }
        (phone.subIcons.keys + pc.subIcons.keys).forEach { k ->
            val p = phone.subIcons[k].orEmpty(); val c = pc.subIcons[k].orEmpty()
            val v = pick(p, c, state?.let { it.phone.subIcons[k].orEmpty() to it.pc.subIcons[k].orEmpty() }) { p.ifEmpty { c } } ?: return@forEach
            if (v != p) outPhone.subIcons[k] = v
            if (v != c) outPc.subIcons[k] = v
        }
        (phone.catIcons.keys + pc.catIcons.keys).forEach { k ->
            val p = phone.catIcons[k].orEmpty(); val c = pc.catIcons[k].orEmpty()
            val v = pick(p, c, state?.let { it.phone.catIcons[k].orEmpty() to it.pc.catIcons[k].orEmpty() }) { p.ifEmpty { c } } ?: return@forEach
            if (v != p) outPhone.catIcons[k] = v
            if (v != c) outPc.catIcons[k] = v
        }
        (phone.marks.keys + pc.marks.keys).forEach { k ->
            val p = phone.marks[k].orEmpty(); val c = pc.marks[k].orEmpty()
            val v = pick(p, c, state?.let { it.phone.marks[k].orEmpty() to it.pc.marks[k].orEmpty() }) { p.ifEmpty { c } } ?: return@forEach
            if (v != p) outPhone.marks[k] = v
            if (v != c) outPc.marks[k] = v
        }
        (phone.debts.keys + pc.debts.keys).forEach { k ->
            val p = phone.debts[k].orEmpty(); val c = pc.debts[k].orEmpty()
            val v = pick(p, c, state?.let { it.phone.debts[k].orEmpty() to it.pc.debts[k].orEmpty() }) { p.ifEmpty { c } } ?: return@forEach
            if (v != p) outPhone.debts[k] = v
            if (v != c) outPc.debts[k] = v
        }
        (phone.sorting.keys + pc.sorting.keys).forEach { k ->
            val p = phone.sorting[k].orEmpty(); val c = pc.sorting[k].orEmpty()
            val v = pick(p, c, state?.let { it.phone.sorting[k].orEmpty() to it.pc.sorting[k].orEmpty() }) { p.ifEmpty { c } }?.ifEmpty { null } ?: return@forEach
            if (v != p) outPhone.sorting[k] = v
            if (v != c) outPc.sorting[k] = v
        }
    }

    private fun loans() = (phone.loans.keys + pc.loans.keys).forEach { k ->
        val p = phone.loans[k]; val c = pc.loans[k]
        val v = if (p == null || c == null) p ?: c else pick(p, c, state?.let { it.phone.loans[k] to it.pc.loans[k] }) { p }
        if (v == null) return@forEach
        if (v != p) outPhone.loans[k] = v
        if (v != c) outPc.loans[k] = v
    }

    private fun budgets(of: (Snapshot) -> Map<String, Long>, out: (Out) -> MutableMap<String, Long>) = (of(phone).keys + of(pc).keys).forEach { k ->
        val p = of(phone)[k] ?: 0; val c = of(pc)[k] ?: 0
        val v = pick(p, c, state?.let { (of(it.phone)[k] ?: 0L) to (of(it.pc)[k] ?: 0L) }) { if (p > 0) p else c } ?: return@forEach
        if (v != p) out(outPhone)[k] = v
        if (v != c) out(outPc)[k] = v
    }

    /** [rows] tells which phone rows the "new:" ones became, [after] is the PC once it took its changes, [mine] is this side if it is known. */
    fun finish(rows: Map<String, String>, after: Snapshot, mine: Snapshot? = null): SyncState {
        val done = HashMap<String, String>()
        links.forEach { (p, c) -> (if (p.startsWith(NEW)) rows[p.removePrefix(NEW)] else p)?.let { done[it] = c } }
        return SyncState(accounts + accountsGone, done, mine ?: phone.plus(toPhone, rows), after, after.rev())
    }
}

/** Banks added on the phone and on the PC are the same bank under different prefixes. */
private fun pcId(id: String) = if (id.startsWith("ua:")) "bank:" + id.removePrefix("ua:") else id
private fun phoneId(id: String) = if (id.startsWith("bank:")) "ua:" + id.removePrefix("bank:") else id

internal fun Snapshot.plus(p: Patch, rows: Map<String, String>): Snapshot {
    val acc = accounts.associateByTo(LinkedHashMap()) { it.id }
    p.accounts.forEach { acc[it.id] = it }
    val list = txs.associateByTo(LinkedHashMap()) { it.id }
    p.txs.forEach { t ->
        val id = if (t.id.startsWith(NEW)) rows[t.id.removePrefix(NEW)] ?: return@forEach else t.id
        list[id] = t.copy(id = id)
    }
    p.removed.forEach { id -> list[id]?.let { list[id] = it.copy(deleted = true) } }
    return copy(
        accounts = acc.values.toList(), txs = list.values.toList(), categories = categories + p.categories - p.dropped,
        budgets = (budgets + p.budgets).filterValues { it > 0 }, moreBudgets = (moreBudgets + p.moreBudgets).filterValues { it > 0 }, subs = subs + p.subs - p.unsubs, subInfo = subInfo + p.subInfo,
        subIcons = (subIcons + p.subIcons).filterValues { it.isNotEmpty() }, loans = loans + p.loans, sorting = sorting + p.sorting, catIcons = (catIcons + p.catIcons).filterValues { it.isNotEmpty() }, marks = (marks + p.marks).filterValues { it.isNotEmpty() }, debts = (debts + p.debts).filterValues { it.isNotEmpty() },
    )
}

/** Takes a patch the way the PC does. */
internal fun Snapshot.take(p: Patch): Snapshot {
    val acc = accounts.associateByTo(LinkedHashMap()) { it.id }
    p.accounts.forEach { acc[it.id] = it }
    val list = LinkedHashMap<String, STx>()
    txs.forEach { t -> p.renamed[t.id]?.let { list[it] = t.copy(id = it, bank = it) } ?: run { list[t.id] = t } }
    p.removed.forEach(list::remove)
    p.txs.forEach { list[it.id] = it }
    return copy(
        accounts = acc.values.toList(), txs = list.values.toList(), removed = removed + p.removed - p.txs.mapTo(HashSet()) { it.id }, categories = categories + p.categories - p.dropped,
        budgets = (budgets + p.budgets).filterValues { it > 0 }, moreBudgets = (moreBudgets + p.moreBudgets).filterValues { it > 0 },
        subs = subs + p.subs - p.unsubs, subInfo = subInfo + p.subInfo, subIcons = (subIcons + p.subIcons).filterValues { it.isNotEmpty() }, loans = loans + p.loans, sorting = sorting + p.sorting, catIcons = (catIcons + p.catIcons).filterValues { it.isNotEmpty() }, marks = (marks + p.marks).filterValues { it.isNotEmpty() }, debts = (debts + p.debts).filterValues { it.isNotEmpty() },
    )
}
