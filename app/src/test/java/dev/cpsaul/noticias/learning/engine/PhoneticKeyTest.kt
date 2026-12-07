package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.random.Random

/** Distractores que suenan parecido en el dictado de oído (comité de fonética, iteración 3). */
class PhoneticKeyTest {

    @Test
    fun confusablePairs_soundAlike() {
        listOf(
            "Stadt" to "Staat", "Stadt" to "statt", "schon" to "schön", "Bund" to "bunt",
            "Tag" to "Tak", "fühlen" to "füllen", "Rat" to "Rad", "wir" to "Bier", "Kirche" to "Kirsche"
        ).forEach { (a, b) -> assertTrue("$a / $b", PhoneticKey.soundsAlike(a, b)) }
    }

    @Test
    fun differentWords_doNotSoundAlike() {
        listOf("Stadt" to "Regierung", "schon" to "Gesetz", "Bürger" to "Wahl")
            .forEach { (a, b) -> assertFalse("$a / $b", PhoneticKey.soundsAlike(a, b)) }
    }

    @Test
    fun dictation_prefersDistractorsThatSoundAlike() {
        val pool = listOf("Staat", "Statt", "Regierung", "Bürger", "Gesetz", "Kanzler", "Wahl", "Partei")
            .map { DistractorCandidate(it, "noun") }
        repeat(10) { seed ->
            val ex = DictationEngine.build(
                vocabId = "v", sentence = "Die Stadt baut eine neue Schule.", answer = "Stadt",
                translation = "ciudad", answerPartOfSpeech = "noun", candidates = pool,
                locale = Locale.GERMAN, random = Random(seed)
            )!!
            assertTrue(ex.options.toString(), "Staat" in ex.options && "Statt" in ex.options)
            assertEquals("Stadt", ex.options[ex.correctIndex])
        }
    }

    @Test
    fun dictation_lowercaseNounsFromTheFrequencyList_neverCompeteWithAVerb() {
        val pool = listOf("regierung", "zeitung", "beschließt", "plant", "fordert", "kritisiert")
            .map { DistractorCandidate(it) }
        val ex = DictationEngine.build(
            vocabId = "v", sentence = "Der Minister kündigt Reformen an.", answer = "kündigt",
            translation = "anuncia", answerPartOfSpeech = "verb", candidates = pool,
            locale = Locale.GERMAN, random = Random(1)
        )!!
        assertFalse(ex.options.toString(), ex.options.any { it.equals("regierung", true) || it.equals("zeitung", true) })
    }

    @Test
    fun karaokeCloze_prefersWordsThatSoundAlike() {
        val text = "Die Regierung plant viel. Der Staat zahlt. Die Stadt wächst. Ein Gesetz kommt. Der Kanzler spricht."
        val options = KaraokeCloze.options("Stadt", text, Locale.GERMAN)
        assertTrue(options.toString(), "Staat" in options)
    }

    @Test
    fun slowerPause_isLongerThanTheSentence() {
        assertEquals(6_500L, KaraokeTiming.repeatPauseMillis(5_000, "x", 1f))
        assertTrue(KaraokeTiming.SENTENCE_PAUSE_MS in 300L..1_500L)
    }
}
