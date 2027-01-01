package com.aidriy.app.domain.speech

/** The built-in voices, in the order the voice file stores them. Names are ours. */
enum class SpeechVoice(val displayName: String, val female: Boolean) {
    AYU("Ayu", true),
    BUNGA("Bunga", true),
    CITRA("Citra", true),
    DEWI("Dewi", true),
    INTAN("Intan", true),
    BAYU("Bayu", false),
    DAMAR("Damar", false),
    GALIH("Galih", false),
    RAKA("Raka", false),
    SURYA("Surya", false);

    companion object {
        fun from(name: String?): SpeechVoice = entries.firstOrNull { it.name == name } ?: AYU
    }
}

enum class SpeechError { EMPTY, TOO_LONG, OFFLINE, DOWNLOAD, NO_SPACE, FAILED }

/** One finished recording. */
data class SpeechItem(
    val id: String,
    val title: String,
    val voice: SpeechVoice,
    val durationMs: Long,
    val createdAt: Long,
    val path: String,
)

sealed interface SpeechJob {
    data object Idle : SpeechJob
    data class Downloading(val done: Long, val total: Long) : SpeechJob
    data class Generating(val done: Int, val total: Int) : SpeechJob
}
