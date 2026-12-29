package ua.monosync.ui.components

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import ua.monosync.R

/** The quiet tune of Finance Wrapped; stops when the app is hidden or another app starts to play. */
@Composable
fun WrappedMusic(on: Boolean, onLost: () -> Unit) {
    val context = LocalContext.current
    val lost by rememberUpdatedState(onLost)
    var shown by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) { shown = true; onPauseOrDispose { shown = false } }
    LaunchedEffect(on && shown) {
        if (!on || !shown) return@LaunchedEffect
        val audio = context.getSystemService(AudioManager::class.java)
        val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        var live = true
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(media)
            .setOnAudioFocusChangeListener { if (live && it in setOf(AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)) lost() }.build()
        // Every start has its own player: a paused one can stay silent after it is resumed.
        val player = runCatching { MediaPlayer.create(context, R.raw.wrapped, media, AudioManager.AUDIO_SESSION_ID_GENERATE) }.getOrNull() ?: return@LaunchedEffect
        try {
            audio.requestAudioFocus(focus)
            player.isLooping = true
            player.setVolume(0.02f, 0.02f)
            player.start()
            Log.i("monosync", "TUNE on ${player.isPlaying}")
            for (i in 1..30) { val v = 0.6f * i / 30; player.setVolume(v, v); delay(50) }
            awaitCancellation()
        } finally {
            live = false
            runCatching { player.stop() }
            player.release()
            audio.abandonAudioFocusRequest(focus)
            Log.i("monosync", "TUNE off")
        }
    }
}
