package com.noorvoice.tts.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.roundToInt

/**
 * Low latency playback for the in-app test box.
 * Short sample buffers are written straight into a streaming AudioTrack.
 */
class LowLatencyAudioPlayer {

    private var track: AudioTrack? = null
    private var sampleRate: Int = 24000
    @Volatile private var running = false

    fun start(rate: Int) {
        release()
        sampleRate = if (rate > 0) rate else 24000
        val minBuffer = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        val builder = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuffer * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }
        val audioTrack = builder.build()
        audioTrack.play()
        track = audioTrack
        running = true
    }

    fun write(samples: FloatArray, pitchFactor: Float = 1.0f) {
        val audioTrack = track ?: return
        if (!running) return
        val shorts = toPcm16(resample(samples, pitchFactor))
        if (shorts.isEmpty()) return
        audioTrack.write(shorts, 0, shorts.size)
    }

    fun stop() {
        running = false
        val audioTrack = track
        track = null
        try {
            audioTrack?.pause()
            audioTrack?.flush()
        } catch (t: Throwable) {
            // ignore
        }
        try {
            audioTrack?.release()
        } catch (t: Throwable) {
            // ignore
        }
    }

    fun release() = stop()

    fun isPlaying(): Boolean = running

    companion object {
        fun toPcm16(samples: FloatArray): ShortArray {
            val out = ShortArray(samples.size)
            for (i in samples.indices) {
                out[i] = (samples[i].coerceIn(-1f, 1f) * 32767f).roundToInt().toShort()
            }
            return out
        }

        fun toPcm16Bytes(samples: ShortArray): ByteArray {
            val bytes = ByteArray(samples.size * 2)
            for (i in samples.indices) {
                val value = samples[i].toInt()
                bytes[i * 2] = (value and 0xFF).toByte()
                bytes[i * 2 + 1] = ((value shr 8) and 0xFF).toByte()
            }
            return bytes
        }

        /** Cheap pitch shift: resampling changes the playback rate of the buffer. */
        fun resample(samples: FloatArray, factor: Float): FloatArray {
            if (factor <= 0f || kotlin.math.abs(factor - 1f) < 0.01f || samples.isEmpty()) return samples
            val length = (samples.size / factor).toInt().coerceAtLeast(1)
            val out = FloatArray(length)
            for (i in out.indices) {
                val source = i * factor
                val index = source.toInt().coerceIn(0, samples.size - 1)
                val next = (index + 1).coerceAtMost(samples.size - 1)
                val fraction = source - index
                out[i] = samples[index] * (1f - fraction) + samples[next] * fraction
            }
            return out
        }
    }
}
