package ua.monosync.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import ua.monosync.app
import ua.monosync.ui.MainActivity

class BalanceWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val preset = presetMode(context, GlanceAppWidgetManager(context).getAppWidgetId(id))
        val initial = getAppWidgetState(context, PreferencesGlanceStateDefinition, id).let {
            runCatching { load(context, it[KEY_MODE]?.let(WidgetMode::of) ?: preset, it[KEY_ACCOUNT], it[KEY_OWN]) }.getOrNull()
        }
        provideContent {
            val prefs = currentState<Preferences>()
            val mode = prefs[KEY_MODE]?.let(WidgetMode::of) ?: preset
            val own = prefs[KEY_OWN]
            val account = prefs[KEY_ACCOUNT]
            val tick = prefs[KEY_TICK] ?: 0L
            var data by remember { mutableStateOf(initial) }
            LaunchedEffect(mode, account, own, tick) {
                runCatching { load(context, mode, account, own) }.onSuccess { data = it }
            }
            GlanceTheme {
                Content(data, mode, WidgetStyle.of(prefs[KEY_STYLE]), WidgetColor.of(prefs[KEY_COLOR]))
            }
        }
    }

    private suspend fun load(context: Context, mode: WidgetMode, account: String?, own: Long?): WidgetData {
        if (mode == WidgetMode.TIP) TipWorker.check(context)
        return WidgetLoader.load(context.app.repo, mode, account, own)
    }

    @Composable
    private fun Content(data: WidgetData?, mode: WidgetMode, style: WidgetStyle, color: WidgetColor) {
        val size = LocalSize.current
        val p = palette(style, color)
        val tiny = size.width < 100.dp || size.height < 64.dp
        val art = data?.art
        val open = when {
            mode == WidgetMode.SUBSCRIPTIONS -> actionStartActivity<MainActivity>(actionParametersOf(SUBS to "open"))
            mode == WidgetMode.BUDGETS || mode == WidgetMode.DAY_LIMIT && art == null -> openApp("budgets")
            art is WidgetArt.Tip -> openApp(if (art.ready) "chat" else "ai")
            art is WidgetArt.Actions -> openApp("add")
            else -> actionStartActivity<MainActivity>()
        }
        if (art is WidgetArt.Card && !(size.height >= 260.dp && size.width >= 170.dp)) {
            return CardView(data, art, size, p, GlanceModifier.fillMaxSize().clickable(open))
        }
        val pad = if (tiny) 8.dp else 14.dp
        var m = GlanceModifier.fillMaxSize()
        if (p.bg != null) m = m.background(p.bg).cornerRadius(if (tiny) 18.dp else 24.dp)
        m = m.clickable(open).padding(pad)
        val inner = DpSize(size.width - pad * 2, size.height - pad * 2)
        when {
            data == null -> Box(m, contentAlignment = Alignment.Center) { Text("…", style = TextStyle(color = p.fg, fontSize = 18.sp)) }
            art is WidgetArt.Actions -> Box(m, contentAlignment = Alignment.Center) { ArtView(data, art, inner, p) }
            tiny && art != null && hasTiny(art, inner) -> Box(m, contentAlignment = Alignment.Center) { TinyArt(data, art, inner, p) }
            tiny -> Box(m, contentAlignment = Alignment.Center) { Tiny(data, size, p) }
            art != null -> Box(m) { Picture(data, art, inner, p) }
            else -> Full(data, size, p, m)
        }
    }

    @Composable
    private fun Tiny(d: WidgetData, size: DpSize, p: Palette) {
        val wide = size.width >= 100.dp
        Column(horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally) {
            if (size.height >= 56.dp) Line(d.label, p.muted, 10.sp, align = if (wide) TextAlign.Start else TextAlign.Center)
            Line(if (wide) d.headline else d.short, p.fg, if (wide) 18.sp else if (d.short.length > 6) 12.sp else 15.sp, bold = true, align = if (wide) TextAlign.Start else TextAlign.Center)
            d.progress?.takeIf { size.height >= 72.dp }?.let { Progress(it, p, if (wide) GlanceModifier.fillMaxWidth() else GlanceModifier.width(size.width - 20.dp)) }
        }
    }

    // RemoteViews limits: at most 10 children per container and a shallow nesting depth.
    // Root column: up to 5 header views + up to MAX_BLOCKS blocks; block: up to LINES_PER_BLOCK lines of at most 2 views.
    @Composable
    private fun Full(d: WidgetData, size: DpSize, p: Palette, modifier: GlanceModifier) {
        val short = size.height < 110.dp
        val big = size.height >= 300.dp && size.width >= 240.dp
        val cols = if (size.width >= 380.dp && size.height >= 200.dp) 2 else 1
        val rowH = (if (big) 44 else 38) + (if (d.rows.any { it.progress != null }) 8 else 0)
        Column(modifier, verticalAlignment = if (short) Alignment.CenterVertically else Alignment.Top) {
            Line(d.label, p.muted, if (big) 14.sp else 12.sp)
            Line(d.headline, p.fg, if (big) 36.sp else if (short || size.width < 160.dp) 20.sp else 26.sp, bold = true, modifier = GlanceModifier.padding(top = 2.dp))
            d.caption?.takeIf { size.height >= 84.dp }?.let {
                Line(it, p.muted, if (big) 14.sp else 12.sp, modifier = GlanceModifier.padding(top = 2.dp))
            }
            d.progress?.takeIf { size.height >= 100.dp }?.let {
                Spacer(GlanceModifier.height(6.dp))
                Progress(it, p)
            }
            if (short && d.empty != null) Line(d.empty, p.muted, 11.sp, lines = 2)
            if (!short) {
                val used = (if (big) 140 else 110) + (if (d.progress != null) 10 else 0)
                val lines = ((size.height.value - used) / rowH).toInt().coerceAtMost(MAX_BLOCKS * LINES_PER_BLOCK)
                val gap = if (big) 14.dp else 10.dp
                if (d.empty != null && d.rows.isEmpty()) {
                    Line(d.empty, p.muted, 12.sp, modifier = GlanceModifier.padding(top = gap), lines = 4)
                } else if (lines > 0 && size.width >= 140.dp) {
                    Rows(d.rows, lines, cols, size.width, big, p, gap)
                }
            }
        }
    }

    @Composable
    private fun Rows(rows: List<WidgetRow>, lines: Int, cols: Int, width: Dp, big: Boolean, p: Palette, gap: Dp) {
        val showSub = width / cols >= 200.dp
        rows.take(lines * cols).chunked(cols).chunked(LINES_PER_BLOCK).forEachIndexed { i, block ->
            Column(GlanceModifier.fillMaxWidth().padding(top = if (i == 0) gap else 0.dp)) {
                block.forEach { line ->
                    if (cols == 1) SingleLine(line[0], p, showSub, big) else DoubleLine(line, p, showSub, big)
                }
            }
        }
    }

    /** The picture, and under it as many details as the height allows. */
    @Composable
    private fun Picture(d: WidgetData, art: WidgetArt, size: DpSize, p: Palette) {
        val roomy = d.rows.isNotEmpty() && size.height >= 230.dp && size.width >= 150.dp
        if (!roomy) return ArtView(d, art, size, p)
        val cols = if (size.width >= 350.dp) 2 else 1
        val big = size.height >= 340.dp && size.width >= 220.dp
        val sub = size.width / cols >= 200.dp && d.rows.any { !it.sub.isNullOrBlank() }
        val rowH = (if (sub) (if (big) 48 else 39) else (if (big) 31 else 25)) + (if (d.rows.any { it.progress != null }) 5 else 0)
        // The picture takes what the rows leave, but not less than half.
        val top = maxOf(size.height * 0.5f, size.height - 12.dp - (rowH * ((d.rows.size + cols - 1) / cols)).dp)
        val lines = ((size.height - top - 10.dp).value / rowH).toInt().coerceAtMost(MAX_BLOCKS * LINES_PER_BLOCK)
        Column(GlanceModifier.fillMaxSize()) {
            Box(GlanceModifier.size(size.width, top)) { ArtView(d, art, DpSize(size.width, top), p) }
            Rows(d.rows, lines, cols, size.width, big, p, 10.dp)
        }
    }

    @Composable
    private fun SingleLine(r: WidgetRow, p: Palette, showSub: Boolean, big: Boolean) {
        val fs = if (big) 15.sp else 13.sp
        val v = if (big) 5.dp else 3.dp
        Row(
            GlanceModifier.fillMaxWidth().padding(top = v, bottom = if (r.progress != null) 3.dp else v),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(GlanceModifier.defaultWeight()) {
                Line(r.title, p.fg, fs)
                r.sub?.takeIf { showSub && it.isNotBlank() }?.let { Line(it, p.muted, if (big) 12.sp else 10.sp) }
            }
            Line(r.value, if (r.positive) p.accent else p.fg, fs, bold = true, modifier = GlanceModifier.padding(start = 8.dp))
        }
        r.progress?.let { Progress(it, p) }
    }

    @Composable
    private fun DoubleLine(line: List<WidgetRow>, p: Palette, showSub: Boolean, big: Boolean) {
        val fs = if (big) 15.sp else 13.sp
        Row(GlanceModifier.fillMaxWidth().padding(vertical = if (big) 5.dp else 3.dp), verticalAlignment = Alignment.CenterVertically) {
            line.forEachIndexed { i, r ->
                if (i > 0) Spacer(GlanceModifier.width(16.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Line(r.title, p.fg, fs)
                    r.sub?.takeIf { showSub && it.isNotBlank() }?.let { Line(it, p.muted, if (big) 12.sp else 10.sp) }
                    r.progress?.let {
                        Spacer(GlanceModifier.height(3.dp))
                        Progress(it, p)
                    }
                }
                Line(r.value, if (r.positive) p.accent else p.fg, fs, bold = true, modifier = GlanceModifier.padding(start = 8.dp))
            }
            if (line.size == 1) {
                Spacer(GlanceModifier.width(16.dp))
                Spacer(GlanceModifier.defaultWeight())
            }
        }
    }

    @Composable
    private fun Progress(v: Float, p: Palette, modifier: GlanceModifier = GlanceModifier.fillMaxWidth()) {
        LinearProgressIndicator(
            progress = v.coerceIn(0f, 1f),
            modifier = modifier.height(4.dp),
            color = if (v > 1f) p.warn else p.accent,
            backgroundColor = p.track,
        )
    }

    companion object {
        val KEY_MODE = stringPreferencesKey("mode")
        val KEY_ACCOUNT = stringPreferencesKey("account")
        val KEY_STYLE = stringPreferencesKey("style")
        val KEY_COLOR = stringPreferencesKey("color")
        /** Own monthly limit or payday, depending on the mode. */
        val KEY_OWN = longPreferencesKey("own")
        val KEY_TICK = longPreferencesKey("tick")
        private val SUBS = ActionParameters.Key<String>("subscriptions")
        private const val MAX_BLOCKS = 5
        private const val LINES_PER_BLOCK = 5

        suspend fun refresh(context: Context) {
            runCatching {
                val ids = GlanceAppWidgetManager(context).getGlanceIds(BalanceWidget::class.java)
                val now = System.currentTimeMillis()
                ids.forEach { id ->
                    updateAppWidgetState(context, PreferencesGlanceStateDefinition, id) { it.toMutablePreferences().apply { this[KEY_TICK] = now } }
                    BalanceWidget().update(context, id)
                }
            }
        }
    }
}

