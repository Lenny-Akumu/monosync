package ua.monosync.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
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
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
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
        val repo = context.app.repo
        val initial = getAppWidgetState(context, PreferencesGlanceStateDefinition, id).let {
            runCatching { WidgetLoader.load(repo, WidgetMode.of(it[KEY_MODE]), it[KEY_ACCOUNT]) }.getOrNull()
        }
        provideContent {
            val prefs = currentState<Preferences>()
            val mode = WidgetMode.of(prefs[KEY_MODE])
            val account = prefs[KEY_ACCOUNT]
            val tick = prefs[KEY_TICK] ?: 0L
            var data by remember { mutableStateOf(initial) }
            LaunchedEffect(mode, account, tick) {
                runCatching { WidgetLoader.load(repo, mode, account) }.onSuccess { data = it }
            }
            GlanceTheme {
                Content(data, mode, WidgetStyle.of(prefs[KEY_STYLE]))
            }
        }
    }

    private class Palette(val bg: ColorProvider?, val fg: ColorProvider, val muted: ColorProvider, val accent: ColorProvider, val track: ColorProvider, val warn: ColorProvider)

    @Composable
    private fun palette(style: WidgetStyle): Palette {
        val c = GlanceTheme.colors
        return when (style) {
            WidgetStyle.COLOR -> Palette(c.primaryContainer, c.onPrimaryContainer, c.onPrimaryContainer, c.primary, c.surface, c.error)
            WidgetStyle.SURFACE -> Palette(c.widgetBackground, c.onSurface, c.onSurfaceVariant, c.primary, c.secondaryContainer, c.error)
            WidgetStyle.CLEAR -> Palette(
                null, ColorProvider(Color.White), ColorProvider(Color(0xDDFFFFFF)),
                ColorProvider(Color(0xFFFFD500)), ColorProvider(Color(0x55FFFFFF)), ColorProvider(Color(0xFFFF8A80)),
            )
        }
    }

    @Composable
    private fun Content(data: WidgetData?, mode: WidgetMode, style: WidgetStyle) {
        val size = LocalSize.current
        val p = palette(style)
        val tiny = size.width < 100.dp || size.height < 64.dp
        val open = if (mode == WidgetMode.SUBSCRIPTIONS) actionStartActivity<MainActivity>(actionParametersOf(SUBS to "open"))
        else actionStartActivity<MainActivity>()
        var m = GlanceModifier.fillMaxSize()
        if (p.bg != null) m = m.background(p.bg).cornerRadius(if (tiny) 18.dp else 24.dp)
        m = m.clickable(open).padding(if (tiny) 8.dp else 14.dp)
        when {
            data == null -> Box(m, contentAlignment = Alignment.Center) { Text("…", style = TextStyle(color = p.fg, fontSize = 18.sp)) }
            tiny -> Box(m, contentAlignment = Alignment.Center) { Tiny(data, size, p) }
            else -> Full(data, size, p, m)
        }
    }

    @Composable
    private fun Tiny(d: WidgetData, size: DpSize, p: Palette) {
        val wide = size.width >= 100.dp
        Column(horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally) {
            if (size.height >= 56.dp) Line(d.label, p.muted, 10.sp, align = if (wide) TextAlign.Start else TextAlign.Center)
            Line(if (wide) d.headline else d.short, p.fg, if (wide) 18.sp else 15.sp, bold = true, align = if (wide) TextAlign.Start else TextAlign.Center)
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
            if (!short) {
                val used = (if (big) 140 else 110) + (if (d.progress != null) 10 else 0)
                val lines = ((size.height.value - used) / rowH).toInt().coerceAtMost(MAX_BLOCKS * LINES_PER_BLOCK)
                val gap = if (big) 14.dp else 10.dp
                if (d.empty != null && d.rows.isEmpty()) {
                    Line(d.empty, p.muted, 12.sp, modifier = GlanceModifier.padding(top = gap))
                } else if (lines > 0 && size.width >= 140.dp) {
                    val showSub = size.width / cols >= 200.dp
                    d.rows.take(lines * cols).chunked(cols).chunked(LINES_PER_BLOCK).forEachIndexed { i, block ->
                        Column(GlanceModifier.fillMaxWidth().padding(top = if (i == 0) gap else 0.dp)) {
                            block.forEach { line ->
                                if (cols == 1) SingleLine(line[0], p, showSub, big) else DoubleLine(line, p, showSub, big)
                            }
                        }
                    }
                }
            }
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

    @Composable
    private fun Line(
        text: String, color: ColorProvider, size: TextUnit, bold: Boolean = false,
        align: TextAlign = TextAlign.Start, modifier: GlanceModifier = GlanceModifier,
    ) {
        Text(
            ua.monosync.i18n.tr(text),
            modifier = modifier,
            maxLines = 1,
            style = TextStyle(color = color, fontSize = size, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium, textAlign = align),
        )
    }

    companion object {
        val KEY_MODE = stringPreferencesKey("mode")
        val KEY_ACCOUNT = stringPreferencesKey("account")
        val KEY_STYLE = stringPreferencesKey("style")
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

class BalanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BalanceWidget()
}
