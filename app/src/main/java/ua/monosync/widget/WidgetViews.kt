package ua.monosync.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import ua.monosync.R
import ua.monosync.app
import ua.monosync.common.Skins
import ua.monosync.i18n.tr
import ua.monosync.sync.SyncScheduler
import ua.monosync.ui.MainActivity
import ua.monosync.widget.WidgetDraw.arc
import ua.monosync.widget.WidgetDraw.bars
import ua.monosync.widget.WidgetDraw.heat
import ua.monosync.widget.WidgetDraw.jarFill
import ua.monosync.widget.WidgetDraw.jarGlass
import ua.monosync.widget.WidgetDraw.jarLid
import ua.monosync.widget.WidgetDraw.line
import ua.monosync.widget.WidgetDraw.today

private val OPEN = ActionParameters.Key<String>("open")
internal fun openApp(what: String): Action = actionStartActivity<MainActivity>(actionParametersOf(OPEN to what))

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val secrets = context.app.repo.secrets
        if (secrets.monoToken.value != null) SyncScheduler.monoNow(context)
        if (secrets.ebSession.value != null) SyncScheduler.ebNow(context)
        BalanceWidget.refresh(context)
        android.os.Handler(context.mainLooper).post { Toast.makeText(context, tr("Оновлюю…"), Toast.LENGTH_SHORT).show() }
    }
}

@Composable
internal fun Line(
    text: String, color: ColorProvider, size: TextUnit, bold: Boolean = false,
    align: TextAlign = TextAlign.Start, modifier: GlanceModifier = GlanceModifier, lines: Int = 1,
) = Text(
    tr(text),
    modifier = modifier,
    maxLines = lines,
    style = TextStyle(color = color, fontSize = size, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium, textAlign = align),
)

@Composable
private fun Layer(w: Dp, h: Dp, color: ColorProvider, alpha: Float = 1f, draw: Canvas.(Paint) -> Unit) = Image(
    ImageProvider(WidgetDraw.mask(LocalContext.current, w.value, h.value, alpha, draw)), null,
    GlanceModifier.size(w, h), ContentScale.FillBounds, ColorFilter.tint(color),
)

/** Label, big number, caption. */
@Composable
private fun Head(d: WidgetData, p: Palette, modifier: GlanceModifier = GlanceModifier, big: Boolean = false, caption: Boolean = true) = Column(modifier) {
    Line(d.label, p.muted, if (big) 14.sp else 12.sp)
    Line(d.headline, p.fg, if (big) 32.sp else 22.sp, bold = true)
    if (caption) d.caption?.let { Line(it, p.muted, if (big) 14.sp else 12.sp, lines = 2) }
}

