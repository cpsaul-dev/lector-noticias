package dev.cpsaul.noticias.ai

import dev.cpsaul.conectoria.Origin
import dev.cpsaul.noticias.data.local.AiSourceMode
import dev.cpsaul.noticias.learning.ai.AiProgress
import dev.cpsaul.noticias.learning.ai.CompositeLinguisticConnector
import dev.cpsaul.noticias.learning.ai.LinguisticAiConnector
import dev.cpsaul.noticias.learning.ai.LinguisticException
import dev.cpsaul.noticias.learning.ai.LinguisticRequest
import dev.cpsaul.noticias.learning.ai.LinguisticResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Sin cambio automático entre AiHub y ChatGPT, y errores que dicen qué fuente falló. */
class AiSourceRoutingTest {

    private class FakeConnector(
        private val healthy: Boolean,
        private val result: AIResult<String>
    ) : AIHubConnector {
        var calls = 0
        override suspend fun checkHealth(): Boolean = healthy
        override suspend fun executeTask(task: AITaskType, preference: AIExecutionPreference): AIResult<String> {
            calls++
            return result
        }
    }

    private val translate = AITaskType.QuickAction(ActionKind.TRANSLATE, "Hello world")

    @Test
    fun aiHubFails_neverSwitchesToChatGpt() = runBlocking {
        val hub = FakeConnector(healthy = true, result = AIResult.Error(AIException.RemoteError("fallo")))
        val gpt = FakeConnector(healthy = true, result = AIResult.Success("no", ExecutionTarget.CHATGPT_OAUTH))
        val composite = CompositeAiConnector(
            hub, gpt, { AiSourceMode.AIHUB },
            aiHubUnavailableReason = { "D'Voile no está conectada con AiHub. Conéctala en Ajustes › IA." }
        )

        val res = composite.executeTask(translate, AIExecutionPreference.PREFER_LOCAL)

        assertEquals(0, gpt.calls)
        val detail = ((res as AIResult.Error).exception as AIException.RemoteError).detail
        assertTrue(detail.startsWith("AiHub:"))
        assertTrue(detail.contains("no está conectada"))
        assertTrue(AiOpinionLabeler.friendlyRemoteErrorMessage(detail).contains("no está conectada"))
    }

    @Test
    fun aiHubOnlyDeterministic_staysDeterministic() = runBlocking {
        val hub = FakeConnector(healthy = false, result = AIResult.Success("lead", ExecutionTarget.DETERMINISTIC_FALLBACK))
        val gpt = FakeConnector(healthy = true, result = AIResult.Success("resumen", ExecutionTarget.CHATGPT_OAUTH))
        val composite = CompositeAiConnector(hub, gpt, { AiSourceMode.AIHUB })

        val res = composite.executeTask(AITaskType.Summarize("a", "texto"), AIExecutionPreference.PREFER_LOCAL)

        assertEquals("lead", (res as AIResult.Success).data)
        assertEquals(0, gpt.calls)
    }

    @Test
    fun chatGptSelected_errorNamesChatGpt_notAiHub() = runBlocking {
        val hub = FakeConnector(healthy = false, result = AIResult.Error(AIException.RemoteError("x")))
        val gpt = FakeConnector(healthy = true, result = AIResult.Error(AIException.RemoteError("ChatGPT API HTTP 401: expired")))
        val composite = CompositeAiConnector(hub, gpt, { AiSourceMode.CHATGPT_OAUTH })

        val res = composite.executeTask(translate, AIExecutionPreference.PREFER_LOCAL)

        assertEquals(0, hub.calls)
        val detail = ((res as AIResult.Error).exception as AIException.RemoteError).detail
        // El conector ya nombra a ChatGPT («ChatGPT API HTTP 401…»): no se duplica la etiqueta.
        assertTrue(detail.startsWith("ChatGPT"))
        assertTrue(detail.contains("401"))
    }

    @Test
    fun chatGptSelectedButBlocked_saysWhatToEnable() = runBlocking {
        val hub = FakeConnector(healthy = false, result = AIResult.Error(AIException.RemoteError("x")))
        val gpt = FakeConnector(healthy = false, result = AIResult.Error(AIException.CloudPolicyBlocked))
        val composite = CompositeAiConnector(hub, gpt, { AiSourceMode.CHATGPT_OAUTH })

        val res = composite.executeTask(translate, AIExecutionPreference.PREFER_LOCAL)

        val detail = ((res as AIResult.Error).exception as AIException.RemoteError).detail
        assertTrue(detail.contains("Ajustes"))
    }

    // --- Sin conexión (1.34.0) ---

    @Test
    fun offline_chatGptIsNotCalledAndTheErrorNamesIt() = runBlocking {
        val hub = FakeConnector(healthy = true, result = AIResult.Success("hub", ExecutionTarget.LOCAL_ONNX_GEMMA))
        val gpt = FakeConnector(healthy = true, result = AIResult.Success("gpt", ExecutionTarget.CHATGPT_OAUTH))
        val composite = CompositeAiConnector(hub, gpt, { AiSourceMode.CHATGPT_OAUTH }, isOnline = { false })

        val res = composite.executeTask(translate, AIExecutionPreference.PREFER_LOCAL)

        assertEquals(0, gpt.calls)
        assertEquals(0, hub.calls)
        val detail = ((res as AIResult.Error).exception as AIException.RemoteError).detail
        assertTrue(detail.startsWith("ChatGPT"))
        assertTrue(detail.contains("sin conexión"))
    }

