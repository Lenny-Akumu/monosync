package ua.monosync.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import ua.monosync.core.Money
import ua.monosync.core.Plural
import ua.monosync.core.ai.AiException
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

fun pickFile(title: String, vararg types: String): File? {
    val d = FileDialog(null as Frame?, tr(title), FileDialog.LOAD)
    d.setFilenameFilter { _, n -> types.any { n.endsWith(".$it", true) } }
    if (System.getProperty("os.name").lowercase().contains("win")) d.file = types.joinToString(";") { "*.$it" }
    d.isVisible = true
    return d.files.firstOrNull()
}

/** Upright JPEG, small enough to send and still readable. */
fun photoJpeg(bytes: ByteArray): ByteArray {
    val img = runCatching { Image.makeFromEncoded(bytes) }.getOrNull() ?: throw AiException("Не вдалося відкрити фото")
    val k = (2000f / maxOf(img.width, img.height)).coerceAtMost(1f)
    val w = (img.width * k).roundToInt().coerceAtLeast(1); val h = (img.height * k).roundToInt().coerceAtLeast(1)
    val s = Surface.makeRasterN32Premul(w, h)
    s.canvas.clear(0xFFFFFFFF.toInt())
    s.canvas.drawImageRect(img, Rect.makeWH(img.width.toFloat(), img.height.toFloat()), Rect.makeWH(w.toFloat(), h.toFloat()), FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true)
    return s.makeImageSnapshot().encodeToData(EncodedImageFormat.JPEG, 88)!!.bytes
}

private object Torn : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val r = 26.dp.toPx(); val d = 9.dp.toPx()
        val n = (size.width / (d * 2)).roundToInt().coerceAtLeast(1); val step = size.width / n
        Outline.Generic(Path().apply {
            moveTo(0f, r); quadraticTo(0f, 0f, r, 0f); lineTo(size.width - r, 0f); quadraticTo(size.width, 0f, size.width, r)
            lineTo(size.width, size.height - d)
            for (i in 0 until n) { lineTo(size.width - step * (i + 0.5f), size.height); lineTo(size.width - step * (i + 1), size.height - d) }
            close()
        })
    }
}

@Composable
private fun Dashes() = Canvas(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(2.dp)) {
    drawLine(Color(0xFFD5D8D5), Offset(0f, 1f), Offset(size.width, 1f), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
}

/** The receipt of [t] on white paper, in every theme. */
@Composable
fun ReceiptPaper(state: AppState, t: Tx, modifier: Modifier, onClose: () -> Unit) {
    val r = state.bill(t) ?: return
    val cur = state.cur(t)
    val p = LocalPal.current.copy(panel = Color.White, panel2 = Color(0xFFEEF0EE), ink = Color(0xFF111111), sub = Color(0xFF6B6B6B), line = Color(0xFFD5D8D5), link = Color(0xFF00702A), bad = Color(0xFFBA1A1A), dark = false)
    var editing by remember(t.id) { mutableStateOf<Int?>(null) }
    var sure by remember(t.id) { mutableStateOf(false) }
    CompositionLocalProvider(LocalPal provides p) {
        Column(modifier.shadow(6.dp, Torn).clip(Torn).background(Color.White).padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Column(Modifier.weight(1f)) {
                    T(r.store ?: t.description, size = 17.sp, weight = FontWeight.Bold)
                    T(tr(dayTitle(state.day(t))) + ", " + hm(t.time) + " · " + tr(Plural.uk(r.items.size, "позиція", "позиції", "позицій")), color = p.sub, size = 12.sp)
                }
                if (sure) Btn("Прибрати чек?", { state.setReceipt(t.id, null) })
                else Box(Modifier.size(32.dp).clip(CircleShape).tap("Прибрати чек") { sure = true }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Delete, tr("Прибрати чек"), tint = p.sub, modifier = Modifier.size(18.dp)) }
                Box(Modifier.size(32.dp).clip(CircleShape).tap("Закрити", onClick = onClose), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, tr("Закрити"), tint = p.sub, modifier = Modifier.size(18.dp)) }
            }
            Dashes()
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                r.items.forEachIndexed { i, item ->
                    val c = item.category ?: state.category(t)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).tap("Категорія: ${tr(c)}") { editing = if (editing == i) null else i }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(categoryTint(c)))
                        T(item.name, size = 13.sp, maxLines = 2, modifier = Modifier.weight(1f))
                        T(Money.format(item.amount, r.currency ?: cur), size = 13.sp, weight = FontWeight.SemiBold)
                    }
                    if (editing == i) FlowRowCompat(Modifier.padding(vertical = 6.dp)) {
                        state.categories.forEach { x ->
                            Chip(x, c == x) { state.setReceipt(t.id, r.copy(items = r.items.mapIndexed { n, y -> if (n == i) y.copy(category = x) else y })); editing = null }
                        }
                    }
                }
            }
            Dashes()
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("Разом", size = 18.sp, weight = FontWeight.Bold, modifier = Modifier.weight(1f)); T(Money.format(r.total, r.currency ?: cur), size = 18.sp, weight = FontWeight.Bold)
            }
            if ((r.currency ?: cur) == cur && abs(r.total + t.amount) > -t.amount / 100)
                T("Сума чека ${Money.format(r.total, cur)} не збігається з операцією", color = p.bad, size = 12.sp, maxLines = 2)
        }
    }
}
