package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GrammarNotebookTest {

    private fun note(point: String, correct: Boolean, at: Long, sentence: String = "Satz $at.") =
        GrammarNote(point, sentence, "Satz", correct, at)

    @Test
    fun pointsFallIntoFamilies() {
        assertEquals(GrammarFamily.CASES, GrammarNotebook.familyOf("Dativ nach mit"))
        assertEquals(GrammarFamily.VERBS, GrammarNotebook.familyOf("Perfekt mit sein"))
        assertEquals(GrammarFamily.VERBS, GrammarNotebook.familyOf("trennbares Verb"))
        assertEquals(GrammarFamily.WORD_ORDER, GrammarNotebook.familyOf("Verbstellung im Nebensatz"))
        assertEquals(GrammarFamily.ENDINGS, GrammarNotebook.familyOf("Adjektivendung"))
        assertEquals(GrammarFamily.ARTICLES, GrammarNotebook.familyOf("Genus des Nomens"))
        assertEquals(GrammarFamily.OTHER, GrammarNotebook.familyOf("Konnektor"))
    }

    @Test
    fun toPractiseNeedsTwoRecentMissesAndIgnoresOther() {
        assertNull(GrammarNotebook.toPractise(listOf(note("Dativ", false, 1))))
        val notes = listOf(
            note("Dativ", false, 1), note("Akkusativ", false, 2),
            note("Perfekt", false, 3), note("Konnektor", false, 4), note("Konnektor", false, 5)
        )
        assertEquals(GrammarFamily.CASES, GrammarNotebook.toPractise(notes))
    }

    @Test
    fun oldMissesOutsideTheWindowDoNotCount() {
        val old = listOf(note("Dativ", false, 1), note("Dativ", false, 2))
        val recent = (10L until 10L + GrammarNotebook.RECENT_WINDOW).map { note("Perfekt", true, it) }
        assertNull(GrammarNotebook.toPractise(old + recent))
    }

    @Test
    fun examplesGroupByPointNewestFirstWithoutRepeats() {
        val notes = listOf(
            note("Dativ", true, 1, "A."), note("dativ ", false, 5, "B."), note("Dativ", true, 6, "B."),
            note("Perfekt", true, 3, "C.")
        )
        val ex = GrammarNotebook.examples(notes)
        assertEquals("Dativ", ex.first().first)
        assertEquals(listOf("B.", "A."), ex.first().second.map { it.sentence })
        assertEquals(listOf("Dativ", "Perfekt"), GrammarNotebook.mostPractised(notes))
    }

    @Test
    fun jsonRoundTripAndCap() {
        var notes = emptyList<GrammarNote>()
        repeat(GrammarNotebook.MAX_NOTES + 5) { notes = GrammarNotebook.add(notes, note("Dativ", it % 2 == 0, it.toLong())) }
        assertEquals(GrammarNotebook.MAX_NOTES, notes.size)
        val back = GrammarNotebook.fromJson(GrammarNotebook.toJson(notes))
        assertEquals(notes, back)
        assertTrue(GrammarNotebook.fromJson("no json").isEmpty())
    }

    @Test
    fun hintOnlyForKnownFamilies() {
        assertNull(GrammarNotebook.promptHint(null))
        assertNull(GrammarNotebook.promptHint(GrammarFamily.OTHER))
        assertTrue(GrammarNotebook.promptHint(GrammarFamily.CASES)!!.contains("case"))
    }
}
