package ua.monosync.widget

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.color.ColorProvider
import androidx.glance.unit.ColorProvider

/** Main colour of a widget; SYSTEM follows the wallpaper and the dark theme. */
enum class WidgetColor(val title: String, val main: Color) {
    SYSTEM("Як у системи", Color.Unspecified),
    GREEN("Зелений", Color(0xFF00A83E)),
    TEAL("Бірюзовий", Color(0xFF00897B)),
    BLUE("Синій", Color(0xFF1F6FFF)),
    VIOLET("Фіолетовий", Color(0xFF7C4DFF)),
    PINK("Рожевий", Color(0xFFE2457F)),
    RED("Червоний", Color(0xFFD92D20)),
    ORANGE("Помаранчевий", Color(0xFFE86A00)),
    YELLOW("Жовтий", Color(0xFFD9A400)),
    GRAPHITE("Графіт", Color(0xFF5B6460));

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

internal class Palette(
    val bg: ColorProvider?,
    val fg: ColorProvider,
    val muted: ColorProvider,
    val accent: ColorProvider,
    val onAccent: ColorProvider,
    val track: ColorProvider,
    val warn: ColorProvider,
    val trackAlpha: Float = 1f,
)

@Composable
internal fun palette(style: WidgetStyle, color: WidgetColor): Palette {
    val c = GlanceTheme.colors
    val m = color.main
    if (style == WidgetStyle.CLEAR) {
        // Lies on any wallpaper, so the text stays white in both themes.
        val accent = when {
            color != WidgetColor.SYSTEM -> lerp(m, Color.White, 0.45f)
            Build.VERSION.SDK_INT >= 31 -> Color(LocalContext.current.getColor(android.R.color.system_accent1_200))
            else -> Color(0xFFFFD500)
        }
        return Palette(
            null, ColorProvider(Color.White), ColorProvider(Color(0xDDFFFFFF)), ColorProvider(accent),
            ColorProvider(Color(0xFF101010)), ColorProvider(Color(0x55FFFFFF)), ColorProvider(Color(0xFFFF8A80)), trackAlpha = 0.33f,
        )
    }
    if (color == WidgetColor.SYSTEM) return when (style) {
        WidgetStyle.COLOR -> Palette(c.primaryContainer, c.onPrimaryContainer, c.onPrimaryContainer, c.primary, c.onPrimary, c.surface, c.error)
        else -> Palette(c.widgetBackground, c.onSurface, c.onSurfaceVariant, c.primary, c.onPrimary, c.secondaryContainer, c.error)
    }
    fun mix(day: Color, dayPart: Float, night: Color, nightPart: Float) = ColorProvider(day = lerp(day, m, dayPart), night = lerp(night, m, nightPart))
    val ink = Color(0xFF101211)
    val vivid = style == WidgetStyle.COLOR
    return Palette(
        bg = if (vivid) mix(Color.White, 0.26f, ink, 0.38f) else mix(Color.White, 0.05f, ink, 0.08f),
        fg = mix(ink, 0.12f, Color.White, 0.08f),
        muted = mix(ink, 0.45f, Color.White, 0.30f),
        accent = ColorProvider(day = lerp(m, ink, 0.18f), night = lerp(m, Color.White, 0.35f)),
        onAccent = ColorProvider(day = Color.White, night = ink),
        track = if (vivid) mix(Color.White, 0.06f, ink, 0.16f) else mix(Color.White, 0.18f, ink, 0.28f),
        warn = ColorProvider(day = Color(0xFFBA1A1A), night = Color(0xFFFFB4AB)),
    )
}
