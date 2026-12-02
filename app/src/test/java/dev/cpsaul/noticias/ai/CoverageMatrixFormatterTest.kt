package dev.cpsaul.noticias.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverageMatrixFormatterTest {

    @Test
    fun parseAndFormat_convertsJsonIntoReadableOutletView() {
        val rawJson = """
            ```json
            {
              "ejes_tematicos": ["Coste energético", "Redes"],
              "medios": [
                {
                  "medio": "El País",
                  "que_dice": "Destaca la inversión en redes de distribución.",
                  "que_omite": "El impacto en precios mayoristas a corto plazo."
                },
                {
                  "medio": "El Mundo",
                  "que_dice": "Subraya la presión fiscal sobre las eléctricas.",
                  "que_omite": "La reducción del 18 % en vertidos renovables."
                }
              ]
            }
            ```
        """.trimIndent()

        val formatted = CoverageMatrixFormatter.parseAndFormat(rawJson)
        assertFalse(formatted.contains("{"))
        assertFalse(formatted.contains("```"))
        assertTrue(formatted.contains("Ejes temáticos: Coste energético · Redes"))
        assertTrue(formatted.contains("• El País"))
        assertTrue(formatted.contains("Qué dice: Destaca la inversión en redes de distribución."))
        assertTrue(formatted.contains("Qué omite: El impacto en precios mayoristas a corto plazo."))
        assertTrue(formatted.contains("• El Mundo"))
    }

    @Test
    fun unavailableMessage_providesFriendlyMessageWhenNucleoUnavailable() {
        val msg = CoverageMatrixFormatter.unavailableMessage(AIException.RemoteError("nucleo missing"))
        assertTrue(msg.contains("AiHub", ignoreCase = true))
        assertFalse(msg.contains("Exception", ignoreCase = true))
    }

    @Test
    fun unavailableMessage_keepsTheSourceAndReasonWhenKnown() {
        val msg = CoverageMatrixFormatter.unavailableMessage(
            AIException.RemoteError("ChatGPT: ChatGPT API HTTP 401: token caducado")
        )
        assertTrue(msg.startsWith("ChatGPT:"))
        assertTrue(msg.contains("401"))
    }
}
