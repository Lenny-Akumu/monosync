package ua.monosync.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import java.io.File
import kotlin.math.cos
import kotlin.math.sin

/** Ready skins: "preset:<id>" for a still gradient, "anim:<id>" for moving colour blobs, anything else is a file. */
object Skins {
    class Preset(val id: String, val title: String, val colors: List<Color>, val ink: Color)
    class Flow(val id: String, val title: String, val base: Color, val blobs: List<Color>, val ink: Color = Color.White)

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
    )

    fun preset(skin: String?) = skin?.takeIf { it.startsWith("preset:") }?.let { s -> presets.firstOrNull { "preset:" + it.id == s } }
    fun flow(skin: String?) = skin?.takeIf { it.startsWith("anim:") }?.let { s -> flows.firstOrNull { "anim:" + it.id == s } }
    fun isFile(skin: String?) = skin != null && !skin.startsWith("preset:") && !skin.startsWith("anim:")

    /** Text colour on top of a skin, or null when there is no skin. */
    fun ink(skin: String?): Color? = when {
        skin == null -> null
        else -> preset(skin)?.ink ?: flow(skin)?.ink ?: Color.White
    }
}

/** A card's skin under its text: a ready gradient, moving colours, or an own picture or GIF. */
@Composable
fun CardSkin(skin: String?) {
    if (skin == null) return
    Skins.preset(skin)?.let { p ->
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(p.colors, start = Offset.Zero, end = Offset.Infinite)))
        return
    }
    Skins.flow(skin)?.let { FlowSkin(it); return }
    AsyncImage(model = File(skin), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.18f), Color.Black.copy(alpha = 0.58f)))))
}

@Composable
private fun FlowSkin(f: Skins.Flow) {
    val t by rememberInfiniteTransition(label = "flow").animateFloat(
        0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(16000, easing = LinearEasing), RepeatMode.Restart), label = "t",
    )
    Canvas(Modifier.fillMaxSize()) {
        drawRect(f.base)
        val w = size.width
        val h = size.height
        val r = maxOf(w, h) * 0.62f
        f.blobs.forEachIndexed { i, c ->
            val k = i + 1
            val x = w * (0.5f + 0.48f * sin(t * (1 + i % 3) + k * 1.7f))
            val y = h * (0.5f + 0.55f * cos(t * (1 + (i + 1) % 2) + k * 2.3f))
            val center = Offset(x, y)
            drawCircle(Brush.radialGradient(listOf(c, c.copy(alpha = 0.55f), c.copy(alpha = 0f)), center = center, radius = r), radius = r, center = center)
        }
    }
}

/** Grid of ready skins plus an own picture; picks a skin string, null to remove, or asks for a photo. */
@Composable
fun SkinPicker(current: String?, onPick: (String?) -> Unit, onPhoto: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Скін картки") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SectionTitle("Анімовані")
                Grid(Skins.flows.map { "anim:" + it.id to it.title }, current, onPick)
                SectionTitle("Кольори")
                Grid(Skins.presets.map { "preset:" + it.id to it.title }, current, onPick)
                SectionTitle("Своє")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile(Modifier.weight(1f), "Фото або GIF", Skins.isFile(current), onPhoto) {
                        Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.align(Alignment.Center))
                    }
                    Tile(Modifier.weight(1f), "Без скіна", current == null, { onPick(null) }) {
                        Icon(Icons.Rounded.Block, null, Modifier.align(Alignment.Center))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } },
    )
}

@Composable
private fun SectionTitle(text: String) = Text(
    text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
)

@Composable
private fun Grid(items: List<Pair<String, String>>, current: String?, onPick: (String?) -> Unit) {
    items.chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
            row.forEach { (id, title) ->
                Tile(Modifier.weight(1f), title, current == id, { onPick(id) }) { CardSkin(id) }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Tile(modifier: Modifier, title: String, selected: Boolean, onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Column(modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(2.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1.586f).clip(shape).background(scheme.surfaceContainerHigh)
                .then(if (selected) Modifier.border(3.dp, scheme.primary, shape) else Modifier),
            content = content,
        )
        Text(
            title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, color = if (selected) scheme.primary else scheme.onSurface,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }
}
