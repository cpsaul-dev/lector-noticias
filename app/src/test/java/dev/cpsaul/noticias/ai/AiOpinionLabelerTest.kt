package dev.cpsaul.noticias.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiOpinionLabelerTest {

    @Test
    fun friendlyNucleoUnavailableMessage_isClearAndNonTechnical() {
        val msg = AiOpinionLabeler.friendlyNucleoUnavailableMessage()
        assertTrue(msg.contains("AiHub"))
        assertFalse(msg.contains("Exception"))
    }
}
