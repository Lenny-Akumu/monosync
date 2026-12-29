package ua.monosync.common

import java.time.LocalDate
import ua.monosync.core.Yearly
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

private val coral = Color(0xFFFF6B4A)
private val soot = Color(0xFF2B0700)
private val cream = Color(0xFFFFF0C2)
private val sun = Color(0xFFFFD84D)
private val rose = Color(0xFFFFB3F0)
private val wine = Color(0xFFC2185B)
private val mint = Color(0xFF5CF2A6)
private val pine = Color(0xFF0B3D2A)
private val night = Color(0xFF3A1D8F)
private val sky = Color(0xFF8AE9FF)
private val sea = Color(0xFF0C5C7A)

private enum class Tile { DOT, LEAF, SAIL, HILLS, YEAR, RAINBOW, BARS, STAR, SHELL }
private class Piece(val tile: Tile, val back: Color, val ink: Color)

private val tall = listOf(
    Piece(Tile.DOT, sun, soot), Piece(Tile.LEAF, soot, rose), Piece(Tile.SAIL, mint, pine),
    Piece(Tile.HILLS, rose, wine), Piece(Tile.YEAR, cream, soot), Piece(Tile.RAINBOW, night, sky),
    Piece(Tile.BARS, sea, Color(0xFF9BF0E1)), Piece(Tile.STAR, sun, Color(0xFFD9480F)), Piece(Tile.SHELL, soot, sun),
)
private val wide = listOf(
    Piece(Tile.SHELL, soot, sun), Piece(Tile.DOT, sky, night), Piece(Tile.HILLS, rose, wine), Piece(Tile.YEAR, cream, soot), Piece(Tile.LEAF, soot, rose), Piece(Tile.SAIL, mint, pine),
    Piece(Tile.STAR, sun, Color(0xFFD9480F)), Piece(Tile.SAIL, wine, cream), Piece(Tile.BARS, sea, Color(0xFF9BF0E1)), Piece(Tile.RAINBOW, night, sky), Piece(Tile.DOT, sun, soot), Piece(Tile.LEAF, pine, mint),
)

/** The poster that opens the year in money; [low] is one line high for a wide page. */
@Composable
fun WrappedBanner(year: Int, look: BoardLook, modifier: Modifier = Modifier, low: Boolean = false, onClick: () -> Unit) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val room = maxWidth
    Row(
    Modifier.fillMaxWidth().height(if (low) 104.dp else 174.dp).clip(RoundedCornerShape(look.radius)).background(coral).clickable(role = Role.Button, onClick = onClick),
    verticalAlignment = Alignment.CenterVertically,
) {
    val name = look.number.copy(color = soot, fontSize = if (low) 28.sp else 32.sp, lineHeight = if (low) 32.sp else 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.03).em)
    if (low) {
        BasicText("Finance Wrapped", Modifier.padding(start = 24.dp, end = 24.dp), style = name, maxLines = 1)
        Watch(look)
        Spacer(Modifier.weight(1f))
        Mosaic(year, look, wide, 6, 52)
    } else {
        // A narrow phone or large letters leave less of the mosaic, not of the words.
        val measurer = rememberTextMeasurer()
        val need = with(LocalDensity.current) { maxOf(measurer.measure("Wrapped", name).size.width.toDp(), measurer.measure(look.tr("Дивитись"), watchText(look)).size.width.toDp() + 50.dp) } + 30.dp
        val columns = ((room - need) / 58.dp).toInt().coerceIn(1, 3)
        Column(Modifier.weight(1f).padding(start = 22.dp), Arrangement.spacedBy(16.dp)) {
            BasicText("Finance\nWrapped", style = name, maxLines = 2)
            Watch(look)
        }
        Mosaic(year, look, if (columns == 3) tall else tall.filterIndexed { i, _ -> i % 3 in 1..columns }, columns, 58)
    }
    }
}

/** The poster in an answer of the AI: the [asked] year or the last one there is, on any day. */
@Composable
fun YearAnswer(years: Set<Int>, asked: Int?, look: BoardLook, onOpen: (Int) -> Unit) {
    val year = Yearly.pick(years, asked, LocalDate.now())
    if (year == null) look.say(look.tr("Операцій за {} рік немає").replace("{}", "${asked ?: LocalDate.now().year}"), 14, look.sub)
    else WrappedBanner(year, look, Modifier.widthIn(max = 480.dp)) { onOpen(year) }
}

private val petal = RoundedCornerShape(topStart = 27.dp, topEnd = 12.dp, bottomEnd = 27.dp, bottomStart = 12.dp)

