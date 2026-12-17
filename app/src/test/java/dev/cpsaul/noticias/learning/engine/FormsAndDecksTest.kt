package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class FormsAndDecksTest {

    private fun word(
        id: String,
        lemma: String,
        pos: String,
        grammar: Map<String, String>,
        sentence: String,
        known: Boolean = false
    ) = FormsQuiz.Word(id, lemma, lemma, pos, grammar, sentence, known)

    @Test
    fun nounAsksTheArticleInItsSentence() {
        val item = FormsQuiz.itemFor(word("1", "Regierung", "noun", mapOf("article" to "die"), "Die Regierung tagt heute."))!!
        assertEquals(FormsQuiz.Kind.ARTICLE, item.kind)
        assertEquals(listOf("der", "die", "das"), item.options)
        assertEquals(1, item.correctIndex)
        assertEquals("die Regierung", item.answerLine)
        assertEquals("Regierung", item.focus)
    }

    @Test
    fun verbAsksTheAuxiliaryOnlyWhenThereIsOne() {
        val item = FormsQuiz.itemFor(
            word("2", "ankommen", "verb", mapOf("auxiliary" to "sein", "partizipII" to "angekommen"), "Der Zug wird ankommen.")
        )!!
        assertEquals(FormsQuiz.Kind.AUXILIARY, item.kind)
        assertEquals(1, item.correctIndex)
        assertEquals("ist angekommen", item.answerLine)
        assertNull(FormsQuiz.itemFor(word("3", "fahren", "verb", mapOf("auxiliary" to "haben/sein"), "Wir fahren.")))
    }

    @Test
    fun wordsWithoutDataOrSentenceAreLeftOut() {
        assertNull(FormsQuiz.itemFor(word("4", "Eltern", "noun", mapOf("pluraleTantum" to "yes"), "Die Eltern kommen.")))
        assertNull(FormsQuiz.itemFor(word("5", "Haus", "noun", emptyMap(), "Das Haus ist alt.")))
        assertNull(FormsQuiz.itemFor(word("6", "Haus", "noun", mapOf("article" to "das"), "")))
        assertNull(FormsQuiz.itemFor(word("7", "schnell", "adjective", mapOf("article" to "das"), "Er ist schnell.")))
    }

    @Test
    fun learningWordsComeBeforeKnownOnes() {
        val words = (1..6).map { word("k$it", "Haus", "noun", mapOf("article" to "das"), "Das Haus $it.", known = true) } +
            word("l1", "Regierung", "noun", mapOf("article" to "die"), "Die Regierung tagt.")
        val round = FormsQuiz.build(words, Random(1), count = 3)
        assertEquals("l1", round.first().vocabId)
        assertEquals(3, round.size)
    }

    @Test
    fun decksByCategoryAndAustrianWithMinimumSize() {
        val words = listOf(
            ThemeDecks.Word("a", setOf("art1"), austrian = true),
            ThemeDecks.Word("b", setOf("art1", "art2"), austrian = true),
            ThemeDecks.Word("c", setOf("art2"), austrian = true),
            ThemeDecks.Word("d", setOf("art3"), austrian = false),
            ThemeDecks.Word("e", setOf("gone"), austrian = false)
        )
        val decks = ThemeDecks.build(words, mapOf("art1" to "Política", "art2" to "Política", "art3" to "Deporte"))
        assertEquals(listOf("Política", ThemeDecks.AUSTRIAN_KEY), decks.map { it.key })
        assertEquals(listOf("a", "b", "c"), decks.first().vocabIds)
        assertTrue(decks.last().isAustrian)
    }

    @Test
    fun austrianFlagIgnoresNo() {
        assertTrue(ThemeDecks.isAustrian(mapOf("austrian" to "Jänner = Januar")))
        assertTrue(!ThemeDecks.isAustrian(mapOf("austrian" to "no")))
        assertTrue(!ThemeDecks.isAustrian(mapOf("article" to "der")))
    }
}
