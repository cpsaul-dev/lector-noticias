package dev.cpsaul.noticias.learning.data

import android.content.Context

/**
 * Dictado o gramática a medias, guardado en disco para que «seguir donde lo dejaste» sobreviva a que
 * el sistema cierre la app. Basta la semilla: con ella se vuelve a montar la misma ronda.
 */
data class PausedPractice(
    val day: Long,
    val lang: String,
    val seed: Long,
    val index: Int,
    val size: Int
) {
    val left: Int get() = (size - index).coerceAtLeast(0)
}

class PracticeResumeStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun save(kind: String, paused: PausedPractice) {
        prefs.edit()
            .putLong("${kind}_day", paused.day)
            .putString("${kind}_lang", paused.lang)
            .putLong("${kind}_seed", paused.seed)
            .putInt("${kind}_index", paused.index)
            .putInt("${kind}_size", paused.size)
            .apply()
    }

    /** Lo guardado de hoy y del mismo idioma; si no, null. */
    fun load(kind: String, day: Long, lang: String): PausedPractice? {
        if (!prefs.contains("${kind}_seed")) return null
        val paused = PausedPractice(
            day = prefs.getLong("${kind}_day", -1L),
            lang = prefs.getString("${kind}_lang", null).orEmpty(),
            seed = prefs.getLong("${kind}_seed", 0L),
            index = prefs.getInt("${kind}_index", 0),
            size = prefs.getInt("${kind}_size", 0)
        )
        return paused.takeIf { it.day == day && it.lang == lang && it.index in 1 until it.size }
    }

    fun clear(kind: String) {
        prefs.edit()
            .remove("${kind}_day").remove("${kind}_lang").remove("${kind}_seed")
            .remove("${kind}_index").remove("${kind}_size")
            .apply()
    }

    fun clearAll() = prefs.edit().clear().apply()

    companion object {
        private const val FILE = "aprender_seguir"
        const val DICTATION = "dictado"
        const val GRAMMAR = "gramatica"
    }
}
