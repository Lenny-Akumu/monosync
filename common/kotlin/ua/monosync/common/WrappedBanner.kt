package ua.monosync.common

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

private val night = Color(0xFF3A1D8F)
private val coral = Color(0xFFFF6B4A)
private val sun = Color(0xFFFFD84D)
private val mint = Color(0xFF5CF2A6)
private val rose = Color(0xFFFFB3F0)

/** The poster that opens the year in money; [low] is one line high for a wide page. */
@Composable
fun WrappedBanner(year: Int, look: BoardLook, modifier: Modifier = Modifier, low: Boolean = false, onClick: () -> Unit) {
    val time = rememberInfiniteTransition(label = "wrapped")
    val turn = time.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart), label = "turn")
    Row(
        modifier.fillMaxWidth().height(if (low) 104.dp else 172.dp).clip(RoundedCornerShape(look.radius)).background(Brush.linearGradient(listOf(night, Color(0xFF7A2BC4), Color(0xFFD0396B))))
            .drawBehind {
                val at = Offset(size.width - size.height * 0.62f, size.height * 0.55f)
                for (i in 0 until 4) drawCircle(Color.White.copy(alpha = 0.09f), size.height * (0.55f + 0.3f * i + 0.04f * sin(turn.value + i)), at, style = Stroke(size.height * 0.11f))
            }
            .clickable(role = Role.Button, onClick = onClick).padding(start = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val name = look.number.copy(color = Color.White, fontSize = if (low) 28.sp else 32.sp, lineHeight = if (low) 32.sp else 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.03).em)
        if (low) {
            BasicText("Finance Wrapped", style = name, maxLines = 1)
            Watch(look, Modifier.padding(start = 24.dp))
            Box(Modifier.weight(1f))
        } else Column(Modifier.weight(1f), Arrangement.spacedBy(16.dp)) {
            BasicText("Finance\nWrapped", style = name, maxLines = 2)
            Watch(look)
        }
        Box(Modifier.width(if (low) 210.dp else 170.dp).fillMaxHeight(), Alignment.Center) {
            val w = if (low) 58.dp else 84.dp
            val spread = if (low) 1.5f else 1f
            listOf(Triple(mint, -17f, -30f), Triple(rose, 15f, 28f), Triple(coral, -6f, -10f), Triple(sun, 5f, 6f)).forEachIndexed { i, (color, lean, side) ->
                Box(
                    Modifier.size(w, w * 1.32f).graphicsLayer {
                        val wave = sin(turn.value + i * 1.3f)
                        rotationZ = lean + wave * 2.5f
                        translationX = side * spread * density
                        translationY = wave * 3f * density
                        shadowElevation = 6f * density
                        shape = RoundedCornerShape(14.dp)
                        clip = true
                    }.background(color),
                    Alignment.Center,
                ) {
                    if (i == 3) BasicText("$year", style = look.number.copy(color = Color(0xFF2A1B00), fontSize = if (low) 21.sp else 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.05).em), maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun Watch(look: BoardLook, modifier: Modifier = Modifier) =
    Row(modifier.clip(CircleShape).background(Color.White).padding(start = 10.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Mark(Icons.Rounded.PlayArrow, night, 20.dp)
        BasicText(look.tr("Дивитись"), style = look.text.copy(color = night, fontSize = 15.sp, fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
