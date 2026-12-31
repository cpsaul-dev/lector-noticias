package dev.cpsaul.noticias.learning.audio

import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.IOException

/** Una frase de muestra de cada voz, que viene con la app: se oye sin bajar nada. */
class VoiceSample(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var player: MediaPlayer? = null
    private val _playing = MutableStateFlow<String?>(null)

    /** Id de la voz que suena. */
    val playing: StateFlow<String?> = _playing

    /** Pasajero: si se estaba escuchando una noticia, sigue al acabar la muestra. */
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(SPEECH_ATTRIBUTES)
        .setOnAudioFocusChangeListener { if (it < 0) stop() }
        .build()

    fun play(voiceId: String) {
        stop()
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        _playing.value = voiceId
        val created = MediaPlayer().also { player = it }
        try {
            context.assets.openFd("voices/$voiceId.ogg").use { created.setDataSource(it) }
            created.setAudioAttributes(SPEECH_ATTRIBUTES)
            created.setOnCompletionListener { stop() }
            created.setOnErrorListener { _, _, _ -> stop().let { true } }
            created.setOnPreparedListener { it.start() }
            created.prepareAsync()
        } catch (e: IOException) {
            Log.w("VoiceSample", "No se pudo oír $voiceId", e)
            stop()
        }
    }

    fun stop() {
        if (player == null) return
        _playing.value = null
        player?.release()
        player = null
        audio.abandonAudioFocusRequest(focus)
    }
}
