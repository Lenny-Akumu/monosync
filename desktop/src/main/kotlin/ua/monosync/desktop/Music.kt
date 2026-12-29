package ua.monosync.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.FloatControl
import kotlin.math.log10

/** The quiet tune of Finance Wrapped; a computer without sound just stays silent. */
@Composable
fun WrappedMusic(on: Boolean) = LaunchedEffect(on) {
    if (on) withContext(Dispatchers.IO) {
        val clip = runCatching { openTune() }.getOrNull() ?: return@withContext
        try {
            val gain = runCatching { clip.getControl(FloatControl.Type.MASTER_GAIN) as FloatControl }.getOrNull()
            fun loud(v: Float) { gain?.let { it.value = (20 * log10(v.coerceAtLeast(0.001f))).coerceIn(it.minimum, it.maximum) } }
            loud(0f)
            clip.loop(Clip.LOOP_CONTINUOUSLY)
            for (i in 1..30) { loud(0.5f * i / 30); delay(50) }
            awaitCancellation()
        } finally {
            withContext(NonCancellable) { runCatching { clip.stop(); clip.close() } }
        }
    }
}

internal fun tune() = AudioSystem.getAudioInputStream(BufferedInputStream(checkNotNull(AppState::class.java.getResourceAsStream("/sound/wrapped.wav"))))
private fun openTune(): Clip = tune().use { s -> AudioSystem.getClip().apply { open(s) } }
