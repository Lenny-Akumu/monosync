package ua.monosync.ui.theme

import ua.monosync.R
import ua.monosync.common.Cash

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val LightFallback = lightColorScheme(
    primary = Color(0xFF4C662B), onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEDA3), onPrimaryContainer = Color(0xFF354E16),
    secondary = Color(0xFF586249), secondaryContainer = Color(0xFFDCE7C8), onSecondaryContainer = Color(0xFF404A33),
    tertiary = Color(0xFF386663), tertiaryContainer = Color(0xFFBCECE7), onTertiaryContainer = Color(0xFF1F4E4B),
    background = Color(0xFFF9FAEF), surface = Color(0xFFF9FAEF),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF3F4E9), surfaceContainer = Color(0xFFEEEFE3),
    surfaceContainerHigh = Color(0xFFE8E9DE), surfaceContainerHighest = Color(0xFFE2E3D8),
    onSurface = Color(0xFF1A1C16), onSurfaceVariant = Color(0xFF44483D), outline = Color(0xFF75796C), outlineVariant = Color(0xFFC5C8BA),
)

private val DarkFallback = darkColorScheme(
    primary = Color(0xFFB1D18A), onPrimary = Color(0xFF1F3701),
    primaryContainer = Color(0xFF354E16), onPrimaryContainer = Color(0xFFCDEDA3),
    secondary = Color(0xFFBFCBAD), secondaryContainer = Color(0xFF404A33), onSecondaryContainer = Color(0xFFDCE7C8),
    tertiary = Color(0xFFA0D0CB), tertiaryContainer = Color(0xFF1F4E4B), onTertiaryContainer = Color(0xFFBCECE7),
    background = Color(0xFF12140E), surface = Color(0xFF12140E),
    surfaceContainerLowest = Color(0xFF0C0F09), surfaceContainerLow = Color(0xFF1A1C16), surfaceContainer = Color(0xFF1E201A),
    surfaceContainerHigh = Color(0xFF282B24), surfaceContainerHighest = Color(0xFF33362E),
    onSurface = Color(0xFFE2E3D8), onSurfaceVariant = Color(0xFFC5C8BA), outline = Color(0xFF8F9285), outlineVariant = Color(0xFF44483D),
)

private val PremiumLight = lightColorScheme(
    primary = Color(0xFF00802F), onPrimary = Color.White,
    primaryContainer = Cash.Green, onPrimaryContainer = Cash.Ink,
    secondary = Color(0xFF3A3A3A), onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDEDED), onSecondaryContainer = Cash.Ink,
    tertiary = Color(0xFF00802F), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD9F9E4), onTertiaryContainer = Color(0xFF0B4A20),
    background = Color(0xFFF3F3F3), onBackground = Cash.Ink,
    surface = Color(0xFFF3F3F3), onSurface = Cash.Ink,
    surfaceVariant = Color(0xFFEDEDED), onSurfaceVariant = Color(0xFF6B6B6B),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFEDEDED), surfaceContainerHighest = Color(0xFFE4E4E4),
    outline = Color(0xFFB5B5B5), outlineVariant = Color(0xFFE6E6E6),
    error = Color(0xFFD92D20),
)

private val GlassLight = lightColorScheme(
    primary = Color(0xFF007AFF), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBFF), onPrimaryContainer = Color(0xFF003A7A),
    secondary = Color(0xFF3C3C43), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE9E9EE), onSecondaryContainer = Color(0xFF1C1C1E),
    tertiary = Color(0xFF34C759), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDDF6E3), onTertiaryContainer = Color(0xFF0B5A22),
    background = Color(0xFFF2F2F7), onBackground = Color.Black,
    surface = Color(0xFFF2F2F7), onSurface = Color.Black,
    surfaceVariant = Color(0xFFE9E9EE), onSurfaceVariant = Color(0xFF8A8A8E),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFE9E9EE), surfaceContainerHighest = Color(0xFFDDDDE2),
    outline = Color(0xFFC6C6C8), outlineVariant = Color(0xFFE5E5EA),
    error = Color(0xFFFF3B30),
)

