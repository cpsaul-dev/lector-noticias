package dev.cpsaul.noticias.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.9.0: verificaciones en alemán, donde todos los sustantivos van en mayúscula. */
class GermanClaimMatchTest {

    private val article = "Der Nationalrat hat das neue Klimagesetz beschlossen. Das Klimagesetz verbietet keine Gasheizungen, " +
        "schreibt aber ab Jänner strengere Grenzwerte für neue Heizungen vor. Die Opposition in Wien kritisiert die Kosten."

    private fun claim(id: String, text: String) =
        ClaimReviewEntry(id = id, claimText = text, ratingLabel = "Falsch", publisherName = "APA", reviewUrl = "https://apa.at/faktencheck/$id")

    @Test
    fun aClaimAboutTheSameTopicMatches() {
        val matches = ClaimReviewMatcher.findMatchingClaims(article, listOf(claim("1", "Das Klimagesetz verbietet Gasheizungen ab Jänner")))
        assertEquals(listOf("1"), matches.map { it.id })
    }

    @Test
    fun sharingTwoCommonNounsIsNotEnough() {
        val matches = ClaimReviewMatcher.findMatchingClaims(article, listOf(claim("2", "Die Opposition in Wien hat bei der Wahl betrogen")))
        assertTrue(matches.isEmpty())
    }
}
