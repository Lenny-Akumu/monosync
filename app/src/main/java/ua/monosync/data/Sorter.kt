package ua.monosync.data

import android.content.Context
import androidx.room.InvalidationTracker
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import ua.monosync.core.Salary
import ua.monosync.core.ai.AiTx
import ua.monosync.core.ai.SortBook
import ua.monosync.core.ai.SortTx
import ua.monosync.ai.RoomFinance
import ua.monosync.ai.aiConfig
import ua.monosync.core.sync.syncJson
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.RuleEntity
import ua.monosync.data.db.Tags
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.bill
import ua.monosync.data.db.tagIds

/** Sorts expenses into the categories the user made up. */
class Sorter(context: Context, private val repo: Repository) {
    private val file = File(context.filesDir, "sorting.json")
    private val db get() = repo.db
    private val _book = MutableStateFlow(SortBook(runCatching { syncJson.decodeFromString<Map<String, String>>(file.readText()) }.getOrDefault(emptyMap())))
    val book: StateFlow<SortBook> = _book
    private var after = 0L

    @Synchronized fun update(f: (SortBook) -> SortBook) {
        val new = f(_book.value)
        if (new.map == _book.value.map) return
        val tmp = File(file.path + ".tmp")
        tmp.writeText(syncJson.encodeToString(new.map)); tmp.renameTo(file)
        _book.value = new
    }

    /** Looks at new categories and shops once the data has calmed down. */
    fun watch(scope: CoroutineScope) = scope.launch(Dispatchers.IO) {
        val changed = MutableStateFlow(0)
        db.invalidationTracker.addObserver(object : InvalidationTracker.Observer("transactions", "categories") {
            override fun onInvalidated(tables: Set<String>) { changed.value++ }
        })
        combine(combine(changed, _book.map { it.map[SortBook.PAY] }.distinctUntilChanged()) { a, b -> a to b }, repo.settings.flow.map { Triple(it.aiSort, it.aiProvider, it.aiModels) }.distinctUntilChanged(), repo.secrets.aiKeys) { a, b, c -> Triple(a, b, c) }.collectLatest {
            delay(5_000)
            (after - System.currentTimeMillis()).takeIf { it > 0 }?.let { delay(it) }
            learn()
        }
    }

    /** Looks for logos of new shops. */
    fun watchLogos(scope: CoroutineScope) = scope.launch(Dispatchers.IO) {
        combine(db.transactions().changes().distinctUntilChanged(), repo.settings.flow.map { it.logos }.distinctUntilChanged()) { _, on -> on }.collectLatest { on ->
            delay(10_000)
            while (on) {
                val got = ua.monosync.common.shopLogos(db.transactions().shops(), book.value, repo.faces::free)
                if (got.isEmpty()) break
                update { it.with(got) }
            }
            if (on) askSites()
        }
    }

