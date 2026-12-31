package dev.cpsaul.noticias.learning.audio

import android.content.Context
import dev.cpsaul.noticias.learning.engine.SpeechPart

/**
 * Las voces que lleva la app: la de Sapere elegida para el idioma y, si no hay, la natural de
 * siempre ([NaturalVoice]). Si [canSpeak] es false, lee la del móvil.
 */
class AppVoice private constructor(context: Context) {
    private val natural = NaturalVoice.get(context)
    private val sapere = SapereVoices.get(context)
    private val reader = VoiceReader(open = { NativeSynthesizer(sapere, it) }, onBroken = sapere::markBroken)

    fun canSpeak(langCode: String): Boolean = sapere.voiceFor(langCode) != null || natural.canSpeak(langCode)

    fun warmUp() = natural.warmUp()

    /** [rate] es la velocidad elegida, sin ajustes: cada voz aplica los suyos. */
    fun speak(
        base: String,
        parts: List<SpeechPart>,
        langCode: String,
        rate: Float,
        volume: Float,
        listener: NaturalVoice.Listener,
        prefetchNext: List<SpeechPart> = emptyList()
    ) {
        val chosen = sapere.voiceFor(langCode)
        if (chosen == null) {
            reader.stop()
            natural.speak(base, parts, langCode, rate * LearningAudioController.NATURAL_RATE_FACTOR, volume, listener, prefetchNext)
            return
        }
        natural.stop()
        reader.speak(base, parts, chosen.first, chosen.second, rate, volume, listener, prefetchNext)
    }

    /** Dice una palabra o frase suelta (dictado, tarjetas). */
    fun speakOnce(text: String, langCode: String, rate: Float) {
        if (sapere.voiceFor(langCode) == null) {
            reader.stop()
            natural.speakOnce(text, langCode, rate * LearningAudioController.NATURAL_RATE_FACTOR)
            return
        }
        if (text.isBlank()) return
        speak("suelta", listOf(SpeechPart(text, IntArray(text.length) { it }, IntArray(text.length) { it + 1 }, 0L)), langCode, rate, 1f, object : NaturalVoice.Listener {
            override fun onStart(utteranceId: String) = Unit
            override fun onRange(utteranceId: String, start: Int, end: Int) = Unit
            override fun onDone(utteranceId: String) = Unit
            // La voz de Sapere falló y ya no se usará: se dice con la natural, si está.
            override fun onError(utteranceId: String) {
                if (natural.canSpeak(langCode)) natural.speakOnce(text, langCode, rate * LearningAudioController.NATURAL_RATE_FACTOR)
            }
        })
    }

    /** Las voces de Sapere cambian de velocidad sin cortar la frase; las demás, en la siguiente. */
    fun setRate(rate: Float) = reader.setSpeed(rate)

    fun stop() {
        reader.stop()
        natural.stop()
    }

    companion object {
        @Volatile
        private var instance: AppVoice? = null

        fun get(context: Context): AppVoice = instance ?: synchronized(this) {
            instance ?: AppVoice(context.applicationContext).also { instance = it }
        }
    }
}
