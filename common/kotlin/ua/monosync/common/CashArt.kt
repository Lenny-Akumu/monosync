package ua.monosync.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object Cash {
    const val TILES = "tiles"
    const val CARD = "card"
    val Green = Color(0xFF00D64F)
    val Ink = Color(0xFF0A0A0A)
    val Night = Color(0xFF0E1110)
    val Panel = Color(0xFF1D2220)
    val Button = Color(0xFF2D3431)
    val Line = Color(0xFF343B38)
    val Quiet = Color(0xFFA5AEAA)
}

/** Card colours: a light-to-deep gradient and the ink on top of it. */
class CardTint(val light: Color, val main: Color, val deep: Color, val ink: Color) {
    val brush get() = Brush.linearGradient(0f to light, 0.45f to main, 1f to deep)
}

val cardTints = listOf(
    CardTint(Color(0xFF2FF07A), Cash.Green, Color(0xFF00A83E), Color(0xFF04240F)),
    CardTint(Color(0xFFA98BFF), Color(0xFF7C4DFF), Color(0xFF4F28C4), Color.White),
    CardTint(Color(0xFF6FB1FF), Color(0xFF1F6FFF), Color(0xFF0B45B8), Color.White),
    CardTint(Color(0xFFFFB066), Color(0xFFFF7A00), Color(0xFFD96200), Color(0xFF2A1200)),
    CardTint(Color(0xFF5A5A5E), Color(0xFF3A3A3D), Color(0xFF1E1E20), Color.White),
)

private val avatars = listOf(0xFFD65A00, 0xFF7B4A2D, 0xFF7C4DFF, 0xFFD0111B, 0xFF0B8043, 0xFF1F6FFF, 0xFF0A7F8C, 0xFFC2255C).map { Color(it) }

/** The first card wears the accent colour. */
@Composable
fun cardTint(i: Int): CardTint {
    val accent = LocalAccent.current
    return if (i % cardTints.size == 0 && accent != null) remember(accent) { tintOf(accent) } else cardTints[i % cardTints.size]
}

/** The same name always gets the same colour. */
fun avatarTint(name: String): Color = avatars[Math.floorMod(name.trim().lowercase().hashCode(), avatars.size)]

/** "12 480,55 ₴" with quieter kopecks. */
fun quietCents(text: String, quiet: Color): AnnotatedString = buildAnnotatedString {
    val i = text.lastIndexOf(',')
    if (i < 0) { append(text); return@buildAnnotatedString }
    append(text.substring(0, i))
    val end = (i + 3).coerceAtMost(text.length)
    withStyle(SpanStyle(color = quiet)) { append(text.substring(i, end)) }
    append(text.substring(end))
}

enum class Art { COIN, JAR, BARS, CALENDAR }

private const val HRYVNIA =
    "M36.5 100Q31.2 100 25.8 98.9Q20.4 97.8 15.9 95.1Q11.3 92.4 8.5 88.1Q5.7 83.7 5.7 77.2Q5.7 74.9 6.2 72.5Q6.8 70.2 7.6 68.2H0V55H18." +
        "5L29.1 47.7H0V34.3H46.5Q48.6 33.1 49.9 30.9Q51.1 28.7 51.1 26.5Q51.2 23.8 49.7 21.8Q48.2 19.9 45.4 18.9Q42.7 18 39 18Q35.6 18 32.9" +
        " 18.7Q30.1 19.5 28.2 21.2Q26.2 22.9 25.4 26.1H5.8Q6.4 18.6 9.5 13.6Q12.6 8.6 17.5 5.6Q22.5 2.6 28.2 1.3Q34 0 39.6 0Q44.9 0 50.3 1." +
        "2Q55.7 2.3 60.2 5Q64.8 7.6 67.5 12Q70.3 16.4 70.3 22.9Q70.3 25.4 69.9 27.5Q69.5 29.6 68.8 31.1Q68.1 32.7 67.1 34.1H74.2V47.7H56.1L" +
        "45.2 55H74.2V68.2H27.3Q26.1 69.2 25.5 70.6Q24.9 72.1 24.9 73.8Q24.9 76.7 26.6 78.5Q28.3 80.4 31.3 81.3Q34.3 82.2 37.8 82.2Q41.6 82" +
        ".2 44.2 81.4Q46.8 80.7 48.6 79Q50.4 77.3 51.2 74.9H70.6Q70.2 81.9 67.2 86.8Q64.2 91.7 59.4 94.6Q54.6 97.5 48.7 98.8Q42.8 100 36.5 " +
        "100Z"
private const val HRYVNIA_WIDTH = 74.2f
private val hryvnia: Path by lazy { PathParser().parsePathString(HRYVNIA).toPath() }

private fun DrawScope.hryvnia(center: Offset, height: Float, color: Color) {
    val k = height / 100f
    translate(center.x - HRYVNIA_WIDTH * k / 2, center.y - height / 2) { scale(k, k, Offset.Zero) { drawPath(hryvnia, color) } }
}

