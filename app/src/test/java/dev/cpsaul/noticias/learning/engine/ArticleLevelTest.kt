package dev.cpsaul.noticias.learning.engine

import dev.cpsaul.noticias.learning.model.CefrLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ArticleLevelTest {
    private val de = Locale.GERMAN

    private val easy = """
        Anna wohnt in Wien. Sie hat eine kleine Wohnung. Am Morgen trinkt sie Kaffee. Dann fährt sie mit der U-Bahn.
        Sie arbeitet in einem Büro. Das Büro ist im Zentrum. Am Mittag isst sie mit Kollegen. Am Abend geht sie nach Hause.
        Sie kocht gern. Heute kocht sie Nudeln. Ihr Freund kommt um sieben Uhr. Sie essen zusammen. Dann sehen sie einen Film.
        Am Wochenende fahren sie in die Berge. Dort ist es ruhig. Sie gehen viel spazieren.
    """.trimIndent()

    private val hard = """
        Die Bundesregierung hat am Dienstag angekündigt, dass die umstrittene Pensionserhöhung, über die seit Wochen
        verhandelt wird, nun doch nicht wie ursprünglich geplant im Jänner in Kraft treten werde. Der Finanzminister
        betonte, die Budgetkonsolidierung sei angesichts der angespannten Wirtschaftslage unumgänglich, obwohl
        Seniorenvertreter bereits mit Protestmaßnahmen gedroht hätten. Während die Opposition der Koalition
        Wortbruch vorwirft, verweisen Verfassungsjuristen darauf, dass eine rückwirkende Kürzung, welche bereits
        beschlossene Ansprüche betrifft, verfassungsrechtlich problematisch sein könne. Ob die Sozialpartner, deren
        Zustimmung als unverzichtbar gilt, dem Kompromissvorschlag zustimmen, nachdem sie zuletzt Gesprächsbereitschaft
        signalisiert hatten, bleibt vorerst offen.
    """.trimIndent()

    @Test
    fun simpleTextIsA2() = assertEquals(CefrLevel.A2, ArticleLevelEstimator.estimate(easy, de))

    @Test
    fun denseNewsIsC1() = assertEquals(CefrLevel.C1, ArticleLevelEstimator.estimate(hard, de))

    @Test
    fun shortTextHasNoLevel() = assertNull(ArticleLevelEstimator.estimate("Kurzer Text. Zwei Sätze.", de))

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
