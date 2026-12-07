package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** Alemán de Austria correcto en tarjetas y prácticas (comité, iteración 2). */
class AustrianGermanTest {

    private val de = Locale.GERMAN

    @Test
    fun pluraleTantum_hasNoFeminineColour() {
        val card = CardGrammarFormatter.format(
            "Eltern", "Eltern", "noun", mapOf("article" to "die", "pluraleTantum" to "yes", "plural" to "Eltern"), "de"
        )
        assertEquals("die Eltern (Pl.)", card.headline)
        assertNull(card.gender)
        assertTrue(card.more.isEmpty())
    }

    @Test
    fun reflexiveVerb_showsSich_andDoubleAuxiliaryShowsBoth() {
        val reflexive = CardGrammarFormatter.format(
            "entscheiden", "entscheidet", "verb",
            mapOf("reflexive" to "yes", "auxiliary" to "haben", "partizipII" to "entschieden"), "de"
        )
        assertEquals("sich entscheiden · hat entschieden", reflexive.headline)
        val fahren = CardGrammarFormatter.format(
            "fahren", "fährt", "verb", mapOf("auxiliary" to "haben/sein", "partizipII" to "gefahren"), "de"
        )
        assertEquals("fahren · hat/ist gefahren", fahren.headline)
        val notReflexive = CardGrammarFormatter.format("kommen", "kommt", "verb", mapOf("reflexive" to "no"), "de")
        assertEquals("kommen", notReflexive.headline)
    }

    @Test
    fun caseQuestion_getsTheFourCasesFromTheApp() {
        val sentence = "Die Ministerin dankt dem Bundeskanzler für die Unterstützung."
        val raw = """{"focus":"dem Bundeskanzler","point":"Dativ nach danken","question":"¿Qué caso pide danken?",
            "options":["Dativ","Akkusativ","Genitiv","Präposition"],"correctIndex":0,"explanation":"Danken pide dativo."}"""
        val ex = PracticeParsing.parseGrammar(raw, sentence)
        assertNotNull(ex)
        assertEquals(PracticeParsing.CASES, ex!!.options)
        assertEquals("Dativ", ex.options[ex.correctIndex])
    }

    @Test
    fun caseAnswersInSpanish_areMappedToo() {
        val sentence = "Sie wartet auf den Bus."
        val raw = """{"focus":"auf den Bus","point":"Kasus","question":"¿Qué caso?",
            "options":["nominativo","acusativo","dativo","genitivo"],"correctIndex":1,"explanation":"Warten auf + Akk."}"""
        val ex = PracticeParsing.parseGrammar(raw, sentence)!!
        assertEquals("Akkusativ", ex.options[ex.correctIndex])
    }

    @Test
    fun ambiguousExercise_isRejected_whenAWrongOptionIsTheFocusItself() {
        val sentence = "Der Minister hat das Gesetz beschlossen."
        val raw = """{"focus":"hat","point":"Perfekt","question":"¿Qué auxiliar?",
            "options":["ist","hat","wird","war"],"correctIndex":0,"explanation":"x"}"""
        assertNull(PracticeParsing.parseGrammar(raw, sentence))
    }

    @Test
    fun usedWords_countsInflections_butNotLookalikes() {
        val words = listOf("Gesetz" to "Gesetz", "beschlossen" to "beschließen", "entscheidet" to "sich entscheiden")
        val used = PracticeParsing.usedWords("Die Gesellschaft beschließt heute etwas.", words, de)
        assertEquals(listOf(1), used)
        val used2 = PracticeParsing.usedWords("Wegen des Gesetzes entscheiden wir uns.", words, de)
        assertEquals(listOf(0, 2), used2)
    }

    @Test
    fun separableVerb_marksTheParticleAtTheEnd() {
        val sentence = "Die Regierung kündigt neue Maßnahmen an."
        val spans = UnknownWordMarker.spansWithSeparablePrefix(sentence, setOf("ankündigen", "kündigt"), "an", de)
        val marked = spans.map { sentence.substring(it.first, it.last + 1) }
        assertEquals(listOf("kündigt", "an"), marked)
        // Sin la forma exacta guardada, se encuentra por la raíz
        val byStem = UnknownWordMarker.spansWithSeparablePrefix(sentence, setOf("ankündigen"), "an", de)
            .map { sentence.substring(it.first, it.last + 1) }
        assertEquals(listOf("kündigt", "an"), byStem)
        // Sin prefijo, igual que antes
        assertEquals(1, UnknownWordMarker.spansWithSeparablePrefix(sentence, setOf("kündigt"), null, de).size)
    }

    @Test
    fun contextRotation_changesByDay_andIsStableWithinADay() {
        val sentences = listOf("a", "b", "c")
        val days = (0L until 3L).map { ContextRotation.pick(sentences, "v1", 20_000L + it) }
        assertEquals(3, days.toSet().size)
        assertEquals(ContextRotation.pick(sentences, "v1", 5L), ContextRotation.pick(sentences, "v1", 5L))
        assertNull(ContextRotation.pick(emptyList(), "v1", 1L))
    }
}
