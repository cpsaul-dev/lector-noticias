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
        fun match(label: String) =
            ClaimReviewEntry(id = "1", claimText = "x", ratingLabel = label, publisherName = "Maldita.es", reviewUrl = "https://maldita.es/a")
        assertEquals("Falso", match("Falso").verdict)
        assertNull(match("Verificación publicada").verdict)
        assertNull(match("Verificado").verdict)
        assertNull(match(" ").verdict)
    }

    /** 2.10.0: palabras del bulo repartidas por un artículo largo no bastan; tienen que coincidir en una frase. */
    @Test
    fun wordsScatteredOverTheArticleAreNotAMatch() {
        val long = """
            El ataque dejó daños en el puerto, según el Gobierno. Los países vecinos piden calma.

            Un vídeo del presidente explica los motivos. La cifra de heridos no se conoce.

            Expertos de varias universidades hablan de una lista de incumplimientos.
        """.trimIndent()
        fun claim(text: String) = ClaimReviewEntry(id = text, claimText = text, ratingLabel = "Falso", publisherName = "V", reviewUrl = "https://v.example/verificacion/1")
        val scattered = claim("Lista de países con heridos y daños en universidades")
        val same = claim("El ataque dejó daños en el puerto")
        assertEquals(listOf(same), ClaimReviewMatcher.findMatchingClaims(long, listOf(scattered, same)))
        assertEquals(2, ClaimReviewMatcher.closestFirst(long, listOf(scattered, same)).size)
    }
}
