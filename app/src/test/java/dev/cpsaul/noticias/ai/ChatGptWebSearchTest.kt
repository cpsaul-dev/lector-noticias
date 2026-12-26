package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.AiSourceMode
import dev.cpsaul.noticias.InMemoryChatGptSessionStore
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** La búsqueda de «Preguntar» con el plan de ChatGPT: solo se usan los enlaces. */
class ChatGptWebSearchTest {

    private val stream = """
        data: {"type":"response.output_item.done","item":{"type":"web_search_call","action":{"type":"search","sources":[{"type":"url","url":"https://otra.es/z"},{"type":"url","url":"https://www.ine.es/a"}]}}}

        data: {"type":"response.output_text.delta","delta":"https://www.ine.es/a\nhttps://orf.at/b."}

        data: {"type":"response.completed","response":{"output":[{"type":"message","content":[{"type":"output_text","text":"x","annotations":[{"type":"url_citation","url":"https://www.ine.es/a","title":"INE"}]}]}]}}

    """.trimIndent()

    @Test
    fun citedLinksGoFirstThenWrittenThenConsulted() {
        val links = ChatGptResponsesConnector.readWebLinks("text/event-stream", stream)
        assertEquals(listOf("https://www.ine.es/a", "https://orf.at/b", "https://otra.es/z"), links.map { it.url })
        assertEquals("INE", links.first().title)
    }

    @Test
    fun noneMeansNoLinks() {
        val body = "data: {\"type\":\"response.output_text.delta\",\"delta\":\"NONE\"}\n\n"
        assertTrue(ChatGptResponsesConnector.readWebLinks("text/event-stream", body).isEmpty())
    }

    @Test
    fun requestSearchesWithoutSendingTheArticle() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse.Builder().code(200).addHeader("Content-Type", "text/event-stream").body(stream).build())
        server.start()
        try {
            val result = connector(server).searchWeb(WebSearchQuery("¿Cuánto costó?", "El Gobierno aprueba el plan", outputLanguageCode = "es"))
            assertEquals(3, (result as AIResult.Success).data.size)
            val sent = JSONObject(server.takeRequest().body?.utf8().orEmpty())
            assertEquals("web_search", sent.getJSONArray("tools").getJSONObject(0).getString("type"))
            assertEquals("required", sent.getString("tool_choice"))
            assertFalse(sent.getBoolean("store"))
            assertTrue(sent.getJSONArray("input").toString().contains("¿Cuánto costó?"))
        } finally {
            server.close()
        }
    }

    @Test
    fun planWithoutSearchGivesAClearError() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse.Builder().code(400)
                .body("""{"error":{"code":"subscription_sharing_unsupported_capability","param":"tools","message":"no"}}""").build()
        )
        server.start()
        try {
            val result = connector(server).searchWeb(WebSearchQuery("¿Cuánto costó?", "Plan"))
            val detail = ((result as AIResult.Error).exception as AIException.RemoteError).detail
            assertTrue(detail, detail.contains("no admite (tools)"))
        } finally {
            server.close()
        }
    }

    /** Una sola fuente de IA: con AiHub no se busca nunca con ChatGPT. */
    @Test
    fun aiHubNeverSearchesWithChatGpt() = runBlocking {
        var chatGptSearches = 0
        val chatGpt = object : AIHubConnector {
            override suspend fun executeTask(task: AITaskType, preference: AIExecutionPreference): AIResult<String> = error("no")
            override suspend fun searchWeb(query: WebSearchQuery): AIResult<List<WebLink>> {
                chatGptSearches++
                return AIResult.Success(emptyList(), ExecutionTarget.CHATGPT_OAUTH)
            }
        }
        val hub = object : AIHubConnector {
            override suspend fun executeTask(task: AITaskType, preference: AIExecutionPreference): AIResult<String> = error("no")
        }
        assertNull(CompositeAiConnector(hub, chatGpt, { AiSourceMode.AIHUB }).searchWeb(WebSearchQuery("¿?", "t")))
        assertEquals(0, chatGptSearches)
        val off = CompositeAiConnector(hub, chatGpt, { AiSourceMode.CHATGPT_OAUTH }, isOnline = { false })
        assertTrue(off.searchWeb(WebSearchQuery("¿?", "t")) is AIResult.Error)
        assertEquals(0, chatGptSearches)
    }

    private fun connector(server: MockWebServer) = ChatGptResponsesConnector(
        oauthManager = ChatGptOAuthManager(
            InMemoryChatGptSessionStore(
                ChatGptOAuthSession(
                    email = "reader@example.org", subject = "u", issuedClientId = "c", extAgentHostId = "urn:uuid:1",
                    idToken = null, accessToken = "tok", refreshToken = "ref",
                    expiresAtMillis = System.currentTimeMillis() + 3_600_000L,
                    scopes = setOf(ChatGptOAuthConfig.SCOPE_DIRECT_TOKENS)
                )
            )
        ),
        responsesEndpoint = server.url("/v1/responses").toString()
    )
}
