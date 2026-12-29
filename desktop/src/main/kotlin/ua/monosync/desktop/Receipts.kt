package ua.monosync.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.use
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
import ua.monosync.core.Receipt
import ua.monosync.core.ReceiptParts
import ua.monosync.core.sync.Photos
import ua.monosync.core.fileName
import ua.monosync.core.ai.AiException
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

fun pickFile(title: String, vararg types: String): File? = choose(title, false, types).firstOrNull()

/** One photo or the parts of a long receipt, in the order of their names. */
fun pickReceipt(): List<File>? = choose("Фото чека, можна кілька", true, arrayOf("jpg", "jpeg", "png", "webp")).sortedWith(compareBy({ it.name.length }, { it.name })).take(ReceiptParts.MAX).ifEmpty { null }

private fun choose(title: String, several: Boolean, types: Array<out String>): List<File> {
    val d = FileDialog(null as Frame?, tr(title), FileDialog.LOAD)
    d.isMultipleMode = several
    d.setFilenameFilter { _, n -> types.any { n.endsWith(".$it", true) } }
    if (System.getProperty("os.name").lowercase().contains("win")) d.file = types.joinToString(";") { "*.$it" }
    d.isVisible = true
    return d.files.toList()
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
                if (!sure) Box(Modifier.size(32.dp).clip(CircleShape).tap("Завантажити чек") { state.saveReceipt(t, r) }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Download, tr("Завантажити чек"), tint = p.sub, modifier = Modifier.size(18.dp)) }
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
            val photo = remember(t.photo, state.db) { Photos.ids(t.photo).firstNotNullOfOrNull { Pictures.box.path(it) }?.let(Pictures::still) }
            if (photo != null) Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Photo(photo, Modifier.size(44.dp, 56.dp).clip(RoundedCornerShape(10.dp)).tap("Відкрити фото") { state.photoOpen = t.photo }, crop = true)
                T(tr("Фото чека") + (Photos.ids(t.photo).size.takeIf { it > 1 }?.let { " · $it" } ?: ""), weight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Box(Modifier.size(32.dp).clip(CircleShape).tap("Видалити фото") { state.setPhoto(t.id, null) }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, tr("Видалити фото"), tint = p.sub, modifier = Modifier.size(18.dp)) }
            } else if (t.photo == null) Row(Modifier.padding(bottom = 10.dp)) {
                if (state.shot?.first == t.id) Btn("Зберегти фото", { state.keepShot(t.id)?.let { state.setPhoto(t.id, it) } }, icon = Icons.Rounded.AddPhotoAlternate)
                else Btn("Додати фото", { pickReceipt()?.let { state.addPhoto(t.id, it) } }, icon = Icons.Rounded.AddPhotoAlternate)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("Разом", size = 18.sp, weight = FontWeight.Bold, modifier = Modifier.weight(1f)); T(Money.format(r.total, r.currency ?: cur), size = 18.sp, weight = FontWeight.Bold)
            }
            if (r.uneven) T("Рядки дають ${Money.format(r.items.sumOf { it.amount }, r.currency ?: cur)}. Перевір, чи весь чек потрапив на фото", color = p.bad, size = 12.sp, maxLines = 2)
            if ((r.currency ?: cur) == cur && abs(r.total + t.amount) > -t.amount / 100)
                T("Сума чека ${Money.format(r.total, cur)} не збігається з операцією", color = p.bad, size = 12.sp, maxLines = 2)
        }
    }
}

@Composable
private fun Photo(img: Image, modifier: Modifier, crop: Boolean) = Canvas(modifier) {
    val k = if (crop) maxOf(size.width / img.width, size.height / img.height) else minOf(size.width / img.width, size.height / img.height)
    val w = img.width * k; val h = img.height * k
    // A receipt is long, its top says more than its middle.
    val top = if (crop) 0f else (size.height - h) / 2
    drawIntoCanvas { it.nativeCanvas.drawImageRect(img, Rect.makeWH(img.width.toFloat(), img.height.toFloat()), Rect.makeXYWH((size.width - w) / 2, top, w, h), FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true) }
}

