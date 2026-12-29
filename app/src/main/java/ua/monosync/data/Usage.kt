package ua.monosync.data

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.provider.Settings
import ua.monosync.core.Services
import ua.monosync.data.db.SubscriptionEntity

/** When apps of paid services were last opened. Looked at only on the subscriptions page and never leaves the phone. */
object Usage {
    fun allowed(context: Context): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    }

    fun ask(context: Context) {
        val own = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        runCatching { context.startActivity(own) }.onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) } }
    }

    private fun installed(context: Context, pkg: String): Long? = runCatching { context.packageManager.getPackageInfo(pkg, 0).firstInstallTime }.getOrNull()

    /** Subscriptions whose app is on this phone. */
    fun known(context: Context, subs: List<SubscriptionEntity>) = subs.filter { s -> Services.of(s.name).any { installed(context, it) != null } }

    /** Subscription id to days since its app was opened, only for those that are not used. */
    fun idle(context: Context, subs: List<SubscriptionEntity>): Map<Long, Int> = runCatching {
        val now = System.currentTimeMillis()
        val used = (context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager).queryAndAggregateUsageStats(now - 365L * 24 * 3600_000L, now)
        if (used.isEmpty()) return emptyMap()
        subs.mapNotNull { s ->
            val apps = Services.of(s.name).mapNotNull { p -> installed(context, p)?.let { p to it } }
            if (apps.isEmpty()) return@mapNotNull null
            val days = apps.map { (p, at) -> Services.idle(used[p]?.lastTimeUsed?.takeIf { it > 0 }, at, now) }
            if (days.any { it == null }) null else s.id to days.minOf { it!! }
        }.toMap()
    }.getOrDefault(emptyMap())
}
