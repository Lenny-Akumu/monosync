package ua.monosync.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BeachAccess
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import ua.monosync.core.Jars

private val roads = listOf(0xFF1F84C9, 0xFF7C4DFF, 0xFF0F9384, 0xFFD1365E, 0xFFC2620E, 0xFF2E8B3D, 0xFFB0379B, 0xFF4F5BD5).map { Color(it) }

fun jarTint(index: Int): Color = roads[index.coerceAtLeast(0) % roads.size]

private val icons = listOf(
    "відпуст|подорож|мор|vacation|trip|travel" to Icons.Rounded.BeachAccess,
    "подушк|запас|резерв|emergency|reserve" to Icons.Rounded.Shield,
    "подарун|gift|свят" to Icons.Rounded.CardGiftcard,
    "ноут|телефон|комп|айфон|технік|laptop|phone|iphone|macbook" to Icons.Rounded.Devices,
    "авто|машин|car" to Icons.Rounded.DirectionsCar,
    "дім|дом|квартир|ремонт|оренд|home|rent" to Icons.Rounded.Home,
    "навчан|курс|універ|study" to Icons.Rounded.School,
    "зсу|донат|збір|допомог|donat" to Icons.Rounded.Favorite,
    "одяг|взутт|clothes" to Icons.Rounded.Checkroom,
    "кіт|кот|пес|собак|pet" to Icons.Rounded.Pets,
).map { (k, v) -> k.split('|') to v }

fun jarIcon(name: String): ImageVector {
    val words = Jars.title(name).lowercase().split(' ', '-', ',')
    return icons.firstOrNull { (keys, _) -> words.any { w -> keys.any(w::startsWith) } }?.second ?: Icons.Rounded.Savings
}

/** A wide bar filled up to [part]; the content is drawn in white over the filled side. */
@Composable
fun Road(part: Float, tint: Color, back: Color, shape: Shape, modifier: Modifier = Modifier, content: @Composable (over: Boolean) -> Unit) {
    Box(modifier.clip(shape).background(back)) {
        Box(Modifier.matchParentSize()) { content(false) }
        Box(
            Modifier.matchParentSize().clearAndSetSemantics {}.drawWithContent {
                val w = size.width * part.coerceIn(0f, 1f)
                clipRect(right = w) {
                    drawRect(Brush.horizontalGradient(listOf(lerp(tint, Color.Black, 0.55f), tint), endX = w.coerceAtLeast(1f)))
                    this@drawWithContent.drawContent()
                }
            },
        ) { content(true) }
    }
}