/** All the photos of one receipt: side by side, and under each other when enlarged. */
@Composable
fun PhotoView(photo: String, onSave: () -> Unit, onClose: () -> Unit) {
    val all = remember(photo) { Photos.ids(photo).mapNotNull { Pictures.box.path(it)?.let(Pictures::still) } }.ifEmpty { return }
    var full by remember(photo) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.82f)).tap("Закрити", onClick = onClose), contentAlignment = Alignment.Center) {
        if (full) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            all.forEach { Photo(it, Modifier.width(900.dp).aspectRatio(it.width.toFloat() / it.height).tap("Зменшити") { full = false }, crop = false) }
        } else BoxWithConstraints(Modifier.padding(32.dp)) {
            val high = minOf(maxHeight, (maxWidth - 16.dp * (all.size - 1)) / all.sumOf { it.width.toDouble() / it.height }.toFloat())
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                all.forEach { Photo(it, Modifier.size(high * (it.width.toFloat() / it.height), high).clip(RoundedCornerShape(14.dp)).tap("Збільшити") { full = true }, crop = false) }
            }
        }
        Btn(if (all.size > 1) "Завантажити всі фото" else "Завантажити фото", onSave, Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp), icon = Icons.Rounded.Download, primary = true)
    }
}

/** The receipt as a picture: all its lines, without the buttons. */
@Composable
internal fun ReceiptPrint(state: AppState, t: Tx, r: Receipt, modifier: Modifier = Modifier) {
    val cur = r.currency ?: state.cur(t)
    val p = LocalPal.current.copy(ink = Color(0xFF111111), sub = Color(0xFF6B6B6B))
    CompositionLocalProvider(LocalPal provides p) {
        Column(modifier.width(420.dp).clip(Torn).background(Color.White).padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 34.dp)) {
            T(r.store ?: t.description, size = 22.sp, weight = FontWeight.Bold, maxLines = 2)
            T(tr(dayTitle(state.day(t))) + ", " + hm(t.time), color = p.sub, size = 13.sp)
            Dashes()
            r.items.forEach { i ->
                val c = i.category ?: state.category(t)
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(categoryTint(c)))
                    Column(Modifier.weight(1f)) { T(i.name, size = 15.sp, maxLines = 2); T(c, color = p.sub, size = 12.sp) }
                    T(Money.format(i.amount, cur), size = 15.sp, weight = FontWeight.SemiBold)
                }
            }
            Dashes()
            Row(verticalAlignment = Alignment.CenterVertically) { T("Разом", size = 20.sp, weight = FontWeight.Bold, modifier = Modifier.weight(1f)); T(Money.format(r.total, cur), size = 20.sp, weight = FontWeight.Bold) }
        }
    }
}

private fun picName(r: Receipt?, day: java.time.LocalDate, ext: String) = r.fileName(tr("Чек"), day) + ".$ext"

internal fun AppState.receiptPng(t: Tx, r: Receipt, pal: Pal): ByteArray {
    // Rows of two lines each, and room for the head and the total; the rest is cut off.
    val high = 260 + r.items.size * 84
    var size = androidx.compose.ui.unit.IntSize.Zero
    return androidx.compose.ui.ImageComposeScene(840, high * 2, androidx.compose.ui.unit.Density(2f)) {
        CompositionLocalProvider(LocalPal provides pal) { ReceiptPrint(this@receiptPng, t, r, Modifier.onSizeChanged { size = it }) }
    }.use { s ->
        s.render(0)
        s.render(16_000_000).let { img -> Surface.makeRasterN32Premul(size.width, size.height).apply { canvas.drawImage(img, 0f, 0f) }.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes }
    }
}

fun AppState.saveReceipt(t: Tx, r: Receipt) {
    val f = saveFile("Завантажити чек", picName(r, day(t), "png")) ?: return
    val png = runCatching { receiptPng(t, r, palFor(style)) }.getOrElse { message = "Не вдалося зберегти файл"; return }
    file("Картинку збережено") { f.writeBytes(png) }
}

fun AppState.savePhoto(photo: String) {
    val from = Photos.ids(photo).mapNotNull { Pictures.box.path(it) }.map(::File).ifEmpty { return }
    val t = db.txs.firstOrNull { it.photo == photo }
    val f = saveFile("Завантажити фото", picName(t?.let(::bill), t?.let(::day) ?: java.time.LocalDate.now(), "jpg")) ?: return
    file("Картинку збережено") {
        // The dialog has asked only about the first name.
        from.forEachIndexed { i, x -> x.copyTo(if (i == 0) f else generateSequence(i + 1) { it + 1 }.map { File(f.absoluteFile.parentFile, "${f.nameWithoutExtension} ($it).${f.extension}") }.first { !it.exists() }, overwrite = i == 0) }
    }
}
