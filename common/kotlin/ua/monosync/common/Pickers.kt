package ua.monosync.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.SubIcon

/** Colours the pickers are drawn with, taken from the screen around them. */
class PickerInk(val text: TextStyle, val ink: Color, val sub: Color, val soft: Color, val tr: (String) -> String)

private val rainbow = Brush.sweepGradient(List(7) { Color.hsv((it * 60f) % 360f, 0.85f, 1f) })

@Composable
private fun Dot(brush: Brush, mark: Color, on: Boolean, name: String, size: Dp, ring: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(size).hint(name).then(if (on) Modifier.border(2.dp, ring, CircleShape) else Modifier).padding(if (on) 4.dp else 0.dp).clip(CircleShape).background(brush)
            .clickable(onClick = onClick).semantics { contentDescription = name; selected = on },
        contentAlignment = Alignment.Center,
    ) { if (on) Check(mark) }
}

@Composable
private fun Check(color: Color) = Canvas(Modifier.size(16.dp)) {
    val p = Path().apply { moveTo(size.width * 0.16f, size.height * 0.54f); lineTo(size.width * 0.42f, size.height * 0.78f); lineTo(size.width * 0.86f, size.height * 0.26f) }
    drawPath(p, color, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun solid(c: Color) = Brush.linearGradient(listOf(c, c))

/** [style] is the design's own accent, [system] is null where the device does not tell its colour. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccentPicker(value: String, style: Color, system: Color?, look: PickerInk, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    val own = value != Accent.STYLE && value != Accent.SYSTEM && Accent.ready.none { it.first.equals(value, true) }
    var open by remember { mutableStateOf(false) }
    @Composable
    fun item(title: String, brush: Brush, mark: Color, on: Boolean, onClick: () -> Unit) = Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Dot(brush, mark, on, look.tr(title), 44.dp, look.ink, onClick)
        BasicText(look.tr(title), style = look.text.copy(color = if (on) look.ink else look.sub, fontSize = 11.sp, lineHeight = 13.sp, textAlign = TextAlign.Center), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    Column(modifier) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item("Як у дизайні", solid(style), Accent.ink(style), value == Accent.STYLE) { open = false; onPick(Accent.STYLE) }
            if (system != null) item("Системний", solid(system), Accent.ink(system), value == Accent.SYSTEM) { open = false; onPick(Accent.SYSTEM) }
            Accent.ready.forEach { (hex, title) -> Accent.parse(hex)!!.let { c -> item(title, solid(c), Accent.ink(c), value.equals(hex, true)) { open = false; onPick(hex) } } }
            item("Свій колір", if (own) solid(Accent.parse(value) ?: style) else rainbow, Accent.parse(value)?.let(Accent::ink) ?: Color.White, own) { open = !open }
        }
        if (open) ColorField(Accent.color(value, system) ?: style, Modifier.padding(top = 14.dp).fillMaxWidth()) { onPick(Accent.hex(it)) }
    }
}

/** Colour and picture of a subscription's circle. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubIconPicker(name: String, icon: String?, look: PickerInk, modifier: Modifier = Modifier, onPhoto: () -> Unit, onIcon: (String?) -> Unit) {
    val now = remember(icon) { SubIcon.parse(icon) }
    var open by remember { mutableStateOf(false) }
    val list = remember(name) { brandOf(name).let { b -> listOfNotNull(b) + brands.filter { it !== b && it.path != null } } }
    val own = now.color != null && Accent.ready.none { it.first == now.color }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SubCircle(name, icon, 60.dp, font = look.text.fontFamily)
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                fun put(c: String?) = onIcon(now.copy(color = c, picture = if (now.photo != null) null else now.picture).text())
                Accent.ready.forEach { (hex, title) -> Accent.parse(hex)!!.let { c -> Dot(solid(c), Accent.ink(c), now.color == hex, look.tr(title), 28.dp, look.ink) { open = false; put(if (now.color == hex) null else hex) } } }
                Dot(rainbow, Color.White, own, look.tr("Свій колір"), 28.dp, look.ink) { open = !open }
            }
        }
        if (open) ColorField(now.color?.let(Accent::parse) ?: brandOf(name)?.let { Color(it.color) } ?: avatarTint(name), Modifier.fillMaxWidth()) { onIcon(now.copy(color = Accent.hex(it), picture = if (now.photo != null) null else now.picture).text()) }
        LazyVerticalGrid(GridCells.Adaptive(44.dp), Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            @Composable
            fun cell(title: String, on: Boolean, onClick: () -> Unit, body: @Composable () -> Unit) = Box(
                Modifier.size(44.dp).hint(title).then(if (on) Modifier.border(2.dp, look.ink, CircleShape) else Modifier).padding(4.dp).clip(CircleShape).clickable(onClick = onClick).semantics { contentDescription = title; selected = on },
                contentAlignment = Alignment.Center,
            ) { body() }
            item { cell(look.tr("Своє фото"), now.photo != null, onPhoto) { Box(Modifier.size(36.dp).clip(CircleShape).background(look.soft), contentAlignment = Alignment.Center) { Plus(look.ink) } } }
            item { cell(look.tr("Літера"), now.letter, { onIcon(now.copy(picture = SubIcon.LETTER).text()) }) { SubCircle(name, SubIcon(now.color, SubIcon.LETTER).text(), 36.dp, font = look.text.fontFamily) } }
            items(list, key = { it.id }) { b ->
                val auto = b.id == brandOf(name)?.id
                cell(b.title, now.brand == b.id || auto && now.picture == null, { onIcon(now.copy(color = null, picture = if (auto) null else SubIcon.BRAND + b.id).text()) }) { SubCircle(b.title, SubIcon(null, SubIcon.BRAND + b.id).text(), 36.dp, font = look.text.fontFamily) }
            }
        }
    }
}

@Composable
private fun Plus(color: Color) = Canvas(Modifier.size(16.dp)) {
    val w = 2.2.dp.toPx()
    drawLine(color, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), w, StrokeCap.Round)
    drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), w, StrokeCap.Round)
}

/** A colour for a jar; [own] is null while it keeps its usual one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TintPicker(own: Color?, usual: Color, look: PickerInk, modifier: Modifier = Modifier, onPick: (Color?) -> Unit) {
    val hex = own?.let(Accent::hex)
    val free = hex != null && Accent.ready.none { it.first.equals(hex, true) }
    var open by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Dot(solid(usual), Accent.ink(usual), own == null, look.tr("Звичайний колір"), 38.dp, look.ink) { open = false; onPick(null) }
            Accent.ready.forEach { (h, title) -> Accent.parse(h)!!.let { c -> Dot(solid(c), Accent.ink(c), h.equals(hex, true), look.tr(title), 38.dp, look.ink) { open = false; onPick(c) } } }
            Dot(if (free) solid(own!!) else rainbow, if (free) Accent.ink(own!!) else Color.White, free, look.tr("Свій колір"), 38.dp, look.ink) { open = !open }
        }
        if (open) ColorField(own ?: usual, Modifier.fillMaxWidth()) { onPick(it) }
    }
}
