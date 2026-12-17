package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class KaraokeTest {
    private val de = Locale.GERMAN

    @Test
    fun repeatPause_usesSpokenTimeWithinBounds() {
        assertEquals(4_000L, KaraokeTiming.repeatPauseMillis(1_500, "Kurz.", 1f))
        assertEquals(8_060L, KaraokeTiming.repeatPauseMillis(6_200, "Egal", 1f))
        assertEquals(12_000L, KaraokeTiming.repeatPauseMillis(30_000, "Egal", 1f))
    }

    @Test
    fun repeatPause_estimatesWhenUnknown_slowerRateMeansLonger() {
        val sentence = (1..15).joinToString(" ") { "Wort$it" }
        val normal = KaraokeTiming.repeatPauseMillis(null, sentence, 1f)
        val slow = KaraokeTiming.repeatPauseMillis(null, sentence, 0.8f)
        assertEquals(8_190L, normal)
        assertTrue(slow > normal)
    }

    @Test
    fun indexOfSentence_matchesExactThenContained() {
        val playlist = listOf("Die Regierung hat entschieden.", "Die Preise  steigen weiter.", "Ende.")
        assertEquals(1, KaraokeTiming.indexOfSentence(playlist, " Die Preise steigen weiter. "))
        assertEquals(0, KaraokeTiming.indexOfSentence(playlist, "Regierung hat entschieden"))
        assertNull(KaraokeTiming.indexOfSentence(playlist, "Nichts davon."))
        assertNull(KaraokeTiming.indexOfSentence(playlist, "   "))
    }

    @Test
    fun clozeTarget_prefersMarkedWord() {
        val s = "Die Regierung hat gestern entschieden."
        val r = KaraokeCloze.target(s, setOf("gestern"), de)!!
        assertEquals("gestern", s.substring(r))
    }

    @Test
    fun clozeTarget_fallsBackToLongestWord_neverTheFirst() {
        val s = "Verhandlungen laufen seit Monaten ergebnislos."
        val r = KaraokeCloze.target(s, emptySet(), de)!!
        assertEquals("ergebnislos", s.substring(r))
        assertNull(KaraokeCloze.target("Ja, gut.", emptySet(), de))
    }

    @Test
    fun hiddenSpans_onePerSentence_inParagraphPositions() {
        val p = "Die Regierung hat entschieden. Die Inflation bleibt hoch."
        val spans = KaraokeCloze.hiddenSpans(p, emptySet(), de)
        assertEquals(listOf("entschieden", "Inflation"), spans.map { p.substring(it) })
        val rest = KaraokeCloze.hiddenSpans(p, emptySet(), de, revealed = setOf(KaraokeCloze.key(" Die Regierung  hat entschieden. ")))
        assertEquals(listOf("Inflation"), rest.map { p.substring(it) })
    }

    @Test
    fun options_containAnswerAndTwoArticleWords_stable() {
        val article = "Die Regierung hat entschieden. Die Inflation bleibt hoch. Die Gewerkschaft protestiert."
        val o1 = KaraokeCloze.options("Inflation", article, de)
        val o2 = KaraokeCloze.options("Inflation", article, de)
        assertEquals(3, o1.size)
        assertTrue("Inflation" in o1)
        assertEquals(3, o1.map { it.lowercase() }.toSet().size)
        assertEquals(o1, o2)
        assertTrue("mismas mayúsculas que la respuesta", o1.all { it.first().isUpperCase() })
    }
}

class SenseChunkerTest {
    private val de = java.util.Locale.GERMAN

    private fun texts(s: String) = SenseChunker.chunks(s, de).map { s.substring(it) }

    @org.junit.Test
    fun shortSentenceIsOneBlock() {
        org.junit.Assert.assertEquals(listOf("Die Wahl ist im Herbst."), texts("Die Wahl ist im Herbst."))
    }

    @org.junit.Test
    fun longSentenceSplitsAtCommasAndConjunctions() {
        val s = "Die Bundesregierung hat am Dienstag angekündigt, dass die umstrittene Pensionserhöhung nicht wie geplant im Jänner in Kraft treten werde."
        val blocks = texts(s)
        org.junit.Assert.assertTrue(blocks.toString(), blocks.size >= 3)
        org.junit.Assert.assertEquals(s, blocks.joinToString(" "))
        blocks.forEach { b ->
            val n = b.split(" ").size
            org.junit.Assert.assertTrue(b, n in 2..(SenseChunker.MAX_WORDS + 1))
        }
        org.junit.Assert.assertTrue(blocks.toString(), blocks.any { it.startsWith("dass") })
    }
}
