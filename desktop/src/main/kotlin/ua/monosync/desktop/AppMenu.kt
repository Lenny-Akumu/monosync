package ua.monosync.desktop

import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.ContextMenuRepresentation
import androidx.compose.foundation.ContextMenuState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/** A right-click entry with a picture; [bad] is for the ones that take something away. */
class MenuItem(label: String, val icon: ImageVector? = null, val bad: Boolean = false, onClick: () -> Unit) : ContextMenuItem(label, onClick)

/** Right-click menus drawn like the rest of the app. */
object AppMenu : ContextMenuRepresentation {
    @Composable
    override fun Representation(state: ContextMenuState, items: () -> List<ContextMenuItem>) {
        val open = state.status as? ContextMenuState.Status.Open ?: return
        val close = { state.status = ContextMenuState.Status.Closed }
        val at = open.rect.center
        Popup(remember(at) { Near(IntOffset(at.x.toInt(), at.y.toInt())) }, onDismissRequest = close, properties = PopupProperties(focusable = true)) {
            val list = items()
            if (list.isEmpty()) androidx.compose.runtime.LaunchedEffect(Unit) { close() } else MenuBody(list, close)
        }
    }
}

@Composable
fun MenuBody(items: List<ContextMenuItem>, close: () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.padding(6.dp).shadow(18.dp, shape).clip(shape).background(p.sheet.compositeOver(p.bg)).border(1.dp, p.line, shape).padding(6.dp)
            .width(IntrinsicSize.Max).widthIn(min = 190.dp, max = 340.dp).verticalScroll(rememberScrollState()),
    ) {
        items.forEach { i ->
            val source = remember { MutableInteractionSource() }
            val over by source.collectIsHoveredAsState()
            val m = i as? MenuItem
            val ink = if (m?.bad == true) p.bad else p.ink
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (over) p.panel2 else p.panel2.copy(alpha = 0f)).hoverable(source).clickable { close(); i.onClick() }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                m?.icon?.let { Icon(it, null, tint = if (m.bad) p.bad else p.sub, modifier = Modifier.size(18.dp)) }
                T(i.label, color = ink, size = 14.sp)
            }
        }
    }
}

private class Near(private val at: IntOffset) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset(
        (anchorBounds.left + at.x).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
        (anchorBounds.top + at.y).coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)),
    )
}
