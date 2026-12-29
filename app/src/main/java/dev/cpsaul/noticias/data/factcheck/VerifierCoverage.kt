package dev.cpsaul.noticias.data.factcheck

/**
 * Idiomas en los que publican los verificadores que consulta D'Voile ([VerifierWebSearch.SITES]). Para un
 * artículo en otro idioma se avisa de que no hay cobertura: que no salga nada no quiere decir que esté
 * comprobado (V4.4). Desde la 2.9.0 hay verificadores en alemán.
 */
object VerifierCoverage {

    val LANGUAGES = VerifierWebSearch.SITES.map { it.language }.toSet()

    /** true si el artículo está en un idioma que ningún verificador consultado cubre. */
    fun hasGap(articleLanguage: String): Boolean {
        val code = articleLanguage.lowercase().take(2)
        return code.length == 2 && code != "un" && code !in LANGUAGES
    }
}
