package ua.monosync.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A receipt under a moving light: the lines it has passed turn into coloured categories. */
@Composable
fun ReceiptScan(look: BoardLook, modifier: Modifier = Modifier) {
    val run by rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Reverse))
    val tints = listOf(jarTint(0), jarTint(1), jarTint(2), jarTint(3))
    Canvas(modifier) {
        val h = size.height; val w = h * 0.74f; val x = (size.width - w) / 2
        val tooth = w / 9; val bottom = h - tooth
        val paper = Path().apply {
            moveTo(x, h * 0.05f); lineTo(x + w, h * 0.05f); lineTo(x + w, bottom)
            for (i in 0 until 9) { lineTo(x + w - tooth * (i + 0.5f), h); lineTo(x + w - tooth * (i + 1), bottom) }
            close()
        }
        drawPath(paper, Color.White)
        val gray = Color(0xFFD5D9DE); val light = h * (0.08f + 0.8f * run)
        val bar = h * 0.045f; val r = CornerRadius(bar / 2)
        drawRoundRect(Color(0xFF30343A), Offset(x + w * 0.28f, h * 0.13f), Size(w * 0.44f, bar * 1.2f), r)
        for (i in 0 until 4) {
            val y = h * (0.29f + i * 0.125f); val seen = light > y
            drawCircle(if (seen) tints[i] else gray, bar * 0.9f, Offset(x + w * 0.16f, y + bar / 2))
            drawRoundRect(if (seen) tints[i].copy(alpha = 0.55f) else gray, Offset(x + w * 0.28f, y), Size(w * (0.34f - i % 2 * 0.1f), bar), r)
            drawRoundRect(if (seen) Color(0xFF30343A) else gray, Offset(x + w * 0.74f, y), Size(w * 0.16f, bar), r)
        }
        drawRoundRect(Color(0xFF30343A), Offset(x + w * 0.52f, h * 0.81f), Size(w * 0.38f, bar * 1.3f), r)
        val glow = h * 0.16f
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, look.accent.copy(alpha = 0.45f), Color.Transparent), light - glow, light + glow), Offset(x, light - glow), Size(w, glow * 2))
        drawLine(look.accent, Offset(x - w * 0.08f, light), Offset(x + w * 1.08f, light), 2.5.dp.toPx(), StrokeCap.Round)
    }
}

/** Offers to fill a new operation from a photo. The callbacks learn whether to ask again. */
@Composable
fun ReceiptAsk(look: BoardLook, ready: Boolean, modifier: Modifier = Modifier, onCamera: ((never: Boolean) -> Unit)?, onPick: (never: Boolean) -> Unit, onConnect: (never: Boolean) -> Unit, onManual: (never: Boolean) -> Unit) {
    var never by remember { mutableStateOf(false) }
    @Composable
    fun line(s: String, size: Int, color: Color, weight: FontWeight = FontWeight.Normal) =
        BasicText(look.tr(s), style = look.text.copy(color = color, fontSize = size.sp, lineHeight = (size * 1.35f).sp, fontWeight = weight, textAlign = TextAlign.Center))
    @Composable
    fun button(s: String, main: Boolean, onClick: () -> Unit) = Box(
        Modifier.fillMaxWidth().clip(CircleShape).background(if (main) look.accent else look.soft).clickable(onClick = onClick).padding(vertical = 14.dp), contentAlignment = Alignment.Center,
    ) { line(s, 15, if (main) look.onAccent else look.ink, FontWeight.SemiBold) }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(look.radius)).background(look.soft).padding(vertical = 18.dp), contentAlignment = Alignment.Center) { ReceiptScan(look, Modifier.fillMaxWidth().height(150.dp)) }
        line("Є чек?", 22, look.ink, FontWeight.Bold)
        line(
            if (ready) "Сфотографуй його, і ШІ сам впише суму, магазин, дату, рахунок і категорії. Перед збереженням усе можна змінити."
            else "ШІ може сам заповнити операцію з фото чека. Для цього його треба один раз підключити.", 14, look.sub,
        )
        if (!ready) button("Підключити ШІ", true) { onConnect(never) }
        else {
            onCamera?.let { button("Сфотографувати", true) { it(never) } }
            button(if (onCamera == null) "Вибрати фото" else "Вибрати з галереї", onCamera == null) { onPick(never) }
        }
        button("Заповнити вручну", false) { onManual(never) }
        Row(Modifier.clip(CircleShape).clickable { never = !never }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Canvas(Modifier.size(20.dp)) {
                val r = CornerRadius(6.dp.toPx()); val s = size.width
                drawRoundRect(if (never) look.accent else look.soft, cornerRadius = r)
                if (never) {
                    drawLine(look.onAccent, Offset(s * 0.27f, s * 0.52f), Offset(s * 0.44f, s * 0.69f), s * 0.12f, StrokeCap.Round)
                    drawLine(look.onAccent, Offset(s * 0.44f, s * 0.69f), Offset(s * 0.75f, s * 0.33f), s * 0.12f, StrokeCap.Round)
                }
            }
            line("Не показувати знову", 14, look.sub)
        }
        if (ready) line("Фото надсилається у вибраний сервіс ШІ. У застосунку воно лишається, лише якщо його зберегти.", 11, look.sub)
    }
}
