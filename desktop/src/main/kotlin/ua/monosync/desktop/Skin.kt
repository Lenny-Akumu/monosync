package ua.monosync.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import ua.monosync.common.ReadySkin
import ua.monosync.common.Skins
import ua.monosync.common.pictureShade
import ua.monosync.core.ai.AiException
import java.io.File

/** Frames of a GIF or an animated WebP, decoded one after another. */
class Film(bytes: ByteArray) {
    private val codec = Codec.makeFromData(Data.makeFromBytes(bytes))
    private val info = codec.framesInfo
    private val bitmap = Bitmap().apply { allocPixels(codec.imageInfo) }
    private var last = -1
    val count = codec.frameCount

    fun pause(i: Int) = (info.getOrNull(i)?.duration ?: 0).let { if (it < 20) 100 else it }

    fun frame(i: Int): Image {
        val from = info.getOrNull(i)?.requiredFrame ?: -1
        // A frame that only adds to the previous one is drawn over it, otherwise it is built from scratch.
        val over = from >= 0 && last == i - 1 && runCatching { codec.readPixels(bitmap, i, last) }.isSuccess
        if (!over) { bitmap.erase(0); codec.readPixels(bitmap, i) }
        last = i
        bitmap.notifyPixelsChanged()
        return Image.makeFromBitmap(bitmap)
    }
}

object Pictures {
    private const val LIMIT = 40L * 1024 * 1024
    val dir get() = File(Store.dir, "skins")
    val box = ua.monosync.core.sync.SkinBox { dir }
    private class Shot(val still: Image, val film: ByteArray?)
    /** Only the last ones stay in memory: a photo takes up to 16 MB. */
    private val seen: MutableMap<String, Shot> = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, Shot>(16, 0.75f, true) {
        override fun removeEldestEntry(e: Map.Entry<String, Shot>) = size > 8
    })

    private fun open(path: String): Shot? = seen[path] ?: runCatching {
        val bytes = File(path).readBytes()
        val film = Film(bytes)
        Shot(film.frame(0), bytes.takeIf { film.count > 1 })
    }.getOrNull()?.also { seen[path] = it }

    fun still(path: String): Image? = open(path)?.still
    fun film(path: String): Film? = open(path)?.film?.let { Film(it) }

    /** Own copy, so the skin survives moving or deleting the original. */
    fun add(from: File): String {
        if (from.length() > LIMIT) throw AiException("Файл завеликий, до 40 МБ")
        val bytes = from.readBytes()
        val moving = runCatching { Codec.makeFromData(Data.makeFromBytes(bytes)).frameCount > 1 }.getOrDefault(false)
        val out = File(dir.apply { mkdirs() }, "${System.nanoTime()}." + if (moving) "gif" else "jpg")
        out.writeBytes(if (moving) bytes else photoJpeg(bytes))
        return out.path
    }

    fun keepOnly(used: Set<String>, photos: Set<String> = emptySet()) {
        dir.listFiles()?.filter { it.path !in used && it.nameWithoutExtension !in photos && System.currentTimeMillis() - it.lastModified() > 10 * 60_000 }?.forEach { seen.remove(it.path); it.delete() }
    }
}

