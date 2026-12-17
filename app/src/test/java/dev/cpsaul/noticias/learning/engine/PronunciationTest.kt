package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class PronunciationTest {
    private val de = Locale.GERMAN

    @Test
    fun everyWordHeardIsGreen() {
        val r = PronunciationCheck.compare("Die Regierung tritt zurück.", listOf("die regierung tritt zurück"), de)
        assertTrue(r.allUnderstood)
        assertEquals(4, r.total)
    }

    @Test
    fun missingWordIsAmberAndBestAlternativeWins() {
        val s = "Der Finanzminister betonte die Konsolidierung."
        val r = PronunciationCheck.compare(s, listOf("der minister betonte", "der finanzminister betonte die konsolidierung"), de)
        assertTrue(r.allUnderstood)
        val r2 = PronunciationCheck.compare(s, listOf("der minister betonte die konsolidierung"), de)
        assertEquals(4, r2.understoodCount)
        assertFalse(r2.words[1].understood)
        assertEquals("Finanzminister", s.substring(r2.words[1].range))
    }

    @Test
    fun eszettDigitsAndOneLetterSlipInLongWords() {
        val r = PronunciationCheck.compare("Die Straße ist 2026 gesperrt worden.", listOf("die strasse ist zweitausendsechsundzwanzig gesperrt worde"), de)
        assertTrue(r.words.toString(), r.allUnderstood)
    }

    @Test
    fun picksSentencesOfReasonableLength() {
        val picked = PronunciationSentences.pick(listOf("Kurz.", "Das ist eine gute Frage für alle.", "Das ist eine gute Frage für alle."), de)
        assertEquals(listOf("Das ist eine gute Frage für alle."), picked)
    }
}
