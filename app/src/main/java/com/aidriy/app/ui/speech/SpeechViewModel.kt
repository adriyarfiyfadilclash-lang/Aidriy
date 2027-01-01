package com.aidriy.app.ui.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.aidriy.app.R
import com.aidriy.app.data.speech.SpeechRepository
import com.aidriy.app.di.appContainer
import com.aidriy.app.domain.speech.SpeechError
import com.aidriy.app.domain.speech.SpeechItem
import com.aidriy.app.domain.speech.SpeechVoice
import com.aidriy.app.ui.common.UiText
import com.aidriy.app.ui.navigation.PrefillStore
import com.aidriy.app.ui.navigation.Routes
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** What is playing: a recording id or a voice sample. */
data class Playback(val key: String, val positionMs: Int, val durationMs: Int, val playing: Boolean)

class SpeechViewModel(
    private val context: Context,
    private val speech: SpeechRepository,
    private val saved: SavedStateHandle,
) : ViewModel() {

    val job = speech.job
    val items = speech.items
    val modelBytes get() = speech.modelBytes

    var text by mutableStateOf(saved.get<String>(KEY_TEXT).orEmpty())
        private set
    var voice by mutableStateOf(SpeechVoice.from(saved[KEY_VOICE]))
        private set
    var speed by mutableStateOf(saved[KEY_SPEED] ?: 1f)
        private set
    var askDownload by mutableStateOf(false)
        private set
    var playback by mutableStateOf<Playback?>(null)
        private set

    private val _messages = Channel<UiText>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    private var player: MediaPlayer? = null
    private var ticker: Job? = null

    init {
        // The text of a note, handed over once; after that the saved state holds it.
        saved.get<String>(Routes.ARG_PREFILL)?.let(PrefillStore::take)?.let { onTextChange(it.content) }
        viewModelScope.launch { speech.errors.collect { _messages.send(it.toUiText()) } }
    }

    fun onTextChange(value: String) {
        text = value
        // Very long text would overflow the saved-state limit; it only matters if Android kills the app.
        saved[KEY_TEXT] = value.take(SpeechRepository.MAX_CHARS)
    }

    fun selectVoice(value: SpeechVoice) {
        voice = value
        saved[KEY_VOICE] = value.name
    }

    fun selectSpeed(value: Float) {
        speed = value
        saved[KEY_SPEED] = value
    }

    /** Asks before the one-time download; otherwise starts right away. */
    fun generate() {
        if (text.isNotBlank() && text.length <= SpeechRepository.MAX_CHARS && !speech.isModelReady) askDownload = true else start()
    }

    fun confirmDownload() {
        askDownload = false
        start()
    }

    fun dismissDownload() {
        askDownload = false
    }

    private fun start() {
        stop()
        speech.generate(text, voice, speed)?.let { _messages.trySend(it.toUiText()) }
    }

    fun cancel() = speech.cancel()

    fun delete(item: SpeechItem) {
        if (playback?.key == item.id) stop()
        viewModelScope.launch { speech.delete(item.id) }
    }

    fun saveToFiles(item: SpeechItem) {
        viewModelScope.launch {
            _messages.send(UiText(if (speech.saveToFiles(item)) R.string.speech_saved_files else R.string.error_storage))
        }
    }

    // ------------------------------------------------------------------ playback

    fun toggle(item: SpeechItem) = toggle(item.id) { setDataSource(item.path) }

    fun toggleSample(voice: SpeechVoice) = toggle(sampleKey(voice)) {
        context.resources.openRawResourceFd(voice.sampleRes()).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
    }

    fun seek(positionMs: Int) {
        player?.seekTo(positionMs)
        playback = playback?.copy(positionMs = positionMs)
    }

    private fun toggle(key: String, source: MediaPlayer.() -> Unit) {
        val current = player
        if (current != null && playback?.key == key) {
            if (current.isPlaying) pause() else {
                current.start()
                tick()
            }
            return
        }
        stop()
        val next = MediaPlayer()
        try {
            next.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            next.source()
            next.prepare()
        } catch (e: Exception) {
            next.release()
            _messages.trySend(UiText(R.string.speech_error_play))
            return
        }
        next.setOnCompletionListener {
            ticker?.cancel()
            playback = playback?.copy(positionMs = 0, playing = false)
        }
        player = next
        playback = Playback(key, 0, next.duration, true)
        next.start()
        tick()
    }

    private fun tick() {
        ticker?.cancel()
        playback = playback?.copy(playing = true)
        ticker = viewModelScope.launch {
            while (true) {
                delay(200)
                player?.let { playback = playback?.copy(positionMs = it.currentPosition) }
            }
        }
    }

    /** Also called when the screen goes to the background. */
    fun pause() {
        ticker?.cancel()
        player?.takeIf { it.isPlaying }?.pause()
        playback = playback?.copy(playing = false)
    }

    fun stop() {
        ticker?.cancel()
        player?.release()
        player = null
        playback = null
    }

    override fun onCleared() = stop()

    companion object {
        private const val KEY_TEXT = "speech_text"
        private const val KEY_VOICE = "speech_voice"
        private const val KEY_SPEED = "speech_speed"

        fun sampleKey(voice: SpeechVoice) = "sample_" + voice.name

        val Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                SpeechViewModel(app, appContainer().speechRepository, createSavedStateHandle())
            }
        }
    }
}

private fun SpeechVoice.sampleRes(): Int = when (this) {
    SpeechVoice.AYU -> R.raw.suara_ayu
    SpeechVoice.BUNGA -> R.raw.suara_bunga
    SpeechVoice.CITRA -> R.raw.suara_citra
    SpeechVoice.DEWI -> R.raw.suara_dewi
    SpeechVoice.INTAN -> R.raw.suara_intan
    SpeechVoice.BAYU -> R.raw.suara_bayu
    SpeechVoice.DAMAR -> R.raw.suara_damar
    SpeechVoice.GALIH -> R.raw.suara_galih
    SpeechVoice.RAKA -> R.raw.suara_raka
    SpeechVoice.SURYA -> R.raw.suara_surya
}

private fun SpeechError.toUiText(): UiText = when (this) {
    SpeechError.EMPTY -> UiText(R.string.speech_error_empty)
    SpeechError.TOO_LONG -> UiText(R.string.speech_error_too_long, listOf(SpeechRepository.MAX_CHARS))
    SpeechError.OFFLINE -> UiText(R.string.speech_error_offline)
    SpeechError.DOWNLOAD -> UiText(R.string.speech_error_download)
    SpeechError.NO_SPACE -> UiText(R.string.speech_error_space)
    SpeechError.FAILED -> UiText(R.string.speech_error_failed)
}
