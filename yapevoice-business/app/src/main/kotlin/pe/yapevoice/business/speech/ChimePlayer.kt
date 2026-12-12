package pe.yapevoice.business.speech

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Sonido de alerta generado por código (dos notas): no usa archivos ni servicios externos. */
class ChimePlayer {
    private val sampleRate = 44_100

    private val pcm: ShortArray by lazy {
        val total = (sampleRate * DURATION_MS / 1000)
        val out = ShortArray(total)
        fun note(freq: Double, startMs: Int, lenMs: Int, gain: Double) {
            val start = sampleRate * startMs / 1000
            val len = sampleRate * lenMs / 1000
            for (i in 0 until len) {
                val idx = start + i
                if (idx >= total) break
                val t = i.toDouble() / sampleRate
                val attack = minOf(1.0, i / (sampleRate * 0.006))
                val env = attack * exp(-6.0 * t)
                val v = sin(2 * PI * freq * t) * 0.8 + sin(4 * PI * freq * t) * 0.2
                val mixed = out[idx] + (v * env * gain * Short.MAX_VALUE).toInt()
                out[idx] = mixed.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
        note(880.0, 0, 330, 0.55)
        note(1318.5, 170, 430, 0.55)
        out
    }

    /** Reproduce el aviso y espera a que termine. */
    suspend fun play(attrs: AudioAttributes, volume: Float) = withContext(Dispatchers.IO) {
        val samples = pcm
        val track = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(samples.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        try {
            track.write(samples, 0, samples.size)
            track.setVolume(volume.coerceIn(0f, 1f))
            track.play()
            delay(DURATION_MS + 80L)
        } finally {
            runCatching { track.stop() }
            track.release()
        }
    }

    private companion object {
        const val DURATION_MS = 620
    }
}
