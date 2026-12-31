package ua.monosync.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ua.monosync.data.db.canHaveLimit
import ua.monosync.app
import ua.monosync.common.Loads
import ua.monosync.data.db.isJar
import ua.monosync.data.remote.ApiException
import ua.monosync.widget.BalanceWidget
import java.util.concurrent.TimeUnit

object SyncScheduler {
    private const val MONO_PERIODIC = "mono_periodic"
    private const val MONO_NOW = "mono_now"
    private const val NOTION_NOW = "notion_now"
    private const val MONO_AFTER_PUSH = "mono_after_push"

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun schedulePeriodic(context: Context) {
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniquePeriodicWork(
            MONO_PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<MonoWorker>(30, TimeUnit.MINUTES).setConstraints(network).build(),
        )
        wm.enqueueUniquePeriodicWork(
            "eb_periodic",
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<EbWorker>(6, TimeUnit.HOURS).setConstraints(network).build(),
        )
        wm.enqueueUniquePeriodicWork(
            "notion_periodic",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<NotionWorker>(1, TimeUnit.HOURS).setConstraints(network).build(),
        )
        wm.enqueueUniquePeriodicWork(
            "pc_periodic",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<PcWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()).build(),
        )
        wm.enqueueUniquePeriodicWork(
            "drive_periodic",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<DriveWorker>(15, TimeUnit.MINUTES).setConstraints(network).build(),
        )
        wm.enqueueUniquePeriodicWork(
            "subscriptions_periodic",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SubscriptionWorker>(6, TimeUnit.HOURS).build(),
        )
    }

    fun monoNow(context: Context, delaySeconds: Long = 0, full: Boolean = false, accountId: String? = null, days: Int = 0) {
        val req = OneTimeWorkRequestBuilder<MonoWorker>()
            .setConstraints(network)
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setInputData(workDataOf("full" to full, "manual" to true, "account" to accountId, "days" to days, "show" to (delaySeconds == 0L)))
            .setBackoffCriteria(BackoffPolicy.LINEAR, 70, TimeUnit.SECONDS)
            .build()
        // A delayed check after a push must not cancel a manual (possibly full) sync.
        val name = when {
            accountId != null -> "mono_account_$accountId"
            delaySeconds > 0 -> MONO_AFTER_PUSH
            else -> MONO_NOW
        }
        WorkManager.getInstance(context).enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, req)
    }

    fun driveNow(context: Context, delaySeconds: Long = 0) {
        val req = OneTimeWorkRequestBuilder<DriveWorker>().setConstraints(network).setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork("drive_now", ExistingWorkPolicy.REPLACE, req)
    }

    fun notionNow(context: Context, delaySeconds: Long = 0) {
        val req = OneTimeWorkRequestBuilder<NotionWorker>()
            .setConstraints(network)
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOTION_NOW, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }

    fun ebNow(context: Context, full: Boolean = false) {
        val req = OneTimeWorkRequestBuilder<EbWorker>()
            .setConstraints(network)
            .setInputData(workDataOf("full" to full, "show" to true))
            .setBackoffCriteria(BackoffPolicy.LINEAR, 60, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("eb_now", ExistingWorkPolicy.REPLACE, req)
    }

    fun observeEb(context: Context) = WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow("eb_now")

    fun observeMono(context: Context) = WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(MONO_NOW)
    fun observeNotion(context: Context) = WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(NOTION_NOW)
}

class MonoWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        val repo = app.repo
        if (repo.secrets.monoToken.value == null) return Result.success()
        val s = repo.settings.current()
        if (!s.monoAutoSync && !inputData.getBoolean("manual", false)) return Result.success()
        val only = inputData.getString("account")
        val load = if (inputData.getBoolean("show", false) && runAttemptCount == 0) Loads.start() else null
        return try {
            val before = repo.db.accounts().all().associate { it.id to it.balance }
            // Right after connecting the same answer is already here.
            if (only == null && System.currentTimeMillis() - repo.lastClientInfo > 60_000) {
                repo.syncClientInfo().forEach { Notifier.newAccount(applicationContext, it) }
            }
            val asked = inputData.getInt("days", 0)
            val full = inputData.getBoolean("full", false) || asked > 0
            val look = !s.limitsChecked && only == null
            val accounts = repo.db.accounts().all()
                .filter { it.fromApi && !it.hidden && !it.id.startsWith("eb:") && (only == null || it.id == only) }
                .sortedWith(compareBy({ !(look && it.canHaveLimit) }, { it.lastStatementAt }))
                .filter { inputData.getBoolean("manual", false) || (look && it.canHaveLimit) || it.balance != before[it.id] || System.currentTimeMillis() - it.lastStatementAt > 20 * 3600_000L }
                .take(7)
            val now = System.currentTimeMillis()
            // Only a manual full load goes deeper than one window; background runs must finish in minutes.
            val days = if (asked > 0) asked else if (full) s.historyDays else minOf(s.historyDays, 31)
            val historyStart = now - days * 24 * 3600_000L
            val deep = full && days > 31
            if (deep) runCatching { setForeground(Notifier.historyProgress(applicationContext, 0, accounts.size, null, 0, 1)) }
            accounts.forEachIndexed { i, acc ->
                load?.part(0.08f + 0.9f * i / accounts.size)
                val fresh = acc.lastStatementAt - 2 * 3600_000L
                val since = if (acc.lastStatementAt == 0L) historyStart else if (full) minOf(historyStart, fresh) else fresh
                try {
                    repo.syncStatement(acc, since, look && acc.canHaveLimit) { done, total ->
                        load?.part(0.08f + 0.9f * (i + done.toFloat() / total.coerceAtLeast(1)) / accounts.size)
                        if (deep) runCatching { setForeground(Notifier.historyProgress(applicationContext, i, accounts.size, acc.name, done, total)) }
                    }
                } catch (e: ApiException) {
                    if (!acc.isJar || e.code == 429 || e.code == 401) throw e
                }
            }
            if (look && accounts.any { it.canHaveLimit }) repo.settings.setLimitsChecked()
            repo.settings.setMonoStatus(null)
            afterNewCharges(applicationContext)
            BalanceWidget.refresh(applicationContext)
            SyncScheduler.notionNow(applicationContext)
            load?.end(true)
            Result.success()
        } catch (e: ApiException) {
            if (e.code == 429) load?.drop() else load?.end(false)
            repo.settings.setMonoStatus(e.message)
            repo.logError("Monobank", e.message)
            if ((e.code == 429 || e.code >= 500) && runAttemptCount < 3) Result.retry() else Result.failure()
        } catch (e: CancellationException) {
            load?.drop()
            throw e
        } catch (e: Exception) {
            load?.end(false)
            repo.settings.setMonoStatus(e.message ?: e.javaClass.simpleName)
            repo.logError("Monobank", e.message ?: e.javaClass.simpleName)
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}

