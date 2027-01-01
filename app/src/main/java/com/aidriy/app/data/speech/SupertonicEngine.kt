package com.aidriy.app.data.speech

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.text.Normalizer
import java.util.Random
import kotlin.math.ceil

/**
 * Runs the Supertonic 3 voice model on the phone with ONNX Runtime: text length, text encoding,
 * a few refinement steps, then the waveform. Follows the steps of the MIT-licensed reference code
 * at github.com/supertone-inc/supertonic. No Android classes, so it also runs in JVM tests.
 * Not thread-safe; loads about 140 MB, so close it when a job ends.
 */
class SupertonicEngine(dir: File) : AutoCloseable {

    private val env = OrtEnvironment.getEnvironment()
    private val sessions = mutableListOf<OrtSession>()
    private val duration: OrtSession
    private val textEncoder: OrtSession
    private val estimator: OrtSession
    private val vocoder: OrtSession
    private val indexer: IntArray
    private val styles: FloatBuffer
    private val random = Random()

    init {
        try {
            duration = open(File(dir, "duration_predictor.int8.onnx"))
            textEncoder = open(File(dir, "text_encoder.int8.onnx"))
            estimator = open(File(dir, "vector_estimator.int8.onnx"))
            vocoder = open(File(dir, "vocoder.int8.onnx"))
            val index = littleEndian(File(dir, "unicode_indexer.bin")).asIntBuffer()
            indexer = IntArray(index.remaining()).also(index::get)
            val voices = littleEndian(File(dir, "voice.bin"))
            val dims = LongArray(6) { voices.getLong() }
            check(dims.contentEquals(longArrayOf(VOICES, 50, 256, VOICES, 8, 16))) { "Unexpected voice file" }
            styles = voices.slice().order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    /**
     * Speaks one short piece of Indonesian text. [voice] is 0..9, [speed] 1 is normal.
     * [onStep] runs between steps and may throw to cancel. Returns mono samples at [SAMPLE_RATE].
     */
    fun speak(text: String, voice: Int, speed: Float, onStep: () -> Unit = {}): FloatArray {
        val ids = encode(text)
        if (ids.size <= TAG_LENGTH) return FloatArray(0)
        val open = mutableListOf<AutoCloseable>()
        fun <T : AutoCloseable> T.track(): T = also { open += it }
        try {
            val n = ids.size.toLong()
            val textIds = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1, n)).track()
            val textMask = floats(FloatArray(ids.size) { 1f }, 1, 1, n).track()
            val styleTtl = floats(style(voice * TTL_SIZE, TTL_SIZE), 1, 50, 256).track()
            val styleDp = floats(style(VOICES.toInt() * TTL_SIZE + voice * DP_SIZE, DP_SIZE), 1, 8, 16).track()

            val seconds = duration.run(mapOf("text_ids" to textIds, "style_dp" to styleDp, "text_mask" to textMask)).use {
                (it[0] as OnnxTensor).floatBuffer.get(0) / speed
            }
            onStep()
            val textEmb = textEncoder
                .run(mapOf("text_ids" to textIds, "style_ttl" to styleTtl, "text_mask" to textMask)).track()[0] as OnnxTensor

            val samples = (seconds * SAMPLE_RATE).toInt()
            val frames = ceil(samples / FRAME_SAMPLES.toDouble()).toLong().coerceAtLeast(1)
            var latent = FloatArray((LATENT_DIM * frames).toInt()) { random.nextGaussian().toFloat() }
            val latentMask = floats(FloatArray(frames.toInt()) { 1f }, 1, 1, frames).track()
            val totalStep = floats(floatArrayOf(STEPS.toFloat()), 1).track()
            for (step in 0 until STEPS) {
                onStep()
                floats(latent, 1, LATENT_DIM, frames).use { noisy ->
                    floats(floatArrayOf(step.toFloat()), 1).use { current ->
                        estimator.run(
                            mapOf(
                                "noisy_latent" to noisy, "text_emb" to textEmb, "style_ttl" to styleTtl,
                                "latent_mask" to latentMask, "text_mask" to textMask,
                                "current_step" to current, "total_step" to totalStep,
                            ),
                        ).use { latent = array(it[0] as OnnxTensor) }
                    }
                }
            }
            onStep()
            val wave = floats(latent, 1, LATENT_DIM, frames).use { l ->
                vocoder.run(mapOf("latent" to l)).use { array(it[0] as OnnxTensor) }
            }
            return wave.copyOf(minOf(samples, wave.size))
        } finally {
            open.asReversed().forEach { it.close() }
        }
    }

    override fun close() {
        sessions.forEach { it.close() }
        sessions.clear()
    }

    /** Model symbols for the text; characters the model does not know are left out. */
    private fun encode(text: String): LongArray {
        var t = Normalizer.normalize(text, Normalizer.Form.NFKD)
        for ((from, to) in REPLACEMENTS) t = t.replace(from, to)
        t = t.replace(Regex("""\s+([,.!?;:])"""), "$1").replace(Regex("""\s+"""), " ").trim()
        if (t.none(Char::isLetterOrDigit)) return LongArray(0)
        if (t.last() !in ".!?;:,'\")") t += "."
        return "<id>$t</id>".codePoints().toArray()
            .filter { it < indexer.size && indexer[it] >= 0 }
            .map { indexer[it].toLong() }.toLongArray()
    }

    private fun open(file: File): OrtSession = OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
        env.createSession(file.path, options).also { sessions += it }
    }

    private fun style(offset: Int, size: Int) = FloatArray(size) { styles.get(offset + it) }

    private fun floats(data: FloatArray, vararg shape: Long): OnnxTensor =
        OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape)

    private fun array(tensor: OnnxTensor): FloatArray = tensor.floatBuffer.let { b -> FloatArray(b.remaining()).also(b::get) }

    private fun littleEndian(file: File): ByteBuffer = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)

    companion object {
        const val SAMPLE_RATE = 44_100
        private const val STEPS = 8
        private const val VOICES = 10L
        private const val LATENT_DIM = 144L
        private const val FRAME_SAMPLES = 3_072
        private const val TTL_SIZE = 50 * 256
        private const val DP_SIZE = 8 * 16
        private const val TAG_LENGTH = 9
        private val REPLACEMENTS = listOf(
            "–" to "-", "—" to "-", "‑" to "-", "_" to " ", "“" to "\"", "”" to "\"", "‘" to "'", "’" to "'",
            "[" to " ", "]" to " ", "|" to " ", "/" to " ", "#" to " ", "@" to " at ", "•" to " ",
        )
    }
}