private val GlassDark = darkColorScheme(
    primary = Color(0xFF0A84FF), onPrimary = Color.White,
    primaryContainer = Color(0xFF0A2A52), onPrimaryContainer = Color(0xFFB8D8FF),
    secondary = Color(0xFFD1D1D6), onSecondary = Color.Black,
    secondaryContainer = Color(0xFF2C2C2E), onSecondaryContainer = Color.White,
    tertiary = Color(0xFF30D158), onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF123A22), onTertiaryContainer = Color(0xFFB8F5C9),
    background = Color.Black, onBackground = Color.White,
    surface = Color.Black, onSurface = Color.White,
    surfaceVariant = Color(0xFF1C1C1E), onSurfaceVariant = Color(0xFF98989F),
    surfaceContainerLowest = Color(0xFF1C1C1E), surfaceContainerLow = Color(0xFF1C1C1E),
    surfaceContainer = Color(0xFF1C1C1E), surfaceContainerHigh = Color(0xFF2C2C2E), surfaceContainerHighest = Color(0xFF3A3A3C),
    outline = Color(0xFF545458), outlineVariant = Color(0xFF38383A),
    error = Color(0xFFFF453A),
)

private val PremiumDark = darkColorScheme(
    primary = Cash.Green, onPrimary = Color.Black,
    primaryContainer = Cash.Green, onPrimaryContainer = Color.Black,
    secondary = Color(0xFFD1D1D1), onSecondary = Color.Black,
    secondaryContainer = Color(0xFF2E2E2E), onSecondaryContainer = Color.White,
    tertiary = Cash.Green, onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF0E3A1D), onTertiaryContainer = Color(0xFFB8F5C9),
    background = Color.Black, onBackground = Color.White,
    surface = Color.Black, onSurface = Color.White,
    surfaceVariant = Color(0xFF1A1A1A), onSurfaceVariant = Color(0xFF9A9A9A),
    surfaceContainerLowest = Color(0xFF1A1A1A), surfaceContainerLow = Color(0xFF1A1A1A),
    surfaceContainer = Color(0xFF1A1A1A), surfaceContainerHigh = Color(0xFF2E2E2E), surfaceContainerHighest = Color(0xFF3A3A3A),
    outline = Color(0xFF5A5A5A), outlineVariant = Color(0xFF2E2E2E),
    error = Color(0xFFFF6B5E),
)

private val BentoScheme = darkColorScheme(
    primary = Color(0xFFC8F169), onPrimary = Color(0xFF111312),
    primaryContainer = Color(0xFFC8F169), onPrimaryContainer = Color(0xFF111312),
    secondary = Color(0xFF9CC9FF), onSecondary = Color(0xFF111312),
    secondaryContainer = Color(0xFF2A2E2B), onSecondaryContainer = Color(0xFFF2F3EE),
    tertiary = Color(0xFFFF9466), onTertiary = Color(0xFF111312),
    tertiaryContainer = Color(0xFF2A3320), onTertiaryContainer = Color(0xFFC8F169),
    background = Color(0xFF111312), surface = Color(0xFF111312),
    surfaceContainerLowest = Color(0xFF0B0D0C), surfaceContainerLow = Color(0xFF1C1F1D), surfaceContainer = Color(0xFF1C1F1D),
    surfaceContainerHigh = Color(0xFF242826), surfaceContainerHighest = Color(0xFF2A2E2B),
    onSurface = Color(0xFFF2F3EE), onSurfaceVariant = Color(0xFFA9AEA6), outline = Color(0xFF6E736C), outlineVariant = Color(0xFF3A3F3B),
    inverseSurface = Color(0xFFF2F3EE), inverseOnSurface = Color(0xFF111312),
)

