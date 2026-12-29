package ua.monosync.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import ua.monosync.ai.RoomFinance
import ua.monosync.ai.aiConfig
import ua.monosync.app
import ua.monosync.core.Money
import ua.monosync.core.Oddities
import ua.monosync.core.OddKind
import ua.monosync.core.Week
import ua.monosync.core.ai.DeviceAi
import ua.monosync.core.ai.FinanceChat
import ua.monosync.data.Repository
import ua.monosync.data.db.InboxKind
import ua.monosync.i18n.L10n
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit

private const val DAY = 24 * 3600_000L

/** What AI says about one week; kept, so it is asked once. */
suspend fun askWeek(repo: Repository, from: LocalDate): String {
    val client = repo.settings.current().aiConfig(repo.secrets.aiKeys.value).open()
    val text = try { FinanceChat(client, RoomFinance(repo), rich = false).ask(Week.question(from, L10n.en)) } finally { client.close() }
    if (text.isNotBlank()) repo.settings.setWeekNote("$from ${L10n.lang}", text.trim())
    return text.trim()
}

/** The short news about the week on a Sunday evening. */
class WeekWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext.app
        val repo = app.repo
        try {
            val from = inputData.getString("from")?.let(LocalDate::parse) ?: return@withContext Result.success()
            val s = repo.settings.current()
            // A phone that was off for days gets no old news.
            if (!s.weekNews || LocalDate.now() > from.plusDays(7)) return@withContext Result.success()
            val since = from.minusWeeks(5).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val w = Week.of(from, RoomFinance(repo).transactions(since, Long.MAX_VALUE), main = RoomFinance(repo).accounts().firstOrNull { it.main }?.currency).firstOrNull() ?: return@withContext Result.success()
            val config = s.aiConfig(repo.secrets.aiKeys.value)
            val ai = if (config.ready && s.aiProvider != DeviceAi.ID) try {
                s.weekNotes["$from ${L10n.lang}"] ?: withTimeoutOrNull(90_000) { askWeek(repo, from) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { null } else null
            repo.notify("week:$from", InboxKind.INFO, "Статистика за цей тиждень", ai?.takeIf { it.isNotBlank() } ?: brief(w), "week")
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            repo.logError("Статистика за тиждень", e.message ?: e.javaClass.simpleName)
            Result.failure()
        } finally {
            plan(applicationContext)
        }
    }

    companion object {
        fun brief(w: Week): String {
            fun sum(v: Long) = Money.formatShort(v, w.currency)
            return listOfNotNull(
                L10n.tr("Витрачено за тиждень") + ": " + sum(w.spent),
                w.change?.let { c -> L10n.tr(if (c in -4..4) "Як у звичайний тиждень" else if (c > 0) "На $c% більше, ніж зазвичай" else "На ${-c}% менше, ніж зазвичай") },
                w.cats.firstOrNull()?.let { L10n.tr("Найбільше") + ": " + L10n.tr(it.name ?: "Без категорії") + ", " + sum(it.sum) },
                w.grown.firstOrNull()?.takeIf { it.name != w.cats.firstOrNull()?.name }?.let { L10n.tr("Виросло проти звичного") + ": " + L10n.tr(it.name ?: "Без категорії") },
            ).joinToString(". ") + "."
        }

        /** Every Sunday has its own work, so planning it again changes nothing. */
        fun plan(context: Context) {
            val now = LocalDateTime.now()
            val today = now.toLocalDate()
            var sunday = today.with(TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SUNDAY))
            if (!sunday.atTime(Week.HOUR, 30).isAfter(now)) sunday = sunday.plusWeeks(1)
            val wait = Duration.between(now, sunday.atTime(Week.HOUR, 30)).toMinutes()
            val work = OneTimeWorkRequestBuilder<WeekWorker>().setInitialDelay(wait, TimeUnit.MINUTES).setInputData(workDataOf("from" to "${sunday.minusDays(6)}")).build()
            WorkManager.getInstance(context).enqueueUniqueWork("week_$sunday", ExistingWorkPolicy.KEEP, work)
        }
    }
}

/** Double charges and sudden jumps go to the inbox once; a dearer subscription is told about where subscriptions are counted. */
suspend fun tellOdd(repo: Repository) {
    if (!repo.settings.current().oddNews) return
    val now = System.currentTimeMillis()
    val txs = RoomFinance(repo).transactions(now - 420 * DAY, Long.MAX_VALUE)
    Oddities.find(txs, now).filter { it.kind != OddKind.PRICE }.take(3).forEach { o ->
        repo.notify("odd:${o.key}", InboxKind.INFO, o.title, o.text, if (o.kind == OddKind.TWICE) "transactions" else "analytics")
    }
}
