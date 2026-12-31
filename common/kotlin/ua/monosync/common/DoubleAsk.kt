package ua.monosync.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val DoubleTint = Color(0xFFF5A524)

@Composable
fun DoubleSign(size: Dp, modifier: Modifier = Modifier) = Box(modifier.size(size).clip(CircleShape).background(DoubleTint), contentAlignment = Alignment.Center) {
    val sp = (size.value * 0.66f).sp
    BasicText("?", style = TextStyle(Color(0xFF14171A), sp, FontWeight.Bold, lineHeight = sp, textAlign = TextAlign.Center))
}

/** The picture of an operation with a question mark in its corner. */
@Composable
fun Doubted(on: Boolean, content: @Composable () -> Unit) = if (!on) content() else Box { content(); DoubleSign(20.dp, Modifier.align(Alignment.BottomEnd).offset(5.dp, 4.dp)) }

@Composable
fun DoubleAsk(like: String, look: BoardLook, modifier: Modifier = Modifier, onAnswer: (Boolean) -> Unit) = Column(
    modifier.fillMaxWidth().clip(RoundedCornerShape(look.radius)).background(DoubleTint.copy(alpha = 0.16f)).border(1.5.dp, DoubleTint, RoundedCornerShape(look.radius)).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        DoubleSign(34.dp)
        Column(Modifier.weight(1f)) {
            look.say("Це дублікат чи справжня операція?", 16, weight = FontWeight.SemiBold, lines = 2)
            look.say(look.tr("Схожа на {}").replace("{}", like), 13, look.sub, lines = 2)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Answer("Так, це дублікат", look, DoubleTint, Color(0xFF14171A), Modifier.weight(1.6f)) { onAnswer(true) }
        Answer("Ні", look, look.ink.copy(alpha = 0.1f), look.ink, Modifier.weight(1f)) { onAnswer(false) }
    }
}

@Composable
private fun Answer(s: String, look: BoardLook, back: Color, ink: Color, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.clip(CircleShape).background(back).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp), contentAlignment = Alignment.Center) { look.say(s, 14, ink, FontWeight.SemiBold) }
