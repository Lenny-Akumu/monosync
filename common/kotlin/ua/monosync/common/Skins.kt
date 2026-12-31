package ua.monosync.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned

/** The moment a still picture of a live skin is taken at. */
const val STILL = 0.6f

/** Ready skins: "preset:<id>" for a still gradient, "anim:<id>" for a live one, "note:<id>" for a banknote, anything else is a file. */
object Skins {
    class Preset(val id: String, val title: String, val colors: List<Color>, val ink: Color)
    class Flow(val id: String, val title: String, val base: Color, val blobs: List<Color>, val ink: Color = Color.White, val motion: Motion = Motion.BLOBS)

    private val dark = Color(0xFF111111)
    val presets = listOf(
        Preset("black", "Чорна", listOf(Color(0xFF2B2B2B), Color(0xFF0E0E0E)), Color.White),
        Preset("white", "Біла", listOf(Color(0xFFFFFFFF), Color(0xFFDCDCD7)), dark),
        Preset("iron", "Залізна", listOf(Color(0xFF8A9096), Color(0xFF3A3F44)), Color.White),
        Preset("platinum", "Платинова", listOf(Color(0xFFEDE9E1), Color(0xFFA9A39A)), dark),
        Preset("yellow", "Жовта", listOf(Color(0xFFFFE45C), Color(0xFFF5B400)), dark),
        Preset("pink", "Рожева", listOf(Color(0xFFFFA3C7), Color(0xFFE2457F)), Color.White),
        Preset("violet", "Фіолетова", listOf(Color(0xFFA78BFA), Color(0xFF4C1D95)), Color.White),
        Preset("red", "Червона", listOf(Color(0xFFFF5A4E), Color(0xFF8E0B0B)), Color.White),
        Preset("green", "Зелена", listOf(Color(0xFF3DDC84), Color(0xFF0B6B3A)), Color.White),
        Preset("blue", "Синя", listOf(Color(0xFF4F9BFF), Color(0xFF0B2F7A)), Color.White),
    )
    val flows = listOf(
        Flow("ukraine", "Жовто-блакитна", Color(0xFF0B3BD6), listOf(Color(0xFFFFE600), Color(0xFF00E0A8), Color(0xFF18C8FF), Color(0xFF0A0A0A), Color(0xFFFFE89A), Color(0xFF1E3CFF))),
        Flow("aurora", "Північне сяйво", Color(0xFF050B1A), listOf(Color(0xFF00FFA3), Color(0xFF00B3FF), Color(0xFF7B2CFF), Color(0xFF00FFD5), Color(0xFF0B1F4D), Color(0xFF59FF7A))),
        Flow("sunset", "Захід сонця", Color(0xFF2A0A2E), listOf(Color(0xFFFF6B3D), Color(0xFFFFC43D), Color(0xFFFF3D8B), Color(0xFF7A1FA2), Color(0xFFFFE1A8), Color(0xFF3A0B4A))),
        Flow("ocean", "Океан", Color(0xFF051E3E), listOf(Color(0xFF00C2D1), Color(0xFF0077FF), Color(0xFF00F5D4), Color(0xFF023E8A), Color(0xFF48CAE4), Color(0xFF03045E))),
        Flow("candy", "Цукерка", Color(0xFFFFC6E5), listOf(Color(0xFFFF9AD5), Color(0xFFB8A4FF), Color(0xFF9EE7FF), Color(0xFFFFE29A), Color(0xFFFFB3C7), Color(0xFFC9FFD9)), ink = dark),
        Flow("smoke", "Чорний дим", Color(0xFF0A0A0C), listOf(Color(0xFF3A3A42), Color(0xFF16161A), Color(0xFF55555F), Color(0xFF0A0A0C), Color(0xFF2A2A33), Color(0xFF000000))),
        Flow("sea", "Морські хвилі", Color(0xFF07324F), listOf(Color(0xFF0B5C7F), Color(0xFF0F86A5), Color(0xFF19A7B8), Color(0xFF0E6E96), Color(0xFF0A4A78)), motion = Motion.WAVES),
        Flow("dunes", "Дюни", Color(0xFFF7C978), listOf(Color(0xFFF0A85A), Color(0xFFE0843F), Color(0xFFC9622F), Color(0xFF9E4423), Color(0xFF6E2C1C)), motion = Motion.WAVES),
        Flow("lavender", "Лаванда", Color(0xFF2B1B52), listOf(Color(0xFF5A3FA0), Color(0xFF7C5CD6), Color(0xFF9D7BEA), Color(0xFF6C4BC2), Color(0xFF452E8C)), motion = Motion.WAVES),
        Flow("gold", "Золотий шовк", Color(0xFF2A1C04), listOf(Color(0xFFFFD66B), Color(0xFFB8801E), Color(0xFFFFF0B8), Color(0xFF8A5A10)), motion = Motion.SILK),
        Flow("emerald", "Смарагдовий шовк", Color(0xFF02221A), listOf(Color(0xFF12B886), Color(0xFF0A7F5A), Color(0xFF8CE99A), Color(0xFF05573F)), motion = Motion.SILK),
        Flow("ruby", "Рубіновий шовк", Color(0xFF26030C), listOf(Color(0xFFE0244F), Color(0xFF8E0B2B), Color(0xFFFF8FA3), Color(0xFF5C0620)), motion = Motion.SILK),
        Flow("cosmos", "Космос", Color(0xFF05060F), listOf(Color(0xFF3B1D8F), Color(0xFF0F4C9C), Color(0xFF7A1F7A)), motion = Motion.STARS),
        Flow("nebula", "Туманність", Color(0xFF12030F), listOf(Color(0xFFC2255C), Color(0xFFE8590C), Color(0xFF5F3DC4)), motion = Motion.STARS),
        Flow("fire", "Жар", Color(0xFF140402), listOf(Color(0xFFFF4D00), Color(0xFFFF9500), Color(0xFFFFD54A)), motion = Motion.SPARKS),
        Flow("bubbles", "Бульбашки", Color(0xFF032B43), listOf(Color(0xFF0AA5C9), Color(0xFF7FE3F5), Color(0xFFC9F7FF)), motion = Motion.SPARKS),
        Flow("snowfall", "Снігопад", Color(0xFF16335B), listOf(Color(0xFF10284B), Color(0xFF4F7FB5)), motion = Motion.SNOW),
        Flow("neon", "Неонові кола", Color(0xFF0A0618), listOf(Color(0xFFFF2EC4), Color(0xFF00E5FF), Color(0xFF9B5CFF)), motion = Motion.RINGS),
        Flow("drops", "Краплі", Color(0xFF03281F), listOf(Color(0xFF2FF07A), Color(0xFF7DF5C6), Color(0xFF00B87A)), motion = Motion.RINGS),
        Flow("holo", "Голограма", Color(0xFFE9E4F5), listOf(Color(0xFFB9F3FF), Color(0xFFFFC9F2), Color(0xFFFFF3B8), Color(0xFFC6FFD9), Color(0xFFC9C2FF)), ink = dark, motion = Motion.SHINE),
        Flow("chrome", "Рідкий хром", Color(0xFF9AA0A8), listOf(Color(0xFFF4F6F8), Color(0xFF8E959E), Color(0xFFDDE1E6), Color(0xFF6C737C), Color(0xFFEEF0F3), Color(0xFFA9AFB7)), ink = dark, motion = Motion.SHINE),
        Flow("retro", "Ретрохвиля", Color(0xFF12032B), listOf(Color(0xFF1B0645), Color(0xFF5E0F73), Color(0xFFFF3D8B), Color(0xFFFFD23F), Color(0xFF00E5FF)), motion = Motion.GRID),
    )

