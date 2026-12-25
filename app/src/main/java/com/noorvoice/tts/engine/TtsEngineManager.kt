package com.noorvoice.tts.engine

import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import com.noorvoice.tts.text.PronunciationDictionary
import com.noorvoice.tts.text.TrilingualG2P
import java.io.File

data class EngineStatus(
    val loaded: Boolean,
    val source: String,
    val sampleRate: Int,
    val modelDir: String?
)

/**
 * Keeps one OfflineTts instance warm in memory for the whole process.
 *
 * A clause is synthesised straight into the caller's audio callback, so the
 * first sound starts as soon as the first clause is ready.
 */
object TtsEngineManager {

    private const val TAG = "NoorVoiceEngine"

    private val lock = Any()

    @Volatile
    private var tts: OfflineTts? = null

    @Volatile
    private var sampleRate = 22050

    @Volatile
    private var tokenSymbols: Set<Char> = emptySet()

    @Volatile
    private var modelDirPath: String? = null

    @Volatile
    private var source = "none"

    @Volatile
    private var dictionary: PronunciationDictionary = PronunciationDictionary.EMPTY

    @Volatile
    var lastError: String? = null
        private set

    @Volatile
    var cancelRequested: Boolean = false

    fun status(context: Context): EngineStatus {
        val loaded = tts != null
        return EngineStatus(
            loaded = loaded,
            source = if (loaded) source else ModelStore.modelSource(context),
            sampleRate = sampleRate,
            modelDir = modelDirPath
        )
    }

    fun isLoaded(): Boolean = tts != null

    fun currentSampleRate(): Int = sampleRate

    fun setDictionary(context: Context, value: PronunciationDictionary) {
        dictionary = value
        ModelStore.writeCustomWords(context, renderDictionary(value))
    }

    fun loadDictionary(context: Context): PronunciationDictionary {
        val parsed = PronunciationDictionary.parse(ModelStore.readCustomWords(context))
        dictionary = parsed
        return parsed
    }

    private fun renderDictionary(value: PronunciationDictionary): String =
        value.entries().entries
            .distinctBy { it.key.lowercase() }
            .joinToString("\n") { "${it.key} = ${it.value}" }

    /** Load the engine if needed. Safe to call from any thread. */
    fun ensureLoaded(context: Context): Boolean {
        if (tts != null) return true
        return synchronized(lock) {
            if (tts != null) return true
            loadLocked(context)
        }
    }

    fun reload(context: Context): Boolean = synchronized(lock) {
        unloadLocked()
        loadLocked(context)
    }

    fun unload() = synchronized(lock) { unloadLocked() }

    private fun unloadLocked() {
        try {
            tts?.release()
        } catch (t: Throwable) {
            Log.w(TAG, "release failed", t)
        }
        tts = null
        tokenSymbols = emptySet()
        modelDirPath = null
        source = "none"
    }

    private fun loadLocked(context: Context): Boolean {
        val started = System.currentTimeMillis()
        return try {
            val dir = ModelStore.activeModelDir(context)
            if (dir == null) {
                lastError = "No voice model found"
                return false
            }
            val model = File(dir, "model.onnx")
            val tokens = File(dir, "tokens.txt")
            val lexicon = File(dir, "lexicon.txt")
            val config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    vits = OfflineTtsVitsModelConfig(
                        model = model.absolutePath,
                        tokens = tokens.absolutePath,
                        lexicon = if (lexicon.isFile) lexicon.absolutePath else ""
                    ),
                    numThreads = 2,
                    debug = false,
                    provider = "cpu"
                ),
                maxNumSentences = 1
            )
            val engine = OfflineTts(config = config)
            val rate = try {
                engine.sampleRate()
            } catch (t: Throwable) {
                22050
            }
            tts = engine
            sampleRate = if (rate > 0) rate else 22050
            tokenSymbols = readTokenSymbols(tokens)
            modelDirPath = dir.absolutePath
            source = ModelStore.modelSource(context)
            lastError = null
            Log.i(TAG, "engine loaded from $dir in ${System.currentTimeMillis() - started} ms")
            true
        } catch (t: Throwable) {
            lastError = t.message ?: t.javaClass.simpleName
            Log.e(TAG, "could not load the voice model", t)
            unloadLocked()
            false
        }
    }

    private fun readTokenSymbols(tokens: File): Set<Char> {
        if (!tokens.isFile) return emptySet()
        val set = HashSet<Char>(256)
        try {
            tokens.forEachLine { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty()) return@forEachLine
                val symbol = trimmed.split(' ', '\t').first()
                if (symbol.length == 1) set.add(symbol[0])
            }
        } catch (t: Throwable) {
            Log.w(TAG, "could not read tokens.txt", t)
        }
        return set
    }

    /**
     * Synthesise one clause. [onSamples] receives float samples as soon as the
     * native engine produces them; return false to stop immediately.
     */
    fun synthesizeClause(
        text: String,
        speed: Float,
        onSamples: (FloatArray) -> Boolean
    ): Boolean {
        val engine = tts ?: return false
        if (text.isBlank()) return true
        cancelRequested = false

        val ipa = try {
            TrilingualG2P.toIpa(text, dictionary)
        } catch (t: Throwable) {
            ""
        }
        val codepoints = phonemeCodepoints(ipa)

        try {
            if (codepoints != null) {
                val config = GenerationConfig(
                    speed = speed.coerceIn(0.5f, 2.0f),
                    sid = 0,
                    phonemeCodepoints = arrayOf(codepoints)
                )
                engine.generateWithConfigAndCallback(ipa, config) { samples ->
                    if (cancelRequested || !onSamples(samples)) 0 else 1
                }
                return true
            }
        } catch (t: Throwable) {
            Log.w(TAG, "phoneme synthesis failed, falling back to text", t)
        }

        return try {
            val config = GenerationConfig(speed = speed.coerceIn(0.5f, 2.0f), sid = 0)
            engine.generateWithConfigAndCallback(text, config) { samples ->
                if (cancelRequested || !onSamples(samples)) 0 else 1
            }
            true
        } catch (t: Throwable) {
            lastError = t.message ?: t.javaClass.simpleName
            Log.e(TAG, "synthesis failed", t)
            false
        }
    }

    /**
     * Unicode codepoints of the IPA string, but only when tokens.txt knows every
     * symbol. Otherwise null and the engine falls back to plain text input.
     */
    private fun phonemeCodepoints(ipa: String): IntArray? {
        if (ipa.isBlank()) return null
        val symbols = tokenSymbols
        if (symbols.isEmpty()) return null
        val points = ArrayList<Int>(ipa.length)
        for (c in ipa) {
            if (c == ' ') {
                if (symbols.contains(' ')) points.add(c.code)
                continue
            }
            if (!symbols.contains(c)) return null
            points.add(c.code)
        }
        return if (points.isEmpty()) null else points.toIntArray()
    }

    fun stopSpeaking() {
        cancelRequested = true
    }
}
