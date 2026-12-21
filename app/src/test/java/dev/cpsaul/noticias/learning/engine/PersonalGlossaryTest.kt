package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class PersonalGlossaryTest {
    private val de = Locale.GERMAN

    @Test
    fun glossaryUsesOwnSentenceOrSingleSense() {
        val bank1 = PersonalGlossary.Entry("1", "Bank", "Bank", false, listOf("Er sitzt auf der Bank."))
        val bank2 = PersonalGlossary.Entry("2", "Bank", "Bank", false, listOf("Die Bank erhöht die Zinsen."))
        val wahl = PersonalGlossary.Entry("3", "Wahl", "Wahlen", false, emptyList())
        val all = listOf(bank1, bank2, wahl)
        assertEquals("2", PersonalGlossary.match("Bank", "Die  Bank erhöht die Zinsen.", all, de)?.id)
        assertNull(PersonalGlossary.match("Bank", "Eine andere Bank.", all, de))
        assertEquals("3", PersonalGlossary.match("wahlen", "Die Wahlen sind im Herbst.", all, de)?.id)
        assertTrue(PersonalGlossary.match("Haus", "Das Haus.", all, de) == null)
    }
}