private val glossy = listOf(Color(0xFF9DFFB9), Color(0xFF00E155), Color(0xFF008F36))
private val deep = listOf(Color(0xFF00B944), Color(0xFF00702A))
private val pearl = listOf(Color.White, Color(0xFFCFD6D1))

@Composable
fun CashArt(art: Art, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    val glossy = remember(accent) { accent?.let { listOf(lerp(it, Color.White, 0.55f), it, lerp(it, Color.Black, 0.35f)) } ?: glossy }
    val deep = remember(accent) { accent?.let { listOf(lerp(it, Color.Black, 0.15f), lerp(it, Color.Black, 0.5f)) } ?: deep }
    CashArt(art, modifier, glossy, deep, accent?.let { lerp(it, Color.White, 0.65f) } ?: Color(0xFFB8FFCD))
}

@Composable
private fun CashArt(art: Art, modifier: Modifier, glossy: List<Color>, deep: List<Color>, shine: Color) = Canvas(modifier.aspectRatio(1f)) {
    val k = size.width / 80f
    scale(k, k, Offset.Zero) {
        val a = Brush.linearGradient(0f to glossy[0], 0.45f to glossy[1], 1f to glossy[2], start = Offset.Zero, end = Offset(80f, 80f))
        val b = Brush.verticalGradient(deep, 0f, 80f)
        val c = Brush.linearGradient(pearl, Offset.Zero, Offset(80f, 80f))
        fun bar(x: Float, y: Float, w: Float, h: Float, r: Float, brush: Brush) = drawRoundRect(brush, Offset(x, y), Size(w, h), CornerRadius(r))
        when (art) {
            Art.COIN -> {
                drawCircle(b, 30f, Offset(43f, 44f))
                drawCircle(a, 30f, Offset(36f, 40f))
                drawCircle(deep[1].copy(alpha = 0.35f), 22f, Offset(36f, 40f), style = Stroke(2.5f))
                hryvnia(Offset(36f, 40f), 23f, Color.White)
            }
            Art.JAR -> {
                val body = PathParser().parsePathString("M20 24h40c8 5 11 12 11 20v14c0 8-6 14-14 14H23C15 72 9 66 9 58V44c0-8 3-15 11-20z").toPath()
                drawPath(body, c)
                drawPath(PathParser().parsePathString("M9 46h62v12c0 8-6 14-14 14H23C15 72 9 66 9 58z").toPath(), a)
                drawOval(shine, Offset(9f, 41f), Size(62f, 10f))
                bar(18f, 9f, 44f, 15f, 6f, b)
            }
            Art.BARS -> { bar(8f, 42f, 18f, 30f, 7f, c); bar(31f, 26f, 18f, 46f, 7f, b); bar(54f, 8f, 18f, 64f, 7f, a) }
            Art.CALENDAR -> {
                bar(9f, 14f, 62f, 58f, 15f, c)
                drawPath(PathParser().parsePathString("M9 32V28c0-8 6-14 14-14h34c8 0 14 6 14 14v4z").toPath(), a)
                bar(22f, 6f, 8f, 16f, 4f, b); bar(50f, 6f, 8f, 16f, 4f, b)
                for (row in 0..1) for (col in 0..2) {
                    val at = Offset(26f + col * 15f, 45f + row * 14f)
                    if (row == 0 && col == 2) drawCircle(b, 5f, at) else if (row == 0 || col < 2) drawCircle(Color(0xFFB9C2BC), 5f, at)
                }
            }
        }
    }
}

/** A sum as large as the width allows. */
@Composable
fun BigSum(text: AnnotatedString, style: TextStyle, modifier: Modifier = Modifier, align: Alignment = Alignment.CenterStart) {
    @Suppress("NAME_SHADOWING") val text = text.veiled()
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier, contentAlignment = align) {
        val full = remember(text.text, style, constraints.maxWidth) { measurer.measure(text, style, softWrap = false, maxLines = 1).size.width }
        val k = (constraints.maxWidth.toFloat() / full.coerceAtLeast(1)).coerceAtMost(1f)
        BasicText(text, style = style.copy(fontSize = style.fontSize * (if (k < 1f) k * 0.98f else 1f)), maxLines = 1, softWrap = false)
    }
}

fun Modifier.cardGlow(color: Color, spread: Float = 0.72f) = drawBehind {
    val r = size.width * spread
    val at = Offset(size.width / 2, size.height * 0.62f)
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.34f), color.copy(alpha = 0f)), at, r), r, at)
}

