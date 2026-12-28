package ua.monosync.desktop

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import ua.monosync.common.Accent
import ua.monosync.common.Cash

enum class Style(val id: String, val title: String) {
    CLASSIC("classic", "Класичний"),
    BENTO("bento", "Бенто"),
    PREMIUM("premium", "Cash"),
    GLASS("glass", "Скло"),
    PANES("panes", "Три панелі");

    companion object { fun byId(id: String) = entries.firstOrNull { it.id == id } ?: PANES }
}

data class Pal(
    val bg: Color,
    val panel: Color,
    val panel2: Color,
    val ink: Color,
    val sub: Color,
    val line: Color,
    val accent: Color,
    val onAccent: Color,
    val good: Color,
    val bad: Color,
    val side: Color,
    val sideInk: Color,
    val sideSub: Color,
    val sideOn: Color,
    val sideOnInk: Color,
    val dark: Boolean,
    val radius: Int,
    val rail: Boolean = false,
    val glass: Boolean = false,
    val wash: List<Color> = emptyList(),
    val edge: Color = Color.Transparent,
    val pane: Color = Color.Transparent,
    val sheet: Color = if (dark) panel else Color.White,
    val link: Color = accent,
    val cash: Boolean = false,
) {
    val backdrop: Brush get() = if (wash.isEmpty()) SolidColor(bg) else Brush.linearGradient(wash)
}

enum class Mode(val id: String, val title: String) {
    STYLE("style", "Як у дизайні"), SYSTEM("system", "Як у системі"), LIGHT("light", "Світла"), DARK("dark", "Темна");

    fun dark(s: Style, system: Boolean, cash: String = Cash.TILES) = when (this) {
        STYLE -> s == Style.BENTO || s == Style.PREMIUM && cash == Cash.CARD
        SYSTEM -> system
        LIGHT -> false
        DARK -> true
    }

    companion object { fun byId(id: String) = entries.firstOrNull { it.id == id } ?: STYLE }
}

fun palFor(s: Style, dark: Boolean = s == Style.BENTO, accent: Color? = null): Pal = (if (dark) darkPal(s) else lightPal(s)).let { p -> if (accent == null) p else p.with(s, accent) }

/** The same design in another accent colour. */
private fun Pal.with(s: Style, c: Color): Pal {
    val text = Accent.readable(c, dark)
    val ink = Accent.ink(c)
    val soft = lerp(if (dark) panel else Color.White, c, if (dark) 0.34f else 0.2f)
    return copy(
        accent = c, onAccent = ink, link = text,
        sideOn = when (s) { Style.BENTO -> c; Style.CLASSIC, Style.PANES -> soft; else -> sideOn },
        sideOnInk = when (s) { Style.BENTO -> ink; Style.CLASSIC -> lerp(text, if (dark) Color.White else Color.Black, 0.35f); Style.GLASS -> text; else -> sideOnInk },
    )
}

private fun lightPal(s: Style): Pal = when (s) {
    Style.CLASSIC -> Pal(
        Color(0xFFF8FAF0), Color.White, Color(0xFFEEF0E4), Color(0xFF1A1C18), Color(0xFF5B6157), Color(0xFFE3E4DA),
        Color(0xFF4C662B), Color.White, Color(0xFF2E6B3A), Color(0xFFBA1A1A),
        Color(0xFFEEF0E4), Color(0xFF1A1C18), Color(0xFF5B6157), Color(0xFFD4E8C0), Color(0xFF0F2004), false, 24,
    )
    Style.BENTO -> Pal(
        Color(0xFFF1F3EC), Color.White, Color(0xFFE6E9DF), Color(0xFF151815), Color(0xFF5C625A), Color(0xFFDCE0D5),
        Color(0xFF3F6B00), Color(0xFFE4FFB0), Color(0xFF3F7D00), Color(0xFFC2410C),
        Color(0xFFF1F3EC), Color(0xFF151815), Color(0xFF5C625A), Color(0xFFC8F169), Color(0xFF111312), false, 30, rail = true,
    )
    Style.PREMIUM -> Pal(
        Color(0xFFF3F3F3), Color.White, Color(0xFFEDEDED), Cash.Ink, Color(0xFF6B6B6B), Color(0xFFE6E6E6),
        Cash.Green, Cash.Ink, Color(0xFF008A33), Color(0xFFD92D20),
        Color(0xFFF3F3F3), Cash.Ink, Color(0xFF6B6B6B), Color.White, Cash.Ink, false, 28, link = Color(0xFF00802F), cash = true,
    )
    Style.GLASS -> Pal(
        Color(0xFFEEF1F8), Color(0x8CFFFFFF), Color(0x66FFFFFF), Color.Black, Color(0xFF55555C), Color(0x1F3C3C43),
        Color(0xFF007AFF), Color.White, Color(0xFF248A3D), Color(0xFFD70015),
        Color(0x80FFFFFF), Color.Black, Color(0xFF3C3C43), Color(0xB3FFFFFF), Color(0xFF0040A8), false, 28, glass = true,
        wash = listOf(Color(0xFF8CD0FF), Color(0xFFE5C8FF), Color(0xFFFFD9A8)), edge = Color(0xB3FFFFFF), pane = Color(0x59FFFFFF), sheet = Color(0xF7FFFFFF),
    )
    Style.PANES -> Pal(
        Color.White, Color(0xFFF6F7F9), Color(0xFFF1F3F6), Color(0xFF16181D), Color(0xFF646B78), Color(0xFFE6E8EC),
        Color(0xFF3D5AFE), Color.White, Color(0xFF00875A), Color(0xFFD92D20),
        Color(0xFFF6F7F9), Color(0xFF16181D), Color(0xFF646B78), Color(0xFFE8ECFF), Color(0xFF16181D), false, 14,
    )
}

