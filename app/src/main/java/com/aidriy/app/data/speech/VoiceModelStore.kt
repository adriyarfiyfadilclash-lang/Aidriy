package com.aidriy.app.data.speech

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** Downloads the voice model once (about 139 MB), resumes after interruptions and checks every file. */
class VoiceModelStore(val dir: File, private val baseUrl: String = BASE_URL) {

    class NotEnoughSpace : IOException()

    private data class Part(val name: String, val size: Long, val sha256: String)

    val totalBytes: Long get() = parts.sumOf { it.size }

    /** A file only gets its final name after its checksum matched. */
    val isReady: Boolean get() = parts.all { File(dir, it.name).length() == it.size }

    suspend fun download(onProgress: (Long) -> Unit) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val missing = parts.filter { File(dir, it.name).length() != it.size }
        val needed = missing.sumOf { it.size - partial(it).length() }
        if (dir.usableSpace < needed + SPARE_BYTES) throw NotEnoughSpace()
        var done = totalBytes - missing.sumOf { it.size }
        for (part in missing) {
            fetch(part) { onProgress(done + it) }
            done += part.size
        }
        onProgress(done)
    }

    private fun partial(part: Part) = File(dir, part.name + ".part")

    private suspend fun fetch(part: Part, onProgress: (Long) -> Unit) {
        val temp = partial(part)
        if (temp.length() > part.size) temp.delete()
        if (temp.length() < part.size) {
            val connection = URL("$baseUrl/${part.name}").openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                val offset = temp.length()
                if (offset > 0) connection.setRequestProperty("Range", "bytes=$offset-")
                val code = connection.responseCode
                if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) throw IOException("HTTP $code")
                val append = code == HttpURLConnection.HTTP_PARTIAL
                var written = if (append) offset else 0L
                java.io.FileOutputStream(temp, append).use { out ->
                    connection.inputStream.use { input ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            written += n
                            if (written > part.size) throw IOException("File too large")
                            out.write(buffer, 0, n)
                            onProgress(written)
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
        }
        if (temp.length() < part.size) throw IOException("Connection ended early")
        if (sha256(temp) != part.sha256) {
            temp.delete()
            throw IOException("Checksum mismatch")
        }
        if (!temp.renameTo(File(dir, part.name))) throw IOException("Cannot store file")
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        /** Supertonic 3 (Supertone Inc., OpenRAIL-M), int8 files from the sherpa-onnx project, fixed revision. */
        private const val BASE_URL = "https://huggingface.co/csukuangfj2/" +
            "sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4"
        const val LICENSE_URL = "https://huggingface.co/Supertone/supertonic-3/blob/main/LICENSE"
        private const val TIMEOUT_MS = 30_000
        private const val SPARE_BYTES = 50L * 1024 * 1024

        private val parts = listOf(
            Part("duration_predictor.int8.onnx", 3_700_147, "c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db"),
            Part("unicode_indexer.bin", 262_144, "8402ca48e5189a8950138580b0fff64db6f072f24ac07cd54ba8b2fbb9883b30"),
            Part("voice.bin", 517_168, "67d5209b0ee8ce6c74105ffbe12fe6a7628aea3b4ba2fcb308a4a67938a93ce8"),
            Part("text_encoder.int8.onnx", 36_416_150, "c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff"),
            Part("vocoder.int8.onnx", 25_991_073, "e923d60f53f95eb1ce235f1dc33ec56d9c057823c96fa6f8acf98f32b0da6152"),
            Part("vector_estimator.int8.onnx", 78_400_833, "20cd86fa5c6effedfda0e7cffe5b0569ca401c440a0c3a1d72bf39286c0db3fd"),
        )
    }
}
