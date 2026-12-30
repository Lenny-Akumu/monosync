package ua.monosync.ui.components

import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import ua.monosync.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

private const val NOTION_PATH =
    "M4.459 4.208c.746.606 1.026.56 2.428.466l13.215-.793c.28 0 .047-.28-.046-.326L17.86 1.968c-.42-.326-.981-.7-2.055-.607" +
        "L3.01 2.295c-.466.046-.56.28-.374.466zm.793 3.08v13.904c0 .747.373 1.027 1.214.98l14.523-.84c.841-.046.935-.56.935-1.167" +
        "V6.354c0-.606-.233-.933-.748-.887l-15.177.887c-.56.047-.747.327-.747.933zm14.337.745c.093.42 0 .84-.42.888l-.7.14v10.264" +
        "c-.608.327-1.168.514-1.635.514-.748 0-.935-.234-1.495-.933l-4.577-7.186v6.952L12.21 19s0 .84-1.168.84l-3.222.186" +
        "c-.093-.186 0-.653.327-.746l.84-.233V9.854L7.822 9.76c-.094-.42.14-1.026.793-1.073l3.456-.233 4.764 7.279v-6.44" +
        "l-1.215-.139c-.093-.514.28-.887.747-.933zM1.936 1.035l13.31-.98c1.634-.14 2.055-.047 3.082.7l4.249 2.986" +
        "c.7.513.934.653.934 1.213v16.378c0 1.026-.373 1.634-1.68 1.726l-15.458.934c-.98.047-1.448-.093-1.962-.747" +
        "l-3.129-4.06c-.56-.747-.793-1.306-.793-1.96V2.667c0-.839.374-1.54 1.447-1.632z"

val NotionLogo: ImageVector by lazy {
    ImageVector.Builder("Notion", 24.dp, 24.dp, 24f, 24f)
        .addPath(PathParser().parsePathString(NOTION_PATH).toNodes(), fill = SolidColor(Color.Black))
        .build()
}

/** Single-line label that shrinks instead of wrapping, for big system font sizes. */
@Composable
fun FitText(text: String, style: TextStyle = MaterialTheme.typography.labelMedium, modifier: Modifier = Modifier) {
    var scale by remember(text, ua.monosync.common.Hush.on) { mutableFloatStateOf(1f) }
    Text(
        text,
        maxLines = 1,
        softWrap = false,
        style = style.copy(fontSize = style.fontSize * scale),
        modifier = modifier.widthIn(max = 120.dp),
        onTextLayout = { if (it.hasVisualOverflow && scale > 0.55f) scale -= 0.07f },
    )
}

@Composable
fun FitLine(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    var scale by remember(text, ua.monosync.common.Hush.on) { mutableFloatStateOf(1f) }
    Text(
        text,
        maxLines = 1,
        softWrap = false,
        style = style.copy(fontSize = style.fontSize * scale),
        modifier = modifier,
        onTextLayout = { if (it.hasVisualOverflow && scale > 0.5f) scale -= 0.06f },
    )
}
