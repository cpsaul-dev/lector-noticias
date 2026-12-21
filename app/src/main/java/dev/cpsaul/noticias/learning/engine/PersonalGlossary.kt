package dev.cpsaul.noticias.learning.engine

import java.util.Locale

/**
 * Glosario personal (1.16.0): al tocar una palabra que ya está en tu vocabulario, la ficha sale al
 * momento de tus datos, sin IA. Solo si no hay duda del sentido: la frase es una de las tuyas, o la
 * palabra tiene un solo sentido guardado. Si no, se pregunta a la IA como siempre.
 */
object PersonalGlossary {
    data class Entry(
        val id: String,
        val lemma: String,
        val surfaceForm: String,
        val declaredKnown: Boolean,
        val contexts: List<String>
    )

    fun match(tapped: String, sentence: String, entries: List<Entry>, locale: Locale): Entry? {
        val form = tapped.trim().lowercase(locale)
        if (form.isBlank()) return null
        val candidates = entries.filter {
            it.surfaceForm.trim().lowercase(locale) == form || it.lemma.trim().lowercase(locale) == form
        }
        if (candidates.isEmpty()) return null
        val key = normalize(sentence)
        candidates.firstOrNull { e -> e.contexts.any { normalize(it) == key } }?.let { return it }
        return candidates.singleOrNull()
    }

    private fun normalize(s: String): String = s.trim().replace(Regex("\\s+"), " ")
}
