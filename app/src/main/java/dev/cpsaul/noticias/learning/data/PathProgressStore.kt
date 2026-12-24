package dev.cpsaul.noticias.learning.data

import android.content.Context
import dev.cpsaul.noticias.learning.engine.PathProgress
import dev.cpsaul.noticias.learning.engine.PathStep

/** Los pasos del camino hechos hoy (1.36.0). Vale para un día y un idioma: al cambiar, empieza de cero. */
class PathProgressStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(day: Long, lang: String): PathProgress {
        if (prefs.getLong(KEY_DAY, -1L) != day || prefs.getString(KEY_LANG, null) != lang) return PathProgress()
        return PathProgress(done = steps(KEY_DONE), skipped = steps(KEY_SKIPPED))
    }

    fun save(day: Long, lang: String, progress: PathProgress) {
        prefs.edit()
            .putLong(KEY_DAY, day)
            .putString(KEY_LANG, lang)
            .putString(KEY_DONE, progress.done.joinToString(",") { it.name })
            .putString(KEY_SKIPPED, progress.skipped.joinToString(",") { it.name })
            .apply()
    }

    fun clearAll() = prefs.edit().clear().apply()

    private fun steps(key: String): Set<PathStep> {
        val names = prefs.getString(key, null).orEmpty().split(',')
        return PathStep.entries.filter { it.name in names }.toSet()
    }

    private companion object {
        const val FILE = "aprender_camino"
        const val KEY_DAY = "dia"
        const val KEY_LANG = "idioma"
        const val KEY_DONE = "hechos"
        const val KEY_SKIPPED = "sin_material"
    }
}
