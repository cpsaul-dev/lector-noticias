package dev.cpsaul.noticias.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Errores de «Sign in with ChatGPT» en español y lista de modelos del plan. */
class ChatGptErrorsTest {

    @Test
    fun unsupportedCapability_namesTheParam() {
        val body = """{"error":{"code":"subscription_sharing_unsupported_capability","param":"max_output_tokens","message":"x"}}"""
        val msg = ChatGptResponsesConnector.describeHttpError(400, body)
        assertTrue(msg.startsWith("ChatGPT:"))
        assertTrue(msg.contains("max_output_tokens"))
        assertTrue(msg.contains("HTTP 400"))
    }

    @Test
    fun usageLimit_pointsToChatGptUsage() {
        val body = """{"error":{"code":"subscription_sharing_usage_limit_exceeded","message":"limit"}}"""
        assertTrue(ChatGptResponsesConnector.describeHttpError(429, body).contains("límite"))
    }

    @Test
    fun unknownError_keepsOpenAiMessage() {
        val body = """{"detail":"direct routing not enabled"}"""
        val msg = ChatGptResponsesConnector.describeHttpError(418, body)
        assertTrue(msg.contains("direct routing not enabled"))
    }

    @Test
    fun modelError_triggersNextModel() {
        val body = """{"error":{"code":"model_not_found","param":"model","message":"The model does not exist"}}"""
        assertTrue(ChatGptResponsesConnector.isModelError(ChatGptResponsesConnector.describeHttpError(404, body)))
    }

    @Test
    fun sseFailure_isReported() {
        val sse = """
            data: {"type":"response.created"}
            data: {"type":"response.failed","response":{"error":{"code":"subscription_sharing_usage_unavailable","message":"busy"}}}
        """.trimIndent()
        assertTrue(ChatGptResponsesConnector.extractSseFailure(sse)!!.contains("no está disponible"))
        assertNull(ChatGptResponsesConnector.extractSseFailure("data: {\"type\":\"response.completed\"}"))
    }

    @Test
    fun modelList_readsThePlanShapeWithSlugAndVisibility() {
        val json = """{"models":[
            {"slug":"gpt-6.1-sol","visibility":"list"},
            {"slug":"gpt-6-hidden","visibility":"hidden"},
            {"slug":"gpt-6-luna","visibility":"list"}
        ]}"""
        assertEquals(listOf("gpt-6.1-sol", "gpt-6-luna"), ChatGptResponsesConnector.parseModelList(json))
    }

    @Test
    fun modelList_withoutListedModels_returnsAll_andAcceptsClassicShape() {
        val json = """{"data":[{"id":"gpt-a"},{"id":"gpt-b","visibility":"hidden"}]}"""
        assertEquals(listOf("gpt-a", "gpt-b"), ChatGptResponsesConnector.parseModelList(json))
    }
}
