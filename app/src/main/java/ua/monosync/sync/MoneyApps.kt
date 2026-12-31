package ua.monosync.sync

import android.content.Context

/** Apps that recently posted notifications with money amounts: package to label. Only names, never texts. */
object MoneyApps {
    private const val PREFS = "money_apps"

    fun remember(context: Context, pkg: String, label: String) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val all = p.all.filterValues { it is String }.mapValues { it.value as String }
        val edit = p.edit()
        if (all.size >= 30 && pkg !in all) all.entries.minByOrNull { it.value.substringBefore('|').toLongOrNull() ?: 0 }?.let { edit.remove(it.key) }
        edit.putString(pkg, "${System.currentTimeMillis()}|$label").apply()
    }

    fun list(context: Context): List<Pair<String, String>> =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
            .mapNotNull { (k, v) -> (v as? String)?.let { Triple(k, it.substringBefore('|').toLongOrNull() ?: 0, it.substringAfter('|')) } }
            .sortedByDescending { it.second }
            .map { it.first to it.third }
}
