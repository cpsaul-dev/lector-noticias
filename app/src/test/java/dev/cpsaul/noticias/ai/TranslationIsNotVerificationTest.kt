package dev.cpsaul.noticias.ai

import dev.cpsaul.conectoria.Origin
import dev.cpsaul.noticias.learning.engine.VariantValidationResult
import dev.cpsaul.noticias.learning.engine.VariantValidator
import dev.cpsaul.noticias.learning.model.ArticleVersionType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.13.2 (Saúl, 2026-12-09): el artículo es la primera fuente de verdad y traducir no es verificar.
 * La misma cifra escrita de otra forma no es una cifra inventada, y una traducción no se descarta por
 * exónimos ni por formatos.
 */
class TranslationIsNotVerificationTest {

    private val sameNumbers = listOf(
        "sagte die 52-Jährige." to "dijo la mujer de 52 años.",
        "Die Sitzung begann um 9 Uhr." to "La sesión comenzó a las 9:00.",
        "Die Sitzung begann um 18:30 Uhr." to "La sesión comenzó a las 18.30 horas.",
        "um 20 Uhr" to "a las 8 de la tarde",
        "Kosten von 1.250 Euro" to "costs of 1,250 euros",
        "Rund 15.000 Menschen" to "Unas 15 000 personas",
        "Ein Plus von 3,5 Prozent" to "an increase of 3.5%",
        "2,4 Mrd. Euro" to "2.400 millones de euros",
        "am 09.12.2026" to "el 9 de diciembre de 2026",
        "am 9.12." to "el 9 de diciembre",
        "im Jänner 2025" to "en enero de 2025",
        "seit den 1990er-Jahren" to "desde los años noventa",
        "Die 3. Klasse" to "La tercera clase",
        "die Saison 2019/20" to "la temporada 2019/2020"
    )

    @Test
    fun theSameFigureWrittenDifferentlyIsNotInvented() {
        sameNumbers.forEach { (de, es) ->
            assertTrue("$de -> $es", GroundingChecker.sameNumbers(de, es))
            assertTrue("$de -> $es", GroundingChecker.keepsNumbers(de, es))
            assertTrue("$de -> $es", GroundingChecker.check(es, listOf(de), checkNames = false, outputLanguage = "es").unsupportedNumbers.isEmpty())
        }
    }

    @Test
    fun aReallyDifferentFigureIsStillCaughtInSummaries() {
        assertFalse(GroundingChecker.sameNumbers("um 20 Uhr", "a las 21 horas"))
        assertFalse(GroundingChecker.sameNumbers("2,4 Milliarden Euro", "2,4 millones de euros"))
        assertFalse(GroundingChecker.keepsNumbers("am 09.12.2026", "el 10 de diciembre de 2026"))
        assertTrue(GroundingChecker.check("Hubo 300 heridos.", listOf("Es gab 30 Verletzte.")).unsupportedNumbers.isNotEmpty())
    }

    @Test
    fun anAprenderTranslationWithExonymsIsNotDiscarded() {
        val src = listOf("Die Ministerpräsidentin von Mecklenburg-Vorpommern gab ihre Kandidatur am 09.12.2026 bekannt.")
        val json = """
            {
              "title": "Schwesig se presenta",
              "estimatedCefr": "B1",
              "sentences": [{"id":"s0","text":"La ministra presidenta de Mecklemburgo-Pomerania Occidental anunció su candidatura el 9 de diciembre de 2026.","sourceRefs":["s_0_0"]}],
              "paragraphs": [{"id":"p0","text":"La ministra presidenta de Mecklemburgo-Pomerania Occidental anunció su candidatura el 9 de diciembre de 2026.","sourceParagraphIndices":[0]}]
            }
        """.trimIndent()
        val translated = VariantValidator.parseAndValidateVariant(
            json, src, listOf("s_0_0"), "es", ArticleVersionType.TRANSLATED, null, Origin.CLOUD
        )
        assertTrue(translated.toString(), translated is VariantValidationResult.Valid)
    }
}
