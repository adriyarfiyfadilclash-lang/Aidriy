package com.aidriy.app.data.speech

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteOrder

/** Streams mono samples into an M4A (AAC) file using the phone's own encoder. */
class AacWriter(file: File, private val sampleRate: Int) : AutoCloseable {

    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    private val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val info = MediaCodec.BufferInfo()
    private var track = -1
    private var written = 0L

    val durationMs: Long get() = written * 1000 / sampleRate

    init {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
        }
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
    }

    fun write(samples: FloatArray) {
        var offset = 0
        while (offset < samples.size) {
            val index = codec.dequeueInputBuffer(WAIT_US)
            if (index >= 0) {
                val buffer = checkNotNull(codec.getInputBuffer(index)).order(ByteOrder.nativeOrder()).asShortBuffer()
                val count = minOf(buffer.remaining(), samples.size - offset)
                repeat(count) { buffer.put((samples[offset + it] * GAIN).coerceIn(-1f, 1f).times(Short.MAX_VALUE).toInt().toShort()) }
                codec.queueInputBuffer(index, 0, count * 2, timeUs(), 0)
                offset += count
                written += count
            }
            drain(untilEnd = false)
        }
    }

    fun silence(ms: Int) = write(FloatArray(sampleRate * ms / 1000))

    /** Must be called for a playable file; [close] alone only frees the encoder. */
    fun finish() {
        while (true) {
            val index = codec.dequeueInputBuffer(WAIT_US)
            if (index >= 0) {
                codec.queueInputBuffer(index, 0, 0, timeUs(), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                break
            }
            drain(untilEnd = false)
        }
        drain(untilEnd = true)
        muxer.stop()
    }

    override fun close() {
        runCatching { codec.stop() }
        codec.release()
        runCatching { muxer.release() }
    }

    private fun timeUs() = written * 1_000_000 / sampleRate

    private fun drain(untilEnd: Boolean) {
        while (true) {
            val index = codec.dequeueOutputBuffer(info, if (untilEnd) WAIT_US else 0)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!untilEnd) return
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                }
                index >= 0 -> {
                    val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (info.size > 0 && !isConfig) muxer.writeSampleData(track, checkNotNull(codec.getOutputBuffer(index)), info)
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    private companion object {
        const val WAIT_US = 10_000L

        /** The model speaks quietly; its loudest voice still peaks just below full scale with this. */
        const val GAIN = 1.45f
    }
}
