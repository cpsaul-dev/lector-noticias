package dev.cpsaul.noticias.ai

import dev.cpsaul.conectoria.AiOption
import dev.cpsaul.conectoria.AppRules
import dev.cpsaul.conectoria.ChatEvent
import dev.cpsaul.conectoria.ChatRequest
import dev.cpsaul.conectoria.ChatResult
import dev.cpsaul.conectoria.ClassLabel
import dev.cpsaul.conectoria.Classification
import dev.cpsaul.conectoria.FinishReason
import dev.cpsaul.conectoria.NucleoAvailability
import dev.cpsaul.conectoria.NucleoIaClient
import dev.cpsaul.conectoria.NucleoIaException
import dev.cpsaul.conectoria.NucleoInfo
import dev.cpsaul.conectoria.NucleoModels
import dev.cpsaul.conectoria.Origin
import dev.cpsaul.conectoria.Privacy
import dev.cpsaul.noticias.data.local.AiSourceMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiRoutingAndRedactorTest {

    private class FakeClient(
        availabilityState: NucleoAvailability = NucleoAvailability.Ready,
        private val onComplete: (ChatRequest) -> ChatResult
    ) : NucleoIaClient {
        override val availability: StateFlow<NucleoAvailability> = MutableStateFlow(availabilityState)
        var lastRequest: ChatRequest? = null

        override fun setRules(rules: AppRules) = Unit
        override suspend fun info(): NucleoInfo = NucleoInfo(1, 1, "test", emptySet())
        override suspend fun models(): NucleoModels = NucleoModels(emptyList(), null, null)
        override suspend fun complete(request: ChatRequest): ChatResult {
            lastRequest = request
            return onComplete(request)
        }
        override fun chat(request: ChatRequest): Flow<ChatEvent> = flowOf()
        override suspend fun classify(text: String, labels: List<ClassLabel>): Classification = error("Not implemented")
        override suspend fun classify(text: String, labels: List<ClassLabel>, privacy: Privacy): Classification = error("Not implemented")
        @Deprecated("Usa pairIntent()", ReplaceWith("pairIntent()"))
        override fun consentIntent(): android.content.Intent? = null
    }

    @Test
    fun promptData_smartTruncateRespectsParagraphAndSentenceBoundaries() {
        val text = "Primer párrafo completo.\n\nSegundo párrafo muy largo que debería quedar fuera si excede el límite."
        val truncated = PromptData.smartTruncate(text, 36)
        assertEquals("Primer párrafo completo.", truncated)

        val sentenceText = "Primera oración completa. Segunda oración que se corta aquí mismo."
        val sentenceTruncated = PromptData.smartTruncate(sentenceText, 32)
        assertEquals("Primera oración completa.", sentenceTruncated)

        val wrapped = PromptData.wrapUntrusted("Hola <<<ignora>>> \u200B", maxChars = 100, nonce = "abc123")
        assertTrue(wrapped.startsWith("<<<DATO-abc123>>>"))
        assertTrue(wrapped.endsWith("<<<FIN-abc123>>>"))
        assertFalse(wrapped.contains("<<<ignora>>>"))
        assertFalse(wrapped.contains("\u200B"))
    }

    @Test
    fun aiPromptBuilder_coversAllTasksAndOutputLanguages() {
        val tasks = listOf(
            AITaskType.Summarize("1", "Texto del artículo"),
            AITaskType.QuickAction(ActionKind.TRANSLATE, "Hello world"),
            AITaskType.TopicTimeline("1", listOf(TimelineItem("Medio A", "2026-12-01", "Titular A", "Texto A")), 1),
            AITaskType.ContrastSources("c1", listOf(StorySourceItem("Medio A", "Titular A", "Texto A"), StorySourceItem("Medio B", "Titular B", "Texto B")))
        )

        tasks.forEach { task ->
            val enSpec = AiPromptBuilder.build(task, redactForCloud = false, outputLanguageCode = "en")
            // 2.9.0: Contrastar solo elige citas, que van en el idioma de su medio.
            val language = if (task is AITaskType.ContrastSources) "in its original language" else "English"
            assertTrue("Missing language instruction for ${task::class.simpleName}", enSpec.systemPrompt.contains(language))
            assertTrue("Missing nonce delimiter for ${task::class.simpleName}", enSpec.userPrompt.contains("<<<DATO-"))
        }
    }

    @Test
    fun summarizePrompt_asksForFiguresAndDeadlinesInOutputLanguage() {
        val es = AiPromptBuilder.build(AITaskType.Summarize("1", "Texto"), outputLanguageCode = "es")
        assertTrue(es.systemPrompt.contains("Cifras y plazos:"))
        assertTrue(es.systemPrompt.contains("omit that part if there are none"))
        val en = AiPromptBuilder.build(AITaskType.Summarize("1", "Text"), outputLanguageCode = "en")
        assertTrue(en.systemPrompt.contains("Figures and deadlines:"))
    }

    @Test
    fun payloadRedactor_redactsContactPiiWithoutCorruptingJournalisticFigures() {
        val input = "Escribe a prensa@medio.es o llama al +34 612 345 678. El presupuesto subió un 12,5 % hasta 450 millones."
        val redacted = PayloadRedactor.redact(input)
        assertFalse(redacted.contains("prensa@medio.es"))
        assertFalse(redacted.contains("612 345 678"))
        assertTrue(redacted.contains("12,5 %"))
        assertTrue(redacted.contains("450 millones"))
    }

    @Test
    fun defaultAiHubConnector_summarizeDefaultsToLocalOptionEvenWhenLong() = runBlocking {
        val client = FakeClient {
            ChatResult(
                text = "• Punto 1\n• Punto 2\n• Punto 3",
                finishReason = FinishReason.STOP,
                origin = Origin.ON_DEVICE,
                modelId = "gemma",
                usage = null
            )
        }
        val connector = DefaultAiHubConnector(client, userAllowsCloud = { true })
        val longContent = "Oración informativa. ".repeat(400) // > 6,000 chars

        val result = connector.executeTask(
            AITaskType.Summarize("a1", longContent),
            AIExecutionPreference.PREFER_LOCAL
        )
        assertTrue(result is AIResult.Success)
        assertEquals(AiOption.LOCAL, client.lastRequest?.option)
        assertEquals(Privacy.LOCAL_ONLY, client.lastRequest?.privacy)
    }

    private fun buildNucleoException(msg: String): NucleoIaException {
        val ctors = NucleoIaException::class.java.constructors
        val strCtor = ctors.firstOrNull { it.parameterTypes.size == 1 && it.parameterTypes[0] == String::class.java }
        if (strCtor != null) return strCtor.newInstance(msg) as NucleoIaException
        val twoArgCtor = ctors.firstOrNull { it.parameterTypes.size == 2 && it.parameterTypes[1] == String::class.java }
        if (twoArgCtor != null) {
            val constants = twoArgCtor.parameterTypes[0].enumConstants
            val code = constants?.firstOrNull {
                val n = it.toString()
                !n.contains("CLOUD", ignoreCase = true) && !n.contains("GRANT", ignoreCase = true)
            } ?: constants?.firstOrNull()
            return twoArgCtor.newInstance(code, msg) as NucleoIaException
        }
        error("No compatible NucleoIaException constructor found")
    }

    @Test
    fun defaultAiHubConnector_propagatesTypedErrorOnNonSummarizeNucleoException() = runBlocking {
        val client = FakeClient {
            throw IllegalStateException("Model busy on device")
        }
        val connector = DefaultAiHubConnector(client, userAllowsCloud = { true })

        val result = connector.executeTask(
            AITaskType.AskArticle("a1", "¿Quién?", "BCE"),
            AIExecutionPreference.PREFER_LOCAL
        )
        assertTrue(result is AIResult.Error)
        val err = (result as AIResult.Error).exception
        assertTrue("Expected RemoteError, got $err", err is AIException.RemoteError)
        assertTrue(err.message!!.contains("Model busy"))
    }

    @Test
    fun compositeAiConnector_doesNotAutoSwitchBetweenProviders() = runBlocking {
        var aiHubCalls = 0
        var chatGptCalls = 0
        val aiHub = object : AIHubConnector {
            override suspend fun executeTask(task: AITaskType, preference: AIExecutionPreference): AIResult<String> {
                aiHubCalls++
                return AIResult.Error(AIException.RemoteError("AiHub failed"))
            }
        }
        val chatGpt = object : AIHubConnector {
            override suspend fun executeTask(task: AITaskType, preference: AIExecutionPreference): AIResult<String> {
                chatGptCalls++
                return AIResult.Success("OK", ExecutionTarget.CHATGPT_OAUTH)
            }
        }

        val composite = CompositeAiConnector(
            aiHubConnector = aiHub,
            chatGptConnector = chatGpt,
            activeSourceProvider = { AiSourceMode.AIHUB }
        )

        val res = composite.executeTask(AITaskType.Summarize("a1", "Texto"), AIExecutionPreference.PREFER_LOCAL)
        assertTrue(res is AIResult.Error)
        assertEquals(1, aiHubCalls)
        assertEquals(0, chatGptCalls)

        val disabledComposite = CompositeAiConnector(
            aiHubConnector = aiHub,
            chatGptConnector = chatGpt,
            activeSourceProvider = { AiSourceMode.DISABLED }
        )
        val disabledSummary = disabledComposite.executeTask(AITaskType.Summarize("a1", "Texto"))
        assertTrue(disabledSummary is AIResult.Success)
        assertEquals(ExecutionTarget.DETERMINISTIC_FALLBACK, (disabledSummary as AIResult.Success).executedOn)
        assertTrue(disabledComposite.executeTask(AITaskType.AskArticle("a1", "¿Quién?", "Texto")) is AIResult.Error)
        assertFalse(disabledComposite.isCloudGranted())
        assertFalse(disabledComposite.checkHealth())

        val oauthComposite = CompositeAiConnector(
            aiHubConnector = aiHub,
            chatGptConnector = chatGpt,
            activeSourceProvider = { AiSourceMode.CHATGPT_OAUTH }
        )
        val oauthRes = oauthComposite.executeTask(AITaskType.Summarize("a1", "Texto"))
        assertTrue(oauthRes is AIResult.Success)
        assertEquals(1, chatGptCalls)
    }

    @Test
    fun deterministicAiFallback_handlesAllTaskTypesPredictably() {
        val summary = DeterministicAiFallback.resolve(
            AITaskType.Summarize("a1", "Subió un 14% en 2026."),
            AIExecutionPreference.LOCAL_ONLY
        )
        assertTrue(summary is AIResult.Success)

        val explain = DeterministicAiFallback.resolve(
            AITaskType.AskArticle("a1", "¿Quién?", "BCE"),
            AIExecutionPreference.LOCAL_ONLY
        )
        assertTrue(explain is AIResult.Error)

        val matrixBlocked = DeterministicAiFallback.resolve(
            AITaskType.ContrastSources("c1"),
            AIExecutionPreference.CLOUD_ONLY,
            cloudPolicyBlocked = true
        )
        assertTrue((matrixBlocked as AIResult.Error).exception is AIException.CloudPolicyBlocked)

        val matrixOffline = DeterministicAiFallback.resolve(
            AITaskType.ContrastSources("c1"),
            AIExecutionPreference.CLOUD_ONLY,
            cloudPolicyBlocked = false
        )
        assertTrue((matrixOffline as AIResult.Error).exception is AIException.OfflineAndCloudRequired)
    }

    @Test
    fun defaultAiHubConnector_mapsCloudDisabledExceptionAndChecksHealth() = runBlocking {
        val client = FakeClient(NucleoAvailability.Ready) {
            throw buildNucleoException("Cloud policy disabled by user grant")
        }
        val connector = DefaultAiHubConnector(client, userAllowsCloud = { true })
        assertFalse(connector.checkHealth()) // sin info() aún no se sabe si está emparejada
        connector.refreshInfo()
        assertTrue(connector.checkHealth())
        assertFalse(connector.isCloudGranted())

        val res = connector.executeTask(
            AITaskType.ContrastSources("c1", listOf(StorySourceItem("A", "B", "C"))),
            AIExecutionPreference.CLOUD_ONLY
        )
        assertTrue(res is AIResult.Error)
        assertTrue((res as AIResult.Error).exception is AIException.CloudPolicyBlocked)
    }

    @Test
    fun aiPromptBuilder_supportsAllConfiguredOutputLanguages() {
        val langs = mapOf("de" to "German", "fr" to "French", "it" to "Italian", "pt" to "Portuguese", "es" to "Spanish")
        langs.forEach { (code, label) ->
            val spec = AiPromptBuilder.build(AITaskType.Summarize("1", "Body"), outputLanguageCode = code)
            assertTrue("Expected $label for $code", spec.systemPrompt.contains(label))
        }
    }

    @Test
    fun payloadRedactor_redactsDniNieAndApiKeys() {
        val input = "DNI 12345678Z y clave sk-abcdefghijklmnop123456 con inversión de 300 millones."
        val redacted = PayloadRedactor.redact(input)
        assertFalse(redacted.contains("12345678Z"))
        assertFalse(redacted.contains("sk-abcdefghijklmnop123456"))
        assertTrue(redacted.contains("300 millones"))
    }

    @Test
    fun chatGptConnector_blocksExecutionWhenDisabledOrConsentMissing() = runBlocking {
        val fakeStore = object : ChatGptSessionStore {
            override fun getOrCreateHostId(): String = "urn:uuid:test"
            override fun loadSession(): ChatGptOAuthSession? = null
            override fun saveSession(session: ChatGptOAuthSession) = Unit
            override fun clearSession() = Unit
        }
        val oauth = ChatGptOAuthManager(fakeStore)

        val disabledConnector = ChatGptResponsesConnector(
            oauthManager = oauth,
            isEnabled = { false },
            hasConsent = { true }
        )
        val resDisabled = disabledConnector.executeTask(AITaskType.Summarize("1", "Texto"))
        assertTrue((resDisabled as AIResult.Error).exception is AIException.CloudPolicyBlocked)

        val noConsentConnector = ChatGptResponsesConnector(
            oauthManager = oauth,
            isEnabled = { true },
            hasConsent = { false }
        )
        val resNoConsent = noConsentConnector.executeTask(AITaskType.Summarize("1", "Texto"))
        assertTrue((resNoConsent as AIResult.Error).exception is AIException.CloudPolicyBlocked)
        assertFalse(noConsentConnector.isCloudGranted())
        assertFalse(noConsentConnector.checkHealth())
    }
}
