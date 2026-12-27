package ua.monosync.widget

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ua.monosync.ai.RoomFinance
import ua.monosync.ai.aiConfig
import ua.monosync.app
import ua.monosync.core.ai.FinanceChat
import ua.monosync.i18n.L10n

/** Asks the connected AI for one tip a week, only while its widget is on the screen. */
class TipWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val repo = applicationContext.app.repo
        val config = repo.settings.current().aiConfig(repo.secrets.aiKeys.value)
        if (!config.ready) return@withContext Result.success()
        try {
            val client = config.open()
            val text = try { FinanceChat(client, RoomFinance(repo.db, repo.settings.current().budgetCur), rich = false).ask(question()) } finally { client.close() }
            text.trim().trim('"', '«', '»', '*').take(300).takeIf { it.isNotBlank() }?.let {
                repo.settings.setTip(it)
                BalanceWidget.refresh(applicationContext)
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            repo.logError("ШІ", e.message ?: e.javaClass.simpleName)
            Result.failure()
        }
    }

    private fun question() = "Compare my spending in the last 7 days with the weeks before and give me one concrete, useful money tip for this week. " +
        "Plain text without formatting, one or two short sentences, at most 140 characters, in ${if (L10n.en) "English" else "Ukrainian"}."

    companion object {
        private const val HOUR = 3600_000L

        suspend fun check(context: Context) {
            val repo = context.app.repo
            val now = System.currentTimeMillis()
            if (now - (repo.settings.tip()?.first ?: 0) < 7 * 24 * HOUR || now - repo.settings.tipTriedAt() < 12 * HOUR) return
            if (!repo.settings.current().aiConfig(repo.secrets.aiKeys.value).ready) return
            repo.settings.setTipTried()
            val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            WorkManager.getInstance(context).enqueueUniqueWork("ai_tip", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<TipWorker>().setConstraints(net).build())
        }
    }
}
