package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.remote.WebNewsSearch

/**
 * Última comprobación de una frase de la IA contra el párrafo de su cita (2.9.0, Contexto y Preguntar).
 * [GroundingChecker] mira cifras, nombres y etiquetas; esto mira de qué habla la frase: una cita real no
 * vale de percha a una frase que cuenta otra cosa. Solo sirve con la frase y la cita en el mismo idioma;
 * entre idiomas quedan las comprobaciones de [GroundingChecker] y la cita original a la vista.
 */
object EvidenceCheck {

    /** Parte de las palabras con significado de la frase que tiene que estar en lo citado. */
    const val MIN_SHARED = 0.5

    /** Letras que se comparan de cada palabra, para aceptar flexiones («aprobó» y «aprobada»). */
    private const val STEM = 5

    /** En una respuesta corta, «coste» tiene que casar con «costará». */
    private const val ANSWER_STEM = 4

    private val leadingNo = Regex("""(?i)^(no|nein)\s*[,.:;]\s*""")

    private val negation = Regex("""(?i)(?<![\p{L}])(no|nunca|jamás|tampoco|nicht|nie|kein\p{L}*|not|never|cannot|\p{L}+n't)(?![\p{L}])""")

    private fun stems(text: String): Set<String> =
        WebNewsSearch.keywords(text).filter { word -> word.length >= 4 && word.any(Char::isLetter) }.map { it.take(STEM) }.toSet()

    private fun figures(text: String): Set<String> = GroundingChecker.numbersIn(text)

    /** Las cifras escritas con números cuentan como palabras: «178 votos» sitúa la frase tanto como un nombre. */
    private fun words(text: String): Set<String> =
        stems(text) + Regex("""\d[\d.,]*""").findAll(text).mapNotNull { GroundingChecker.canonicalNumber(it.value) }

    fun supports(sentence: String, evidence: List<String>, cited: List<String> = evidence): Boolean {
        val said = words(sentence)
        if (said.isEmpty()) return false
        val source = evidence.joinToString("\n")
        if (addsNegation(sentence, cited)) return false
        val known = stems(source) + figures(source)
        return said.count { it in known } >= said.size * MIN_SHARED
    }

    /**
     * Lo mismo para una respuesta de «Preguntar», que suele ser corta y con otras palabras: basta con que
     * comparta algo con lo citado y no lo niegue. El «No, …» del principio contesta a la pregunta.
     */
    fun answers(answer: String, evidence: List<String>, cited: List<String> = evidence): Boolean {
        val body = answer.trim().replace(leadingNo, "")
        val source = evidence.joinToString("\n")
        if (addsNegation(body, cited)) return false
        val said = words(body).map { it.take(ANSWER_STEM) }.toSet()
        if (said.isEmpty()) return true
        val known = (stems(source) + figures(source)).map { it.take(ANSWER_STEM) }.toSet()
        return said.any { it in known }
    }

    /** true si las dos frases tienen en común alguna palabra con significado. */
    fun shareWords(a: String, b: String): Boolean = stems(a).any { it in stems(b) }

    /** «No subirá» no puede apoyarse en una cita que no niega nada, aunque niegue otra frase de su párrafo. */
    private fun addsNegation(sentence: String, cited: List<String>): Boolean =
        negation.containsMatchIn(sentence) && cited.none(negation::containsMatchIn)

    /** La frase entera de [paragraph] donde está [quote]; el párrafo si la cita ocupa varias. */
    fun citedSentence(quote: String, paragraph: String): String {
        val q = QuoteMatcher.normalize(quote)
        return paragraph.split(Regex("""(?<=[.!?])\s+""")).firstOrNull { QuoteMatcher.normalize(it).contains(q) } ?: paragraph
    }
}
