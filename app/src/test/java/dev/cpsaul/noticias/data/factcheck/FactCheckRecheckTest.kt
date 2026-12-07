package dev.cpsaul.noticias.data.factcheck

import dev.cpsaul.noticias.domain.engine.ClaimReviewEntry
import dev.cpsaul.noticias.domain.engine.ClaimReviewMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FactCheckRecheckTest {

    private val article = """
        El Gobierno aprobó este martes la subida de la luz para 2027.

        Según el decreto, el recibo eléctrico subirá un 300 por ciento en enero para todos los hogares.
        La oposición pide explicaciones.
    """.trimIndent()

    @Test
    fun theMatchedSentenceIsTheOneThatSharesMostWordsWithTheClaim() {
        val sentence = ClaimReviewMatcher.bestMatchingSentence("El recibo eléctrico sube un 300 por ciento en enero", article)
        assertTrue(sentence!!.startsWith("Según el decreto, el recibo eléctrico"))
    }

    @Test
    fun noSentenceWhenNothingIsShared() {
        assertNull(ClaimReviewMatcher.bestMatchingSentence("Vacunas y microchips", article))
    }

    @Test
    fun verdictOnlyWhenTheCheckerPublishedOne() {
        fun match(label: String) = FactCheckMatch(
            ClaimReviewEntry(id = "1", claimText = "x", ratingLabel = label, publisherName = "Maldita.es", reviewUrl = "https://maldita.es/a"),
            articleSentence = null
        )
        assertEquals("Falso", match("Falso").verdict)
        assertNull(match("Verificación publicada").verdict)
        assertNull(match("Verificado").verdict)
        assertNull(match(" ").verdict)
    }
}
