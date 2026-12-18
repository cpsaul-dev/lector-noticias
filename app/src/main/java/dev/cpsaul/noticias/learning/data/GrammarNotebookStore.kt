package dev.cpsaul.noticias.learning.data

import android.content.Context
import dev.cpsaul.noticias.learning.engine.GrammarNote
import dev.cpsaul.noticias.learning.engine.GrammarNotebook

/** Cuaderno de gramática (1.23.0), por idioma y solo en este móvil. */
class GrammarNotebookStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(lang: String): List<GrammarNote> = GrammarNotebook.fromJson(prefs.getString(lang, null))

    fun add(lang: String, note: GrammarNote) {
        prefs.edit().putString(lang, GrammarNotebook.toJson(GrammarNotebook.add(load(lang), note))).apply()
    }

    fun clearAll() = prefs.edit().clear().apply()

    private companion object {
        const val FILE = "aprender_cuaderno_gramatica"
    }
}
