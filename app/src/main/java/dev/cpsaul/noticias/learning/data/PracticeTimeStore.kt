package dev.cpsaul.noticias.learning.data

import android.content.Context
import dev.cpsaul.noticias.learning.engine.PracticeDurations

/**
 * Cuánto duran tus sesiones de cada práctica (1.22.0), solo en este móvil: las últimas 10 de cada
 * una. Con ellas, las filas de Practicar dicen tus minutos reales en vez de un número fijo.
 */
class PracticeTimeStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun samples(kind: String): List<Long> =
        prefs.getString(kind, null).orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }

    fun record(kind: String, durationMillis: Long) {
        val updated = PracticeDurations.append(samples(kind), durationMillis)
        prefs.edit().putString(kind, updated.joinToString(",")).apply()
    }

    /** Minutos de cada práctica: los tuyos si hay bastantes sesiones; si no, los de siempre. */
    fun minutes(): Map<String, Int> = DEFAULT_MINUTES.mapValues { (kind, default) ->
        PracticeDurations.minutes(samples(kind), default)
    }

    fun clearAll() = prefs.edit().clear().apply()

    companion object {
        private const val FILE = "aprender_minutos"
        const val DICTATION = "dictado"
        const val GRAMMAR = "gramatica"
        const val WRITING = "escribir"
        const val PRONUNCIATION = "pronunciar"
        const val FORMS = "formas"
        const val NUMBERS = "numeros"
        const val WORD_ORDER = "ordenar"
        val DEFAULT_MINUTES = mapOf(
            DICTATION to 2, GRAMMAR to 3, WRITING to 5, PRONUNCIATION to 3, FORMS to 2, NUMBERS to 2, WORD_ORDER to 3
        )
    }
}
