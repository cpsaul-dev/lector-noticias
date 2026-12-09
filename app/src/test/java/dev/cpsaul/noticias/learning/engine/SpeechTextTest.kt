package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextTest {

    private fun spoken(sentence: String, lang: String) =
        SpeechText.prepare(sentence, lang).joinToString(" | ") { it.text.trim() }

    @Test
    fun germanAbbreviationsAreReadInFull() {
        val s = "Die Preise steigen z. B. bei Strom bzw. Gas um ca. 3 Mio. Euro."
        val out = SpeechText.normalizeForSpeech(s, "de")
        assertEquals("Die Preise steigen zum Beispiel bei Strom beziehungsweise Gas um circa 3 Millionen Euro.", out)
    }

    @Test
    fun austrianPartiesAreSpelledAndWordAcronymsReadAsWords() {
        val out = SpeechText.normalizeForSpeech("ÖVP und SPÖ streiten, die NEOS und die NATO schweigen.", "de")
        assertEquals("Ö Vau Pe und Ess Pe Ö streiten, die Neos und die Nato schweigen.", out)
        assertEquals("Landeshauptmann Mikl-Leitner in Sankt Pölten", SpeechText.normalizeForSpeech("LH Mikl-Leitner in St. Pölten", "de"))
    }

    @Test
    fun germanTimesAndRanges() {
        assertEquals("um 14 Uhr 30 und um 9 Uhr", SpeechText.normalizeForSpeech("um 14.30 Uhr und um 9.00 Uhr", "de"))
        assertEquals("von 2020 bis 2024", SpeechText.normalizeForSpeech("von 2020-2024", "de"))
        assertEquals("10 bis 15 Grad", SpeechText.normalizeForSpeech("10–15 Grad", "de"))
    }

    @Test
    fun spanishAbbreviationsAndAcronyms() {
        val out = SpeechText.normalizeForSpeech("El Sr. Pérez viajó a EE. UU. con el PP y el PSOE, etc.", "es")
        assertEquals("El señor Pérez viajó a Estados Unidos con el pepé y el pesoe, etcétera", out)
        assertEquals("la u e y la i a", SpeechText.normalizeForSpeech("la UE y la IA", "es"))
        assertEquals("a las 14:30 horas", SpeechText.normalizeForSpeech("a las 14.30 h", "es"))
    }

    @Test
    fun spanishScoreIsNotARange() {
        assertEquals("ganó 2-1 en 2023", SpeechText.normalizeForSpeech("ganó 2-1 en 2023", "es"))
    }

    @Test
    fun unknownCapsWithoutVowelsAreSpelledShoutedWordsAreNotRomanNumeralsKept() {
        assertEquals("la de ge te multa", SpeechText.normalizeForSpeech("la DGT multa", "es"))
        assertEquals("Breaking: siglo XX y XXI", SpeechText.normalizeForSpeech("BREAKING: siglo XX y XXI", "es"))
    }

    @Test
    fun thousandsWithHardSpaceAndSlashBetweenWords() {
        assertEquals("1500 Menschen und oder Tiere", SpeechText.normalizeForSpeech("1 500 Menschen und/oder Tiere", "de"))
    }

    @Test
    fun otherLanguagesAreLeftAlmostAsTheyAre() {
        assertEquals("The EU and the UN.", SpeechText.normalizeForSpeech("The EU and the UN.", "en"))
    }

    @Test
    fun clausePunctuationSplitsWithPausesButCommasDoNot() {
        val s = "Der Kanzler sagte: Wir werden das Budget sanieren; die Opposition widerspricht – wie immer – heftig."
        val parts = SpeechText.prepare(s, "de")
        assertEquals(4, parts.size)
        assertEquals(SpeechText.COLON_PAUSE_MS, parts[0].pauseAfterMs)
        assertEquals(SpeechText.SEMICOLON_PAUSE_MS, parts[1].pauseAfterMs)
        assertEquals(0L, parts.last().pauseAfterMs)
        assertEquals(1, SpeechText.prepare("Er kam, sah und siegte, wie man sagt, sofort.", "de").size)
        assertFalse(parts.any { it.text.contains('–') })
    }

    @Test
    fun shortPiecesAreMergedSoThePauseDoesNotSoundBroken() {
        val parts = SpeechText.prepare("Fazit: alles bleibt beim Alten, sagt der Minister heute.", "de")
        assertEquals(1, parts.size)
    }

    @Test
    fun spokenWordMapsBackToTheVisibleSentence() {
        val s = "Er kam z. B. heute; die ÖVP bleibt aber skeptisch."
        val parts = SpeechText.prepare(s, "de")
        assertEquals(2, parts.size)
        val first = parts[0]
        val start = first.text.indexOf("zum Beispiel")
        val range = first.sourceRange(start, start + "zum".length)!!
        assertEquals("z. B.", s.substring(range.first, range.last + 1))
        val second = parts[1]
        val v = second.text.indexOf("Ö Vau Pe")
        val r2 = second.sourceRange(v, v + "Ö Vau Pe".length)!!
        assertEquals("ÖVP", s.substring(r2.first, r2.last + 1))
        val b = second.text.indexOf("bleibt")
        val r3 = second.sourceRange(b, b + 6)!!
        assertEquals("bleibt", s.substring(r3.first, r3.last + 1))
        assertNull(second.sourceRange(5, 2))
    }

    @Test
    fun pausesDependOnPunctuationAndParagraph() {
        assertEquals(SpeechText.SENTENCE_PAUSE_MS, SpeechText.pauseAfterSentence("Es regnet.", false))
        assertEquals(SpeechText.QUESTION_PAUSE_MS, SpeechText.pauseAfterSentence("¿Llueve?", false))
        assertEquals(SpeechText.ELLIPSIS_PAUSE_MS, SpeechText.pauseAfterSentence("Und dann…", false))
        assertEquals(SpeechText.QUESTION_PAUSE_MS, SpeechText.pauseAfterSentence("«¿Por qué?»", false))
        assertEquals(SpeechText.HEADING_PAUSE_MS, SpeechText.pauseAfterSentence("Wien wählt", false))
        assertEquals(SpeechText.PARAGRAPH_PAUSE_MS, SpeechText.pauseAfterSentence("Es regnet.", true))
        assertTrue(SpeechText.PARAGRAPH_PAUSE_MS > SpeechText.SENTENCE_PAUSE_MS)
    }

    @Test
    fun paragraphEndComesFromSentenceIds() {
        assertTrue(SpeechText.endsParagraph("s_0_2", "s_1_0"))
        assertFalse(SpeechText.endsParagraph("s_0_1", "s_0_2"))
        assertFalse(SpeechText.endsParagraph("v_3", "v_4"))
        assertFalse(SpeechText.endsParagraph("s_0_1", null))
    }

    @Test
    fun emptySentenceHasNoParts() {
        assertTrue(SpeechText.prepare("   ", "de").isEmpty())
    }
}
