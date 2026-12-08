package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class PracticeParsingTest {

    private val sentence = "Die Regierung hat am Montag ein neues Gesetz beschlossen."

    @Test
    fun grammar_acceptsAValidExercise_evenInsideACodeBlock() {
        val raw = """```json
            {"focus":"beschlossen","point":"Perfekt","question":"¿Dónde va el participio?",
             "options":["Al final","Tras «hat»","Al principio","Tras «Montag»"],"correctIndex":0,
             "explanation":"El participio va al final."}
            ```"""
        val exercise = PracticeParsing.parseGrammar(raw, sentence)
        assertNotNull(exercise)
        assertEquals("beschlossen", exercise!!.focus)
        assertEquals(0, exercise.correctIndex)
    }

    @Test
    fun grammar_rejectsFocusOutsideTheSentence_badOptionsOrIndex() {
        fun json(focus: String, options: String, index: Int) =
            """{"focus":"$focus","question":"¿Por qué?","options":$options,"correctIndex":$index,"explanation":"Porque sí."}"""
        val four = """["a","b","c","d"]"""
        assertNull(PracticeParsing.parseGrammar(json("gestern", four, 0), sentence))
        assertNull(PracticeParsing.parseGrammar(json("hat", """["a","b","c"]""", 0), sentence))
        assertNull(PracticeParsing.parseGrammar(json("hat", """["a","b","c","A"]""", 0), sentence))
        assertNull(PracticeParsing.parseGrammar(json("hat", four, 4), sentence))
        assertNull(PracticeParsing.parseGrammar("no es json", sentence))
    }

    @Test
    fun grammar_rejectsOptionsThatDoNotFitOnOneLine() {
        val raw = """{"focus":"hat","question":"¿Por qué?","options":["Porque el verbo auxiliar del perfecto va en segunda posición","b","c","d"],"correctIndex":1,"explanation":"Porque sí."}"""
        assertNull(PracticeParsing.parseGrammar(raw, sentence))
    }

    @Test
    fun grammar_focusIsHighlightedOnlyWhenItAppearsOnce() {
        val s = "Die Regierung und die Opposition und die Medien streiten."
        assertNull(PracticeParsing.uniqueFocusRange(s, "die"))
        assertEquals(4 until 13, PracticeParsing.uniqueFocusRange(s, "Regierung"))
        assertNull(PracticeParsing.uniqueFocusRange(s, "gestern"))
        assertNull(PracticeParsing.uniqueFocusRange(s, null))
    }

    @Test
    fun writing_keepsRealCorrectionsOnly() {
        val raw = """{"corrected":"Ich habe eine Entscheidung getroffen.","corrections":[
            {"original":"gemacht","corrected":"getroffen","explanation":"Entscheidung treffen."},
            {"original":"Ich","corrected":"Ich","explanation":"igual"},
            {"original":"","corrected":"x","explanation":""}],"praise":"Bien el Perfekt."}"""
        val feedback = PracticeParsing.parseWriting(raw)!!
        assertEquals(1, feedback.corrections.size)
        assertEquals("Bien el Perfekt.", feedback.praise)
        assertNull(PracticeParsing.parseWriting("""{"corrected":"","corrections":[]}"""))
    }

    @Test
    fun usedWords_findsFormsAndInflections() {
        val words = listOf("Entscheidung" to "Entscheidung", "kritisiert" to "kritisieren", "Wahl" to "Wahl")
        val used = PracticeParsing.usedWords(
            "Die Entscheidungen wurden getroffen. Viele kritisieren den Plan.",
            words,
            Locale.GERMAN
        )
        assertEquals(listOf(0, 1), used)
    }
}
