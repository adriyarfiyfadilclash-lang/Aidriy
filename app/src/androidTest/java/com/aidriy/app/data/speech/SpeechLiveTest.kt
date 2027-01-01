package com.aidriy.app.data.speech

import android.media.MediaMetadataRetriever
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aidriy.app.AidriyApplication
import com.aidriy.app.domain.speech.SpeechError
import com.aidriy.app.domain.speech.SpeechVoice
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Downloads the real voice model and makes a playable recording on the device. Skipped without network. */
@RunWith(AndroidJUnit4::class)
class SpeechLiveTest {

    private val speech = ApplicationProvider.getApplicationContext<AidriyApplication>().container.speechRepository

    @Test
    fun makesSavesAndDeletesARecording() = runBlocking {
        speech.wipe()
        assertEquals(SpeechError.EMPTY, speech.generate("  ... ", SpeechVoice.AYU, 1f))
        assertEquals(SpeechError.TOO_LONG, speech.generate("a".repeat(SpeechRepository.MAX_CHARS + 1), SpeechVoice.AYU, 1f))

        assertNull(speech.generate("Halo! Kopi ini harganya Rp15.000.", SpeechVoice.BAYU, 1f))
        val outcome: Any = withTimeout(600_000) {
            val done = async { speech.items.first { it.isNotEmpty() }.single() }
            val failed = async { speech.errors.first() }
            select<Any> {
                done.onAwait { it }
                failed.onAwait { it }
            }.also { done.cancel(); failed.cancel() }
        }
        assumeTrue("No network for the download", outcome != SpeechError.OFFLINE && outcome != SpeechError.DOWNLOAD)

        val item = outcome as com.aidriy.app.domain.speech.SpeechItem
        assertEquals(SpeechVoice.BAYU, item.voice)
        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(item.path)
        val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
        retriever.release()
        assertTrue("Unexpected length $ms ms", ms in 2_000..10_000)
        assertTrue(speech.saveToFiles(item))

        speech.delete(item.id)
        assertTrue(speech.items.value.isEmpty())
        assertTrue(!File(item.path).exists())
    }
}
