package ua.monosync.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.launch
import ua.monosync.ui.theme.LocalLook

class FinancePage(val route: String, val label: String, val icon: ImageVector)

val financePages = listOf(
    FinancePage("transactions", "Операції", Icons.AutoMirrored.Rounded.ReceiptLong),
    FinancePage("accounts", "Картки", Icons.Rounded.CreditCard),
    FinancePage("subscriptions", "Підписки", Icons.Rounded.EventRepeat),
    FinancePage("budgets", "Бюджети", Icons.Rounded.DonutLarge),
    FinancePage("jars", "Банки", Icons.Rounded.Savings),
    FinancePage("loans", "Кредити", Icons.Rounded.Payments),
    FinancePage("banks", "Мої банки", Icons.Rounded.AccountBalance),
    FinancePage("categories", "Категорії", Icons.Rounded.Category),
)

/** Room taken by the menus at the bottom of a page in "Фінанси"; null for a page opened on its own. */
val LocalFinance = compositionLocalOf<Dp?> { null }

/** The small menu of "Фінанси" over the main one, in the material of the chosen design. */
@Composable
fun FinanceMenu(selected: String?, onSelect: (String) -> Unit, modifier: Modifier = Modifier, backdrop: Backdrop? = null, back: Color = Color.Transparent) {
    val scheme = MaterialTheme.colorScheme
    val look = LocalLook.current
    val pill = when { backdrop != null -> scheme.onSurface.copy(alpha = 0.13f); look.bento -> scheme.primary; look.premium -> scheme.inverseSurface; else -> scheme.secondaryContainer }
    val onPill = when { backdrop != null -> scheme.onSurface; look.bento -> scheme.onPrimary; look.premium -> scheme.inverseOnSurface; else -> scheme.onSecondaryContainer }
    val scroll = rememberScrollState()
    val places = remember { mutableStateMapOf<String, Pair<Float, Float>>() }
    val left = remember { Animatable(-1f) }
    val width = remember { Animatable(0f) }
    val place = places[selected]
    LaunchedEffect(place) {
        val (x, w) = place ?: return@LaunchedEffect
        val ease = tween<Float>(300, easing = FastOutSlowInEasing)
        launch { scroll.animateScrollTo((x + w / 2 - scroll.viewportSize / 2).toInt().coerceIn(0, scroll.maxValue), ease) }
        if (left.value < 0) { left.snapTo(x); width.snapTo(w) } else { launch { left.animateTo(x, ease) }; width.animateTo(w, ease) }
    }
    Box(modifier.fillMaxWidth().then(if (backdrop != null) Modifier.glass(backdrop) else Modifier.background(back)).height(if (backdrop != null) 52.dp else 50.dp).clip(CircleShape), Alignment.CenterStart) {
        Row(
            Modifier.horizontalScroll(scroll).padding(horizontal = if (backdrop != null) 5.dp else 10.dp).drawBehind {
                if (left.value >= 0) drawRoundRect(pill, Offset(left.value, 0f), Size(width.value, size.height), CornerRadius(size.height / 2))
            },
            Arrangement.spacedBy(2.dp), Alignment.CenterVertically,
        ) {
            financePages.forEach { p ->
                val on = p.route == selected
                val ink by animateColorAsState(if (on) onPill else scheme.onSurfaceVariant, tween(220), label = "ink")
                Row(
                    Modifier.onPlaced { c -> c.boundsInParent().let { places[p.route] = it.left to it.width } }.height(42.dp).clip(CircleShape)
                        .selectable(on, role = Role.Tab) { onSelect(p.route) }.padding(horizontal = 14.dp),
                    Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
                ) {
                    Icon(p.icon, null, Modifier.size(18.dp), tint = ink)
                    Text(p.label, color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}
