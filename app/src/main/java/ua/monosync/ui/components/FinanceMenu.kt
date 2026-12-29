package ua.monosync.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import kotlin.math.abs
import ua.monosync.i18n.tr
import ua.monosync.ui.theme.LocalLook

class FinancePage(val route: String, val label: String, val icon: ImageVector)

val financePages = listOf(
    FinancePage("transactions", "Операції", Icons.AutoMirrored.Rounded.ReceiptLong),
    FinancePage("accounts", "Картки", Icons.Rounded.CreditCard),
    FinancePage("subscriptions", "Підписки", Icons.Rounded.EventRepeat),
    FinancePage("jars", "Банки", Icons.Rounded.Savings),
    FinancePage("loans", "Кредити", Icons.Rounded.Payments),
)

/** Room taken by the menus at the bottom of a page in "Фінанси"; null for a page opened on its own. */
val LocalFinance = compositionLocalOf<Dp?> { null }

/** The small menu of "Фінанси" over the main one: icons, and the name only beside the open page. It never scrolls. */
@Composable
fun FinanceMenu(selected: String?, onSelect: (String) -> Unit, modifier: Modifier = Modifier, backdrop: Backdrop? = null, back: Color = Color.Transparent) {
    val scheme = MaterialTheme.colorScheme
    val look = LocalLook.current
    val pill = when { backdrop != null -> scheme.onSurface.copy(alpha = 0.13f); look.bento || look.premium -> scheme.primary; else -> scheme.secondaryContainer }
    val onPill = when { backdrop != null -> scheme.onSurface; look.bento || look.premium -> scheme.onPrimary; else -> scheme.onSecondaryContainer }
    val rest = if (backdrop != null) scheme.onSurface.copy(alpha = 0.7f) else scheme.onSurfaceVariant
    val index = financePages.indexOfFirst { it.route == selected }.coerceAtLeast(0)
    val at by animateFloatAsState(index.toFloat(), spring(0.85f, 380f), label = "page")
    val frame = if (backdrop != null) modifier.fillMaxWidth().glass(backdrop)
    else modifier.fillMaxWidth().background(back).padding(start = 14.dp, end = 14.dp, top = 8.dp).widthIn(max = 640.dp).clip(CircleShape).background(scheme.onSurface.copy(alpha = 0.06f))
    BoxWithConstraints(frame.padding(5.dp).height(42.dp)) {
        val all = maxWidth
        val gap = 2.dp
        val n = financePages.size
        val room = all - gap * (n - 1)
        val named = all >= 270.dp
        val small = when { !named || all >= 540.dp -> room / n; all >= 320.dp -> 48.dp; else -> 40.dp }
        val open = room - small * (n - 1)
        Box(Modifier.offset { IntOffset(((small + gap) * at).roundToPx(), 0) }.size(open, 42.dp).clip(CircleShape).background(pill))
        Row(Modifier.fillMaxHeight(), Arrangement.spacedBy(gap)) {
            financePages.forEachIndexed { i, p ->
                val near = (1f - abs(at - i)).coerceIn(0f, 1f)
                val ink = lerp(rest, onPill, near)
                val shown = if (all >= 540.dp) 1f else if (named) near else 0f
                val name = tr(p.label)
                // A ripple keeps the size of the narrow icon it started on, so the whole button is lit instead.
                val touch = remember { MutableInteractionSource() }
                val pressed by touch.collectIsPressedAsState()
                val light by animateFloatAsState(if (pressed) 0.14f else 0f, tween(if (pressed) 60 else 260), label = "press")
                Row(
                    Modifier.width(small + (open - small) * near).fillMaxHeight().clip(CircleShape).drawBehind { if (light > 0f) drawRect(ink, alpha = light) }
                        .selectable(i == index, touch, null, role = Role.Tab) { if (i != index) onSelect(p.route) },
                    Arrangement.Center, Alignment.CenterVertically,
                ) {
                    Icon(p.icon, if (shown < 0.5f) name else null, Modifier.size(20.dp), tint = ink)
                    if (shown > 0.4f) Text(name, Modifier.padding(start = 7.dp).alpha((shown - 0.4f) / 0.6f), color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