@Composable
fun CardSkin(skin: String?, live: Boolean = true) {
    if (skin == null || skin.startsWith("tint:") || ReadySkin(skin, live)) return
    var img by remember(skin) { mutableStateOf(Pictures.still(skin)) }
    if (live && LocalWindowInfo.current.isWindowFocused) LaunchedEffect(skin) {
        val film = withContext(Dispatchers.Default) { runCatching { Pictures.film(skin) }.getOrNull() } ?: return@LaunchedEffect
        var i = 0
        var own = false
        while (true) {
            delay(film.pause(i).toLong())
            i = (i + 1) % film.count
            val next = withContext(Dispatchers.Default) { runCatching { film.frame(i) }.getOrNull() } ?: return@LaunchedEffect
            val old = img
            img = next
            if (own) old?.close()
            own = true
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val im = img ?: return@Canvas
        val k = maxOf(size.width / im.width, size.height / im.height)
        val w = size.width / k; val h = size.height / k
        val src = Rect.makeXYWH((im.width - w) / 2, (im.height - h) / 2, w, h)
        drawIntoCanvas { it.nativeCanvas.drawImageRect(im, src, Rect.makeWH(size.width, size.height), FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true) }
    }
    Box(Modifier.fillMaxSize().background(pictureShade))
}

/** Small card picture for lists. */
@Composable
fun CardThumb(a: Account, index: Int, modifier: Modifier, live: Boolean = false, content: @Composable BoxScope.() -> Unit = {}) {
    Box(modifier.background(cardBrush(a, index))) {
        if (a.skin != null) Box(Modifier.matchParentSize()) { CardSkin(a.skin, live) }
        content()
    }
}

/** A small square for a subscription's circle. */
fun ownIcon(state: AppState, onPhoto: (String) -> Unit) {
    val f = pickFile("Фото", "jpg", "jpeg", "png", "webp") ?: return
    runCatching { java.util.Base64.getEncoder().encodeToString(squareJpeg(f.readBytes(), 144)) }.onSuccess(onPhoto).onFailure { state.message = "Не вдалося відкрити фото" }
}

fun squareJpeg(bytes: ByteArray, side: Int): ByteArray {
    val img = Image.makeFromEncoded(bytes)
    val cut = minOf(img.width, img.height).toFloat()
    val s = org.jetbrains.skia.Surface.makeRasterN32Premul(side, side)
    s.canvas.clear(0xFFFFFFFF.toInt())
    s.canvas.drawImageRect(img, Rect.makeXYWH((img.width - cut) / 2, (img.height - cut) / 2, cut, cut), Rect.makeWH(side.toFloat(), side.toFloat()), FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true)
    return s.makeImageSnapshot().encodeToData(org.jetbrains.skia.EncodedImageFormat.JPEG, 85)!!.bytes
}

/** The phone's skins plus the PC gradients. */
fun ownPicture(state: AppState, onSkin: (String) -> Unit) {
    val f = pickFile("Фото або GIF", "jpg", "jpeg", "png", "webp", "gif") ?: return
    runCatching { Pictures.add(f) }.onSuccess { onSkin(state.shelve(it) ?: it) }.onFailure { state.message = (it as? AiException)?.message ?: "Не вдалося відкрити фото" }
}

fun ownTitle(path: String) = if (path.endsWith(".gif")) "GIF" else "Фото"

/** Takes a picture off the shelf unless it is on a card. */
@Composable
fun BoxScope.Forget(state: AppState, path: String) {
    if (state.db.accounts.any { it.skin == path }) return
    Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(22.dp).clip(RoundedCornerShape(11.dp)).background(Color.Black.copy(alpha = 0.5f)).tap("Прибрати") { state.forgetSkin(path) }, contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Close, tr("Прибрати"), Modifier.size(14.dp), tint = Color.White)
    }
}

@Composable
fun SkinPicker(state: AppState, currency: String?, skin: String?, look: Int, onSkin: (String?) -> Unit, onLook: (Int) -> Unit) {
    val p = LocalPal.current
    Skins.notes(currency).takeIf { it.isNotEmpty() }?.let { notes ->
        Head("Купюра")
        FlowRowCompat { notes.forEach { n -> Swatch(n.title, skin == n.skin, { onSkin(n.skin) }) { CardSkin(n.skin) } } }
    }
    Head("Анімовані")
    FlowRowCompat { Skins.flows.forEach { f -> "anim:${f.id}".let { id -> Swatch(f.title, skin == id, { onSkin(id) }) { CardSkin(id) } } } }
    Head("Своє")
    FlowRowCompat {
        Swatch("Фото або GIF", false, { ownPicture(state, onSkin) }) { Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.align(Alignment.Center), tint = p.ink) }
        state.prefs.ownSkins.forEach { f -> Swatch(ownTitle(f), skin == f, { onSkin(f) }) { CardSkin(f); if (f != skin) Forget(state, f) } }
        Swatch("Без скіна", skin == null && look !in cardLooks.indices, { onLook(-1) }) { Icon(Icons.Rounded.Block, null, Modifier.align(Alignment.Center), tint = p.ink) }
    }
    Head("Кольори")
    FlowRowCompat { Skins.presets.forEach { s -> "preset:${s.id}".let { id -> Swatch(s.title, skin == id, { onSkin(id) }) { CardSkin(id) } } } }
    Head("Градієнти")
    FlowRowCompat { cardLooks.forEachIndexed { i, (title, colors) -> Swatch(title, skin == null && look == i, { onLook(i) }) { Box(Modifier.fillMaxSize().background(Brush.linearGradient(colors))) } } }
}

@Composable
private fun Head(text: String) = T(text, color = LocalPal.current.sub, size = 13.sp, weight = FontWeight.SemiBold)

@Composable
private fun Swatch(title: String, on: Boolean, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.width(92.dp).clip(shape).clickable(onClickLabel = tr(title), onClick = onClick), verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(92.dp, 58.dp).clip(shape).background(p.panel2).border(if (on) 3.dp else 0.dp, if (on) p.accent else Color.Transparent, shape), content = content)
        T(title, color = if (on) p.link else p.sub, size = 11.sp, maxLines = 1)
    }
}
