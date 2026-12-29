package ua.monosync

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.res.Configuration
import android.os.Bundle
import android.util.SizeF
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.monosync.data.Rate
import ua.monosync.data.Rates
import ua.monosync.data.db.AccountEntity
import ua.monosync.data.db.CategoryEntity
import ua.monosync.data.db.Kind
import ua.monosync.data.db.Source
import ua.monosync.data.db.SyncState
import ua.monosync.data.db.TransactionEntity
import ua.monosync.widget.BalanceWidget
import java.time.LocalDate
import java.time.ZoneId

/**
 * Emulator check: a tiny home screen with real widgets. "rows" is "MODE:WxH,MODE:WxH;MODE:WxH" in dp.
 * Needs `appwidget grantbind`.
 */
class WidgetsActivity : Activity() {
    private val scope = CoroutineScope(Dispatchers.Main)
    private val host by lazy { AppWidgetHost(this, 77) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(28), 0, 0) }
        root.setBackgroundColor(if (intent.getStringExtra("style") == "CLEAR") 0xFF35506B.toInt() else 0xFF8FA3B5.toInt())
        setContentView(root)
        host.deleteHost()
        host.startListening()
        scope.launch {
            withContext(Dispatchers.IO) { seed() }
            val glance = GlanceAppWidgetManager(this@WidgetsActivity)
            val manager = AppWidgetManager.getInstance(this@WidgetsActivity)
            intent.getStringExtra("rows").orEmpty().split(";").forEach { line ->
                val row = LinearLayout(this@WidgetsActivity).also { root.addView(it) }
                line.split(",").forEach { item ->
                    val (mode, size) = item.split(":")
                    val (w, h) = size.split("x").map { it.toInt() }
                    val id = host.allocateAppWidgetId()
                    val provider = ComponentName(packageName, "ua.monosync.widget." + (own[mode] ?: "BalanceWidgetReceiver"))
                    val options = Bundle().apply {
                        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w)
                        putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h); putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h)
                        putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(w.toFloat(), h.toFloat())))
                    }
                    check(manager.bindAppWidgetIdIfAllowed(id, provider, options)) { "no grantbind" }
                    val view = host.createView(this@WidgetsActivity, id, manager.getAppWidgetInfo(id))
                    view.setPadding(0, 0, 0, 0)
                    Log.i("monosync", "WIDGET-ID $id $mode")
                    row.addView(view, LinearLayout.LayoutParams(dp(w), dp(h)).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
                    val gid = glance.getGlanceIdBy(id)
                    updateAppWidgetState(this@WidgetsActivity, PreferencesGlanceStateDefinition, gid) {
                        it.toMutablePreferences().apply {
                            // Ready entries of the launcher must know their content without any settings.
                            if (mode !in own) this[BalanceWidget.KEY_MODE] = mode
                            this[BalanceWidget.KEY_STYLE] = intent.getStringExtra("style") ?: "SURFACE"
                            intent.getStringExtra("color")?.let { c -> this[BalanceWidget.KEY_COLOR] = c }
                        }
                    }
                    BalanceWidget().update(this@WidgetsActivity, gid)
                }
            }
        }
    }

    // What a launcher does when the theme changes: the same widgets, inflated again, nothing sent by the app.
    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        val manager = AppWidgetManager.getInstance(this)
        val root = (findViewById<ViewGroup>(android.R.id.content)).getChildAt(0) as LinearLayout
        for (r in 0 until root.childCount) {
            val row = root.getChildAt(r) as LinearLayout
            for (i in 0 until row.childCount) {
                val old = row.getChildAt(i) as AppWidgetHostView
                val view = host.createView(this, old.appWidgetId, manager.getAppWidgetInfo(old.appWidgetId)).apply { setPadding(0, 0, 0, 0) }
                row.removeViewAt(i)
                row.addView(view, i, old.layoutParams)
            }
        }
    }

    override fun onDestroy() {
        host.stopListening()
        scope.cancel()
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private suspend fun seed() {
        val repo = app.repo
        repo.secrets.setAiKey("claude", "demo")
        repo.settings.setTip("Кава й таксі з'їли 1 240 ₴ за тиждень. Два дні без Uklon повернуть тобі близько 350 ₴.")
        repo.settings.setRates(Rates(System.currentTimeMillis(), listOf(Rate(840, 980, 41.2, 41.7), Rate(978, 980, 47.9, 48.6), Rate(985, 980, cross = 11.3))))
        repo.db.accounts().run {
            upsert(AccountEntity("a", "Чорна", "a", "black", maskedPan = "444111******4417", balance = 1_248_055, creditLimit = 1_000_000, confirmed = true, skin = intent.getStringExtra("skin")))
            upsert(AccountEntity("j", "Відпустка", "j", "jar", balance = 1_842_300, goal = 4_000_000, confirmed = true))
            upsert(AccountEntity("k", "На ЗСУ", "k", "jar", balance = 312_000, goal = 500_000, confirmed = true))
        }
        repo.db.categories().upsert(
            listOf(
                CategoryEntity("w1", "Продукти", 1_600_000), CategoryEntity("w2", "Кафе", 700_000), CategoryEntity("w3", "Транспорт", 200_000),
                CategoryEntity("w4", "Здоров'я", 900_000), CategoryEntity("w5", "Техніка"),
            ),
        )
        if (repo.db.transactions().byMonoId("w0") != null) return
        val shops = listOf(Triple("Сільпо", 48_600L, "w1"), Triple("Aroma Kava", 9_500L, "w2"), Triple("Uklon", 17_300L, "w3"), Triple("Аптека 9-1-1", 26_250L, "w4"), Triple("АТБ", 31_400L, "w1"))
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        repeat(65) { i ->
            val (name, sum, cat) = shops[i % shops.size]
            suspend fun add(id: String, title: String, amount: Long, category: String?) = repo.db.transactions().insert(
                TransactionEntity(
                    monoId = id, accountId = "a", time = today.minusDays(i.toLong()).atTime(0, 5).atZone(zone).toInstant().toEpochMilli(), amount = amount, currency = 980,
                    description = title, categoryId = category, kind = if (amount > 0) Kind.INCOME else Kind.EXPENSE, source = Source.API, syncState = SyncState.SKIPPED,
                ),
            )
            add("w$i", name, -sum * (1 + i * 7 % 4), cat)
            if (today.minusDays(i.toLong()).dayOfMonth == 5) add("wi$i", "Зарплата", 4_250_000, null)
        }
    }

    private companion object {
        val own = mapOf(
            "DAY_LIMIT" to "DayLimitWidget", "PAYDAY" to "PaydayWidget", "FREE" to "FreeWidget", "WEEK" to "WeekWidget", "HEAT" to "HeatWidget", "CARD" to "CardWidget",
            "JAR" to "JarWidget", "RATES" to "RatesWidget", "COMPARE" to "CompareWidget", "ACTIONS" to "ActionsWidget", "TIP" to "TipWidget", "BUDGETS" to "BudgetsWidget",
        )
    }
}
