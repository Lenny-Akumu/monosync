package ua.monosync.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import ua.monosync.core.Veil

/** Sums are drawn as dots while [on]; the data stays as it is. */
object Hush {
    var on by mutableStateOf(false)
    var keep: (Boolean) -> Unit = {}

    fun set(v: Boolean) { on = v; keep(v) }
    fun toggle() = set(!on)
}

fun String.veiled(): String = if (Hush.on) Veil.text(this) else this
fun String.veiledNumber(): String = if (Hush.on) Veil.all(this) else this
fun AnnotatedString.veiled(): AnnotatedString {
    val cuts = if (Hush.on) Veil.ranges(text) else return this
    if (cuts.isEmpty()) return this
    val from = this
    return buildAnnotatedString {
        var at = 0
        cuts.forEach { append(from.subSequence(at, it.first)); append(Veil.DOTS); at = it.last + 1 }
        append(from.subSequence(at, from.length))
    }
}

class Hold(val tap: () -> Unit, val long: () -> Unit)

/** What the card under a sum does on a tap and on a long press. */
val LocalHold = compositionLocalOf<Hold?> { null }

/** Two taps on a sum hide or show all of them, one tap goes to the card. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.hushTap(): Modifier {
    val hold = LocalHold.current
    return combinedClickable(
        remember { MutableInteractionSource() }, null,
        onLongClick = hold?.long, onDoubleClick = Hush::toggle, onClick = { hold?.tap?.invoke() },
    )
}

@Composable
internal fun BasicText(
    text: String, modifier: Modifier = Modifier, style: TextStyle = TextStyle.Default, onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    overflow: TextOverflow = TextOverflow.Clip, softWrap: Boolean = true, maxLines: Int = Int.MAX_VALUE, minLines: Int = 1,
) = androidx.compose.foundation.text.BasicText(text.veiled(), modifier, style, onTextLayout, overflow, softWrap, maxLines, minLines)

@Composable
internal fun BasicText(
    text: AnnotatedString, modifier: Modifier = Modifier, style: TextStyle = TextStyle.Default, onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    overflow: TextOverflow = TextOverflow.Clip, softWrap: Boolean = true, maxLines: Int = Int.MAX_VALUE, minLines: Int = 1,
) = androidx.compose.foundation.text.BasicText(text.veiled(), modifier, style, onTextLayout, overflow, softWrap, maxLines, minLines)