    /** The AI names the sites of shops the app does not know; their logos are looked for right after. */
    private suspend fun askSites() {
        val s = repo.settings.current(); val config = s.aiConfig(repo.secrets.aiKeys.value)
        if (!config.ready || !s.aiSort || System.currentTimeMillis() < after) return
        val names = db.transactions().shops().filter { ua.monosync.common.brandOf(it)?.path == null }
        try {
            while (true) {
                val more = book.value.sites({ config.open() }, names).ifEmpty { return }
                update { it.with(more) }
                while (true) {
                    val got = ua.monosync.common.shopLogos(names, book.value, repo.faces::free)
                    if (got.isEmpty()) break
                    update { it.with(got) }
                }
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { after = System.currentTimeMillis() + 3600_000 }
    }

    private suspend fun learn() {
        val s = repo.settings.current()
        val config = s.aiConfig(repo.secrets.aiKeys.value)
        if (!config.ready || System.currentTimeMillis() < after) return
        try { judgePay { config.open() } } catch (e: CancellationException) { throw e } catch (_: Exception) { after = System.currentTimeMillis() + 3600_000; return }
        if (!s.aiSort) return
        val cats = db.categories().all()
        val own = own(cats).map { it.name.trim() }
        if (own.isEmpty()) return
        val names = cats.associate { it.id to it.name.trim() }
        val rows = db.transactions().expensesSince(System.currentTimeMillis() - DAYS).sortedByDescending { it.time }.map { row(it, names) }
        try {
            while (true) { val more = _book.value.learn({ config.open() }, rows, own) ?: break; update { it.with(more) } }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            after = System.currentTimeMillis() + 3600_000
        }
    }

    private suspend fun judgePay(client: () -> ua.monosync.core.ai.AiClient) {
        val b = _book.value
        if (b.salary == null) return
        val got = b.judgePay(client, Salary.doubts(RoomFinance(repo).transactions(0, Long.MAX_VALUE), b.salary, b))
        if (got.isNotEmpty()) update { it.with(got) }
    }

    /** Lets the AI look at the names for the yearly recap; silent when it cannot. */
    suspend fun judge(payees: List<AiTx>) {
        val config = repo.settings.current().aiConfig(repo.secrets.aiKeys.value)
        if (!config.ready || payees.isEmpty()) return
        try { val got = _book.value.judge({ config.open() }, payees); update { it.with(got) } } catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }

    /** What the user agreed to before for this shop. */
    suspend fun agreed(description: String): String? {
        val b = _book.value
        if (b.map.isEmpty()) return null
        val own = own(db.categories().all())
        val name = b.agreed(SortTx(description, null, emptyList(), null).shop, own.map { it.name.trim() }) ?: return null
        return own.firstOrNull { it.name.trim() == name }?.id
    }

    suspend fun settle(tx: TransactionEntity, categoryId: String?) {
        val cats = db.categories().all()
        val name = cats.firstOrNull { it.id == categoryId }?.name?.trim() ?: return
        update { it.settle(row(tx, emptyMap()).shop, own(cats).map { c -> c.name.trim() }, name) }
    }

    /** Yes: the operation and the same ones of this shop go to [categoryId], the next ones go there by themselves. */
    suspend fun accept(tx: TransactionEntity, categoryId: String) {
        val cats = db.categories().all()
        val c = cats.firstOrNull { it.id == categoryId } ?: return
        val t = row(tx, emptyMap())
        val all = db.transactions().expensesSince(0).filter { it.id == tx.id } + alike(tx, c, db.transactions().expensesSince(System.currentTimeMillis() - DAYS), cats, _book.value)
        all.forEach { x -> val (main, tags) = place(x.categoryId, x.tagIds, c.id, cats); repo.write(x.copy(categoryId = main, tags = Tags.join(tags), userEdited = true, syncState = repo.resync(x))) }
        if (t.shop.isEmpty()) return
        val pattern = tx.description.lowercase().trim()
        if (pattern.length >= 3) db.rules().upsert(RuleEntity(pattern, c.id))
        update { it.agree(t.shop, c.name.trim()) }
    }

    fun refuse(tx: TransactionEntity, c: CategoryEntity) = update { it.refuse(row(tx, emptyMap()), c.name.trim()) }

    companion object {
        const val DAYS = 180 * 86_400_000L

        fun own(cats: List<CategoryEntity>) = SortBook.own(cats) { it.name.trim() }

        fun row(tx: TransactionEntity, names: Map<String, String>) =
            SortTx(tx.description, tx.mcc, tx.bill?.items?.map { it.name }.orEmpty(), names[tx.categoryId], tx.tagIds.mapNotNull(names::get), tx.genericDescription || tx.description == "Витрата")

        fun suggest(tx: TransactionEntity, cats: List<CategoryEntity>, book: SortBook): CategoryEntity? {
            if (tx.kind != Kind.EXPENSE || book.map.isEmpty()) return null
            val own = own(cats)
            val name = book.suggest(row(tx, cats.associate { it.id to it.name.trim() }), own.map { it.name.trim() }) ?: return null
            return own.firstOrNull { it.name.trim() == name }
        }

        fun alike(tx: TransactionEntity, c: CategoryEntity, all: List<TransactionEntity>, cats: List<CategoryEntity>, book: SortBook): List<TransactionEntity> {
            val shop = row(tx, emptyMap()).shop
            return if (shop.isEmpty()) emptyList() else all.filter { it.id != tx.id && row(it, emptyMap()).shop == shop && suggest(it, cats, book)?.id == c.id }
        }

        /** What to ask about, one question for a shop, the newest first. */
        fun questions(all: List<TransactionEntity>, cats: List<CategoryEntity>, book: SortBook): List<Question> {
            if (book.map.isEmpty() || own(cats).isEmpty()) return emptyList()
            val from = System.currentTimeMillis() - DAYS
            val found = all.filter { it.kind == Kind.EXPENSE && it.time > from }.mapNotNull { t -> suggest(t, cats, book)?.let { t to it } }
            return found.groupBy { (t, c) -> row(t, emptyMap()).shop.ifEmpty { "${t.id}" } + "|" + c.id }.map { (_, l) -> Question(l[0].first, l[0].second, l.size - 1) }
        }

        fun place(main: String?, tags: List<String>, new: String, cats: List<CategoryEntity>): Pair<String, List<String>> {
            val other = cats.filter { it.name.trim().equals("Інше", true) }.mapTo(HashSet<String?>()) { it.id }
            return SortBook.place(main, tags, new, own(cats).mapTo(HashSet()) { it.id }, other)
        }
    }

    class Question(val tx: TransactionEntity, val category: CategoryEntity, val more: Int)
}