private fun darkPal(s: Style): Pal = when (s) {
    Style.CLASSIC -> Pal(
        Color(0xFF12140E), Color(0xFF1E211A), Color(0xFF2B2E25), Color(0xFFE3E4D9), Color(0xFFABAF9F), Color(0xFF31352B),
        Color(0xFFB1D18A), Color(0xFF1F3701), Color(0xFF8FD39A), Color(0xFFFFB4AB),
        Color(0xFF1A1D15), Color(0xFFE3E4D9), Color(0xFFABAF9F), Color(0xFF354E16), Color(0xFFCDEDA3), true, 24,
    )
    Style.BENTO -> Pal(
        Color(0xFF111312), Color(0xFF1C1F1D), Color(0xFF262A27), Color(0xFFF2F3EE), Color(0xFF9BA097), Color(0xFF2A2E2B),
        Color(0xFFC8F169), Color(0xFF111312), Color(0xFFC8F169), Color(0xFFFF9466),
        Color(0xFF111312), Color(0xFFF2F3EE), Color(0xFF8E938C), Color(0xFFC8F169), Color(0xFF111312), true, 30, rail = true,
    )
    Style.PREMIUM -> Pal(
        Cash.Night, Cash.Panel, Cash.Button, Color.White, Cash.Quiet, Cash.Line,
        Cash.Green, Color.Black, Cash.Green, Color(0xFFFF7A6E),
        Cash.Night, Color.White, Cash.Quiet, Cash.Button, Color.White, true, 28, cash = true,
    )
    Style.GLASS -> Pal(
        Color(0xFF0B0F1A), Color(0x24FFFFFF), Color(0x24FFFFFF), Color.White, Color(0xFFC9CAD6), Color(0x2EFFFFFF),
        Color(0xFF0A7CFF), Color.White, Color(0xFF4BE07A), Color(0xFFFF8A80),
        Color(0x24FFFFFF), Color.White, Color(0xFFC9CAD6), Color(0x3DFFFFFF), Color(0xFFB9DBFF), true, 28, glass = true,
        wash = listOf(Color(0xFF10264A), Color(0xFF2F1D55), Color(0xFF4A2530)), edge = Color(0x2EFFFFFF), pane = Color(0x33000000), sheet = Color(0xFF1D2030),
    )
    Style.PANES -> Pal(
        Color(0xFF0F1115), Color(0xFF181B21), Color(0xFF232831), Color(0xFFECEEF2), Color(0xFF9BA3B1), Color(0xFF2A2F39),
        Color(0xFF8297FF), Color(0xFF0B1030), Color(0xFF3CCB8E), Color(0xFFFF7A6E),
        Color(0xFF14171C), Color(0xFFECEEF2), Color(0xFF9BA3B1), Color(0xFF27315E), Color(0xFFECEEF2), true, 14,
    )
}

val Onest = FontFamily(
    Font("font/onest_400.ttf", FontWeight.Normal), Font("font/onest_500.ttf", FontWeight.Medium),
    Font("font/onest_600.ttf", FontWeight.SemiBold), Font("font/onest_700.ttf", FontWeight.Bold),
)
val MonoRounded = FontFamily(Font("font/mono_rounded.ttf", FontWeight.Black))

val LocalPal = staticCompositionLocalOf { palFor(Style.PANES) }

/** Card looks: index stored in Account.color, -1 picks one by position. */
val cardLooks: List<Pair<String, List<Color>>> = listOf(
    "Графіт" to listOf(Color(0xFF2C2C2E), Color(0xFF0B0B0C)),
    "Синя" to listOf(Color(0xFF0A6FE0), Color(0xFF4B49C8)),
    "Захід" to listOf(Color(0xFFC2410C), Color(0xFFBE123C)),
    "М'ята" to listOf(Color(0xFF0F766E), Color(0xFF1D4ED8)),
    "Фіолет" to listOf(Color(0xFF7E22CE), Color(0xFFBE185D)),
    "Лайм" to listOf(Color(0xFF65A30D), Color(0xFF166534)),
    "Пісок" to listOf(Color(0xFFB45309), Color(0xFF78350F)),
    "Сталь" to listOf(Color(0xFF475569), Color(0xFF1E293B)),
    "Жовто-блакитна" to listOf(Color(0xFF1D4ED8), Color(0xFFCA8A04)),
    "Рожева" to listOf(Color(0xFFDB2777), Color(0xFF9D174D)),
)

fun lookOf(a: Account, index: Int): List<Color> =
    cardLooks[(if (a.color in cardLooks.indices) a.color else defaultLook(a, index)) % cardLooks.size].second

private fun defaultLook(a: Account, index: Int) = if (a.isJar) (3 + index) % cardLooks.size else when (a.type) {
    "black" -> if (a.currency == 980) 0 else 2
    "white" -> 1
    "platinum" -> 7
    "iron" -> 7
    "fop" -> 3
    "yellow" -> 6
    else -> index % cardLooks.size
}

fun cardBrush(a: Account, index: Int) = Brush.linearGradient(lookOf(a, index))
