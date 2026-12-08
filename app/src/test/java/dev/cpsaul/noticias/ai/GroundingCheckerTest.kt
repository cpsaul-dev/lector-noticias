package dev.cpsaul.noticias.ai

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P0 de la guía de verificación: la IA no inventa contenido. Estos tests fallan si una salida con
 * cifras, nombres o etiquetas que no están en el texto llega a la pantalla (V9.5–V9.9, V9.11).
 */
class GroundingCheckerTest {

    private val source = "Title: El paro baja\n\nEl Gobierno de Pedro Sánchez anunció que el paro bajó un 3,5 % en noviembre, " +
        "hasta 2.400.000 personas. Dos ministros lo celebraron en Madrid."

    @Test
    fun numberFormatsAreNormalized() {
        assertEquals("1250", GroundingChecker.canonicalNumber("1.250"))
        assertEquals("1250", GroundingChecker.canonicalNumber("1,250"))
        assertEquals("1250", GroundingChecker.canonicalNumber("1 250"))
        assertEquals("3.5", GroundingChecker.canonicalNumber("3,5"))
        assertEquals("3.5", GroundingChecker.canonicalNumber("3.5"))
        assertEquals("0.5", GroundingChecker.canonicalNumber("0,5"))
        assertEquals("12000000", GroundingChecker.canonicalNumber("12.000.000"))
        assertEquals("2026", GroundingChecker.canonicalNumber("2026"))
    }

    @Test
    fun groundedOutputPasses() {
        val report = GroundingChecker.check("- El paro bajó un 3.5 % y lo celebraron 2 ministros en Madrid.", listOf(source))
        assertTrue(report.toString(), report.isGrounded)
    }

    /** V9.5 y V9.6: cifra y nombre que no están en el artículo. */
    @Test
    fun inventedNumberAndNameAreCaught() {
        val report = GroundingChecker.check("- El paro bajó un 12 %, según el ministro Pérez.", listOf(source))
        assertEquals(setOf("12"), report.unsupportedNumbers)
        assertEquals(setOf("perez"), report.unsupportedNames)
    }

    /** P0.a: una etiqueta política que no está en el texto no pasa. */
    @Test
    fun politicalLabelNotInSourceIsCaught() {
        val report = GroundingChecker.check("- Sánchez, líder progresista, lo anunció en Madrid.", listOf(source))
        assertEquals(setOf("progresista"), report.unsupportedLabels)
    }

    @Test
    fun cleanLinesRemovesOnlyTheInventedLinesAndEmptyHeadings() {
        val output = "- Bajó el paro en noviembre.\n- Lo dijo el ministro Pérez.\n- Bajó un 3,5 %.\n\nCifras y plazos:\n- 12 %"
        val cleaned = GroundingChecker.cleanLines(output, listOf(source))
        assertEquals(2, cleaned.removedLines)
        assertFalse(cleaned.text.contains("Pérez"))
        assertFalse(cleaned.text.contains("Cifras y plazos"))
        assertTrue(cleaned.text.contains("3,5 %"))
    }

    @Test
    fun summaryLosingMoreThanAThirdIsRejected() {
        val output = "- Bajó un 7 %.\n- Lo dijo Pérez.\n- Bajó el paro en noviembre."
        val grounded = GroundedText.fromLines(output, listOf(source), "es", "es")
        assertNull(grounded.text)
        assertTrue(grounded.rejected)
        assertEquals(2, grounded.removedLines)
    }

    @Test
    fun namesAreNotComparedAcrossLanguagesOrInGerman() {
        assertTrue(GroundingChecker.namesComparable("es", "es"))
        assertFalse(GroundingChecker.namesComparable("es", "de"))
        assertFalse(GroundingChecker.namesComparable("de", "de"))
        // «Viena» no está en «Wien», pero no se compara: la línea se queda si sus cifras sí están.
        val grounded = GroundedText.fromLines("- El Gobierno de Viena anunció 3 medidas.", listOf("Die Regierung in Wien kündigte drei Maßnahmen an."), "es", "de")
        assertNotNull(grounded.text)
    }

    /** V9.7: una traducción no puede cambiar, añadir ni quitar cifras. */
    @Test
    fun translationMustKeepTheSameNumbers() {
        assertTrue(GroundingChecker.sameNumbers("Unemployment fell 3.5% to 2,400,000", "El paro bajó un 3,5 % hasta 2.400.000"))
        assertFalse(GroundingChecker.sameNumbers("fell 3.5% in 2025", "bajó un 3,5 % en 2026"))
        assertFalse(GroundingChecker.sameNumbers("fell 3.5%", "bajó un 3,5 % en 2026"))
        assertFalse(GroundingChecker.sameNumbers("fell 3.5% in 2025", "bajó un 3,5 %"))
        assertTrue(GroundingChecker.sameNumbers("zwei Minister", "2 ministros"))
    }

    /** V9.11: los casos trampa. La salida honrada pasa; la que inventa se caza. */
    @Test
    fun trapCasesHonestPassesInventedIsCaught() {
        val json = JSONObject(File("src/test/resources/casos-trampa/casos.json").readText())
        val cases = json.getJSONArray("casos")
        assertEquals(6, cases.length())
        for (i in 0 until cases.length()) {
            val case = cases.getJSONObject(i)
            val id = case.getString("id")
            val origin = case.getString("origen")
            val honest = GroundingChecker.check(case.getString("honrada"), listOf(origin))
            assertTrue("$id: la salida honrada no pasa: $honest", honest.isGrounded)
            val invented = GroundingChecker.check(case.getString("inventa"), listOf(origin))
            assertFalse("$id: la salida que inventa pasa", invented.isGrounded)
        }
    }
}