/** Also when nothing is known yet about the widgets on the screen. */
fun redrawAll(context: Context) {
    val m = AppWidgetManager.getInstance(context)
    m.installedProviders.map { it.provider }.filter { it.packageName == context.packageName }.forEach { p ->
        val ids = m.getAppWidgetIds(p)
        if (ids.isNotEmpty()) context.sendBroadcast(Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setComponent(p).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
    }
}

open class BalanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BalanceWidget()
}

// One entry in the launcher's widget list for each ready content.
class DayLimitWidget : BalanceWidgetReceiver()
class FreeWidget : BalanceWidgetReceiver()
class PaydayWidget : BalanceWidgetReceiver()
class WeekWidget : BalanceWidgetReceiver()
class HeatWidget : BalanceWidgetReceiver()
class CardWidget : BalanceWidgetReceiver()
class JarWidget : BalanceWidgetReceiver()
class RatesWidget : BalanceWidgetReceiver()
class CompareWidget : BalanceWidgetReceiver()
class ActionsWidget : BalanceWidgetReceiver()
class TipWidget : BalanceWidgetReceiver()
class BudgetsWidget : BalanceWidgetReceiver()

private val presets = mapOf(
    DayLimitWidget::class.java.name to WidgetMode.DAY_LIMIT,
    FreeWidget::class.java.name to WidgetMode.FREE,
    PaydayWidget::class.java.name to WidgetMode.PAYDAY,
    WeekWidget::class.java.name to WidgetMode.WEEK,
    HeatWidget::class.java.name to WidgetMode.HEAT,
    CardWidget::class.java.name to WidgetMode.CARD,
    JarWidget::class.java.name to WidgetMode.JAR,
    RatesWidget::class.java.name to WidgetMode.RATES,
    CompareWidget::class.java.name to WidgetMode.COMPARE,
    ActionsWidget::class.java.name to WidgetMode.ACTIONS,
    TipWidget::class.java.name to WidgetMode.TIP,
    BudgetsWidget::class.java.name to WidgetMode.BUDGETS,
)

/** Content of a widget nobody has set up yet, by the entry it was added from. */
internal fun presetMode(context: Context, widgetId: Int): WidgetMode =
    presets[AppWidgetManager.getInstance(context).getAppWidgetInfo(widgetId)?.provider?.className] ?: WidgetMode.BALANCE
