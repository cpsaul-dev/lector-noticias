package dev.cpsaul.noticias.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiOpinionLabelerTest {

    @Test
    fun labelQuickAction_addsUnverifiedLabelOnlyForSourceAudit() {
        val audit = AiOpinionLabeler.labelQuickAction(ActionKind.SOURCE_AUDIT, "Cita dos fuentes oficiales.")
        assertTrue(audit.startsWith("Análisis de IA, no verificado con datos"))
        assertTrue(audit.contains("Cita dos fuentes oficiales."))

        val translate = AiOpinionLabeler.labelQuickAction(ActionKind.TRANSLATE, "Texto traducido.")
        assertEquals("Texto traducido.", translate)
    }

    @Test
    fun labelCoverageMatrix_addsUnverifiedLabelWithoutDuplicating() {
        val once = AiOpinionLabeler.labelCoverageMatrix("• El País\n  Qué dice: ...")
        assertTrue(once.startsWith("Análisis de IA, no verificado con datos"))
        val twice = AiOpinionLabeler.labelCoverageMatrix(once)
        assertEquals(once, twice)
    }

    @Test
    fun friendlyNucleoUnavailableMessage_isClearAndNonTechnical() {
        val msg = AiOpinionLabeler.friendlyNucleoUnavailableMessage()
        assertTrue(msg.contains("Núcleo IA"))
        assertFalse(msg.contains("Exception"))
    }
}
