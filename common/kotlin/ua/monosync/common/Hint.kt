package ua.monosync.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** How the device explains a button that has only a picture; a phone has no pointer to wait for. */
val LocalHint = staticCompositionLocalOf<@Composable (Modifier, String) -> Modifier> { { m, _ -> m } }

@Composable
fun Modifier.hint(text: String): Modifier = LocalHint.current(this, text)
