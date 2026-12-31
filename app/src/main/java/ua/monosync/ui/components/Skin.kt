package ua.monosync.ui.components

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.graphics.Color
import coil.compose.AsyncImage
import java.io.File
import ua.monosync.common.ReadySkin
import ua.monosync.common.Skins
import ua.monosync.common.pictureShade
import ua.monosync.i18n.tr

/** A card's skin under its text: a ready gradient, moving colours, or an own picture or GIF. */
@Composable
fun CardSkin(skin: String?) {
    if (skin == null || skin.startsWith("tint:")) return
    if (ReadySkin(skin)) return
    AsyncImage(model = File(skin), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    Box(Modifier.fillMaxSize().background(pictureShade))
}

/** Grid of ready skins plus an own picture; picks a skin string, null to remove, or asks for a photo. */
@Composable
fun SkinPicker(current: String?, currency: String?, own: List<String>, used: Set<String>, onForget: (String) -> Unit, onPick: (String?) -> Unit, onPhoto: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Скін картки") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Skins.notes(currency).takeIf { it.isNotEmpty() }?.let { notes ->
                    SectionTitle("Купюра")
                    Grid(notes.map { it.skin to it.title }, current, onPick)
                }
                SectionTitle("Анімовані")
                Grid(Skins.flows.map { "anim:" + it.id to it.title }, current, onPick)
                SectionTitle("Кольори")
                Grid(Skins.presets.map { "preset:" + it.id to it.title }, current, onPick)
                SectionTitle("Своє")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile(Modifier.weight(1f), "Фото або GIF", false, onPhoto) {
                        Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.align(Alignment.Center))
                    }
                    Tile(Modifier.weight(1f), "Без скіна", current == null, { onPick(null) }) {
                        Icon(Icons.Rounded.Block, null, Modifier.align(Alignment.Center))
                    }
                }
                own.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp)) {
                        row.forEach { path ->
                            Tile(Modifier.weight(1f), if (path.endsWith(".gif")) "GIF" else "Фото", current == path, { onPick(path) }) {
                                CardSkin(path)
                                if (path !in used) Box(Modifier.align(Alignment.TopEnd).size(40.dp).clickable(onClickLabel = tr("Прибрати")) { onForget(path) }, contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Close, tr("Прибрати"), Modifier.size(24.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape).padding(4.dp), tint = Color.White)
                                }
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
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
