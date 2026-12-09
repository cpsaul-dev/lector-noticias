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

    @Test
    fun sseWithoutEventStreamHeader_isStillRead() {
        val sse = """
            event: response.output_text.delta
            data: {"type":"response.output_text.delta","delta":"Hola "}

            data: {"type":"response.output_text.delta","delta":"mundo"}
        """.trimIndent()
        assertEquals("Hola mundo", ChatGptResponsesConnector.readResponseText("application/json", sse))
        assertEquals("Hola mundo", ChatGptResponsesConnector.readResponseText("", sse))
    }

    @Test
    fun incompleteResponse_givesTheReason() {
        val sse = """
            data: {"type":"response.created"}
            data: {"type":"response.incomplete","response":{"incomplete_details":{"reason":"max_output_tokens"}}}
        """.trimIndent()
        val error = runCatching { ChatGptResponsesConnector.readResponseText("text/event-stream", sse) }.exceptionOrNull()
        assertTrue(error is java.io.IOException)
        assertTrue(error!!.message!!.contains("max_output_tokens"))
        assertTrue(error !is EmptyResponseException)
    }

    @Test
    fun refusal_isAnErrorNotATranslation() {
        val sse = """
            data: {"type":"response.refusal.delta","delta":"No puedo ayudar con eso."}
            data: {"type":"response.completed","response":{"output":[{"content":[{"type":"refusal","refusal":"No puedo ayudar con eso."}]}]}}
        """.trimIndent()
        val error = runCatching { ChatGptResponsesConnector.readResponseText("text/event-stream", sse) }.exceptionOrNull()
        assertTrue(error!!.message!!.contains("no quiso responder"))
    }

    @Test
    fun emptyResponse_listsTheEventsThatArrived() {
        val sse = """
            data: {"type":"response.created"}
            data: {"type":"response.completed","response":{"output":[]}}
        """.trimIndent()
        val error = runCatching { ChatGptResponsesConnector.readResponseText("text/event-stream", sse) }.exceptionOrNull()
        assertTrue(error is EmptyResponseException)
        assertTrue(error!!.message!!.contains("response.created, response.completed"))
    }

    @Test
    fun completedEventText_isUsedWhenThereAreNoDeltas() {
        val sse = """data: {"type":"response.completed","response":{"output":[{"content":[{"type":"output_text","text":"Traducido"}]}]}}"""
        assertEquals("Traducido", ChatGptResponsesConnector.readResponseText("text/event-stream", sse))
    }

    @Test
    fun connectionAbort_isRetriedOnce() = kotlinx.coroutines.runBlocking {
        var calls = 0
        val result = ChatGptResponsesConnector.retryOnTransientNetworkError(retryDelayMillis = 0) {
            calls++
            if (calls == 1) throw java.net.SocketException("Software caused connection abort")
            "ok"
        }
        assertEquals("ok", result)
        assertEquals(2, calls)
    }

    @Test
    fun connectionAbortTwice_givesAClearMessage() = kotlinx.coroutines.runBlocking {
        var calls = 0
        val error = runCatching {
            ChatGptResponsesConnector.retryOnTransientNetworkError(retryDelayMillis = 0) {
                calls++
                throw java.net.SocketException("Software caused connection abort")
            }
        }.exceptionOrNull()
        assertEquals(2, calls)
        assertTrue(error!!.message!!.contains("se cortó la conexión"))
        assertTrue(error.message!!.contains("connection abort"))
    }

    @Test
    fun noNetwork_saysThereIsNoInternet() = kotlinx.coroutines.runBlocking {
        val error = runCatching {
            ChatGptResponsesConnector.retryOnTransientNetworkError(retryDelayMillis = 0) {
                throw java.net.UnknownHostException("Unable to resolve host \"api.openai.com\": No address associated with hostname")
            }
        }.exceptionOrNull()
        assertTrue(error!!.message!!.startsWith("ChatGPT: no hay conexión a internet"))
        assertTrue(error.message!!.contains("UnknownHostException"))
    }

    @Test
    fun openAiErrors_areNotRetried() = kotlinx.coroutines.runBlocking {
        var calls = 0
        runCatching {
            ChatGptResponsesConnector.retryOnTransientNetworkError(retryDelayMillis = 0) {
                calls++
                throw java.io.IOException("ChatGPT: has llegado al límite de uso de tu plan.")
            }
        }
        assertEquals(1, calls)
    }
}
