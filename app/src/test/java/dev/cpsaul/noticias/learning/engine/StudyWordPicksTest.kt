package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyWordPicksTest {
    private val text = "**Wien.** Die Regierung hat am Montag ein neues Klimagesetz beschlossen.\n\n" +
        "Die Opposition kritisiert den Entwurf scharf. Bis 2030 sollen 40 Prozent eingespart werden."

    private fun json(vararg items: Pair<String, String>) =
        """{"words":[${items.joinToString(",") { """{"word":"${it.first}","sentence":"${it.second}"}""" }}]}"""

    @Test
    fun keepsWordsWhoseSentenceIsLiteralInTheText() {
        val picks = StudyWordPicks.parse(
            json(
                "beschlossen" to "Die Regierung hat am Montag ein neues Klimagesetz beschlossen.",
                "Entwurf" to "Die Opposition kritisiert den Entwurf scharf."
            ),
            text, emptySet()
        )
        assertEquals(listOf("beschlossen", "Entwurf"), picks.map { it.word })
        val p = picks.first()
        assertEquals("beschlossen", p.sentence.substring(p.start, p.end))
    }

    @Test
    fun dropsInventedSentencesWordsOutsideTheirSentenceAndNumbers() {
        val picks = StudyWordPicks.parse(
            json(
                "Gesetz" to "Das Gesetz ist neu.",
                "Opposition" to "Die Regierung hat am Montag ein neues Klimagesetz beschlossen.",
                "40 Prozent" to "Bis 2030 sollen 40 Prozent eingespart werden."
            ),
            text, emptySet()
        )
        assertTrue(picks.isEmpty())
    }

    @Test
    fun dropsWordsYouAlreadyHaveAndRepeats() {
        val picks = StudyWordPicks.parse(
            json(
                "Entwurf" to "Die Opposition kritisiert den Entwurf scharf.",
                "kritisiert" to "Die Opposition kritisiert den Entwurf scharf.",
                "Kritisiert" to "Die Opposition kritisiert den Entwurf scharf.",
                "eingespart" to "Bis 2030 sollen 40 Prozent eingespart werden."
            ),
            text, alreadyHave = setOf("entwurf")
        )
        assertEquals(listOf("kritisiert", "eingespart"), picks.map { it.word })
    }

    @Test
    fun stopsAtFiveAndSurvivesBadJson() {
        val many = (1..8).map { "Entwurf" to "Die Opposition kritisiert den Entwurf scharf." }
        assertEquals(1, StudyWordPicks.parse(json(*many.toTypedArray()), text, emptySet()).size)
        assertTrue(StudyWordPicks.parse("no json", text, emptySet()).isEmpty())
        assertTrue(StudyWordPicks.parse("""{"words":"x"}""", text, emptySet()).isEmpty())
    }
}