// Periodic and on-demand pushes may run at once; two pushes of one row would create two pages.
private val notionPush = Mutex()

class NotionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext.app
        return try {
            val r = notionPush.withLock { app.notion.pushPending() }
            val fatal = r.lastError?.let { it.startsWith("HTTP 400") || it.startsWith("Невірний") } ?: false
            if (r.failed > 0 && !fatal && runAttemptCount < 4) Result.retry() else Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            app.repo.settings.setNotionStatus(e.message ?: e.javaClass.simpleName)
            app.repo.logError("Notion", e.message ?: e.javaClass.simpleName)
            if (runAttemptCount < 4) Result.retry() else Result.failure()
        }
    }
}

/** The PC is often off, so a miss is not an error here. */
class PcWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        applicationContext.app.pc.run()
        return Result.success()
    }
}

class DriveWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        if (applicationContext.app.drive.run() || runAttemptCount >= 3) Result.success() else Result.retry()
}

class SubscriptionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = applicationContext.app.repo
        return runCatching {
            repo.refreshSubscriptions()
            applicationContext.app.pc.tidyPhotos()
            repo.dueReminders().forEach { (sub, days) -> Notifier.subscriptionDue(applicationContext, sub, days) }
            repo.remindLoans()
            tellOdd(repo)
            askSalary(applicationContext)
            WeekWorker.plan(applicationContext)
            Result.success()
        }.getOrElse { Result.retry() }
    }
}

suspend fun afterNewCharges(context: Context) {
    val repo = context.app.repo
    askCash(context)
    runCatching {
        repo.linkJars()
        repo.refreshSubscriptions()
        repo.dueReminders().forEach { (sub, days) -> Notifier.subscriptionDue(context, sub, days) }
        repo.remindLoans()
        tellOdd(repo)
    }
}

class EbWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = applicationContext.app.repo
        if (repo.secrets.ebSession.value == null) return Result.success()
        val load = if (inputData.getBoolean("show", false) && runAttemptCount == 0) Loads.start() else null
        return try {
            repo.ebSync(full = inputData.getBoolean("full", false))
            val ok = repo.settings.current().eb.lastError == null
            afterNewCharges(applicationContext)
            BalanceWidget.refresh(applicationContext)
            SyncScheduler.notionNow(applicationContext)
            load?.end(ok)
            Result.success()
        } catch (e: ApiException) {
            if (e.code == 429) load?.drop() else load?.end(false)
            val msg = if (e.code == 401 || e.code == 403) "Банк відхилив доступ. Увійди ще раз через BankID" else e.message
            repo.settings.updateEb { it.copy(lastError = msg) }
            repo.logError("Інші банки", msg)
            if ((e.code == 429 || e.code >= 500) && runAttemptCount < 3) Result.retry() else Result.failure()
        } catch (e: CancellationException) {
            load?.drop()
            throw e
        } catch (e: Exception) {
            load?.end(false)
            repo.settings.updateEb { it.copy(lastError = e.message ?: e.javaClass.simpleName) }
            repo.logError("Інші банки", e.message ?: e.javaClass.simpleName)
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}

/** Asks about a salary that has not come on its day. */
suspend fun askSalary(context: Context) = runCatching {
    val repo = context.app.repo
    val book = repo.sorter.book.value
    val s = book.salary ?: return@runCatching
    val finance = ua.monosync.ai.RoomFinance(repo)
    val pays = finance.salaries(emptyList())
    val paid = finance.transactions(System.currentTimeMillis() - 60 * 86_400_000L, Long.MAX_VALUE).filter { it.id in pays }
    val m = s.missed(paid, book, java.time.LocalDateTime.now()) ?: return@runCatching
    val stamp = m.id + "|" + java.time.LocalDate.now()
    if (repo.secrets.paydayAsked == stamp) return@runCatching
    repo.secrets.paydayAsked = stamp
    Notifier.payday(context, m)
}

/** Tells once about a card top-up that looks like the user's own cash. */
suspend fun askCash(context: Context) = runCatching {
    val repo = context.app.repo
    val tx = repo.cashIns().maxByOrNull { it.id } ?: return@runCatching
    if (tx.id <= repo.secrets.cashAsked) return@runCatching
    repo.secrets.cashAsked = tx.id
    Notifier.cashIn(context, tx)
}