/** Fills [size], the place inside the widget's padding. */
@Composable
internal fun ArtView(d: WidgetData, art: WidgetArt, size: DpSize, p: Palette) {
    val w = size.width
    val h = size.height
    val wide = w > h * 1.5f
    val big = h >= 220.dp && w >= 220.dp
    when (art) {
        is WidgetArt.Ring -> if (wide) Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Ring(h, art.used, p) { Line("${(art.used * 100).toInt().coerceAtLeast(0)}%", p.fg, if (h < 70.dp) 11.sp else 18.sp, bold = true) }
            Head(d, p, GlanceModifier.defaultWeight().padding(start = 14.dp), big, caption = h >= 60.dp)
        } else Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val s = minOf(w, h)
            Ring(s, art.used, p) {
                Column(GlanceModifier.width(s * 0.74f), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (s >= 90.dp) Line(d.label, p.muted, if (big) 14.sp else 11.sp, align = TextAlign.Center)
                    Line(d.headline, p.fg, if (big) 34.sp else if (s >= 90.dp) 20.sp else 14.sp, bold = true, align = TextAlign.Center)
                    if (s >= 110.dp) Line(d.caption.orEmpty(), p.muted, if (big) 14.sp else 10.sp, align = TextAlign.Center)
                }
            }
        }

        is WidgetArt.Bars -> Column(GlanceModifier.fillMaxSize()) {
            val names = h >= 90.dp
            val left = h - 46.dp - (if (big) 14.dp else 0.dp) - (if (names) 22.dp else 6.dp)
            if (w >= 220.dp) Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Head(d, p, GlanceModifier.defaultWeight(), big, caption = false)
                Line(d.caption.orEmpty(), p.muted, 12.sp)
            } else Head(d, p, big = big, caption = false)
            if (left >= 14.dp) {
                Spacer(GlanceModifier.height(6.dp))
                Layer(w, left, p.accent) { bars(it, w.value, left.value, art.values) }
                if (names) Row(GlanceModifier.fillMaxWidth()) {
                    art.names.forEachIndexed { i, n ->
                        Line(n, if (i == art.names.lastIndex) p.fg else p.muted, 10.sp, bold = i == art.names.lastIndex, align = TextAlign.Center, modifier = GlanceModifier.defaultWeight())
                    }
                }
            }
        }

        is WidgetArt.Heat -> {
            val rows = (art.offset + art.days + 6) / 7
            val gap = 3.dp
            fun cell(bw: Dp, bh: Dp) = minOf((bw - gap * 6) / 7, (bh - gap * (rows - 1)) / rows, 46.dp)
            if (wide) Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Head(d, p, GlanceModifier.defaultWeight().padding(end = 12.dp), big, caption = h >= 80.dp)
                HeatGrid(art, cell(w * 0.55f, h), gap, rows, p)
            } else Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                val top = if (h >= 200.dp) 64.dp else 24.dp
                if (h >= 200.dp) Head(d, p, GlanceModifier.fillMaxWidth(), big)
                else Row(GlanceModifier.fillMaxWidth().height(18.dp)) {
                    Line(d.label, p.muted, 11.sp, modifier = GlanceModifier.defaultWeight())
                    Line(d.headline, p.fg, 12.sp, bold = true)
                }
                Spacer(GlanceModifier.height(6.dp))
                HeatGrid(art, cell(w, h - top - (if (big) 34.dp else 0.dp)), gap, rows, p)
            }
        }

        is WidgetArt.Card -> {
            val card = DpSize(w, minOf(h, w / 1.586f))
            CardView(d, art, card, p, GlanceModifier.size(card.width, card.height))
        }

        is WidgetArt.Jar -> if (wide || h < 90.dp) Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            JarPicture(minOf(h * 0.8f, w * 0.4f), minOf(h, w * 0.5f), art.fill, p)
            Head(d, p, GlanceModifier.defaultWeight().padding(start = 14.dp), big, caption = h >= 60.dp)
        } else Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            val jar = h - (if (big) 88.dp else 56.dp)
            JarPicture(minOf(jar * 0.8f, w), jar, art.fill, p)
            Spacer(GlanceModifier.height(4.dp))
            Line(d.label, p.muted, if (big) 14.sp else 11.sp, align = TextAlign.Center)
            Line(d.headline, p.fg, if (big) 28.sp else 17.sp, bold = true, align = TextAlign.Center)
            d.caption?.let { Line(it, p.muted, if (big) 14.sp else 10.sp, align = TextAlign.Center) }
        }

        is WidgetArt.Rates -> Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            val fs = if (big) 24.sp else if (w >= 200.dp) 18.sp else 13.sp
            val price = w * (if (w >= 200.dp) 0.33f else 0.36f)
            if (h >= 60.dp) Row(GlanceModifier.fillMaxWidth()) {
                Line(if (w >= 200.dp) d.label else "Курс", p.muted, 11.sp, modifier = GlanceModifier.defaultWeight())
                Line("Купівля", p.muted, 10.sp, align = TextAlign.End, modifier = GlanceModifier.width(price))
                Line("Продаж", p.muted, 10.sp, align = TextAlign.End, modifier = GlanceModifier.width(price))
            }
            art.rows.take(((h.value - 16) / (if (big) 48 else 34)).toInt().coerceIn(1, 6)).forEach { (cur, buy, sell) ->
                Row(GlanceModifier.fillMaxWidth().padding(top = if (big) 14.dp else 8.dp)) {
                    Line(cur, p.accent, fs, bold = true, modifier = GlanceModifier.defaultWeight())
                    Line(buy, p.fg, fs, bold = true, align = TextAlign.End, modifier = GlanceModifier.width(price))
                    Line(sell, p.fg, fs, bold = true, align = TextAlign.End, modifier = GlanceModifier.width(price))
                }
            }
        }

        is WidgetArt.Lines -> Column(GlanceModifier.fillMaxSize()) {
            val chart = h - (if (big) 84.dp else if (w < 220.dp) 84.dp else 68.dp)
            Head(d, p, big = big)
            if (chart >= 20.dp) {
                Spacer(GlanceModifier.height(6.dp))
                val max = maxOf(art.now.last(), art.before.last())
                val days = maxOf(art.now.size, art.before.size)
                Box(GlanceModifier.size(w, chart)) {
                    Layer(w, chart, p.muted) { it.alpha = 130; line(it, w.value, chart.value, art.before, days, max, fill = false) }
                    Layer(w, chart, p.accent) { line(it, w.value, chart.value, art.now, days, max, fill = true) }
                }
            }
        }

        WidgetArt.Actions -> if (w >= 90.dp || h >= 90.dp) Actions(size, p) else ActionButton(R.drawable.ic_widget_add, "Додати", minOf(w, h), true, p)

        is WidgetArt.Tip -> Column(GlanceModifier.fillMaxSize()) {
            val ask = h >= 90.dp
            Line(d.label, p.accent, if (big) 14.sp else 12.sp, bold = true)
            val room = h.value - 18 - if (ask) 44 else 0
            Line(
                d.headline, p.fg, if (big) 18.sp else 14.sp, lines = (room / if (big) 24 else 19).toInt().coerceIn(1, 12),
                modifier = GlanceModifier.defaultWeight().padding(top = 4.dp),
            )
            if (ask) Box(GlanceModifier.size(w, 36.dp).clickable(openApp(if (art.ready) "chat" else "ai")), contentAlignment = Alignment.CenterStart) {
                Layer(w, 36.dp, p.track, p.trackAlpha) { drawRoundRect(0f, 0f, w.value, 36f, 18f, 18f, it) }
                Line(if (art.ready) "Запитати про гроші…" else "Підключити ШІ", p.fg, 13.sp, modifier = GlanceModifier.padding(start = 14.dp))
            }
        }

        is WidgetArt.Rings -> {
            val rows = if (h >= 190.dp) 2 else 1
            val cols = (w.value / 64).toInt().coerceIn(1, 5)
            val head = h >= 100.dp
            val items = art.items.take(cols * rows)
            val space = (h - (if (head) 22.dp else 0.dp)) / rows
            val ring = minOf(space - 24.dp, w / cols - 12.dp, 110.dp).coerceAtLeast(16.dp)
            Column(GlanceModifier.fillMaxSize()) {
                if (head) Row(GlanceModifier.fillMaxWidth().height(22.dp)) {
                    Line(d.label, p.muted, 12.sp, modifier = GlanceModifier.defaultWeight())
                    if (w >= 200.dp) Line(d.caption.orEmpty(), p.muted, 12.sp)
                }
                items.chunked(cols).forEach { line ->
                    Row(GlanceModifier.fillMaxWidth().height(space), verticalAlignment = Alignment.CenterVertically) {
                        line.forEach { (name, used, text) ->
                            Column(GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                                Ring(ring, used, p, 0.11f) { Line(text, if (used > 1f) p.warn else p.fg, if (ring >= 80.dp) 17.sp else 12.sp, bold = true) }
                                Line(name, p.muted, 10.sp, align = TextAlign.Center, modifier = GlanceModifier.padding(top = 3.dp))
                            }
                        }
                        repeat(if (rows > 1) cols - line.size else 0) { Spacer(GlanceModifier.defaultWeight()) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Ring(s: Dp, used: Float, p: Palette, thick: Float = 0.085f, center: @Composable () -> Unit) = Box(GlanceModifier.size(s), contentAlignment = Alignment.Center) {
    val stroke = s.value * thick
    Layer(s, s, p.track, p.trackAlpha) { arc(it, s.value, stroke, 1f) }
    if (used > 0f) Layer(s, s, if (used > 1f) p.warn else p.accent) { arc(it, s.value, stroke, used) }
    center()
}

@Composable
private fun HeatGrid(a: WidgetArt.Heat, cell: Dp, gap: Dp, rows: Int, p: Palette) {
    val w = cell * 7 + gap * 6
    val h = cell * rows + gap * (rows - 1)
    Box(GlanceModifier.size(w, h)) {
        Layer(w, h, p.accent) { heat(it, cell.value, gap.value, a) }
        Layer(w, h, p.fg) { today(it, cell.value, gap.value, a) }
    }
}

@Composable
private fun JarPicture(w: Dp, h: Dp, fill: Float, p: Palette) = Box(GlanceModifier.size(w, h)) {
    Layer(w, h, p.muted) { jarGlass(it, w.value, h.value) }
    Layer(w, h, p.accent) { jarLid(it, w.value, h.value); jarFill(it, w.value, h.value, fill) }
}

@Composable
private fun ActionButton(@DrawableRes icon: Int, title: String, s: Dp, main: Boolean, p: Palette) = Box(GlanceModifier.size(s), contentAlignment = Alignment.Center) {
    Layer(s, s, if (main) p.accent else p.track, if (main) 1f else p.trackAlpha) { drawCircle(s.value / 2, s.value / 2, s.value / 2, it) }
    Image(ImageProvider(icon), tr(title), GlanceModifier.size(s * 0.48f), colorFilter = ColorFilter.tint(if (main) p.onAccent else p.fg))
}

/** Pictures that still say something on one or two cells. */
internal fun hasTiny(art: WidgetArt, size: DpSize) = when (art) {
    is WidgetArt.Ring, is WidgetArt.Rings, is WidgetArt.Jar -> size.width >= 34.dp && size.height >= 34.dp
    is WidgetArt.Heat, is WidgetArt.Bars -> size.width >= 34.dp && size.height >= 30.dp
    else -> false
}

@Composable
internal fun TinyArt(d: WidgetData, art: WidgetArt, size: DpSize, p: Palette) {
    val s = minOf(size.width, size.height)
    val wide = size.width >= size.height * 2f
    val tall = size.height >= size.width * 1.6f
    val percent = "${((d.progress ?: 0f) * 100).toInt()}%"
    val picture: @Composable () -> Unit = {
        when (art) {
            is WidgetArt.Ring, is WidgetArt.Rings -> Ring(s, d.progress ?: 0f, p, 0.11f) {
                Line(if (wide || tall || art is WidgetArt.Rings) percent else d.headline, p.fg, if (s >= 56.dp) 12.sp else 10.sp, bold = true, align = TextAlign.Center)
            }
            is WidgetArt.Jar -> JarPicture(s * 0.78f, s, art.fill, p)
            is WidgetArt.Heat -> {
                val rows = (art.offset + art.days + 6) / 7
                HeatGrid(art, minOf((s - 12.dp) / 7, (s - 2.dp * (rows - 1)) / rows), 2.dp, rows, p)
            }
            is WidgetArt.Bars -> Layer(s, s, p.accent) { bars(it, s.value, s.value, art.values) }
            else -> Unit
        }
    }
    when {
        wide -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            picture()
            Column(GlanceModifier.defaultWeight().padding(start = 10.dp)) {
                if (size.height >= 38.dp) Line(d.label, p.muted, 10.sp)
                Line(d.headline, p.fg, 17.sp, bold = true)
            }
        }
        tall -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            picture()
            Line(d.headline, p.fg, 13.sp, bold = true, align = TextAlign.Center, modifier = GlanceModifier.padding(top = 6.dp))
            d.caption?.let { Line(it, p.muted, 10.sp, align = TextAlign.Center, lines = 3) }
        }
        else -> picture()
    }
}

private class Quick(@DrawableRes val icon: Int, val title: String, val action: Action)

@Composable
private fun Actions(size: DpSize, p: Palette) {
    val all = listOf(
        Quick(R.drawable.ic_widget_add, "Додати", openApp("add")),
        Quick(R.drawable.ic_widget_receipt, "Чек", openApp("receipt")),
        Quick(R.drawable.ic_widget_ai, "ШІ", openApp("chat")),
        Quick(R.drawable.ic_widget_sync, "Оновити", actionRunCallback<RefreshAction>()),
    )
    val cols = if (size.width >= size.height * 1.6f) 4 else if (size.height >= size.width * 1.6f) 1 else 2
    val rows = 4 / cols
    val cw = size.width / cols
    val ch = size.height / rows
    val names = ch >= 62.dp && cw >= 56.dp
    val button = minOf(cw - 8.dp, ch - (if (names) 20.dp else 4.dp), 72.dp)
    Column(GlanceModifier.fillMaxSize()) {
        all.chunked(cols).forEachIndexed { r, line ->
            Row(GlanceModifier.fillMaxWidth().height(ch), verticalAlignment = Alignment.CenterVertically) {
                line.forEachIndexed { c, q ->
                    val main = r == 0 && c == 0
                    Column(GlanceModifier.defaultWeight().clickable(q.action), horizontalAlignment = Alignment.CenterHorizontally) {
                        ActionButton(q.icon, q.title, button, main, p)
                        if (names) Line(q.title, p.fg, 11.sp, align = TextAlign.Center, modifier = GlanceModifier.padding(top = 3.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun CardView(d: WidgetData, a: WidgetArt.Card, size: DpSize, p: Palette, modifier: GlanceModifier) {
    val w = size.width
    val h = size.height
    val ink = Skins.ink(a.skin)?.let { ColorProvider(it) } ?: p.onAccent
    val soft = Skins.ink(a.skin)?.let { ColorProvider(it.copy(alpha = 0.8f)) } ?: p.onAccent
    Box(modifier) {
        if (a.skin == null) Layer(w, h, p.accent) { drawRoundRect(0f, 0f, w.value, h.value, 24f, 24f, it) }
        else Image(ImageProvider(WidgetDraw.skin(LocalContext.current, w.value, h.value, a.skin)), null, GlanceModifier.size(w, h), ContentScale.FillBounds)
        Column(GlanceModifier.fillMaxSize().padding(if (w < 100.dp) 8.dp else if (h < 90.dp) 10.dp else 16.dp)) {
            if (h >= 64.dp) Row(GlanceModifier.fillMaxWidth()) {
                Line(d.label, ink, 13.sp, bold = true, modifier = GlanceModifier.defaultWeight())
                if (a.digits.isNotEmpty() && w >= 130.dp) Line("•• ${a.digits}", soft, 12.sp)
            }
            Spacer(GlanceModifier.defaultWeight())
            Line(if (w >= 200.dp) d.headline else d.short, ink, if (w >= 200.dp && h >= 120.dp) 28.sp else if (w >= 120.dp) 20.sp else if (d.short.length > 6) 11.sp else 15.sp, bold = true)
            if (h >= 90.dp) d.caption?.let { Line(it, soft, 12.sp, lines = if (w >= 200.dp || h < 125.dp) 1 else 2) }
        }
    }
}
