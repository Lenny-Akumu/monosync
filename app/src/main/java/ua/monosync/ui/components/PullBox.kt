package ua.monosync.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp


/** Pulling the page down starts [onRefresh]; a pill on top tells what is going on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullBox(refreshing: Boolean, onRefresh: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberPullToRefreshState()
    val scheme = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val ready by remember { derivedStateOf { state.distanceFraction >= 1f } }
    LaunchedEffect(ready) { if (ready && !refreshing) haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    PullToRefreshBox(refreshing, onRefresh, Modifier.fillMaxSize(), state, indicator = {
        val seen by remember { derivedStateOf { state.distanceFraction > 0.01f } }
        if (seen || refreshing) Row(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp)
                .graphicsLayer {
                    val f = state.distanceFraction.coerceIn(0f, 1.4f)
                    translationY = (f - 1f) * 56.dp.toPx()
                    alpha = (f * 1.6f).coerceAtMost(1f)
                }
                .shadow(8.dp, CircleShape).background(scheme.surfaceContainerHighest, CircleShape).padding(horizontal = 18.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (refreshing) CircularProgressIndicator(Modifier.size(18.dp), color = scheme.primary, strokeWidth = 2.5.dp)
            else Icon(Icons.Rounded.ArrowDownward, null, Modifier.size(18.dp).rotate(if (ready) 180f else 0f), tint = scheme.primary)
            Text(
                if (refreshing) "Оновлюю…" else if (ready) "Відпусти, щоб оновити" else "Потягни, щоб оновити",
                style = MaterialTheme.typography.labelLarge, color = scheme.onSurface,
            )
        }
    }) { content() }
}
