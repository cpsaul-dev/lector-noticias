package dev.cpsaul.noticias.learning.engine

import dev.cpsaul.noticias.learning.model.ComprehensionQuestion
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningComprehensionTest {

    private val sourceArticle = """
        El gobierno anunció nuevas medidas para impulsar la energía solar en edificios públicos.

        Las subvenciones cubrirán hasta el 40 % de la instalación en municipios pequeños.
    """.trimIndent()

    @Test
    fun verifyComprehensionQuestion_acceptsParagraphRefInTargetLanguageWithoutLiteralQuote() {
        val targetLangQuestion = ComprehensionQuestion(
            question = "Was kündigte die Regierung an?",
            options = listOf("Förderung für Solarenergie", "Neue Steuern"),
            correctIndex = 0,
            evidenceSpan = "Die Regierung fördert Solarenergie",
            paragraphRef = "p_0"
        )
        assertTrue(VariantValidator.verifyComprehensionQuestion(targetLangQuestion, sourceArticle))

        val oneBasedRefQuestion = ComprehensionQuestion(
            question = "Wie hoch sind die Zuschüsse?",
            options = listOf("Bis zu 40 %", "10 %"),
            correctIndex = 0,
            evidenceSpan = "Párrafo 2",
            paragraphRef = null
        )
        assertTrue(VariantValidator.verifyComprehensionQuestion(oneBasedRefQuestion, sourceArticle))
    }

    @Test
    fun verifyComprehensionQuestion_rejectsOutOfRangeParagraphRefWithoutValidQuote() {
        val invalidRef = ComprehensionQuestion(
            question = "Pregunta inválida",
            options = listOf("A", "B"),
            correctIndex = 0,
            evidenceSpan = "Texto inexistente en alemán",
            paragraphRef = "p_99"
        )
        assertFalse(VariantValidator.verifyComprehensionQuestion(invalidRef, sourceArticle))
    }
}
