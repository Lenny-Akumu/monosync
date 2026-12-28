package ua.monosync.ai

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import ua.monosync.common.ChatDesk
import ua.monosync.common.MicState
import ua.monosync.i18n.L10n

/** Dictation with the phone's own recognizer: words appear in the box while the user speaks. */
class Voice(private val context: Context, private val desk: ChatDesk, private val say: (String) -> Unit) : RecognitionListener {
    var state by mutableStateOf(MicState.OFF)
        private set
    var level by mutableFloatStateOf(0f)
        private set
    private var ear: SpeechRecognizer? = null
    private var before = ""

    fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (L10n.en) "en-US" else "uk-UA")
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)

    fun start() {
        close()
        keep()
        ear = SpeechRecognizer.createSpeechRecognizer(context).also { it.setRecognitionListener(this); it.startListening(intent()) }
        state = MicState.LISTEN
    }

    fun finish() { state = MicState.WORK; ear?.stopListening() }

    fun close() { ear?.run { setRecognitionListener(null); cancel(); destroy() }; ear = null; state = MicState.OFF; level = 0f }

    fun keep() { before = desk.draft.trim() }

    fun put(words: String?) { if (!words.isNullOrBlank()) desk.draft = "$before $words".trim() }

    private fun best(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    override fun onPartialResults(b: Bundle?) = put(best(b))
    override fun onResults(b: Bundle?) { put(best(b)); close() }
    override fun onRmsChanged(db: Float) { level = ((db + 2) / 12).coerceIn(0f, 1f) }
    override fun onEndOfSpeech() { state = MicState.WORK }
    override fun onError(code: Int) {
        val heard = desk.draft.trim() != before
        close()
        when (code) {
            SpeechRecognizer.ERROR_CLIENT -> Unit
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> if (!heard) say("Не почув жодного слова, спробуй ще раз")
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> say("Розпізнаванню голосу потрібен інтернет")
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> say("Дозволь доступ до мікрофона, щоб диктувати")
            else -> say("Розпізнавання голосу зараз недоступне, спробуй ще раз")
        }
    }
    override fun onReadyForSpeech(b: Bundle?) = Unit
    override fun onBeginningOfSpeech() = Unit
    override fun onBufferReceived(b: ByteArray?) = Unit
    override fun onEvent(type: Int, b: Bundle?) = Unit
}

/** The recorder and what the microphone button does. */
@Composable
fun rememberVoice(desk: ChatDesk, onSay: (String) -> Unit): Pair<Voice, () -> Unit> {
    val context = LocalContext.current
    val say by rememberUpdatedState(onSay)
    val voice = remember(desk) { Voice(context.applicationContext, desk) { say(it) } }
    DisposableEffect(voice) { desk.hush = voice::close; onDispose { voice.close(); desk.hush = {} } }
    val window = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) voice.put(r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull())
    }
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) voice.start() else say("Дозволь доступ до мікрофона, щоб диктувати") }
    return voice to {
        when {
            voice.state == MicState.LISTEN -> voice.finish()
            voice.state == MicState.WORK -> voice.close()
            !SpeechRecognizer.isRecognitionAvailable(context) -> runCatching { voice.keep(); window.launch(voice.intent()) }.onFailure { say("На телефоні немає розпізнавання голосу. Встанови застосунок Google") }
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> voice.start()
            else -> allow.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}