    @Test
    fun offline_aiHubStillAnswersWithThePhoneModel() = runBlocking {
        val hub = FakeConnector(healthy = true, result = AIResult.Success("hub", ExecutionTarget.LOCAL_ONNX_GEMMA))
        val gpt = FakeConnector(healthy = true, result = AIResult.Success("gpt", ExecutionTarget.CHATGPT_OAUTH))
        val composite = CompositeAiConnector(hub, gpt, { AiSourceMode.AIHUB }, isOnline = { false })

        assertTrue(composite.executeTask(translate, AIExecutionPreference.PREFER_LOCAL) is AIResult.Success)
        assertEquals(1, hub.calls)

        // El contraste va siempre por la nube: sin red no se pide.
        val contrast = composite.executeTask(AITaskType.ContrastSources("c", emptyList()), AIExecutionPreference.PREFER_LOCAL)
        assertTrue(contrast is AIResult.Error)
        assertEquals(1, hub.calls)
        // Tampoco el paso que dice qué buscar; el de «Contexto» lo hace el modelo del móvil.
        assertTrue(composite.executeTask(AITaskType.PlanSearch("a", "t", "x", forContrast = true), AIExecutionPreference.PREFER_LOCAL) is AIResult.Error)
        assertTrue(composite.executeTask(AITaskType.PlanSearch("a", "t", "x", forContrast = false), AIExecutionPreference.PREFER_LOCAL) is AIResult.Success)
    }

    // --- Aprender idiomas ---

    @Test
    fun offline_learningDoesNotCallChatGpt() = runBlocking {
        val gpt = FakeLinguistic { LinguisticResult("{}", "m", Origin.CLOUD, null) }
        val composite = CompositeLinguisticConnector(gpt, gpt, { AiSourceMode.CHATGPT_OAUTH }, isOnline = { false })
        try {
            composite.run(request) {}
            fail("debía fallar")
        } catch (e: LinguisticException.Typed) {
            assertEquals(0, gpt.calls)
            assertTrue(e.reason!!.contains("sin conexión"))
        }
    }

    private class FakeLinguistic(private val outcome: () -> LinguisticResult) : LinguisticAiConnector {
        var calls = 0
        override suspend fun run(request: LinguisticRequest, onEvent: (AiProgress) -> Unit): LinguisticResult {
            calls++
            return outcome()
        }
    }

    private val request = LinguisticRequest(
        task = "aprender_palabra",
        system = "s",
        untrustedBlock = "u",
        jsonSchema = "{}",
        maxOutputTokens = 200,
        maxWaitMillis = 1_000,
        requestKey = "k"
    )

    @Test
    fun learning_aiHubFails_neverSwitchesToChatGpt() = runBlocking {
        val hub = FakeLinguistic { throw LinguisticException.OfflineOrUnavailable }
        val gpt = FakeLinguistic { LinguisticResult("{}", "m", Origin.CLOUD, null) }
        val composite = CompositeLinguisticConnector(
            hub, gpt, { AiSourceMode.AIHUB },
            chatGptReady = { true },
            aiHubUnavailableReason = { "AiHub no está instalada en este móvil." }
        )
        try {
            composite.run(request) {}
            fail("debía fallar")
        } catch (e: LinguisticException.Typed) {
            assertEquals(0, gpt.calls)
            assertTrue(e.reason!!.startsWith("AiHub"))
            assertTrue(e.reason!!.contains("instalada"))
        }
    }

    @Test
    fun learning_chatGptWithoutConsent_isNotCalled() = runBlocking {
        val hub = FakeLinguistic { LinguisticResult("{}", "m", Origin.ON_DEVICE, null) }
        val gpt = FakeLinguistic { LinguisticResult("{}", "m", Origin.CLOUD, null) }
        val composite = CompositeLinguisticConnector(hub, gpt, { AiSourceMode.CHATGPT_OAUTH }, chatGptReady = { false })
        try {
            composite.run(request) {}
            fail("debía fallar")
        } catch (e: LinguisticException.Typed) {
            assertEquals(0, gpt.calls)
            assertEquals(0, hub.calls)
            assertTrue(e.reason!!.contains("Ajustes"))
        }
    }

    // --- Traducción en el texto ---

    @Test
    fun translationBlocks_keepImagesAndCutBetweenParagraphs() {
        val md = listOf("Primer párrafo.", "![foto](x.jpg)", "a".repeat(1_000), "b".repeat(1_000)).joinToString("\n\n")
        val blocks = ArticleTranslationBlocks.split(md, maxChars = 1_500)

        assertEquals(4, blocks.size)
        assertEquals(false, blocks[1].translatable)
        val joined = ArticleTranslationBlocks.join(blocks, mapOf(0 to "First paragraph."))
        assertTrue(joined.startsWith("First paragraph.\n\n![foto](x.jpg)"))
    }

    @Test
    fun translationClean_removesDelimitersAndFences() {
        assertEquals("Hola", ArticleTranslationBlocks.clean("```markdown\n<<<DATO-ab12>>>Hola<<<FIN-ab12>>>\n```"))
    }
}
