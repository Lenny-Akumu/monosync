package ua.monosync.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import ua.monosync.core.SubIcon
import java.util.Base64

/** Turns picture bytes into a bitmap; each platform sets its own. */
var decodePicture: (ByteArray) -> ImageBitmap? = { null }

private val step = Regex("[a-zA-Z][^a-zA-Z]*")
private val number = Regex("[+-]?(?:\\d*\\.\\d+|\\d+)")

/** The parser reads "a1 1 0 01.5.5" wrong: arc flags may be glued to the next number. */
internal fun plainArcs(path: String): String = step.replace(path) { m ->
    if (m.value[0] != 'a' && m.value[0] != 'A') return@replace m.value
    val s = m.value
    val out = ArrayList<String>()
    var i = 1
    while (i < s.length) {
        if (s[i] == ' ' || s[i] == ',') { i++; continue }
        val n = if (out.size % 7 in 3..4) s[i].toString() else number.matchAt(s, i)?.value ?: return@replace s
        out += n
        i += n.length
    }
    s[0] + out.joinToString(" ")
}

private val endings = Regex("(\\.(com|io|net|org|ai|app|dev|co|me|eu|ua))?( (inc|ltd|llc|gmbh|bv|limited|corp))?\\.?$")
private val exact by lazy { moreBrands.flatMap { b -> b.words.map { it to b } }.toMap() }

fun brandOf(name: String): Brand? {
    val n = " " + name.lowercase().replace(Regex("[^\\p{L}\\p{N}.+]+"), " ").trim() + " "
    fun has(w: String): Boolean {
        val i = n.indexOf(w)
        return i > 0 && !n[i - 1].isLetterOrDigit() && !n[i + w.length].isLetterOrDigit()
    }
    if (n == " x ") return brands.first { it.id == "x" }
    brands.firstOrNull { b -> b.words.any(::has) }?.let { return it }
    // Everyday words count only as the whole name.
    val whole = n.trim().removePrefix("www.").replace(endings, "").trim()
    return exact[whole]
}

private fun loose(p: ImageBitmap): Boolean {
    val at = IntArray(1)
    return listOf(0 to 0, p.width - 1 to 0, 0 to p.height - 1, p.width - 1 to p.height - 1).any { (x, y) ->
        p.readPixels(at, x, y, 1, 1)
        val c = Color(at[0])
        c.alpha < 0.9f || (c.red > 0.94f && c.green > 0.94f && c.blue > 0.94f)
    }
}

fun brandById(id: String) = brands.firstOrNull { it.id == id } ?: moreBrands.firstOrNull { it.id == id }

@Composable
fun SubCircle(name: String, icon: String?, size: Dp, modifier: Modifier = Modifier, font: FontFamily? = null) {
    val i = remember(icon) { SubIcon.parse(icon) }
    val photo = remember(i.picture) { (i.photo ?: i.logo)?.let { p -> runCatching { decodePicture(Base64.getDecoder().decode(p)) }.getOrNull() } }
    val brand = remember(name, i) { if (i.letter || photo != null) null else i.brand?.let(::brandById) ?: brandOf(name) }
    // A logo on nothing or on white gets a white circle around it, a filled one takes the whole circle.
    val inset = remember(photo) { i.logo != null && photo != null && loose(photo) }
    val back = if (inset) Color.White else i.color?.let(Accent::parse) ?: brand?.let { Color(it.color) } ?: avatarTint(name)
    Box(modifier.size(size).clip(CircleShape).background(back), contentAlignment = Alignment.Center) {
        val path = brand?.path
        when {
            photo != null -> Image(photo, null, Modifier.fillMaxSize(if (inset) 0.62f else 1f), contentScale = if (inset) ContentScale.Fit else ContentScale.Crop)
            path != null -> {
                val shape = remember(path) { PathParser().parsePathString(plainArcs(path)).toPath() }
                val ink = Accent.ink(back)
                Canvas(Modifier.fillMaxSize()) {
                    val k = this.size.width * 0.54f / 24f
                    translate(this.size.width * 0.23f, this.size.height * 0.23f) { scale(k, k, Offset.Zero) { drawPath(shape, ink) } }
                }
            }
            else -> BasicText((brand?.title ?: name).trim().take(1).uppercase(), style = TextStyle(color = Accent.ink(back), fontWeight = FontWeight.Bold, fontSize = (size.value * 0.44f).sp, fontFamily = font))
        }
    }
}
