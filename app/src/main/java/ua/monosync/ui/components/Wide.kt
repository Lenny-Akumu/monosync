package ua.monosync.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A phone on its side or a tablet: room for two columns. */
@Composable
fun isWide(): Boolean = LocalConfiguration.current.let { it.screenWidthDp >= 560 && it.screenWidthDp > it.screenHeightDp }

val barsAndCutout: WindowInsets
    @Composable get() = WindowInsets.systemBars.union(WindowInsets.displayCutout)

/** [side] above [main], or to the left of it when the screen is wide. */
@Composable
fun SidePane(modifier: Modifier = Modifier, width: Dp = 300.dp, side: @Composable ColumnScope.() -> Unit, main: @Composable () -> Unit) {
    if (isWide()) Row(modifier.fillMaxSize()) {
        Column(Modifier.width(minOf(width, (LocalConfiguration.current.screenWidthDp * 0.36f).dp)).fillMaxHeight().verticalScroll(rememberScrollState()), content = side)
        Box(Modifier.weight(1f)) { main() }
    } else Column(modifier.fillMaxSize()) {
        side()
        Box(Modifier.weight(1f)) { main() }
    }
}
