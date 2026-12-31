package ua.monosync.ui.screens

import androidx.compose.material.icons.rounded.ScreenRotation
import android.os.Build
import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ua.monosync.common.Accent
import ua.monosync.common.AccentPicker
import ua.monosync.common.Cash
import ua.monosync.ui.theme.pickerInk
import ua.monosync.ui.theme.styleAccent
import ua.monosync.ui.theme.systemAccent
import ua.monosync.data.AppSettings
import ua.monosync.data.CardStyle
import ua.monosync.data.HomeStyle
import ua.monosync.ui.components.GroupDivider
import ua.monosync.ui.components.Group
import ua.monosync.ui.components.SectionLabel
import ua.monosync.ui.components.SettingRow
import ua.monosync.ui.components.Text
import ua.monosync.ui.components.UiScale

private val Lime = Color(0xFFC8F169)
private val Graphite = Color(0xFF1C1F1D)
private val Ink = Color(0xFF111312)

@Composable
fun AppearanceScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onHomeStyle: (String) -> Unit,
    onCardStyle: (String) -> Unit,
    onCashLook: (String) -> Unit,
    onAccent: (String) -> Unit,
    onDynamicColor: (Boolean) -> Unit,
    onSnow: (Boolean) -> Unit,
    onLogos: (Boolean) -> Unit = {},
    onLite: (Boolean) -> Unit = {},
    onCardLean: (Boolean) -> Unit,
    onWinterIcon: (Boolean) -> Unit,
) {
    val bento = settings.homeStyle == HomeStyle.BENTO
    SubScreen("Оформлення", onBack) {
        SectionLabel("Стиль")
        StyleChoice(settings, onHomeStyle)
        Spacer(Modifier.height(8.dp))
        if (settings.homeStyle == HomeStyle.GLASS) {
            Hint("Скло в стилі iPhone: картки гаманцем, плаваюча скляна панель вкладок і кнопки, що заломлюють усе під собою. Повний ефект заломлення працює на Android 13 і новіших, на старіших скло просто розмите.")
            Spacer(Modifier.height(8.dp))
        } else if (settings.homeStyle == HomeStyle.PREMIUM) {
            SectionLabel("Вигляд Cash")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                Choice(Modifier.weight(1f), "Світлі плитки", settings.cashLook == Cash.TILES, { onCashLook(Cash.TILES) }, 150) { cashPic(false) }
                Choice(Modifier.weight(1f), "Чорний з карткою", settings.cashLook == Cash.CARD, { onCashLook(Cash.CARD) }, 150) { cashPic(true) }
            }
            Spacer(Modifier.height(8.dp))
        } else {
        SectionLabel("Картки на головній")
        val dark = bento
        CardStyle.all.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                pair.forEach { id ->
                    val shown = CardStyle.resolve(id, bento)
                    Choice(Modifier.weight(1f), CardStyle.title(id), settings.cardStyle == id, { onCardStyle(id) }, 88) { cardPic(shown, dark) }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        }
        SectionLabel("Масштаб інтерфейсу")
        Group {
            val activity = LocalContext.current as? Activity
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                UiScale.steps.forEach { n ->
                    FilterChip(n == UiScale.now, { activity?.let { UiScale.set(it, n) } }, { Text("$n%", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, maxLines = 1, softWrap = false) }, Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        SectionLabel("Акцентний колір")
        Group {
            AccentPicker(settings.accent, styleAccent(), systemAccent(), pickerInk(), Modifier.padding(horizontal = 12.dp, vertical = 16.dp), onAccent)
        }
        Spacer(Modifier.height(8.dp))
        SectionLabel("Ефекти й іконка")
        Group {
            if (settings.homeStyle == HomeStyle.CLASSIC && settings.accent == Accent.STYLE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SettingRow(
                    Icons.Rounded.Palette, "Кольори зі шпалер", "Material You, як у системних застосунках Pixel",
                    trailing = { Switch(checked = settings.dynamicColor, onCheckedChange = onDynamicColor) },
                    onClick = { onDynamicColor(!settings.dynamicColor) },
                )
                GroupDivider()
            }
            if (settings.homeStyle == HomeStyle.PREMIUM) {
                SettingRow(
                    Icons.Rounded.ScreenRotation, "Картка за нахилом", "Картка на головній повертається слідом за телефоном і відблискує",
                    trailing = { Switch(checked = settings.cardLean, onCheckedChange = onCardLean) },
                    onClick = { onCardLean(!settings.cardLean) },
                )
                GroupDivider()
            }
            SettingRow(
                Icons.Rounded.Storefront, "Логотипи магазинів", "Для всіх операцій, і старих теж. Передається лише адреса сайту магазину, а невідомий підкаже ШІ",
                trailing = { Switch(checked = settings.logos, onCheckedChange = onLogos) },
                onClick = { onLogos(!settings.logos) },
            )
            GroupDivider()
            SettingRow(
                Icons.Rounded.Speed, "Легкий режим", "Менше анімацій і пам'яті, щоб слабкий телефон не гальмував. На таких вмикається сам",
                trailing = { Switch(checked = settings.lite, onCheckedChange = onLite) },
                onClick = { onLite(!settings.lite) },
            )
            GroupDivider()
            SettingRow(
                Icons.Rounded.AcUnit, "Сніг", "Легкий сніг поверх застосунку",
                trailing = { Switch(checked = settings.snow, onCheckedChange = onSnow) },
                onClick = { onSnow(!settings.snow) },
            )
            GroupDivider()
            SettingRow(
                Icons.Rounded.AcUnit, "Зимова іконка", "Засніжена іконка на головному екрані телефона. Лаунчер може оновити її не одразу",
                trailing = { Switch(checked = settings.winterIcon, onCheckedChange = onWinterIcon) },
                onClick = { onWinterIcon(!settings.winterIcon) },
            )
        }
    }
}

@Composable
internal fun StyleChoice(settings: AppSettings, onHomeStyle: (String) -> Unit) {
    listOf(
        HomeStyle.CLASSIC to "Класичний", HomeStyle.BENTO to "Бенто",
        HomeStyle.PREMIUM to "Cash", HomeStyle.GLASS to "Скло",
    ).filter { it.first != HomeStyle.GLASS || HomeStyle.glassReady }.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
            pair.forEach { (id, label) ->
                Choice(Modifier.weight(1f), label, settings.homeStyle == id, { onHomeStyle(id) }, 120) {
                    when (id) {
                        HomeStyle.PREMIUM -> cashPic(settings.cashLook == Cash.CARD)
                        HomeStyle.GLASS -> glassPic()
                        else -> stylePic(id == HomeStyle.BENTO)
                    }
                }
            }
        }
    }
}

@Composable
private fun Choice(modifier: Modifier, label: String, selected: Boolean, onClick: () -> Unit, picHeight: Int, draw: DrawScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    Surface(
        onClick = onClick, shape = shape, color = scheme.surfaceContainerLow,
        modifier = modifier.then(if (selected) Modifier.border(2.dp, scheme.primary, shape) else Modifier),
    ) {
        Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.fillMaxWidth().height(picHeight.dp)) { draw() }
            Text(
                label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, color = if (selected) scheme.primary else scheme.onSurface,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

private fun DrawScope.box(x: Float, y: Float, w: Float, h: Float, c: Color, r: Float = 10f) =
    drawRoundRect(c, Offset(x, y), Size(w, h), CornerRadius(r, r))

private fun DrawScope.stylePic(bento: Boolean) {
    val pw = size.height * 0.56f
    val x0 = (size.width - pw) / 2
    box(x0, 0f, pw, size.height, if (bento) Ink else Color(0xFFF3F4E9), 22f)
    val p = pw * 0.08f
    if (bento) {
        box(x0 + p, p * 2, pw * 0.5f, size.height * 0.36f, Lime, 14f)
        box(x0 + pw * 0.58f + p * 0.2f, p * 2, pw * 0.34f, size.height * 0.17f, Color(0xFF9CC9FF), 12f)
        box(x0 + pw * 0.58f + p * 0.2f, p * 2 + size.height * 0.19f, pw * 0.34f, size.height * 0.17f, Color(0xFFFF9466), 12f)
        repeat(3) { box(x0 + p, size.height * 0.5f + it * size.height * 0.13f, pw - 2 * p, size.height * 0.1f, Graphite, 8f) }
    } else {
        box(x0 + p, p * 2, pw * 0.78f, size.height * 0.34f, Color(0xFF4C662B), 16f)
        box(x0 + p + pw * 0.82f, p * 2, pw * 0.2f, size.height * 0.34f, Color(0xFF386663), 16f)
        repeat(3) { box(x0 + p, size.height * 0.5f + it * size.height * 0.13f, pw - 2 * p, size.height * 0.1f, Color(0xFFE2E3D8), 8f) }
    }
}

private fun DrawScope.cashPic(card: Boolean) {
    val h = size.height
    val pw = h * 0.56f
    val x0 = (size.width - pw) / 2
    val m = pw * 0.07f
    if (card) {
        box(x0, 0f, pw, h, Cash.Night, 22f)
        drawRoundRect(Color(0xFF3A3A3A), Offset(x0, 0f), Size(pw, h), CornerRadius(22f), style = Stroke(2f))
        rotate(-6f, Offset(x0 + pw / 2, h * 0.24f)) { box(x0 + pw * 0.16f, h * 0.12f, pw * 0.68f, h * 0.24f, Cash.Green, 10f) }
        box(x0 + pw * 0.2f, h * 0.44f, pw * 0.6f, h * 0.07f, Color.White, 6f)
        repeat(4) { drawCircle(if (it == 0) Cash.Green else Cash.Button, pw * 0.08f, Offset(x0 + pw * (0.17f + it * 0.22f), h * 0.6f)) }
        box(x0 + m, h * 0.7f, pw - 2 * m, h * 0.26f, Cash.Panel, 14f)
        repeat(2) { drawCircle(listOf(Color(0xFFD65A00), Color(0xFF7C4DFF))[it], pw * 0.05f, Offset(x0 + pw * 0.2f, h * (0.77f + it * 0.12f))) }
    } else {
        box(x0, 0f, pw, h, Color(0xFFE9E9E9), 22f)
        box(x0 + m, m, pw - 2 * m, h * 0.36f, Color.White, 16f)
        box(x0 + pw * 0.15f, h * 0.1f, pw * 0.6f, h * 0.08f, Cash.Ink, 6f)
        box(x0 + pw * 0.15f, h * 0.26f, pw * 0.33f, h * 0.09f, Cash.Green, 20f)
        box(x0 + pw * 0.52f, h * 0.26f, pw * 0.33f, h * 0.09f, Color(0xFFEDEDED), 20f)
        val w = (pw - 3 * m) / 2
        for (i in 0..3) {
            val x = x0 + m + (i % 2) * (w + m)
            val y = h * 0.43f + (i / 2) * (h * 0.27f)
            box(x, y, w, h * 0.25f, Color.White, 14f)
            box(x + w * 0.15f, y + h * 0.04f, w * 0.26f, h * 0.07f, Cash.Green, 6f)
            box(x + w * 0.15f, y + h * 0.15f, w * 0.6f, h * 0.045f, Cash.Ink, 4f)
        }
    }
}

private fun DrawScope.glassPic() {
    val pw = size.height * 0.56f
    val x0 = (size.width - pw) / 2
    val h = size.height
    box(x0, 0f, pw, h, Color(0xFFF2F2F7), 22f)
    drawCircle(Color(0xFF5AC8FA).copy(alpha = 0.55f), pw * 0.45f, Offset(x0 + pw * 0.2f, h * 0.1f))
    drawCircle(Color(0xFFAF52DE).copy(alpha = 0.4f), pw * 0.4f, Offset(x0 + pw * 0.85f, h * 0.18f))
    box(x0 + pw * 0.62f, h * 0.05f, pw * 0.3f, h * 0.07f, Color.White.copy(alpha = 0.7f), 20f)
    box(x0 + pw * 0.08f, h * 0.16f, pw * 0.84f, h * 0.27f, Color(0xFF0B3BD6), 12f)
    drawCircle(Color(0xFFFFE600).copy(alpha = 0.8f), pw * 0.18f, Offset(x0 + pw * 0.3f, h * 0.27f))
    drawCircle(Color(0xFF00E0A8).copy(alpha = 0.7f), pw * 0.16f, Offset(x0 + pw * 0.7f, h * 0.36f))
    box(x0 + pw * 0.08f, h * 0.48f, pw * 0.84f, h * 0.16f, Color.White, 12f)
    box(x0 + pw * 0.08f, h * 0.67f, pw * 0.84f, h * 0.12f, Color.White, 12f)
    box(x0 + pw * 0.06f, h * 0.85f, pw * 0.64f, h * 0.1f, Color.White.copy(alpha = 0.75f), 30f)
    box(x0 + pw * 0.1f, h * 0.865f, pw * 0.18f, h * 0.07f, Color(0xFF007AFF).copy(alpha = 0.25f), 30f)
    box(x0 + pw * 0.75f, h * 0.85f, pw * 0.19f, h * 0.1f, Color.White.copy(alpha = 0.75f), 30f)
}

private fun DrawScope.cardPic(style: String, dark: Boolean) {
    val c = if (dark) listOf(Lime, Color(0xFF9CC9FF), Color(0xFFFF9466), Color(0xFFF2F3EE)) else listOf(Color(0xFF4C662B), Color(0xFF386663), Color(0xFF8FA35F), Color(0xFFB5835A))
    val bg = if (dark) Ink else Color(0xFFF3F4E9)
    box(0f, 0f, size.width, size.height, bg, 16f)
    val w = size.width
    val h = size.height
    val m = h * 0.12f
    when (style) {
        CardStyle.WALLET -> {
            box(w * 0.12f, m, w * 0.76f, h * 0.62f, if (dark) c[0] else Color(0xFF1C1C1E), 12f)
            repeat(3) { drawCircle(if (it == 0) c[0] else c[0].copy(alpha = 0.35f), 4f, Offset(w / 2 + (it - 1) * 14f, h * 0.86f)) }
        }
        CardStyle.BENTO -> {
            box(m, m, w * 0.5f, h - 2 * m, c[0])
            box(m + w * 0.53f, m, w * 0.47f - 2 * m, (h - 2 * m) * 0.47f, c[1])
            box(m + w * 0.53f, m + (h - 2 * m) * 0.53f, w * 0.47f - 2 * m, (h - 2 * m) * 0.47f, c[2])
        }
        CardStyle.STRIP -> {
            repeat(3) { box(m + it * w * 0.31f, m, w * 0.28f, h * 0.34f, c[it], 8f) }
            drawRoundRect(c[0], Offset(m - 2, m - 2), Size(w * 0.28f + 4, h * 0.34f + 4), CornerRadius(10f), style = Stroke(3f))
            box(m, h * 0.54f, w - 2 * m, h * 0.34f, if (dark) Graphite else Color(0xFFE2E3D8), 10f)
        }
        CardStyle.BANK -> {
            box(m, m, w * 0.7f, h - 2 * m, c[0], 8f)
            box(m + w * 0.74f, m, w * 0.4f, h - 2 * m, c[1], 8f)
            box(m * 2, m + (h - 2 * m) * 0.35f, w * 0.1f, h * 0.16f, Color(0xFFD9B96A), 4f)
        }
        CardStyle.SQUARE -> repeat(3) { box(m + it * (w * 0.32f), m, w * 0.29f, h - 2 * m, c[it], 14f) }
        CardStyle.RINGS -> repeat(3) {
            val r = (h - 2 * m) / 2
            val cx = m + r + it * (r * 2.3f)
            drawCircle(if (dark) Graphite else Color(0xFFE2E3D8), r, Offset(cx, h / 2), style = Stroke(5f))
            drawArc(c[0], -90f, 120f + it * 80f, false, Offset(cx - r, h / 2 - r), Size(2 * r, 2 * r), style = Stroke(5f))
            drawCircle(c[it + 1], r - 7f, Offset(cx, h / 2))
        }
        CardStyle.FAN -> repeat(3) { i ->
            val k = 2 - i
            rotate(listOf(-8f, 5f, -3f)[k], Offset(m + k * w * 0.22f + w * 0.2f, h / 2)) {
                box(m + k * w * 0.22f, m, w * 0.4f, h - 2 * m, c[k], 12f)
            }
        }
        else -> {
            box(m, m, w * 0.74f, h - 2 * m, c[0], 14f)
            box(m + w * 0.78f, m, w * 0.3f, h - 2 * m, c[1], 14f)
        }
    }
}
