package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardGrammarTest {

    @Test
    fun noun_showsArticleWithLemmaAndPluralSuffix() {
        val card = CardGrammarFormatter.format(
            lemma = "Regierung",
            surfaceForm = "Regierung",
            partOfSpeech = "noun",
            grammar = mapOf("article" to "die", "plural" to "Regierungen"),
            targetLang = "de"
        )
        assertEquals("die Regierung, -en", card.headline)
        assertEquals(GrammaticalGender.FEMININE, card.gender)
        assertTrue(card.more.isEmpty())
    }

    @Test
    fun noun_fromOldGenderKey_andUmlautPluralStaysWhole() {
        val card = CardGrammarFormatter.format(
            lemma = "Vater",
            surfaceForm = "Väter",
            partOfSpeech = "NOUN",
            grammar = mapOf("gender" to "masculine", "plural" to "Väter"),
            targetLang = "de"
        )
        assertEquals("der Vater, Väter", card.headline)
        assertEquals(GrammaticalGender.MASCULINE, card.gender)

        val same = CardGrammarFormatter.format("Lehrer", "Lehrer", "Substantiv", mapOf("genus" to "m", "plural" to "Lehrer"), "de")
        assertEquals("der Lehrer, -", same.headline)
    }

    @Test
    fun separableVerb_showsPrefixAndPerfect() {
        val card = CardGrammarFormatter.format(
            lemma = "ankommen",
            surfaceForm = "kam",
            partOfSpeech = "verb",
            grammar = mapOf(
                "separablePrefix" to "an",
                "auxiliary" to "sein",
                "partizipII" to "angekommen",
                "governs" to "in + Dat.",
                "tense" to "Präteritum"
            ),
            targetLang = "de"
        )
        assertEquals("an|kommen · ist angekommen", card.headline)
        assertNull(card.gender)
        assertEquals("in + Dat.", card.governs)
        assertEquals(listOf("Tense: Präteritum"), card.more)
    }

    @Test
    fun austrianNote_andOtherLanguagesKeepTheWord() {
        val card = CardGrammarFormatter.format(
            "Jänner", "Jänner", "noun",
            mapOf("article" to "der", "austrian" to "= Januar"),
            "de"
        )
        assertEquals("der Jänner", card.headline)
        assertEquals("= Januar", card.regionalNote)

        val decision = CardGrammarFormatter.format(
            "Entscheidung", "Entscheidung", "noun",
            mapOf("article" to "die", "plural" to "Entscheidungen", "collocation" to "eine Entscheidung treffen"),
            "de"
        )
        assertEquals("eine Entscheidung treffen", decision.collocation)
        assertTrue(decision.more.isEmpty())

        val french = CardGrammarFormatter.format("maison", "maisons", "noun", mapOf("gender" to "f"), "fr")
        assertEquals("maison", french.headline)
        assertEquals(listOf("Gender: f"), french.more)
    }

    @Test
    fun vocabularyMatcher_mergesSameSense_keepsDifferentOnes() {
        assertTrue(VocabularyMatcher.sameSense("Wahl", "noun", "la elección", "Wahl", "NOUN", "elecciones"))
        assertFalse(VocabularyMatcher.sameSense("Wahl", "noun", "elección", "Wahl", "noun", "opción"))
        assertFalse(VocabularyMatcher.sameSense("Wahl", "noun", "elección", "wählen", "verb", "elegir"))
        assertFalse(VocabularyMatcher.sameSense("Bank", "noun", "banco", "Bank", "verb", "banco"))
    }
}
