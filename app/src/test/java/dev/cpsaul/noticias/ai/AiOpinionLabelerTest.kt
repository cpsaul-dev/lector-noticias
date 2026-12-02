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
    fun friendlyNucleoUnavailableMessage_isClearAndNonTechnical() {
        val msg = AiOpinionLabeler.friendlyNucleoUnavailableMessage()
        assertTrue(msg.contains("AiHub"))
        assertFalse(msg.contains("Exception"))
    }
}
