package ua.monosync.sync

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
import ua.monosync.R
import ua.monosync.core.Currency
import ua.monosync.core.Money
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.SubscriptionEntity
import ua.monosync.data.db.TransactionEntity
import ua.monosync.data.db.cur
import ua.monosync.data.db.isJar
import ua.monosync.ui.MainActivity

object Notifier {
    private const val CH_ACCOUNTS = "accounts"
    private const val CH_RECORDS = "records"
    private const val CH_SUBS = "subscriptions"
    private const val CH_ALERTS = "alerts"
    private const val CH_SYNC = "history"
    private const val ID_HISTORY = 7301
    private const val ID_MODEL = 7302

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_ACCOUNTS, ua.monosync.i18n.tr("Нові картки"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = ua.monosync.i18n.tr("Коли MonoSync бачить картку, якої ще немає в додатку")
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_SUBS, ua.monosync.i18n.tr("Нагадування про підписки"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = ua.monosync.i18n.tr("За кілька днів до списання за підпискою")
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERTS, ua.monosync.i18n.tr("Важливе про гроші"), NotificationManager.IMPORTANCE_HIGH).apply {
                description = ua.monosync.i18n.tr("Платіж не пройшов, підписка не списалась або подорожчала")
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_SYNC, ua.monosync.i18n.tr("Завантаження історії"), NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_RECORDS, ua.monosync.i18n.tr("Записані операції"), NotificationManager.IMPORTANCE_LOW).apply {
                description = ua.monosync.i18n.tr("Тихе підтвердження кожного запису")
            }
        )
    }

    private fun allowed(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun open(context: Context, extra: Pair<String, String>?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            extra?.let { putExtra(it.first, it.second) }
        }
        return PendingIntent.getActivity(
            context, (extra?.second ?: "main").hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun historyProgress(context: Context, card: Int, cards: Int, name: String?, done: Int, total: Int): androidx.work.ForegroundInfo {
        createChannels(context)
        val tr = { s: String -> ua.monosync.i18n.tr(s) }
        val text = if (name == null) tr("Підготовка") else tr("$name: місяць ${done + 1} з $total")
        val n = NotificationCompat.Builder(context, CH_SYNC)
            .setSmallIcon(R.drawable.ic_stat_mono)
            .setContentTitle(tr("Завантажую історію Monobank (${card + 1}/$cards)"))
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(cards * total.coerceAtLeast(1), card * total + done, false)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) androidx.work.ForegroundInfo(ID_HISTORY, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else androidx.work.ForegroundInfo(ID_HISTORY, n)
    }

    fun modelProgress(context: Context, percent: Int): androidx.work.ForegroundInfo {
        createChannels(context)
        val n = NotificationCompat.Builder(context, CH_SYNC)
            .setSmallIcon(R.drawable.ic_stat_mono)
            .setContentTitle(ua.monosync.i18n.tr("Завантажую ШІ на телефон"))
            .setContentText("$percent%")
            .setContentIntent(open(context, null))
            .setOngoing(true).setSilent(true).setProgress(100, percent, false)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) androidx.work.ForegroundInfo(ID_MODEL, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else androidx.work.ForegroundInfo(ID_MODEL, n)
    }

    fun newAccount(context: Context, account: AccountEntity) {
        if (!allowed(context)) return
        val n = NotificationCompat.Builder(context, CH_ACCOUNTS)
            .setSmallIcon(R.drawable.ic_stat_mono)
            .setContentTitle(ua.monosync.i18n.tr(if (account.isJar) "Знайдено нову банку" else "Знайдено нову картку"))
            .setContentText(ua.monosync.i18n.tr("${account.name} (${account.cur.code}). Натисни, щоб підтвердити."))
            .setAutoCancel(true)
            .setContentIntent(open(context, "confirm_account" to account.id))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(account.id.hashCode(), n) }
    }

    fun subscriptionDue(context: Context, sub: SubscriptionEntity, daysLeft: Int) {
        if (!allowed(context)) return
        val cur = Currency.byIso(sub.currency)
        val whenText = when (daysLeft) {
            0 -> "Сьогодні"
            1 -> "Завтра"
            else -> "Через $daysLeft дн."
        }
        val date = java.time.format.DateTimeFormatter.ofPattern("d MMMM", java.util.Locale.forLanguageTag("uk-UA"))
            .format(java.time.Instant.ofEpochMilli(sub.nextCharge).atZone(java.time.ZoneId.systemDefault()))
        val n = NotificationCompat.Builder(context, CH_SUBS)
            .setSmallIcon(R.drawable.ic_stat_mono)
            .setContentTitle(ua.monosync.i18n.tr("Скоро списання: ${sub.name}"))
            .setContentText(ua.monosync.i18n.tr("$whenText, $date · ${Money.format(sub.amount, cur)}"))
            .setAutoCancel(true)
            .setContentIntent(open(context, "subscriptions" to "open"))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(("sub" + sub.id).hashCode(), n) }
    }

    fun alert(context: Context, id: Long, title: String, text: String) {
        if (!allowed(context)) return
        val n = NotificationCompat.Builder(context, CH_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_mono)
            .setContentTitle(ua.monosync.i18n.tr(title))
            .setContentText(ua.monosync.i18n.tr(text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(ua.monosync.i18n.tr(text)))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open(context, "inbox" to id.toString()))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(("inbox" + id).hashCode(), n) }
    }

    fun payday(context: Context, m: ua.monosync.core.Missed) {
        if (!allowed(context)) return
        val n = NotificationCompat.Builder(context, CH_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_mono)
            .setContentTitle(ua.monosync.i18n.tr(if (m.advance) "Чи прийшов аванс?" else "Чи прийшла зарплата?"))
            .setContentText(ua.monosync.i18n.tr("Серед надходжень її не видно. Натисни, щоб відповісти"))
            .setAutoCancel(true)
            .setContentIntent(open(context, null))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(("payday" + m.id).hashCode(), n) }
    }
    fun dropPayday(context: Context, id: String) = NotificationManagerCompat.from(context).cancel(("payday$id").hashCode())

    fun cashIn(context: Context, tx: TransactionEntity) {
        if (!allowed(context)) return
        val n = NotificationCompat.Builder(context, CH_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_mono)
            .setContentTitle(ua.monosync.i18n.tr("${Money.format(tx.amount, tx.cur, signed = true)} · ${tx.description}"))
            .setContentText(ua.monosync.i18n.tr("Списати цю суму з готівки? Натисни, щоб вибрати"))
            .setAutoCancel(true)
            .setContentIntent(open(context, null))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(("cash" + tx.id).hashCode(), n) }
    }

    fun recorded(context: Context, tx: TransactionEntity, categoryName: String?) {
        if (!allowed(context)) return
        val n = NotificationCompat.Builder(context, CH_RECORDS)
            .setSmallIcon(R.drawable.ic_stat_mono)
            .setContentTitle(ua.monosync.i18n.tr("${Money.format(tx.amount, tx.cur, signed = true)} · ${tx.description}"))
            .setContentText(ua.monosync.i18n.tr(categoryName?.let { "Записано в «$it»" } ?: "Записано, категорію можна змінити"))
            .setAutoCancel(true)
            .setContentIntent(open(context, "transaction" to tx.id.toString()))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(("tx" + tx.id).hashCode(), n) }
    }
}
