package ua.monosync.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ua.monosync.R
import ua.monosync.ui.MainActivity
import java.util.concurrent.TimeUnit

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Updater.check(quiet = true)?.let { notifyOnce(applicationContext, it) }
        return Result.success()
    }

    companion object {
        private const val CHANNEL = "updates_alert"
        const val EXTRA = "update"

        /** Known only to this app, so that no other one can start an update. */
        fun pass(context: Context): String = context.getSharedPreferences("update", Context.MODE_PRIVATE).run {
            getString("pass", null) ?: java.util.UUID.randomUUID().toString().also { edit().putString("pass", it).commit() }
        }

        fun schedule(context: Context) {
            Updater.cleanup(context)
            if (Build.VERSION.SDK_INT >= 26) {
                val nm = context.getSystemService(NotificationManager::class.java)
                nm.deleteNotificationChannel("updates")
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Оновлення застосунку", NotificationManager.IMPORTANCE_HIGH).apply {
                        description = "Коли виходить нова версія MonoSync"
                    }
                )
            }
            val req = PeriodicWorkRequestBuilder<UpdateWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("update_check", ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        fun confirmNotification(context: Context, confirm: Intent) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            val pi = PendingIntent.getActivity(
                context, "update_confirm".hashCode(), confirm,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_mono)
                .setContentTitle(ua.monosync.i18n.tr("Підтверди оновлення MonoSync"))
                .setContentText(ua.monosync.i18n.tr("Натисни, щоб завершити встановлення"))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            runCatching { NotificationManagerCompat.from(context).notify("update".hashCode(), n) }
        }

        fun notifyOnce(context: Context, r: Release) {
            val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
            if (prefs.getInt("notified", 0) >= r.code) return
            if (notify(context, r)) prefs.edit().putInt("notified", r.code).apply()
        }

        private fun notify(context: Context, r: Release): Boolean {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return false
            fun open(code: Int, start: Boolean) = PendingIntent.getActivity(
                context, code,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .apply { if (start) putExtra(EXTRA, pass(context)) },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_mono)
                .setContentTitle(ua.monosync.i18n.tr("Доступна версія ${r.name}"))
                .setContentText(ua.monosync.i18n.tr("Нова версія MonoSync готова до встановлення"))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                .setAutoCancel(true)
                .setContentIntent(open("update".hashCode(), false))
                .addAction(0, "Оновити", open("update_start".hashCode(), true))
                .build()
            return runCatching { NotificationManagerCompat.from(context).notify("update".hashCode(), n) }.isSuccess
        }
    }
}
