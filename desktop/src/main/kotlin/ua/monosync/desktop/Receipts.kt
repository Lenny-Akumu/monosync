package ua.monosync.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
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

@Composable
fun ReceiptPanel(state: AppState, t: Tx) {
    val p = LocalPal.current
    val r = state.bill(t)
    val cur = state.cur(t)
    var editing by remember(t.id) { mutableStateOf<Int?>(null) }
    Panel(Modifier.fillMaxWidth().padding(top = 18.dp), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(if (r == null) "Чек" else "Чек · " + Plural.uk(r.items.size, "позиція", "позиції", "позицій"), weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            when {
                state.reading == t.id -> T("Читаю чек…", color = p.sub)
                r != null -> Btn("Прибрати", { state.setReceipt(t.id, null) })
                else -> Btn("Вибрати фото", { pickFile("Чек", "jpg", "jpeg", "png", "webp")?.let { state.readReceipt(t.id, it) } }, icon = Icons.Rounded.AddPhotoAlternate)
            }
        }
        if (r == null) T("ШІ прочитає позиції й розкладе суму по категоріях. Фото надсилається у вибраний сервіс ШІ й не зберігається в застосунку.", color = p.sub, size = 12.sp, maxLines = 3, modifier = Modifier.padding(top = 6.dp))
        state.receiptError?.takeIf { it.first == t.id }?.let { T(it.second, color = p.bad, size = 13.sp, maxLines = 4, modifier = Modifier.padding(top = 8.dp)) }
        r?.items?.forEachIndexed { i, item ->
            Row(Modifier.fillMaxWidth().clickable { editing = if (editing == i) null else i }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T(item.name, size = 13.sp, maxLines = 2)
                    T(item.category ?: state.category(t), color = p.accent, size = 12.sp)
                }
                T(Money.format(item.amount, r.currency ?: cur), size = 13.sp, weight = FontWeight.Medium)
            }
            if (editing == i) FlowRowCompat(Modifier.padding(vertical = 6.dp)) {
                state.categories.forEach { c ->
                    Chip(c, (item.category ?: state.category(t)) == c) {
                        state.setReceipt(t.id, r.copy(items = r.items.mapIndexed { n, x -> if (n == i) x.copy(category = c) else x })); editing = null
                    }
                }
            }
        }
        if (r != null && (r.currency ?: cur) == cur && abs(r.total + t.amount) > -t.amount / 100)
            T("Сума чека ${Money.format(r.total, cur)} не збігається з операцією", color = p.bad, size = 12.sp, maxLines = 2)
    }
}
