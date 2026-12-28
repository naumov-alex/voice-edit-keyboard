package org.schabi.parakeetype.inference

import org.json.JSONArray
import org.schabi.parakeetype.audio.AudioChunk
import org.schabi.parakeetype.audio.PIPELINE_SAMPLE_RATE
import org.schabi.parakeetype.settings.model.SILERO_VAD_FILE
import org.schabi.parakeetype.settings.model.TINY_ASR_LANGUAGES
import org.schabi.parakeetype.settings.model.TINY_ASR_LANGUAGE_FILE
import org.schabi.parakeetype.settings.model.TINY_ASR_MODEL_FILE
import java.io.File
import java.util.Locale

/** Runs TinyASR on the bounded PCM windows supplied by [InferenceRepository]. */
internal class TinyAsrEngine : SpeechEngine {
    @Volatile private var model = 0L
    override val isLoaded: Boolean get() = model != 0L

    private var forcedLanguage = ""
    @Volatile override var currentLanguage: String = "en"
        private set

    @Synchronized
    override fun load(modelDir: File) {
        check(!isLoaded) { "TinyASR is already loaded" }
        try {
            System.loadLibrary("parakeetype_tinyasr")
        } catch (e: UnsatisfiedLinkError) {
            throw IllegalStateException("TinyASR native library could not be loaded", e)
        }
        model = nativeLoad(
            File(modelDir, TINY_ASR_MODEL_FILE).readBytes(),
            File(modelDir, SILERO_VAD_FILE).readBytes(),
            File(modelDir, TINY_ASR_LANGUAGE_FILE).readBytes(),
        )
        check(isLoaded) { "TinyASR returned an empty model handle" }
    }

    @Synchronized
    override fun setLanguage(tag: String) {
        val language = tag.substringBefore('-').lowercase(Locale.ROOT)
        forcedLanguage = language.takeIf { it in TINY_ASR_LANGUAGES }.orEmpty()
        currentLanguage = forcedLanguage.ifEmpty { "en" }
    }

    @Synchronized
    override fun transcribe(chunk: AudioChunk): TranscriptResult {
        return try {
            check(isLoaded) { "TinyASR is not loaded" }
            require(chunk.sampleRate == PIPELINE_SAMPLE_RATE)
            if (chunk.samples.isEmpty()) return TranscriptResult.Final("")
            val audio = FloatArray(chunk.samples.size) { chunk.samples[it] / 32_768f }
            val lines = nativeTranscribe(model, audio, forcedLanguage).decodeToString().lineSequence().iterator()
            val language = lines.next()
            val text = StringBuilder()
            for (piece in lines) {
                if (piece.isEmpty()) continue
                val decoded = JSONArray(piece)
                for (i in 0 until decoded.length()) {
                    val word = decoded.getJSONObject(i)
                    val value = word.getString("text")
                    if (text.isNotEmpty() && !word.optBoolean("join")) text.append(' ')
                    text.append(value)
                }
            }
            if (language in TINY_ASR_LANGUAGES) currentLanguage = language
            TranscriptResult.Final(text.toString())
        } catch (e: Exception) {
            TranscriptResult.Failure(e)
        }
    }

    @Synchronized
    override fun close() {
        if (isLoaded) {
            nativeClose(model)
            model = 0L
        }
    }

    private external fun nativeLoad(weights: ByteArray, vad: ByteArray, languageModel: ByteArray): Long
    private external fun nativeTranscribe(handle: Long, audio: FloatArray, language: String): ByteArray
    private external fun nativeClose(handle: Long)
}
