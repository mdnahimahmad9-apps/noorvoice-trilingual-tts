package com.noorvoice.tts.system

import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import android.util.Log
import com.noorvoice.tts.engine.ClauseSplitter
import com.noorvoice.tts.engine.LowLatencyAudioPlayer
import com.noorvoice.tts.engine.TtsEngineManager
import com.noorvoice.tts.text.TrilingualTextRepair
import java.util.concurrent.ArrayBlockingQueue
import kotlin.concurrent.thread

/**
 * Android system TTS engine. Any app that selects NoorVoice in
 * Settings > Text-to-speech output gets Bengali, Arabic and English speech.
 *
 * Clause lookahead: clause N is written to the callback while clause N+1 is
 * synthesised, so speech starts at once and does not stutter.
 */
class TrilingualTtsService : TextToSpeechService() {

    @Volatile
    private var stopRequested = false

    @Volatile
    private var lastLanguage = "eng-USA"

    override fun onCreate() {
        super.onCreate()
        TtsEngineManager.loadDictionary(applicationContext)
        thread(name = "noorvoice-warmup") {
            TtsEngineManager.ensureLoaded(applicationContext)
        }
    }

    override fun onGetLanguage(): Array<String> {
        val parts = lastLanguage.split('-', limit = 2)
        return arrayOf(parts[0], parts.getOrElse(1) { "" }, "")
    }

    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?): Int {
        val base = normalizeLanguage(lang) ?: return TextToSpeech.LANG_NOT_SUPPORTED
        lastLanguage = iso3(base) + "-" + (country ?: "")
        return if (country.isNullOrEmpty()) {
            TextToSpeech.LANG_AVAILABLE
        } else {
            TextToSpeech.LANG_COUNTRY_AVAILABLE
        }
    }

    override fun onLoadLanguage(lang: String?, country: String?, variant: String?): Int =
        onIsLanguageAvailable(lang, country, variant)

    override fun onStop() {
        stopRequested = true
        TtsEngineManager.stopSpeaking()
    }

    override fun onSynthesizeText(request: SynthesisRequest, callback: SynthesisCallback) {
        stopRequested = false
        TtsEngineManager.cancelRequested = false

        val language = normalizeLanguage(request.language) ?: "en"
        lastLanguage = iso3(language) + "-" + request.country

        val repaired = TrilingualTextRepair.repair(request.text ?: "")
        if (repaired.isBlank()) {
            callback.start(22050, AudioFormat.ENCODING_PCM_16BIT, 1)
            callback.done()
            return
        }

        if (!TtsEngineManager.ensureLoaded(applicationContext)) {
            Log.w(TAG, "no voice model: ${TtsEngineManager.lastError}")
            callback.error()
            return
        }

        val sampleRate = TtsEngineManager.currentSampleRate()
        val started = callback.start(sampleRate, AudioFormat.ENCODING_PCM_16BIT, 1)
        if (started != TextToSpeech.SUCCESS) {
            callback.error()
            return
        }

        val speed = (request.speechRate.takeIf { it > 0 } ?: 100) / 100f
        val pitch = (request.pitch.takeIf { it > 0 } ?: 100) / 100f
        val clauses = ClauseSplitter.split(repaired)

        val queue = ArrayBlockingQueue<FloatArray>(128)
        val sentinel = FloatArray(0)

        val producer = thread(name = "noorvoice-producer") {
            try {
                for (clause in clauses) {
                    if (stopRequested) break
                    TtsEngineManager.synthesizeClause(clause, speed) { samples ->
                        if (stopRequested) {
                            false
                        } else {
                            queue.put(samples)
                            true
                        }
                    }
                }
            } catch (t: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (t: Throwable) {
                Log.e(TAG, "synthesis error", t)
            } finally {
                try {
                    queue.put(sentinel)
                } catch (t: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
        }

        try {
            while (true) {
                val chunk = queue.take()
                if (chunk === sentinel || chunk.isEmpty()) break
                if (stopRequested) break
                val pcm = LowLatencyAudioPlayer.toPcm16(
                    LowLatencyAudioPlayer.resample(chunk, 1.0f / pitch.coerceIn(0.5f, 2.0f))
                )
                val bytes = LowLatencyAudioPlayer.toPcm16Bytes(pcm)
                var offset = 0
                val maxBuffer = callback.maxBufferSize.coerceAtLeast(2048)
                while (offset < bytes.size) {
                    if (stopRequested) break
                    val count = minOf(maxBuffer, bytes.size - offset)
                    val written = callback.audioAvailable(bytes, offset, count)
                    if (written != TextToSpeech.SUCCESS) {
                        stopRequested = true
                        break
                    }
                    offset += count
                }
            }
            if (!stopRequested) {
                callback.done()
            }
        } catch (t: InterruptedException) {
            Thread.currentThread().interrupt()
            callback.error()
        } catch (t: Throwable) {
            Log.e(TAG, "playback error", t)
            callback.error()
        } finally {
            stopRequested = true
            TtsEngineManager.cancelRequested = true
            producer.interrupt()
        }
    }

    private fun normalizeLanguage(language: String?): String? {
        val value = language?.lowercase()?.trim() ?: return null
        return when (value) {
            "ben", "bn", "bengali" -> "bn"
            "ara", "ar", "arabic" -> "ar"
            "eng", "en", "english" -> "en"
            else -> null
        }
    }

    private fun iso3(language: String): String = when (language) {
        "bn" -> "ben"
        "ar" -> "ara"
        else -> "eng"
    }

    companion object {
        private const val TAG = "NoorVoiceTtsService"

        val SUPPORTED_LOCALES: List<Pair<String, String>> = listOf(
            "ben" to "BGD",
            "ben" to "IND",
            "ara" to "SAU",
            "ara" to "",
            "eng" to "USA",
            "eng" to "GBR"
        )
    }
}
