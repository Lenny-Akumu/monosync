package ua.monosync.desktop

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

enum class Style(val id: String, val title: String) {
    CLASSIC("classic", "Класичний"),
    BENTO("bento", "Бенто"),
    PREMIUM("premium", "Преміум"),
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
)

fun palFor(s: Style): Pal = when (s) {
    Style.CLASSIC -> Pal(
        Color(0xFFF8FAF0), Color.White, Color(0xFFEEF0E4), Color(0xFF1A1C18), Color(0xFF5B6157), Color(0xFFE3E4DA),
        Color(0xFF4C662B), Color.White, Color(0xFF2E6B3A), Color(0xFFBA1A1A),
        Color(0xFFEEF0E4), Color(0xFF1A1C18), Color(0xFF5B6157), Color(0xFFD4E8C0), Color(0xFF0F2004), false, 24,
    )
    Style.BENTO -> Pal(
        Color(0xFF111312), Color(0xFF1C1F1D), Color(0xFF262A27), Color(0xFFF2F3EE), Color(0xFF9BA097), Color(0xFF2A2E2B),
        Color(0xFFC8F169), Color(0xFF111312), Color(0xFFC8F169), Color(0xFFFF9466),
        Color(0xFF111312), Color(0xFFF2F3EE), Color(0xFF8E938C), Color(0xFFC8F169), Color(0xFF111312), true, 30, rail = true,
    )
    Style.PREMIUM -> Pal(
        Color.White, Color(0xFFF6F6F4), Color(0xFFEFEFEC), Color(0xFF111111), Color(0xFF6B6B66), Color(0xFFEFEFEC),
        Color(0xFF111111), Color.White, Color(0xFF18B04A), Color(0xFFD92D20),
        Color(0xFF1A1412), Color.White, Color(0xB3FFFFFF), Color(0x24FFFFFF), Color.White, false, 24,
    )
    Style.GLASS -> Pal(
        Color(0xFFEEF1F8), Color(0x8CFFFFFF), Color(0x66FFFFFF), Color.Black, Color(0xFF55555C), Color(0x1F3C3C43),
        Color(0xFF007AFF), Color.White, Color(0xFF248A3D), Color(0xFFD70015),
        Color(0x80FFFFFF), Color.Black, Color(0xFF3C3C43), Color(0xB3FFFFFF), Color(0xFF0040A8), false, 28, glass = true,
    )
    Style.PANES -> Pal(
        Color.White, Color(0xFFF6F7F9), Color(0xFFF1F3F6), Color(0xFF16181D), Color(0xFF646B78), Color(0xFFE6E8EC),
        Color(0xFF3D5AFE), Color.White, Color(0xFF00875A), Color(0xFFD92D20),
        Color(0xFFF6F7F9), Color(0xFF16181D), Color(0xFF646B78), Color(0xFFE8ECFF), Color(0xFF16181D), false, 14,
    )
}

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
