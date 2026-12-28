// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.inputlogic

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.textclassifier.TextClassificationManager
import android.view.textclassifier.TextLanguage
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.runInKeyboardLocale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val STATUS_TIMEOUT_MILLIS = 4_000L

internal class VoiceCorrection(private val ime: LatinIME) {
    private val service = ComponentName(
        "org.schabi.parakeetype",
        "org.schabi.parakeetype.recognition.ParakeetypeRecognitionService",
    )
    private var recognizer: SpeechRecognizer? = null
    private var correction: Job? = null
    private var finishing = false
    private var recognizedSpeech: String? = null
    private val statusHandler = Handler(Looper.getMainLooper())
    private val clearStatus = Runnable {
        recognizedSpeech = null
        ime.setVoiceCorrectionStatus(null, 0, null)
    }

    fun start() {
        if (recognizer != null) {
            stop()
            return
        }
        cancel()
        val connection = ime.currentInputConnection ?: return
        val original = snapshot(connection)
        if (original == null || original.text.isBlank()) {
            inform(R.string.voice_correction_no_text, timeoutMillis = 2_000)
            return
        }
        val serviceIntent = Intent(RecognitionService.SERVICE_INTERFACE).setPackage(service.packageName)
        if (ime.packageManager.queryIntentServices(serviceIntent, 0).none { it.serviceInfo.name == service.className }) {
            inform(R.string.voice_correction_install)
            return
        }
        if (ContextCompat.checkSelfPermission(ime, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ime.startActivity(Intent(ime, VoiceCorrectionPermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }

        val client = SpeechRecognizer.createSpeechRecognizer(ime, service)
        recognizer = client
        inform(R.string.voice_correction_starting, canStop = true)
        client.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (recognizer === client && !finishing) inform(R.string.voice_correction_listening, canStop = true)
            }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                if (recognizer !== client) return
                finishing = true
                inform(R.string.voice_correction_processing, inProgress = true)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                if (recognizer !== client || finishing) return
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (partial.isNullOrBlank() || partial == recognizedSpeech) return
                recognizedSpeech = partial
                inform(R.string.voice_correction_listening, canStop = true)
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
            override fun onError(error: Int) {
                if (recognizer !== client) return
                cancel()
                Log.d("VoiceCorrection", "Speech recognition error: $error")
                val message = when (error) {
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_NO_MATCH ->
                        R.string.voice_correction_no_speech
                    else -> R.string.voice_correction_failed
                }
                inform(message)
            }

            override fun onResults(results: Bundle?) {
                if (recognizer !== client) return
                cancel()
                val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (phrase.isNullOrBlank()) {
                    inform(R.string.voice_correction_no_speech)
                    return
                }
                recognizedSpeech = phrase
                inform(R.string.voice_correction_processing, inProgress = true)
                correction = CoroutineScope(Dispatchers.Main.immediate).launch {
                    val attempts = withContext(Dispatchers.Default) {
                        VoiceCorrectionMatcher.plan(original.text, phrase, original.offset == 0, original.endsAtBoundary) {
                            detectLanguage(original.text)
                        }
                    }
                    if (ime.currentInputConnection !== connection || snapshot(connection) != original) {
                        inform(R.string.voice_correction_text_changed)
                        return@launch
                    }
                    applyCorrections(connection, original, attempts)
                }
            }
        })
        client.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2_000L),
        )
    }

    fun stop() {
        val client = recognizer ?: return
        if (finishing) return
        finishing = true
        inform(R.string.voice_correction_processing, inProgress = true)
        client.stopListening()
    }

    fun cancel() {
        val client = recognizer
        recognizer = null
        finishing = false
        client?.destroy()
        correction?.cancel()
        correction = null
        statusHandler.removeCallbacks(clearStatus)
        clearStatus.run()
    }

    private fun inform(
        message: Int,
        canStop: Boolean = false,
        inProgress: Boolean = canStop,
        timeoutMillis: Long = STATUS_TIMEOUT_MILLIS,
    ) {
        runInKeyboardLocale(ime) { localized ->
            inform(localized.getText(message), canStop, inProgress, timeoutMillis)
        }
    }

    private fun inform(
        message: CharSequence,
        canStop: Boolean = false,
        inProgress: Boolean = canStop,
        timeoutMillis: Long = STATUS_TIMEOUT_MILLIS,
    ) {
        statusHandler.removeCallbacks(clearStatus)
        val speech = recognizedSpeech
        val status = if (speech == null) message else runInKeyboardLocale(ime) { localized ->
            localized.getString(R.string.voice_correction_recognized, speech.replace('\n', ' '), message)
        }
        when {
            canStop -> ime.setVoiceCorrectionStatus(status, R.string.voice_correction_finish, ::stop)
            inProgress -> ime.setVoiceCorrectionStatus(status, 0, null)
            else -> ime.setVoiceCorrectionStatus(status, R.string.voice_correction_retry, ime::startVoiceCorrection)
        }
        if (!inProgress) statusHandler.postDelayed(clearStatus, timeoutMillis)
    }

    private fun detectLanguage(text: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return try {
            val classifier = ime.getSystemService(TextClassificationManager::class.java)?.textClassifier ?: return null
            val result = classifier.detectLanguage(TextLanguage.Request.Builder(text).build())
            if (result.localeHypothesisCount == 0) return null
            val best = result.getLocale(0)
            best.language.takeIf { result.getConfidenceScore(best) >= 0.6f }
        } catch (_: RuntimeException) {
            null
        }
    }

    private data class Snapshot(
        val text: String,
        val offset: Int,
        val selectionStart: Int,
        val selectionEnd: Int,
        val endsAtBoundary: Boolean,
    )

    private fun snapshot(connection: InputConnection): Snapshot? {
        val before = 1_000
        val after = 1_000
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val surrounding = connection.getSurroundingText(before, after, 0)
            if (surrounding != null && surrounding.offset >= 0 &&
                surrounding.selectionStart in 0..surrounding.text.length &&
                surrounding.selectionEnd in surrounding.selectionStart..surrounding.text.length &&
                surrounding.selectionEnd - surrounding.selectionStart <= before + after
            ) {
                return Snapshot(surrounding.text.toString(), surrounding.offset,
                    surrounding.selectionStart, surrounding.selectionEnd,
                    surrounding.text.length - surrounding.selectionEnd < after)
            }
        }
        val extracted = connection.getExtractedText(ExtractedTextRequest().apply {
            hintMaxChars = before + after
        }, 0) ?: return null
        val text = extracted.text ?: return null
        if (extracted.startOffset < 0 || extracted.partialStartOffset >= 0 ||
            extracted.selectionStart !in 0..text.length ||
            extracted.selectionEnd !in extracted.selectionStart..text.length ||
            extracted.selectionEnd - extracted.selectionStart > before + after
        ) return null
        val start = (extracted.selectionStart - before).coerceAtLeast(0)
        val end = (extracted.selectionEnd + after).coerceAtMost(text.length)
        return Snapshot(text.substring(start, end), extracted.startOffset + start,
            extracted.selectionStart - start, extracted.selectionEnd - start, end == text.length)
    }

    private fun applyCorrections(
        connection: InputConnection,
        original: Snapshot,
        attempts: List<VoiceCorrectionMatcher.Attempt>,
    ) {
        if (attempts.isEmpty()) {
            inform(R.string.voice_correction_no_speech)
            return
        }
        val unresolved = attempts.filter { it.replacement == null }.map { it.spoken }.toMutableList()
        val changes = attempts.mapNotNull { attempt ->
            val replacement = attempt.replacement ?: return@mapNotNull null
            if (original.text.substring(replacement.start, replacement.end) == replacement.text) return@mapNotNull null
            attempt.spoken to replacement
        }.distinctBy { it.second }.sortedByDescending { it.second.start }

        var selectionStart = original.selectionStart
        var selectionEnd = original.selectionEnd
        var applied = 0
        if (changes.isNotEmpty()) {
            connection.beginBatchEdit()
            try {
                for ((_, replacement) in changes) {
                    if (!replace(connection, original.offset, replacement)) break
                    selectionStart = positionAfterReplace(selectionStart, replacement)
                    selectionEnd = positionAfterReplace(selectionEnd, replacement)
                    applied++
                }
                connection.setSelection(original.offset + selectionStart, original.offset + selectionEnd)
            } finally {
                connection.endBatchEdit()
            }
        }
        if (applied > 0) {
            ime.onVoiceCorrectionApplied(original.offset + selectionStart, original.offset + selectionEnd)
        }

        if (attempts.size == 1) {
            inform(when {
                unresolved.isNotEmpty() -> R.string.voice_correction_no_match
                changes.isEmpty() -> R.string.voice_correction_same_text
                applied == 1 -> R.string.voice_correction_applied
                else -> R.string.voice_correction_failed
            })
            return
        }

        unresolved += changes.drop(applied).map { it.first }
        if (unresolved.isEmpty() && applied == 0) {
            inform(R.string.voice_correction_same_text)
            return
        }
        runInKeyboardLocale(ime) { localized ->
            val result = localized.resources.getQuantityString(
                R.plurals.voice_correction_batch_applied, applied, applied,
            )
            if (unresolved.isEmpty()) {
                inform(result)
            } else {
                val phrases = unresolved.distinct().joinToString(", ") { "«${it.take(40)}»" }
                inform(localized.getString(R.string.voice_correction_batch_unresolved, result, phrases))
            }
        }
    }

    private fun replace(connection: InputConnection, offset: Int, replacement: VoiceCorrectionMatcher.Replacement): Boolean {
        val start = offset + replacement.start
        val end = offset + replacement.end
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return connection.replaceText(start, end, replacement.text, 1, null)
        }
        return connection.finishComposingText() && connection.setSelection(start, end) &&
            connection.commitText(replacement.text, 1)
    }

    private fun positionAfterReplace(position: Int, replacement: VoiceCorrectionMatcher.Replacement): Int =
        when {
            position <= replacement.start -> position
            position >= replacement.end -> position + replacement.text.length - (replacement.end - replacement.start)
            else -> replacement.start + replacement.text.length
        }
}

class VoiceCorrectionPermissionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val message = if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            R.string.voice_correction_permission_granted
        } else {
            R.string.voice_correction_permission_denied
        }
        val text = runInKeyboardLocale(this) { it.getText(message) }
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
        finish()
    }
}
