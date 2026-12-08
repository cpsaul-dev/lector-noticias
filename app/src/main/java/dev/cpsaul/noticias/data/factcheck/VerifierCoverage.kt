package dev.cpsaul.noticias.data.factcheck

/**
 * Idiomas en los que publican los verificadores que consulta Pulse (Maldita, Newtral y Chequeado
 * en español; Full Fact en inglés). Para un artículo en otro idioma (p. ej. alemán, Austria) se
 * avisa de que no hay cobertura: que no salga nada no quiere decir que esté comprobado (V4.4).
 */
object VerifierCoverage {

    val LANGUAGES = setOf("es", "en")

    /** true si el artículo está en un idioma que ningún verificador consultado cubre. */
    fun hasGap(articleLanguage: String): Boolean {
        val code = articleLanguage.lowercase().take(2)
        return code.length == 2 && code != "un" && code !in LANGUAGES
    }
}