/** The way to the year from the main page: a petal in the colours of the poster. */
@Composable
fun YearRow(year: Int, look: BoardLook, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val poster = listOf(coral, sun, mint, sky, Color(0xFF9B7BFF), rose)
    val inks = if (look.panel.luminance() < 0.5f) poster else poster.map { lerp(it, Color.Black, 0.42f) }
    Row(
        modifier.fillMaxWidth().height(54.dp).colorRing(poster, petal).clip(petal).background(look.panel).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f, fill = false).shimmer(inks + inks.first()), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Mark(Icons.Rounded.Celebration, look.ink, 20.dp)
            look.say("Finance Wrapped $year", 16, look.ink, FontWeight.SemiBold)
        }
    }
}

private fun watchText(look: BoardLook) = look.text.copy(color = cream, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)

/** Every tile in its turn makes a quarter of a circle. */
@Composable
private fun Mosaic(year: Int, look: BoardLook, pieces: List<Piece>, columns: Int, side: Int) {
    val time = rememberInfiniteTransition(label = "mosaic").animateFloat(0f, 4f, infiniteRepeatable(tween(4 * 1100 * pieces.size, easing = LinearEasing), RepeatMode.Restart), label = "time")
    val measurer = rememberTextMeasurer()
    val digits = remember(look, year, side) { measurer.measure("${year % 100}", look.number.copy(color = soot, fontSize = (side * 0.48f).sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.05).em)) }
    Canvas(Modifier.size((side * columns).dp, (side * (pieces.size / columns)).dp)) {
        val s = size.width / columns
        val order = pieces.size
        pieces.forEachIndexed { i, p ->
            val place = (i * 5) % order
            val lap = time.value.toInt()
            val own = ((time.value - lap) * order - place).coerceIn(0f, 1f)
            val turned = lap + FastOutSlowInEasing.transform(own)
            translate(i % columns * s, i / columns * s) {
                clipRect(0f, 0f, s, s) {
                    // Half a pixel more hides the seams.
                    drawRect(p.back, Offset(-0.5f, -0.5f), Size(s + 1, s + 1))
                    when (p.tile) {
                        Tile.YEAR -> drawText(digits, topLeft = Offset((s - digits.size.width) / 2, (s - digits.size.height) / 2))
                        Tile.BARS -> bars(s, p.ink, sin(time.value * PI.toFloat() * 4))
                        else -> rotate(turned * 90f, Offset(s / 2, s / 2)) { shape(p, s) }
                    }
                }
            }
        }
    }
}

private fun DrawScope.bars(s: Float, c: Color, wave: Float) = listOf(0.44f, 0.68f, 0.88f).forEachIndexed { i, h ->
    val top = s * (1 - h + 0.07f * wave * (if (i == 1) -1 else 1))
    drawRoundRect(c, Offset(s * (0.14f + 0.27f * i), top), Size(s * 0.18f, s * 1.2f), CornerRadius(s * 0.03f))
}

private fun DrawScope.shape(p: Piece, s: Float) {
    val c = p.ink
    when (p.tile) {
        Tile.DOT -> {
            drawCircle(c, s * 0.36f, Offset(s / 2, s / 2))
            drawCircle(p.back, s * 0.11f, Offset(s / 2, s * 0.3f))
        }
        Tile.LEAF -> drawCircle(c, s, Offset(s, s))
        Tile.SAIL -> drawPath(Path().apply { moveTo(0f, 0f); lineTo(s, 0f); lineTo(0f, s); close() }, c)
        Tile.HILLS -> for (row in 0..1) { drawRect(p.back, Offset(0f, s * row / 2), Size(s, s / 2)); drawArc(c, 180f, 180f, true, Offset(0f, s * row / 2), Size(s, s)) }
        Tile.RAINBOW -> { drawCircle(c, s * 0.83f, Offset(0f, s)); drawCircle(p.back, s * 0.43f, Offset(0f, s)) }
        Tile.STAR -> drawPath(Path().apply {
            moveTo(s * 0.5f, s * 0.08f)
            for ((x, y) in listOf(0.61f to 0.39f, 0.92f to 0.5f, 0.61f to 0.61f, 0.5f to 0.92f, 0.39f to 0.61f, 0.08f to 0.5f, 0.39f to 0.39f)) lineTo(s * x, s * y)
            close()
        }, c)
        Tile.SHELL -> drawCircle(c, s, Offset(s, 0f))
        else -> Unit
    }
}

@Composable
private fun Watch(look: BoardLook, modifier: Modifier = Modifier) =
    Row(modifier.clip(CircleShape).background(soot).padding(start = 10.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Mark(Icons.Rounded.PlayArrow, cream, 20.dp)
        BasicText(look.tr("Дивитись"), style = watchText(look), maxLines = 1)
    }
