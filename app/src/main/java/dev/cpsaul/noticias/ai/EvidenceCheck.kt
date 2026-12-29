package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.remote.WebNewsSearch

/**
 * Última comprobación de una frase de la IA contra el párrafo de su cita (2.9.0, Contrastar y Contexto).
 * [GroundingChecker] mira cifras, nombres y etiquetas; esto mira de qué habla la frase: una cita real no
 * vale de percha a una frase que cuenta otra cosa. Solo sirve con la frase y la cita en el mismo idioma;
 * entre idiomas quedan las comprobaciones de [GroundingChecker] y la cita original a la vista.
 */
object EvidenceCheck {

    /** Parte de las palabras con significado de la frase que tiene que estar en lo citado. */
    const val MIN_SHARED = 0.5

    /** Letras que se comparan de cada palabra, para aceptar flexiones («aprobó» y «aprobada»). */
    private const val STEM = 5

    private val negation = Regex("""(?i)(?<![\p{L}])(no|nunca|jamás|tampoco|nicht|nie|kein\p{L}*|not|never|cannot|\p{L}+n't)(?![\p{L}])""")

    private fun stems(text: String): Set<String> =
        WebNewsSearch.keywords(text).filter { word -> word.length >= 4 && word.any(Char::isLetter) }.map { it.take(STEM) }.toSet()

    fun supports(sentence: String, evidence: List<String>): Boolean {
        val said = stems(sentence)
        if (said.isEmpty()) return false
        val source = evidence.joinToString("\n")
        // «No subirá» no puede apoyarse en un párrafo que no niega nada.
        if (negation.containsMatchIn(sentence) && !negation.containsMatchIn(source)) return false
        val known = stems(source)
        return said.count { it in known } >= said.size * MIN_SHARED
    }
}
