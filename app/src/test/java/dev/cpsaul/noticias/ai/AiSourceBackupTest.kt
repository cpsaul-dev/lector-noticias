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

/** Respaldo entre AiHub y ChatGPT y errores que dicen qué fuente falló. */
class AiSourceBackupTest {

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
    fun aiHubFails_chatGptReady_usesChatGpt() = runBlocking {
        val hub = FakeConnector(healthy = true, result = AIResult.Error(AIException.RemoteError("NEEDS_CONSENT")))
        val gpt = FakeConnector(healthy = true, result = AIResult.Success("Hola mundo", ExecutionTarget.CHATGPT_OAUTH))
        val composite = CompositeAiConnector(hub, gpt, { AiSourceMode.AIHUB })

        val res = composite.executeTask(translate, AIExecutionPreference.PREFER_LOCAL)

        assertTrue(res is AIResult.Success)
        assertEquals(ExecutionTarget.CHATGPT_OAUTH, (res as AIResult.Success).executedOn)
        assertEquals(1, hub.calls)
        assertEquals(1, gpt.calls)
    }

    @Test
    fun aiHubOnlyDeterministic_chatGptReady_usesChatGpt() = runBlocking {
        val hub = FakeConnector(healthy = false, result = AIResult.Success("lead", ExecutionTarget.DETERMINISTIC_FALLBACK))
        val gpt = FakeConnector(healthy = true, result = AIResult.Success("resumen", ExecutionTarget.CHATGPT_OAUTH))
        val composite = CompositeAiConnector(hub, gpt, { AiSourceMode.AIHUB })

        val res = composite.executeTask(AITaskType.Summarize("a", "texto"), AIExecutionPreference.PREFER_LOCAL)

        assertEquals("resumen", (res as AIResult.Success).data)
    }

    @Test
    fun chatGptWithoutConsent_isNeverUsedAsBackup() = runBlocking {
        val hub = FakeConnector(healthy = true, result = AIResult.Error(AIException.RemoteError("fallo")))
        val gpt = FakeConnector(healthy = false, result = AIResult.Success("no", ExecutionTarget.CHATGPT_OAUTH))
        val composite = CompositeAiConnector(
            hub, gpt, { AiSourceMode.AIHUB },
            aiHubUnavailableReason = { "Pulso no está conectada con AiHub. Conéctala en Ajustes › IA." }
        )

        val res = composite.executeTask(translate, AIExecutionPreference.PREFER_LOCAL)

        assertEquals(0, gpt.calls)
        val detail = ((res as AIResult.Error).exception as AIException.RemoteError).detail
        assertTrue(detail.startsWith("AiHub:"))
        assertTrue(detail.contains("no está conectada"))
        assertTrue(AiOpinionLabeler.friendlyRemoteErrorMessage(detail).contains("no está conectada"))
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

    // --- Aprender idiomas ---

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
    fun learning_aiHubFails_usesChatGptWhenReady() = runBlocking {
        val hub = FakeLinguistic { throw LinguisticException.Typed("AIHUB_ERROR", "NEEDS_CONSENT") }
        val gpt = FakeLinguistic { LinguisticResult("{}", "m", Origin.CLOUD, null) }
        val composite = CompositeLinguisticConnector(hub, gpt, { AiSourceMode.AIHUB }, chatGptReady = { true })

        val res = composite.run(request) {}

        assertEquals(Origin.CLOUD, res.origin)
        assertEquals(1, gpt.calls)
    }

    @Test
    fun learning_chatGptNotReady_errorExplainsAiHub() = runBlocking {
        val hub = FakeLinguistic { throw LinguisticException.OfflineOrUnavailable }
        val gpt = FakeLinguistic { LinguisticResult("{}", "m", Origin.CLOUD, null) }
        val composite = CompositeLinguisticConnector(
            hub, gpt, { AiSourceMode.AIHUB },
            chatGptReady = { false },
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
    fun learning_noCloudRequest_neverGoesToChatGpt() = runBlocking {
        val hub = FakeLinguistic { throw LinguisticException.OfflineOrUnavailable }
        val gpt = FakeLinguistic { LinguisticResult("{}", "m", Origin.CLOUD, null) }
        val composite = CompositeLinguisticConnector(hub, gpt, { AiSourceMode.AIHUB }, chatGptReady = { true })
        try {
            composite.run(request.copy(noCloud = true)) {}
            fail("debía fallar")
        } catch (_: LinguisticException) {
            assertEquals(0, gpt.calls)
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