    fun preset(skin: String?) = skin?.takeIf { it.startsWith("preset:") }?.let { s -> presets.firstOrNull { "preset:" + it.id == s } }
    fun flow(skin: String?) = skin?.takeIf { it.startsWith("anim:") }?.let { s -> flows.firstOrNull { "anim:" + it.id == s } }
    fun isFile(skin: String?) = skin != null && listOf("preset:", "anim:", "tint:", "note:").none(skin::startsWith)

    class Note(val id: String, val code: String, val title: String, val ink: Color) {
        val skin = "note:$id"
        fun bytes(): ByteArray = checkNotNull(Skins::class.java.getResourceAsStream("/notes/$id.webp")) { id }.use { it.readBytes() }
        private var kept = java.lang.ref.SoftReference<androidx.compose.ui.graphics.ImageBitmap>(null)
        /** A few megabytes, so it goes away when memory runs low. */
        val picture get() = kept.get() ?: runCatching { decodePicture(bytes()) }.getOrNull()?.also { kept = java.lang.ref.SoftReference(it) }
    }

    private val notes = listOf("UAH", "USD", "EUR", "PLN", "GBP", "CHF", "CZK").flatMap { c ->
        listOf(Note(c.lowercase(), c, "Світла купюра", dark), Note(c.lowercase() + "-dark", c, "Темна купюра", Color.White))
    }

    /** Banknotes for a card in this currency; empty when there is no picture. */
    fun notes(code: String?) = notes.filter { it.code == code }
    fun note(skin: String?) = notes.firstOrNull { it.skin == skin }

    /** Text colour on top of a skin, or null when there is no skin. */
    fun ink(skin: String?): Color? = when {
        skin == null || skin.startsWith("tint:") -> null
        else -> preset(skin)?.ink ?: flow(skin)?.ink ?: note(skin)?.ink ?: Color.White
    }
}

/** Draws a ready skin; false when it is an own picture. A still one keeps its colours in place. */
@Composable
fun ReadySkin(skin: String, live: Boolean = true): Boolean {
    Skins.preset(skin)?.let { p ->
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(p.colors, start = Offset.Zero, end = Offset.Infinite)))
        return true
    }
    Skins.flow(skin)?.let { if (live) FlowSkin(it) else FlowFrame(it) { STILL }; return true }
    if (skin.startsWith("note:")) {
        remember(skin) { Skins.note(skin)?.picture }?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium) }
            ?: Box(Modifier.fillMaxSize().background(Color(0xFF2B2B2B)))
        return true
    }
    return false
}

/** Keeps white text readable on any picture. */
val pictureShade = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.18f), Color.Black.copy(alpha = 0.58f)))

private const val TURN = (2 * Math.PI).toFloat()

@Composable
private fun FlowSkin(f: Skins.Flow) {
    var t by remember { mutableFloatStateOf(0f) }
    var seen by remember { mutableStateOf(true) }
    val on = !Lite.on && seen && LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(on) {
        if (!on || coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) withFrameNanos { n -> t = (t + (n - last) / 16e9f * TURN) % TURN; last = n }
    }
    FlowFrame(f, Modifier.onGloballyPositioned { c -> seen = c.boundsInWindow().let { it.width > 0f && it.height > 0f } }) { if (Lite.on) STILL else t }
}

@Composable
private fun FlowFrame(f: Skins.Flow, modifier: Modifier = Modifier, at: () -> Float) {
    Canvas(modifier.fillMaxSize()) { flowArt(f, at()) }
}
