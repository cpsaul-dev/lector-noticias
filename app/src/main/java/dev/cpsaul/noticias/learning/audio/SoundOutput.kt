package dev.cpsaul.noticias.learning.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import kotlinx.coroutines.delay
import java.io.IOException

internal val SPEECH_ATTRIBUTES: AudioAttributes by lazy {
    AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
}

/** Por donde suena una voz. */
internal interface SoundOutput {
    /** Muestras que ya se han oído. */
    val played: Long

    /** Más rápido o más lento, con el mismo tono y sin cortar lo que suena. */
    fun setSpeed(speed: Float)
    fun setVolume(volume: Float)

    /** Vuelve cuando el sonido cabe en el altavoz. */
    suspend fun write(sound: ShortArray, from: Int, count: Int)

    /** Calla al momento. Se puede llamar desde otro hilo. */
    fun silence()
    fun close()
}

internal class SpeakerOutput(sampleRate: Int) : SoundOutput {
    private val track: AudioTrack

    init {
        val least = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        try {
            track = AudioTrack.Builder()
                .setAudioAttributes(SPEECH_ATTRIBUTES)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                // Medio segundo. Una voz rápida necesita más que el mínimo.
                .setBufferSizeInBytes(maxOf(least * 2, sampleRate))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (e: UnsupportedOperationException) {
            throw IOException("AudioTrack", e)
        }
        // Sin esto, una palabra más corta que la memoria del altavoz no llegaría a sonar.
        track.startThresholdInFrames = (sampleRate / 10).coerceAtMost(track.bufferSizeInFrames)
        track.play()
    }

    override val played: Long get() = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL

    override fun setSpeed(speed: Float) {
        runCatching { track.playbackParams = PlaybackParams().setSpeed(speed).setPitch(1f) }
    }

    override fun setVolume(volume: Float) {
        track.setVolume(volume)
    }

    override suspend fun write(sound: ShortArray, from: Int, count: Int) {
        var written = 0
        while (written < count) {
            val now = track.write(sound, from + written, count - written, AudioTrack.WRITE_NON_BLOCKING)
            if (now < 0) throw IOException("AudioTrack write $now")
            written += now
            if (written < count) delay(30)
        }
    }

    override fun silence() {
        runCatching {
            track.pause()
            track.flush()
        }
    }

    override fun close() = track.release()
}
