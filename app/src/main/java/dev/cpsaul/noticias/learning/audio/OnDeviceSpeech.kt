package dev.cpsaul.noticias.learning.audio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Reconocimiento de voz solo en el móvil (1.18.0), para la práctica de pronunciación. Usa
 * [SpeechRecognizer.createOnDeviceSpeechRecognizer]: el audio no sale del teléfono y no se guarda.
 * Si el móvil no tiene reconocimiento sin conexión, no se usa ningún servicio en la nube: se avisa.
 *
 * Pide primero alemán de Austria (de-AT); si el modelo del móvil no lo tiene, alemán (de-DE), y lo dice
 * en [Listener.onResults] para que la pantalla lo enseñe.
 */
class OnDeviceSpeech(context: Context) {
    interface Listener {
        fun onReady()
        fun onLevel(rms: Float)
        fun onResults(alternatives: List<String>, languageTag: String)
        fun onError(reason: Failure)
    }

    enum class Failure { UNAVAILABLE, NO_MATCH, LANGUAGE, OTHER }

    private val appContext = context.applicationContext
    private var recognizer: SpeechRecognizer? = null

    val isAvailable: Boolean
        get() = runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext) }.getOrDefault(false)

    /** Empieza a escuchar en [languageTag] (p. ej. «de-AT»); [fallbackTag] si ese idioma no está. */
    fun start(languageTag: String, fallbackTag: String?, listener: Listener) {
        cancel()
        if (!isAvailable) {
            listener.onError(Failure.UNAVAILABLE)
            return
        }
        val rec = runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext) }.getOrNull()
        if (rec == null) {
            listener.onError(Failure.UNAVAILABLE)
            return
        }
        recognizer = rec
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = listener.onReady()
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = listener.onLevel(rmsdB)
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onResults(results: Bundle?) {
                val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                cancel()
                if (list.isEmpty()) listener.onError(Failure.NO_MATCH) else listener.onResults(list, languageTag)
            }

            override fun onError(error: Int) {
                cancel()
                val languageProblem = error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                    error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                when {
                    languageProblem && fallbackTag != null -> start(fallbackTag, null, listener)
                    languageProblem -> listener.onError(Failure.LANGUAGE)
                    error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        listener.onError(Failure.NO_MATCH)
                    else -> listener.onError(Failure.OTHER)
                }
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, MAX_ALTERNATIVES)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        runCatching { rec.startListening(intent) }.onFailure {
            cancel()
            listener.onError(Failure.OTHER)
        }
    }

    /** Pide al sistema que baje el modelo sin conexión de [languageTag] (el sistema enseña su aviso). */
    fun downloadModel(languageTag: String) {
        if (!isAvailable) return
        val rec = runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext) }.getOrNull() ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
        }
        runCatching { rec.triggerModelDownload(intent) }
        runCatching { rec.destroy() }
    }

    /** Deja de escuchar y da lo oído hasta ahora. */
    fun stopListening() {
        runCatching { recognizer?.stopListening() }
    }

    fun cancel() {
        val rec = recognizer ?: return
        recognizer = null
        runCatching { rec.cancel() }
        runCatching { rec.destroy() }
    }

    private companion object {
        const val MAX_ALTERNATIVES = 5
    }
}
