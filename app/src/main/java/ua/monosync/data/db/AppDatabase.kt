package ua.monosync.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY confirmed DESC, sortOrder, name")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts")
    suspend fun all(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun byId(id: String): AccountEntity?

    @Query("SELECT * FROM accounts WHERE cardKey = :key OR instr('|' || IFNULL(aliases, '') || '|', '|' || :key || '|') > 0")
    suspend fun byKey(key: String): List<AccountEntity>

    @Upsert
    suspend fun upsert(account: AccountEntity)

    @Query("UPDATE accounts SET balance = :balance, updatedAt = :at WHERE id = :id")
    suspend fun setBalance(id: String, balance: Long, at: Long)

    /** Balance from a push; an older push never overwrites a newer balance. */
    @Query("UPDATE accounts SET balance = :balance, updatedAt = :at WHERE id = :id AND (balance IS NULL OR updatedAt <= :at)")
    suspend fun setBalanceIfNewer(id: String, balance: Long, at: Long)

    @Query("UPDATE accounts SET skin = :skin WHERE id = :id")
    suspend fun setSkin(id: String, skin: String?)

    @Query("UPDATE accounts SET notionAccountId = :notionId WHERE id = :id")
    suspend fun setNotionAccount(id: String, notionId: String)

    @Query("UPDATE accounts SET lastStatementAt = :at WHERE id = :id")
    suspend fun setLastStatementAt(id: String, at: Long)

    @Query(
        "UPDATE accounts SET balance = :balance, creditLimit = :creditLimit, maskedPan = :maskedPan, iban = :iban, " +
            "updatedAt = :at, fromApi = 1 WHERE id = :id"
    )
    suspend fun updateFromMono(id: String, balance: Long, creditLimit: Long, maskedPan: String?, iban: String?, at: Long)

    @Query("UPDATE accounts SET balance = :balance, goal = :goal, cardKey = :cardKey, updatedAt = :at, fromApi = 1 WHERE id = :id")
    suspend fun updateJarFromMono(id: String, balance: Long, goal: Long?, cardKey: String, at: Long)

    @Query("UPDATE accounts SET sortOrder = :order WHERE id = :id")
    suspend fun setOrder(id: String, order: Int)

    @Query("DELETE FROM accounts WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE deleted = 0 ORDER BY time DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND time >= :from AND time < :to ORDER BY time DESC")
    fun observeRange(from: Long, to: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions ORDER BY id")
    suspend fun everything(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun byId(id: Long): TransactionEntity?

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND time >= :from AND time < :to ORDER BY time DESC")
    suspend fun range(from: Long, to: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND (accountId = :id OR transferAccountId = :id) ORDER BY time DESC")
    fun observeForAccount(id: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE id = :id")
    fun observe(id: Long): Flow<TransactionEntity?>

    @Query("SELECT * FROM transactions WHERE accountId = :accountId AND monoId LIKE 'limit:%'")
    suspend fun limitRows(accountId: String): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE monoId = :monoId")
    suspend fun byMonoId(monoId: String): TransactionEntity?

    @Query(
        "SELECT * FROM transactions WHERE monoId IS NULL AND accountId = :accountId " +
            "AND time BETWEEN :from AND :to"
    )
    suspend fun unmatched(accountId: String, from: Long, to: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE monoId IS NULL AND deleted = 0 AND source = 'NOTIFICATION' AND time BETWEEN :from AND :to")
    suspend fun fromNotificationsBetween(from: Long, to: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND source = 'API' AND COALESCE(monoId, '') NOT LIKE 'limit:%' AND time BETWEEN :from AND :to")
    suspend fun apiRowsBetween(from: Long, to: Long): List<TransactionEntity>

    /** How far back the bank's statement of this card goes here. */
    @Query("SELECT MIN(time) FROM transactions WHERE accountId = :id AND monoId IS NOT NULL AND monoId NOT LIKE 'limit:%'")
    suspend fun statementSince(id: String): Long?

    @Query("SELECT * FROM transactions WHERE source = 'API' AND COALESCE(monoId, '') NOT LIKE 'limit:%' AND time BETWEEN :from AND :to")
    suspend fun apiRowsBetweenAll(from: Long, to: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND rawText IS NOT NULL AND source = 'NOTIFICATION' AND time >= :from")
    suspend fun fromNotificationsSince(from: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND kind = 'EXPENSE' AND time >= :from")
    suspend fun expensesSince(from: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE accountId = :accountId AND monoId IS NOT NULL AND monoId NOT LIKE 'limit:%' AND source != 'NOTIFICATION' AND time BETWEEN :from AND :to")
    suspend fun bankRowsAround(accountId: String, from: Long, to: Long): List<TransactionEntity>

    /** Deleted rows too: a merged transfer keeps its other side there. */
    /** Cards by how often the bank's statement showed them. */
    @Query("SELECT accountId FROM transactions WHERE deleted = 0 AND monoId IS NOT NULL AND monoId NOT LIKE 'limit:%' AND time > :since GROUP BY accountId ORDER BY COUNT(*) DESC")
    suspend fun usedCards(since: Long): List<String>

    @Query("SELECT * FROM transactions WHERE accountId = :accountId AND time BETWEEN :from AND :to")
    suspend fun withDeleted(accountId: String, from: Long, to: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND time BETWEEN :from AND :to AND kind != 'TRANSFER'")
    suspend fun around(from: Long, to: Long): List<TransactionEntity>

    @Query(
        "SELECT * FROM transactions WHERE deleted = 0 AND kind = 'TRANSFER' AND transferAccountId = :accountId " +
            "AND time BETWEEN :from AND :to"
    )
    suspend fun transfersTouching(accountId: String, from: Long, to: Long): List<TransactionEntity>

    @Query("UPDATE transactions SET notionPageId = :pageId, notionDb = :dbId, syncState = :state, syncError = :error WHERE id = :id")
    suspend fun setSync(id: Long, pageId: String?, dbId: String?, state: String, error: String?)

    @Query("SELECT * FROM transactions WHERE syncState IN ('PENDING','ERROR') ORDER BY time")
    suspend fun pendingSync(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE syncState = 'ERROR' ORDER BY time DESC LIMIT 200")
    fun observeFailed(): Flow<List<TransactionEntity>>

    @Query("SELECT COUNT(*) FROM transactions WHERE syncState IN ('PENDING','ERROR') AND deleted = 0")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND categoryId IS NULL AND kind = 'EXPENSE' AND lower(description) = :desc")
    suspend fun uncategorizedByDescription(desc: String): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE categoryId LIKE 'local:%'")
    suspend fun withLocalCategory(): List<TransactionEntity>

    @Query("SELECT id, time, amount, currency, description, mcc, kind, extra FROM transactions WHERE deleted = 0")
    suspend fun extraLines(): List<ExtraLine>

    @Query("SELECT description FROM transactions WHERE deleted = 0 AND kind = 'EXPENSE' AND (mcc IS NULL OR mcc NOT IN (4829, 6010, 6011, 6012, 6051, 6536, 6537, 6538, 6540)) GROUP BY description ORDER BY MAX(time) DESC")
    suspend fun shops(): List<String>

    /** Only tells that the table has changed. */
    @Query("SELECT COUNT(*) FROM transactions WHERE deleted = 0")
    fun changes(): Flow<Int>

    @Query("SELECT photo FROM transactions WHERE deleted = 0 AND photo IS NOT NULL")
    suspend fun photos(): List<String>

    /** Leaves a row that was changed meanwhile. */
    @Query("UPDATE transactions SET extra = :extra WHERE id = :id AND IFNULL(extra, '') = IFNULL(:was, '')")
    suspend fun setExtra(id: Long, was: String?, extra: String?): Int

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND (accountId LIKE 'cash:%' OR transferAccountId LIKE 'cash:%')")
    fun observeCash(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND (accountId = :id OR transferAccountId = :id)")
    suspend fun touching(id: String): List<TransactionEntity>

    /** When the cash account was started: its first balance entry. */
    @Query("SELECT MIN(time) FROM transactions WHERE deleted = 0 AND accountId = :id AND kind = 'TRANSFER' AND transferAccountId IS NULL")
    suspend fun cashSince(id: String): Long?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tx: TransactionEntity): Long

    @Update
    suspend fun update(tx: TransactionEntity)

    @Query("UPDATE transactions SET accountId = :to WHERE accountId = :from")
    suspend fun moveAccount(from: String, to: String)

    @Query("UPDATE transactions SET transferAccountId = :to WHERE transferAccountId = :from")
    suspend fun moveTransferAccount(from: String, to: String)

    @Query("UPDATE transactions SET syncState = 'PENDING' WHERE accountId = :accountId AND syncState = 'SKIPPED' AND deleted = 0 AND time >= :since")
    suspend fun releaseForAccount(accountId: String, since: Long)

    @Query(
        "UPDATE transactions SET categoryId = :to, " +
            "syncState = CASE WHEN notionPageId IS NOT NULL THEN 'PENDING' ELSE syncState END WHERE categoryId = :from"
    )
    suspend fun remapMainCategory(from: String, to: String?)

    @Query("UPDATE transactions SET receipt = REPLACE(receipt, :from, :to) WHERE receipt IS NOT NULL")
    suspend fun replaceInReceipts(from: String, to: String)

    @Query("SELECT * FROM transactions WHERE instr('|' || IFNULL(tags, '') || '|', '|' || :id || '|') > 0")
    suspend fun withTag(id: String): List<TransactionEntity>

    @Query("UPDATE transactions SET tags = :tags WHERE id = :id")
    suspend fun setTags(id: Long, tags: String?)

    @Query("SELECT EXISTS(SELECT 1 FROM transactions WHERE deleted = 0 AND categoryId = :id)")
    suspend fun usesCategory(id: String): Boolean

    suspend fun remapCategory(from: String, to: String?) {
        remapMainCategory(from, to)
        replaceInReceipts("\"c\":\"$from\"", if (to == null) "\"c\":null" else "\"c\":\"$to\"")
        withTag(from).forEach { t -> setTags(t.id, Tags.join(Tags.of(t.tags).mapNotNull { if (it == from) to else it } - setOfNotNull(t.categoryId))) }
    }

    @Query(
        "UPDATE transactions SET categoryId = :categoryId, " +
            "syncState = CASE WHEN notionPageId IS NOT NULL THEN 'PENDING' ELSE syncState END WHERE id = :id"
    )
    suspend fun recategorize(id: Long, categoryId: String?)

    @Query(
        "UPDATE transactions SET syncState = 'PENDING' WHERE deleted = 0 AND syncState = 'SYNCED' AND notionPageId IS NOT NULL " +
            "AND ((kind = 'EXPENSE' AND userEdited = 0 AND (categoryId IS NULL OR categoryId NOT IN (SELECT id FROM categories WHERE fromNotion = 1))) " +
            "OR accountId IN (SELECT id FROM accounts WHERE notionAccountId IS NULL) " +
            "OR transferAccountId IN (SELECT id FROM accounts WHERE notionAccountId IS NULL))"
    )
    suspend fun resyncIncomplete()

    @Query("UPDATE transactions SET syncState = 'PENDING', syncError = NULL WHERE syncState = 'ERROR'")
    suspend fun retryErrors()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY fromNotion DESC, sortOrder, name")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY fromNotion DESC, sortOrder, name")
    suspend fun all(): List<CategoryEntity>

    @Upsert
    suspend fun upsert(items: List<CategoryEntity>)

    @Query("DELETE FROM categories WHERE id LIKE 'local:%'")
    suspend fun deleteBuiltIn()

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface RuleDao {
    @Query("SELECT * FROM rules")
    suspend fun all(): List<RuleEntity>

    @Query("SELECT * FROM rules")
    fun observeAll(): Flow<List<RuleEntity>>

    @Upsert
    suspend fun upsert(rule: RuleEntity)

    @Query("DELETE FROM rules WHERE pattern = :pattern")
    suspend fun delete(pattern: String)

    @Query("UPDATE rules SET categoryId = :to WHERE categoryId = :from")
    suspend fun remap(from: String, to: String)

    @Query("DELETE FROM rules WHERE categoryId = :id")
    suspend fun deleteByCategory(id: String)
}

@Dao
interface RawDao {
    @Query("SELECT * FROM raw_notifications WHERE title IS NOT NULL OR text IS NOT NULL ORDER BY postedAt DESC LIMIT 300")
    fun observe(): Flow<List<RawNotificationEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(raw: RawNotificationEntity): Long

    @Query("UPDATE raw_notifications SET parsed = :parsed, transactionId = :txId WHERE id = :id")
    suspend fun mark(id: Long, parsed: Boolean, txId: Long?)

    @Query("SELECT * FROM raw_notifications WHERE source IS NULL AND text IS NOT NULL AND transactionId IS NULL AND postedAt BETWEEN :from AND :to ORDER BY postedAt")
    suspend fun unread(from: Long, to: Long): List<RawNotificationEntity>

    @Query("SELECT * FROM raw_notifications WHERE source = :source AND (title IS NOT NULL OR text IS NOT NULL) ORDER BY postedAt DESC LIMIT 50")
    fun observeBySource(source: String): Flow<List<RawNotificationEntity>>

    @Query("SELECT COUNT(*) FROM raw_notifications WHERE transactionId = :txId")
    suspend fun countFor(txId: Long): Int

    @Query("DELETE FROM raw_notifications WHERE id = :id")
    suspend fun delete(id: Long)

    /** The hashes stay: a notification shown again must not be recorded twice. */
    @Query("UPDATE raw_notifications SET title = NULL, text = NULL")
    suspend fun clear()
}

@Dao
interface SubscriptionDao {
    @Query("SELECT * FROM subscriptions WHERE dismissed = 0 ORDER BY nextCharge")
    fun observeActive(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions")
    suspend fun all(): List<SubscriptionEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(s: SubscriptionEntity): Long

    @Update
    suspend fun update(s: SubscriptionEntity)

    @Query("UPDATE subscriptions SET notionPageId = :pageId, notionSig = :sig WHERE id = :id")
    suspend fun setNotion(id: Long, pageId: String?, sig: String?)

    @Query("DELETE FROM subscriptions WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface LoanDao {
    @Query("SELECT * FROM loans")
    fun observe(): Flow<List<LoanEntity>>

    @Query("SELECT * FROM loans")
    suspend fun all(): List<LoanEntity>

    @Upsert
    suspend fun upsert(l: LoanEntity)
}

@Dao
interface InboxDao {
    @Query("SELECT * FROM inbox WHERE kind != 'error' ORDER BY time DESC LIMIT 300")
    fun observe(): Flow<List<InboxEntity>>

    @Query("SELECT * FROM inbox WHERE kind = 'error' ORDER BY time DESC LIMIT 300")
    fun observeErrors(): Flow<List<InboxEntity>>

    @Query("DELETE FROM inbox WHERE kind = 'error'")
    suspend fun clearErrors()

    @Query("SELECT COUNT(*) FROM inbox WHERE read = 0 AND kind != 'error'")
    fun observeUnread(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(item: InboxEntity): Long

    @Query("UPDATE inbox SET read = 1 WHERE id = :id")
    suspend fun markRead(id: Long)

    @Query("UPDATE inbox SET read = 1 WHERE read = 0")
    suspend fun markAllRead()

    @Query("DELETE FROM inbox WHERE time < :before")
    suspend fun deleteOlder(before: Long)
}

@Database(
    entities = [
        AccountEntity::class, TransactionEntity::class, CategoryEntity::class, RuleEntity::class,
        RawNotificationEntity::class, SubscriptionEntity::class, InboxEntity::class, LoanEntity::class,
    ],
    version = 16,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun inbox(): InboxDao
    abstract fun accounts(): AccountDao
    abstract fun transactions(): TransactionDao
    abstract fun categories(): CategoryDao
    abstract fun rules(): RuleDao
    abstract fun raw(): RawDao
    abstract fun subscriptions(): SubscriptionDao
    abstract fun loans(): LoanDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "monosync.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16)
                .fallbackToDestructiveMigration()
                .build()
    }
}

val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN extra TEXT")
    }
}

val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE categories ADD COLUMN icon TEXT")
    }
}

val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN tags TEXT")
        db.execSQL("ALTER TABLE transactions ADD COLUMN photo TEXT")
        db.execSQL("ALTER TABLE accounts ADD COLUMN aliases TEXT")
    }
}

val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `loans` (`id` TEXT NOT NULL, `data` TEXT NOT NULL, PRIMARY KEY(`id`))")
    }
}

val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE subscriptions ADD COLUMN icon TEXT")
    }
}

val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE categories ADD COLUMN moreBudgets TEXT")
    }
}

val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN receipt TEXT")
    }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE raw_notifications ADD COLUMN source TEXT")
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE accounts ADD COLUMN skin TEXT")
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE subscriptions ADD COLUMN notionPageId TEXT")
        db.execSQL("ALTER TABLE subscriptions ADD COLUMN notionSig TEXT")
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `inbox` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `key` TEXT NOT NULL, " +
                "`time` INTEGER NOT NULL, `kind` TEXT NOT NULL, `title` TEXT NOT NULL, `text` TEXT NOT NULL, " +
                "`read` INTEGER NOT NULL, `target` TEXT)"
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_inbox_key` ON `inbox` (`key`)")
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE subscriptions ADD COLUMN retryDays INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE accounts ADD COLUMN goal INTEGER")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `subscriptions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`key` TEXT NOT NULL, `name` TEXT NOT NULL, `amount` INTEGER NOT NULL, `currency` INTEGER NOT NULL, " +
                "`accountId` TEXT, `period` TEXT NOT NULL, `lastCharge` INTEGER NOT NULL, `nextCharge` INTEGER NOT NULL, " +
                "`remind` INTEGER NOT NULL, `dismissed` INTEGER NOT NULL, `manual` INTEGER NOT NULL, " +
                "`userEdited` INTEGER NOT NULL, `notifiedFor` INTEGER NOT NULL)"
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_subscriptions_key` ON `subscriptions` (`key`)")
    }
}

/**
 * Enable Banking ids become account-scoped ("eb:<uid>:<ref>"). The next sync re-reads about 85 days
 * (inside the usual PSD2 limit) to restore rows lost to old cross-account collisions.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "UPDATE transactions SET monoId = accountId || ':' || substr(monoId, 4) " +
                "WHERE substr(monoId, 1, 3) = 'eb:' AND substr(accountId, 1, 3) = 'eb:'"
        )
        val rewind = System.currentTimeMillis() - 80L * 24 * 3600_000L
        db.execSQL(
            "UPDATE accounts SET lastStatementAt = ? WHERE substr(id, 1, 3) = 'eb:' AND lastStatementAt > ?",
            arrayOf<Any>(rewind, rewind),
        )
    }
}
