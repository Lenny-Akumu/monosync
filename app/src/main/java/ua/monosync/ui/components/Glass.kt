package ua.monosync.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.catalog.LiquidBottomTab
import com.kyant.backdrop.catalog.LiquidBottomTabs
import com.kyant.backdrop.catalog.LiquidButton
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

@Composable
fun glassTint(): Color {
    val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    return if (light) Color.White.copy(alpha = 0.35f) else Color(0xFF1C1C1E).copy(alpha = 0.4f)
}

/** Static liquid glass under any content, refracting [backdrop]. */
@Composable
fun Modifier.glass(backdrop: Backdrop, shape: Shape = CircleShape, tint: Color = glassTint(), depth: Float = 1f): Modifier =
    drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(4f.dp.toPx())
            lens(16f.dp.toPx() * depth, 28f.dp.toPx() * depth)
        },
        onDrawSurface = { drawRect(tint) },
    )

@Composable
fun GlassIcon(backdrop: Backdrop, icon: ImageVector, label: String, onClick: () -> Unit, tint: Color = MaterialTheme.colorScheme.onSurface) {
    LiquidButton(onClick = onClick, backdrop = backdrop, surfaceColor = glassTint(), height = 48.dp, horizontalPadding = 0.dp, modifier = Modifier.size(48.dp)) {
        Icon(icon, label, tint = tint)
    }
}

@Composable
fun GlassPill(backdrop: Backdrop, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    LiquidButton(onClick = onClick, backdrop = backdrop, surfaceColor = glassTint(), height = 52.dp, modifier = modifier) {
        Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

class GlassTab(val label: String, val icon: ua.monosync.common.MenuIcon)

/** iOS-style floating tab bar with a draggable glass selection, plus an optional round action next to it. */
@Composable
fun GlassTabBar(
    backdrop: Backdrop,
    tabs: List<GlassTab>,
    selected: () -> Int,
    onSelect: (Int) -> Unit,
    action: ImageVector?,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fg = MaterialTheme.colorScheme.onSurface
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        LiquidBottomTabs(
            selectedTabIndex = selected,
            onTabSelected = onSelect,
            backdrop = backdrop,
            tabsCount = tabs.size,
            modifier = Modifier.weight(1f),
        ) {
            tabs.forEachIndexed { i, tab ->
                LiquidBottomTab(onClick = { onSelect(i) }) {
                    val on by androidx.compose.animation.core.animateFloatAsState(if (selected() == i) 1f else 0f, label = "tab")
                    ua.monosync.common.MenuMark(tab.icon, on, fg)
                    FitText(tab.label, MaterialTheme.typography.labelSmall.copy(color = fg, fontSize = 10.sp), Modifier.padding(horizontal = 2.dp))
                }
            }
        }
        if (action != null) {
            LiquidButton(onClick = onAction, backdrop = backdrop, surfaceColor = glassTint(), height = 64.dp, horizontalPadding = 0.dp, modifier = Modifier.size(64.dp)) {
                Icon(action, actionLabel, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            }
        }
    }
}

/** A capsule of glass holding several plain icon buttons, like the iOS 26 toolbars. */
@Composable
fun GlassGroup(backdrop: Backdrop, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Box(modifier.glass(backdrop).height(48.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, content = content)
    }
}
