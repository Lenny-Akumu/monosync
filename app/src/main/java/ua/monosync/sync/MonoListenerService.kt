package ua.monosync.sync

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.launch
import ua.monosync.app
import ua.monosync.core.BankPush
import ua.monosync.core.NotificationParser
import ua.monosync.core.UaBanks
import ua.monosync.data.Repository
import ua.monosync.data.db.Kind
import ua.monosync.data.db.SyncState
import ua.monosync.widget.BalanceWidget

class MonoListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in MONO_PACKAGES) { otherApp(sbn); return }
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras ?: return
        val title = extras.text(Notification.EXTRA_TITLE_BIG) ?: extras.text(Notification.EXTRA_TITLE)
        val big = extras.text(Notification.EXTRA_BIG_TEXT)
        val text = big ?: extras.text(Notification.EXTRA_TEXT)
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n")
        val body = listOfNotNull(text, lines?.takeIf { text == null }).joinToString("\n").ifBlank { null }
        if (title == null && body == null) return

        val app = applicationContext.app
        app.scope.launch {
            val face = n.getLargeIcon()
            val result = runCatching { app.repo.ingestNotification(sbn.key ?: sbn.id.toString(), sbn.postTime, title, body) }
                .getOrElse { return@launch }
            if (result is Repository.IngestResult.LimitNews && app.repo.secrets.monoToken.value != null) SyncScheduler.monoNow(applicationContext, delaySeconds = 5)
            // The statement may have been first, or the bank posts again with the picture: it is still worth keeping.
            val name = if (result is Repository.IngestResult.Recorded) result.tx.takeIf { !it.genericDescription && it.kind != Kind.TRANSFER }?.description
                else NotificationParser.parse(title, body)?.takeIf { it.otherCard == null && it.jarName == null }?.description
            if (face != null && name != null) runCatching { face.loadDrawable(applicationContext)?.let { app.repo.faces.seen(name, it) } }
            if (result !is Repository.IngestResult.Recorded) return@launch
            // The record is saved; a failure in the follow-ups must not take the app down.
            runCatching {
                if (result.newAccount) Notifier.newAccount(applicationContext, result.account)
                if (app.repo.settings.current().notifyOnRecord) {
                    val cat = result.tx.categoryId?.let { id -> app.repo.db.categories().all().firstOrNull { it.id == id }?.name }
                    Notifier.recorded(applicationContext, result.tx, if (result.tx.kind == Kind.EXPENSE) cat else null)
                }
                BalanceWidget.refresh(applicationContext)
                if (result.tx.kind == Kind.EXPENSE) afterNewCharges(applicationContext) else ua.monosync.sync.askCash(applicationContext)
                if (result.tx.syncState == SyncState.PENDING) SyncScheduler.notionNow(applicationContext, 5)
                if (app.repo.secrets.monoToken.value != null) {
                    SyncScheduler.monoNow(
                        applicationContext,
                        delaySeconds = 90,
                        accountId = result.account.id.takeIf { result.account.fromApi },
                    )
                }
            }
        }
    }

    private fun texts(sbn: StatusBarNotification): Pair<String?, String?>? {
        val n = sbn.notification ?: return null
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        val extras = n.extras ?: return null
        val title = extras.text(Notification.EXTRA_TITLE_BIG) ?: extras.text(Notification.EXTRA_TITLE)
        val text = extras.text(Notification.EXTRA_BIG_TEXT) ?: extras.text(Notification.EXTRA_TEXT)
            ?: extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n")
        if (title == null && text == null) return null
        return title to text
    }

    /** Other bank apps, plus remembering which apps post money amounts so one can be added as a bank. */
    private fun otherApp(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (pkg == packageName || pkg == "android" || pkg.startsWith("com.android.")) return
        val (title, text) = texts(sbn) ?: return
        val app = applicationContext.app
        app.scope.launch {
            runCatching {
                val s = app.repo.settings.current()
                val known = UaBanks.byPackage(pkg)
                val (source, name) = when {
                    known != null && known.key in s.uaBanks -> known.key to known.name
                    pkg in s.customBanks -> "app:$pkg" to s.customBanks.getValue(pkg)
                    else -> {
                        if (BankPush.parse(title, text) != null) MoneyApps.remember(applicationContext, pkg, appLabel(sbn))
                        return@launch
                    }
                }
                val result = app.repo.ingestBankNotification(source, name, sbn.key ?: sbn.id.toString(), sbn.postTime, title, text)
                if (result !is Repository.IngestResult.Recorded) return@launch
                if (app.repo.settings.current().notifyOnRecord) Notifier.recorded(applicationContext, result.tx, null)
                BalanceWidget.refresh(applicationContext)
                if (result.tx.kind == Kind.EXPENSE) afterNewCharges(applicationContext) else ua.monosync.sync.askCash(applicationContext)
                if (result.tx.syncState == SyncState.PENDING) SyncScheduler.notionNow(applicationContext, 5)
            }
        }
    }

    private fun appLabel(sbn: StatusBarNotification): String = runCatching {
        @Suppress("DEPRECATION")
        val info = sbn.notification.extras.getParcelable<android.content.pm.ApplicationInfo>("android.appInfo")
        info?.loadLabel(packageManager)?.toString()
    }.getOrNull() ?: runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString() }.getOrNull()
        ?: sbn.packageName

    override fun onListenerConnected() {
        super.onListenerConnected()
        runCatching { activeNotifications }.getOrNull()
            ?.sortedBy { it.postTime }
            ?.forEach { onNotificationPosted(it) }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        requestRebind(this)
    }

    private fun Bundle.text(key: String): String? = getCharSequence(key)?.toString()?.trim()?.ifBlank { null }

    companion object {
        val MONO_PACKAGES = setOf("com.ftband.mono", "com.ftband.mono.business")

        fun isEnabled(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        fun requestRebind(context: Context) {
            runCatching { NotificationListenerService.requestRebind(ComponentName(context, MonoListenerService::class.java)) }
        }

        fun settingsIntentAction(): String = Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
    }
}
