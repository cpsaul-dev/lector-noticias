package dev.cpsaul.noticias.learning.audio

import androidx.annotation.Keep

/**
 * El motor de voces de Sapere, en Rust (`rust/voces`). Lanza IOException si algo falla, y
 * UnsatisfiedLinkError si el móvil no es de 64 bits ARM.
 */
internal object NativeSpeech {
    init {
        System.loadLibrary("voces")
    }

    /** Recibe el sonido por partes, según se hace. Devuelve false para parar. Rust la llama por su nombre. */
    @Keep
    fun interface Sink {
        fun add(sound: ShortArray): Boolean
    }

    /** Abre un modelo. Ocupa memoria hasta [close]. */
    @JvmStatic external fun open(path: String): Long

    /** Nadie puede estar usándolo. */
    @JvmStatic external fun close(handle: Long)

    @JvmStatic external fun sampleRate(handle: Long): Int

    /** Lee un texto corto con la voz del fichero [voice]. */
    @JvmStatic external fun speak(handle: Long, text: String, language: String, voice: String, volume: Float, sink: Sink)
}