/** A bank card lying at an angle, with an edge under it. With [lean] it turns after the phone and catches the light. */
@Composable
fun TiltedCard(tint: CardTint, modifier: Modifier = Modifier, tilt: Float = -6f, skin: (@Composable () -> Unit)? = null, lean: (() -> Offset)? = null, front: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    // Drawn flat first and turned as a finished picture: gradients drawn in perspective break on some GPUs.
    fun turned(side: Dp = 0.dp, down: Dp = 0.dp) = Modifier.graphicsLayer {
        val l = lean?.invoke()
        rotationZ = tilt
        translationX = -(l?.x ?: 0f) * side.toPx(); translationY = down.toPx()
        if (l != null) { rotationY = l.x * 17f; rotationX = -l.y * 11f; cameraDistance = 10f * density; compositingStrategy = CompositingStrategy.Offscreen }
    }.padding(if (lean != null) 1.dp else 0.dp)
    Box(modifier.aspectRatio(1.586f)) {
        Box(Modifier.matchParentSize().then(turned(5.dp, 5.dp)).clip(shape).background(tint.deep).background(Color(0x59000000)))
        Box(Modifier.matchParentSize().then(turned()).clip(shape).background(tint.brush)) {
            if (skin != null) skin() else Canvas(Modifier.fillMaxSize()) {
                hryvnia(Offset(size.width * 0.8f, size.height * 0.78f), size.height * 1.05f, tint.ink.copy(alpha = 0.09f))
            }
            if (lean != null) Canvas(Modifier.fillMaxSize()) {
                glare(lean())
                val r = CornerRadius(18.dp.toPx())
                drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.5f), Color.White.copy(alpha = 0.1f))), cornerRadius = r, style = Stroke(2.dp.toPx()))
            }
            front()
        }
    }
}

@Composable
fun CardChip(modifier: Modifier = Modifier) = Canvas(modifier.aspectRatio(1.3f)) {
    drawRoundRect(Color(0xFFE9EEE9), cornerRadius = CornerRadius(size.height * 0.2f))
    val c = Color(0x5904240F); val w = size.width * 0.03f
    for (x in listOf(0.3f, 0.7f)) drawLine(c, Offset(size.width * x, 0f), Offset(size.width * x, size.height), w)
    for (y in listOf(0.34f, 0.66f)) {
        drawLine(c, Offset(0f, size.height * y), Offset(size.width * 0.3f, size.height * y), w)
        drawLine(c, Offset(size.width * 0.7f, size.height * y), Offset(size.width, size.height * y), w)
    }
}

/** The app icon in one colour. */
val BrandMark: ImageVector by lazy {
    val ink = SolidColor(Color.Black)
    fun path(d: String) = PathParser().parsePathString(d).toNodes()
    ImageVector.Builder("monosync", 32.dp, 32.dp, 108f, 108f)
        .addPath(path("M28.63,44.77 A27,27 0 0,1 79.37,44.77"), stroke = ink, strokeLineWidth = 6.5f, strokeLineCap = StrokeCap.Round)
        .addPath(path("M81.42,50.41 L73.39,45.88 L84.67,41.78 Z"), fill = ink, stroke = ink, strokeLineWidth = 1.5f, strokeLineJoin = StrokeJoin.Round)
        .addPath(path("M79.37,63.23 A27,27 0 0,1 28.63,63.23"), stroke = ink, strokeLineWidth = 6.5f, strokeLineCap = StrokeCap.Round)
        .addPath(path("M26.58,57.59 L34.61,62.12 L23.33,66.22 Z"), fill = ink, stroke = ink, strokeLineWidth = 1.5f, strokeLineJoin = StrokeJoin.Round)
        .addPath(path(BRAND_M), fill = ink)
        .build()
}

private const val BRAND_M =
    "M61.36 44.93Q64.3 44.93 65.65 46.53Q67 48.12 67 51.78V61.12Q67 61.9 66.42 62.48Q65.84 63.07 65.05 63.07H62.62Q61.83 63.07 61.27 62" +
        ".48Q60.71 61.9 60.71 61.12V51.78Q60.71 50.61 60.36 50.2Q60.02 49.79 59.13 49.79Q58.45 49.79 57.85 50.24Q57.25 50.68 57.25 51.09V61" +
        ".12Q57.25 61.9 56.67 62.48Q56.09 63.07 55.3 63.07H52.87Q52.08 63.07 51.52 62.48Q50.96 61.9 50.96 61.12V51.78Q50.96 50.61 50.61 50." +
        "2Q50.27 49.79 49.38 49.79Q48.7 49.79 48.1 50.24Q47.5 50.68 47.5 51.09V61.12Q47.5 61.9 46.92 62.48Q46.34 63.07 45.55 63.07H42.95Q42" +
        ".16 63.07 41.58 62.48Q41 61.9 41 61.12V47.23Q41 46.44 41.58 45.86Q42.16 45.28 42.95 45.28H45.04Q45.86 45.28 46.44 45.84Q47.02 46.4" +
        "1 47.09 47.23L47.12 47.64Q47.12 47.67 47.16 47.67Q47.23 47.67 47.23 47.64Q48.15 46.37 49.43 45.65Q50.72 44.93 51.95 44.93Q53.52 44" +
        ".93 54.46 45.48Q55.4 46.03 56.26 47.47Q56.26 47.5 56.29 47.5Q56.36 47.5 56.39 47.47Q58.93 44.93 61.36 44.93Z"
