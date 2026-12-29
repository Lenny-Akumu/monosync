package ua.monosync.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import ua.monosync.common.STILL
import ua.monosync.common.Skins
import ua.monosync.common.flowArt
import kotlin.math.sqrt

/**
 * Widgets take pictures only as bitmaps. Each colour is its own white mask that the launcher tints,
 * so a switch of the theme recolours the widget without a redraw. Sizes are in dp.
 */
internal object WidgetDraw {
    // All sizes of a widget together must stay under the system's limit for its pictures.
    private const val MAX_PIXELS = 260_000f

    private inline fun bitmap(context: Context, w: Float, h: Float, draw: (Canvas) -> Unit): Bitmap {
        val k = minOf(context.resources.displayMetrics.density, sqrt(MAX_PIXELS / (w * h)))
        val b = Bitmap.createBitmap((w * k).toInt().coerceAtLeast(1), (h * k).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        draw(Canvas(b).apply { scale(k, k) })
        return b
    }

    fun mask(context: Context, w: Float, h: Float, alpha: Float = 1f, draw: Canvas.(Paint) -> Unit) = bitmap(context, w, h) {
        // A tint keeps only the mask's own transparency.
        if (alpha < 1f) it.saveLayerAlpha(0f, 0f, w, h, (alpha * 255).toInt())
        it.draw(Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1 })
        if (alpha < 1f) it.restore()
    }

    fun Canvas.arc(p: Paint, size: Float, stroke: Float, part: Float) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = stroke
        p.strokeCap = Paint.Cap.ROUND
        val i = stroke / 2
        if (part >= 1f) drawOval(RectF(i, i, size - i, size - i), p)
        else if (part > 0f) drawArc(RectF(i, i, size - i, size - i), -90f, 360f * part, false, p)
    }

    fun Canvas.bars(p: Paint, w: Float, h: Float, values: List<Long>) {
        val max = values.max().coerceAtLeast(1)
        val cell = w / values.size
        val bar = minOf(cell * 0.62f, 34f)
        values.forEachIndexed { i, v ->
            p.alpha = if (i == values.lastIndex) 255 else 120
            val top = h - (h * v / max).coerceAtLeast(4f)
            val x = cell * i + (cell - bar) / 2
            drawRoundRect(x, top, x + bar, h, minOf(8f, bar / 3), minOf(8f, bar / 3), p)
        }
    }

    fun Canvas.heat(p: Paint, cell: Float, gap: Float, a: WidgetArt.Heat) {
        for (d in 1..a.days) {
            val n = a.offset + d - 1
            val x = (n % 7) * (cell + gap)
            val y = (n / 7) * (cell + gap)
            p.style = Paint.Style.FILL
            p.alpha = when { d > a.today -> 22; else -> listOf(44, 95, 145, 200, 255)[a.levels[d] ?: 0] }
            drawRoundRect(x, y, x + cell, y + cell, cell * 0.28f, cell * 0.28f, p)
        }
    }

    fun Canvas.today(p: Paint, cell: Float, gap: Float, a: WidgetArt.Heat) {
        val n = a.offset + a.today - 1
        val x = (n % 7) * (cell + gap)
        val y = (n / 7) * (cell + gap)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.6f
        drawRoundRect(x + 0.8f, y + 0.8f, x + cell - 0.8f, y + cell - 0.8f, cell * 0.26f, cell * 0.26f, p)
    }

    fun Canvas.line(p: Paint, w: Float, h: Float, values: List<Long>, days: Int, max: Long, fill: Boolean) {
        val pad = 4f
        val path = Path()
        fun x(i: Int) = pad + (w - 2 * pad) * i / (days - 1).coerceAtLeast(1)
        fun y(v: Long) = h - pad - (h - 2 * pad) * v / max.coerceAtLeast(1)
        values.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(0), y(v)) else path.lineTo(x(i), y(v)) }
        p.style = Paint.Style.STROKE
        p.strokeWidth = if (fill) 3f else 2f
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        drawPath(path, p)
        if (!fill) return
        p.style = Paint.Style.FILL
        drawCircle(x(values.lastIndex), y(values.last()), 4f, p)
        path.lineTo(x(values.lastIndex), h)
        path.lineTo(x(0), h)
        path.close()
        p.alpha = 48
        drawPath(path, p)
    }

    private fun glass(w: Float, h: Float) = RectF(w * 0.08f, h * 0.17f, w * 0.92f, h * 0.98f)

    fun Canvas.jarGlass(p: Paint, w: Float, h: Float) {
        val r = w * 0.2f
        p.alpha = 90
        drawRoundRect(glass(w, h), r, r, p)
    }

    fun Canvas.jarLid(p: Paint, w: Float, h: Float) = drawRoundRect(w * 0.2f, h * 0.02f, w * 0.8f, h * 0.13f, h * 0.035f, h * 0.035f, p)

    fun Canvas.jarFill(p: Paint, w: Float, h: Float, part: Float) {
        if (part <= 0f) return
        val g = glass(w, h).apply { inset(w * 0.05f, w * 0.05f) }
        val r = w * 0.15f
        clipPath(Path().apply { addRoundRect(g, r, r, Path.Direction.CW) })
        val top = g.bottom - g.height() * part.coerceIn(0.04f, 1f)
        val wave = if (part >= 1f) 0f else h * 0.02f
        val path = Path().apply {
            moveTo(g.left, top)
            cubicTo(g.left + g.width() * 0.3f, top - 2 * wave, g.left + g.width() * 0.7f, top + 2 * wave, g.right, top)
            lineTo(g.right, g.bottom)
            lineTo(g.left, g.bottom)
            close()
        }
        drawPath(path, p)
    }

    /** The card's own look in its real colours, with round corners. */
    fun skin(context: Context, w: Float, h: Float, skin: String): Bitmap = bitmap(context, w, h) { c ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val all = RectF(0f, 0f, w, h)
        c.drawRoundRect(all, 24f, 24f, p)
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        c.saveLayer(all, p)
        p.xfermode = null
        val preset = Skins.preset(skin)
        val flow = Skins.flow(skin)
        val note = Skins.note(skin)?.let { n -> runCatching { n.bytes().let { BitmapFactory.decodeByteArray(it, 0, it.size) } }.getOrNull() }
        if (preset != null) {
            p.shader = LinearGradient(0f, 0f, w, h, preset.colors.map { it.toArgb() }.toIntArray(), null, Shader.TileMode.CLAMP)
            c.drawRect(all, p)
        } else if (flow != null) {
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(c), Size(w, h)) { flowArt(flow, STILL) }
        } else if (note != null) {
            c.cover(note, w, h, p)
        } else {
            val photo = photo(skin)
            if (photo == null) c.drawColor(0xFF2B2B2B.toInt()) else c.cover(photo, w, h, p)
            p.shader = LinearGradient(0f, 0f, 0f, h, 0x2E000000, 0x94000000.toInt(), Shader.TileMode.CLAMP)
            c.drawRect(all, p)
        }
        c.restore()
    }

    private fun Canvas.cover(b: Bitmap, w: Float, h: Float, p: Paint) {
        val k = maxOf(w / b.width, h / b.height)
        val pw = b.width * k
        val ph = b.height * k
        drawBitmap(b, null, RectF((w - pw) / 2, (h - ph) / 2, (w + pw) / 2, (h + ph) / 2), p)
    }

    private fun photo(path: String): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        o.inSampleSize = 1
        while (minOf(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= 500) o.inSampleSize *= 2
        o.inJustDecodeBounds = false
        BitmapFactory.decodeFile(path, o)
    }.getOrNull()
}
