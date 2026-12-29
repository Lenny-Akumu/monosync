package ua.monosync.ui.components

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import ua.monosync.R

/** The quiet tune of Finance Wrapped; stops when the app is hidden or another app starts to play. */
@Composable
fun WrappedMusic(on: Boolean, onLost: () -> Unit) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    var shown by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) { shown = true; onPauseOrDispose { shown = false } }
    val media = remember { AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build() }
    val player = remember {
        runCatching { MediaPlayer.create(context, R.raw.wrapped, media, audio.generateAudioSessionId())?.apply { isLooping = true; setVolume(0f, 0f) } }.getOrNull()
    }
    val loud = remember { Animatable(0f) }
    DisposableEffect(Unit) { onDispose { runCatching { player?.release() } } }
    DisposableEffect(on && shown) {
        val lost = AudioManager.OnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) onLost() }
        val ask = if (Build.VERSION.SDK_INT >= 26) AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(media).setOnAudioFocusChangeListener(lost).build() else null
        if (on && shown) runCatching { ask?.let(audio::requestAudioFocus); player?.start() }
        onDispose { runCatching { ask?.let(audio::abandonAudioFocusRequest); player?.pause() } }
    }
    LaunchedEffect(on && shown) { loud.snapTo(0f); if (on && shown) loud.animateTo(0.6f, tween(1800)) }
    LaunchedEffect(player) { snapshotFlow { loud.value }.collect { v -> runCatching { player?.setVolume(v, v) } } }
}