object Bento {
    val Lime = Color(0xFFC8F169)
    val Sky = Color(0xFF9CC9FF)
    val Coral = Color(0xFFFF9466)
    val Graphite = Color(0xFF242826)
    val Ink = Color(0xFF111312)
    val Paper = Color(0xFFF2F3EE)
}

@Immutable
data class MoneyColors(val income: Color, val expense: Color, val transfer: Color, val warning: Color)

val LocalMoneyColors = staticCompositionLocalOf {
    MoneyColors(Color(0xFF2E6B3A), Color(0xFF1A1C16), Color(0xFF415F91), Color(0xFFBA1A1A))
}

private val base = Typography()

private val AppTypography = Typography(
    displayLarge = base.displayLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp),
    displayMedium = base.displayMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

private fun Typography.with(f: FontFamily) = Typography(
    displayLarge.copy(fontFamily = f), displayMedium.copy(fontFamily = f), displaySmall.copy(fontFamily = f),
    headlineLarge.copy(fontFamily = f), headlineMedium.copy(fontFamily = f), headlineSmall.copy(fontFamily = f),
    titleLarge.copy(fontFamily = f), titleMedium.copy(fontFamily = f), titleSmall.copy(fontFamily = f, fontWeight = FontWeight.SemiBold),
    bodyLarge.copy(fontFamily = f), bodyMedium.copy(fontFamily = f), bodySmall.copy(fontFamily = f),
    labelLarge.copy(fontFamily = f), labelMedium.copy(fontFamily = f), labelSmall.copy(fontFamily = f),
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

val Numbers = TextStyle(fontFeatureSettings = "tnum")

/** Rounded heavy face close to the mono wordmark (M PLUS Rounded 1c Black, OFL). */
val MonoRounded = FontFamily(Font(R.font.mono_rounded, FontWeight.Black))

val Onest = FontFamily(
    Font(R.font.onest_400, FontWeight.Normal), Font(R.font.onest_500, FontWeight.Medium),
    Font(R.font.onest_600, FontWeight.SemiBold), Font(R.font.onest_700, FontWeight.Bold),
)

private val CashTypography = AppTypography.with(Onest)

val Unbounded = FontFamily(Font(R.font.unbounded_bold, FontWeight.Bold))

@Immutable
data class Look(val bento: Boolean, val display: FontFamily, val premium: Boolean = false, val glass: Boolean = false)

val LocalLook = staticCompositionLocalOf { Look(false, MonoRounded) }

@Composable
fun MonoSyncTheme(dynamic: Boolean = true, bento: Boolean = false, premium: Boolean = false, glass: Boolean = false, dark: Boolean = bento || isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scheme = when {
        bento -> BentoScheme
        glass -> if (dark) GlassDark else GlassLight
        premium -> if (dark) PremiumDark else PremiumLight
        dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkFallback
        else -> LightFallback
    }
    val money = if (glass) {
        MoneyColors(if (dark) Color(0xFF30D158) else Color(0xFF248A3D), scheme.onSurface, scheme.primary, if (dark) Color(0xFFFF453A) else Color(0xFFFF3B30))
    } else if (premium) {
        MoneyColors(if (dark) Cash.Green else Color(0xFF00802F), scheme.onSurface, Color(0xFF5E9CFF), if (dark) Color(0xFFFF453A) else Color(0xFFD92D20))
    } else if (bento) {
        MoneyColors(Bento.Lime, scheme.onSurface, Bento.Sky, Bento.Coral)
    } else if (dark) {
        MoneyColors(Color(0xFF8FD89A), scheme.onSurface, Color(0xFFAAC7FF), Color(0xFFFFB4AB))
    } else {
        MoneyColors(Color(0xFF2E6B3A), scheme.onSurface, Color(0xFF415F91), Color(0xFFBA1A1A))
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalMoneyColors provides money, LocalLook provides Look(bento, if (bento) Unbounded else MonoRounded, premium, glass)) {
        MaterialTheme(colorScheme = scheme, typography = if (premium) CashTypography else AppTypography, shapes = AppShapes, content = content)
    }
}
