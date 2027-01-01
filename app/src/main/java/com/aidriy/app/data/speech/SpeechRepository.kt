package com.aidriy.app.data.speech

import android.content.Context
import android.util.Log
import androidx.core.content.FileProvider
import com.aidriy.app.core.IdGenerator
import com.aidriy.app.core.time.TimeProvider
import com.aidriy.app.core.time.nowMillis
import com.aidriy.app.data.files.FileRepository
import com.aidriy.app.domain.DataResult
import com.aidriy.app.domain.speech.SpeechError
import com.aidriy.app.domain.speech.SpeechItem
import com.aidriy.app.domain.speech.SpeechJob
import com.aidriy.app.domain.speech.SpeechText
import com.aidriy.app.domain.speech.SpeechVoice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.coroutineContext

/**
 * Suara: turns text into speech on the phone. Each recording is `suara/<id>.m4a` with a small
 * `<id>.json` beside it. Recordings stay on this phone; saving one to Berkas makes it part of
 * sync and backup. Work runs in [scope], so it continues when the screen closes.
 */
class SpeechRepository(
    private val context: Context,
    private val files: FileRepository,
    private val time: TimeProvider,
    private val ids: IdGenerator,
    private val scope: CoroutineScope,
) {
    private val dir get() = File(context.filesDir, DIR).apply { mkdirs() }
    private val model = VoiceModelStore(File(context.filesDir, MODEL_DIR))
    private var running: Job? = null

    private val _job = MutableStateFlow<SpeechJob>(SpeechJob.Idle)
    val job: StateFlow<SpeechJob> = _job.asStateFlow()

    private val _items = MutableStateFlow<List<SpeechItem>>(emptyList())
    val items: StateFlow<List<SpeechItem>> = _items.asStateFlow()

    private val _errors = Channel<SpeechError>(Channel.CONFLATED)
    val errors = _errors.receiveAsFlow()

    val isModelReady: Boolean get() = model.isReady
    val modelBytes: Long get() = model.totalBytes

    init {
        scope.launch(Dispatchers.IO) { reload() }
    }

    /** Starts one recording, downloading the voices first if needed. Ignored while another one runs. */
    @Synchronized
    fun generate(text: String, voice: SpeechVoice, speed: Float): SpeechError? {
        // A cancelled job still cleans up for a moment; wait for that instead of overlapping it.
        if (running?.isCompleted == false) return null
        if (text.length > MAX_CHARS) return SpeechError.TOO_LONG
        val chunks = SpeechText.split(SpeechText.normalize(text))
        if (chunks.isEmpty()) return SpeechError.EMPTY
        _job.value = if (model.isReady) SpeechJob.Generating(0, chunks.size) else SpeechJob.Downloading(0, model.totalBytes)
        running = scope.launch(Dispatchers.Default) {
            try {
                if (!model.isReady) model.download { _job.value = SpeechJob.Downloading(it, model.totalBytes) }
                record(text, chunks, voice, speed)
                reload()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Native loading and memory problems are Errors, not Exceptions.
                Log.w(TAG, "Speech failed", e)
                _errors.trySend(
                    when (e) {
                        is VoiceModelStore.NotEnoughSpace -> SpeechError.NO_SPACE
                        is UnknownHostException, is SocketException, is SocketTimeoutException -> SpeechError.OFFLINE
                        is IOException -> if (model.isReady) SpeechError.FAILED else SpeechError.DOWNLOAD
                        else -> SpeechError.FAILED
                    },
                )
            } finally {
                _job.value = SpeechJob.Idle
            }
        }
        return null
    }

    private suspend fun record(text: String, chunks: List<String>, voice: SpeechVoice, speed: Float) {
        val id = ids.newId()
        val temp = File(dir, "$id.tmp")
        _job.value = SpeechJob.Generating(0, chunks.size)
        try {
            val job = coroutineContext
            val durationMs = SupertonicEngine(model.dir).use { engine ->
                AacWriter(temp, SupertonicEngine.SAMPLE_RATE).use { writer ->
                    chunks.forEachIndexed { i, chunk ->
                        if (i > 0) writer.silence(PAUSE_MS)
                        writer.write(engine.speak(chunk, voice.ordinal, speed) { job.ensureActive() })
                        _job.value = SpeechJob.Generating(i + 1, chunks.size)
                    }
                    writer.finish()
                    writer.durationMs
                }
            }
            val meta = JSONObject()
                .put("title", title(text))
                .put("voice", voice.name)
                .put("durationMs", durationMs)
                .put("createdAt", time.nowMillis())
            File(dir, "$id.json").writeText(meta.toString())
            if (!temp.renameTo(File(dir, "$id.m4a"))) throw IOException("Cannot store recording")
        } finally {
            temp.delete()
        }
    }

    fun cancel() {
        running?.cancel()
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        File(dir, "$id.m4a").delete()
        File(dir, "$id.json").delete()
        reload()
    }

    suspend fun saveToFiles(item: SpeechItem): Boolean {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", File(item.path), fileName(item))
        return files.import(uri) is DataResult.Success
    }

    /** Sign-out with "hapus data": recordings go, the downloaded voices hold nothing personal and stay. */
    suspend fun wipe() {
        running?.cancelAndJoin()
        withContext(Dispatchers.IO) { dir.listFiles()?.forEach { it.delete() } }
        reload()
    }

    private fun reload() {
        _items.value = dir.listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull { meta ->
            val audio = File(dir, meta.nameWithoutExtension + ".m4a")
            if (!audio.exists()) return@mapNotNull null
            runCatching {
                val json = JSONObject(meta.readText())
                SpeechItem(
                    id = meta.nameWithoutExtension,
                    title = json.getString("title"),
                    voice = SpeechVoice.from(json.getString("voice")),
                    durationMs = json.getLong("durationMs"),
                    createdAt = json.getLong("createdAt"),
                    path = audio.path,
                )
            }.getOrNull()
        }.sortedByDescending { it.createdAt }
    }

    private fun title(text: String) = text.replace(Regex("\\s+"), " ").trim().let { if (it.length > 60) it.take(60).trim() + "…" else it }

    companion object {
        const val DIR = "suara"
        const val MAX_CHARS = 10_000
        private const val MODEL_DIR = "suara_model"
        private const val PAUSE_MS = 300
        private const val TAG = "SpeechRepository"

        fun fileName(item: SpeechItem): String =
            item.title.replace(Regex("""[^\p{L}\d ]"""), "").trim().take(40).ifBlank { "Suara" } + ".m4a"
    }
}
