package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.InMemoryChatGptSessionStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Iniciar sesión en ChatGPT con cortes de red, cancelar, y sesión caducada frente a «sin red» (2.7.1). */
class ChatGptSignInTest {

    /** Como Android 15 con la app detrás del navegador: las primeras [failures] peticiones no encuentran el servidor. */
    private fun clientThatFails(failures: Int, attempts: AtomicInteger = AtomicInteger()) = OkHttpClient.Builder()
        .addInterceptor { chain ->
            if (attempts.incrementAndGet() <= failures) {
                throw UnknownHostException("Unable to resolve host \"auth.openai.com\": No address associated with hostname")
            }
            chain.proceed(chain.request())
        }.build()

    private fun manager(
        client: OkHttpClient,
        server: MockWebServer,
        store: ChatGptSessionStore = InMemoryChatGptSessionStore(),
        pageWaitMillis: Long = 10_000L
    ) = ChatGptOAuthManager(
        store = store,
        httpClient = client,
        tokenEndpoint = server.url("/token").toString(),
        idTokenVerifier = null,
        networkRetryDelaysMillis = listOf(0L, 0L, 0L),
        pageWaitMillis = pageWaitMillis
    )

    private fun MockWebServer.answer(code: Int, body: String = "{}") =
        enqueue(MockResponse.Builder().code(code).body(body).build())

    private fun params(url: String): Map<String, String> = URI(url).rawQuery.split("&").associate {
        URLDecoder.decode(it.substringBefore("="), "UTF-8") to URLDecoder.decode(it.substringAfter("="), "UTF-8")
    }

    private suspend fun get(redirect: String, query: String): String = withContext(Dispatchers.IO) {
        val uri = URI(redirect)
        Socket(uri.host, uri.port).use { socket ->
            socket.getOutputStream().write("GET ${uri.path}?$query HTTP/1.1\r\n\r\n".toByteArray())
            socket.getInputStream().readBytes().decodeToString()
        }
    }

    @Test
    fun theWholeSignIn_survivesTheNetworkCutWhileTheBrowserIsInFront() = runBlocking {
        val server = MockWebServer().apply { start() }
        server.answer(200, """{"access_token":"acc","refresh_token":"ref","expires_in":3600,"scope":"resource.invoke"}""")
        val manager = manager(clientThatFails(failures = 2), server)
        val opened = CompletableDeferred<String>()
        val signIn = async { manager.signInWithLoopback { opened.complete(it) } }
        val sent = params(opened.await())
        // El navegador abre a veces una conexión que no usa: no puede dejar la espera colgada.
        val idle = withContext(Dispatchers.IO) { URI(sent.getValue("redirect_uri")).let { Socket(it.host, it.port) } }

        val page = get(sent.getValue("redirect_uri"), "code=c1&client_id=oaiapp_1&state=${sent["state"]}")

        // La página dice que está conectado solo cuando de verdad lo está (2.8.1).
        assertTrue(page, page.startsWith("HTTP/1.1 200 OK") && page.endsWith("DONE"))
        val result = withTimeout(10_000) { signIn.await() }
        assertTrue("$result", result is ChatGptAuthResult.Success)
        assertEquals("acc", manager.session.value?.accessToken)
        idle.close()
        server.close()
    }

    @Test
    fun theBrowserPage_neverSaysConnectedWhenOpenAiSaysNo() = runBlocking {
        val server = MockWebServer().apply { start() }
        server.answer(400)
        val opened = CompletableDeferred<String>()
        val signIn = async { manager(OkHttpClient(), server).signInWithLoopback { opened.complete(it) } }
        val sent = params(opened.await())
        val page = get(sent.getValue("redirect_uri"), "code=c1&client_id=oaiapp_1&state=${sent["state"]}")
        assertTrue(page, page.endsWith("FAILED"))
        assertTrue(signIn.await() is ChatGptAuthResult.Error)
        server.close()
    }

    @Test
    fun withASlowNetwork_theBrowserIsAnsweredAndTheSignInGoesOn() = runBlocking {
        val server = MockWebServer().apply { start() }
        server.answer(200, """{"access_token":"acc","expires_in":3600}""")
        val gate = CountDownLatch(1)
        val slow = OkHttpClient.Builder().addInterceptor { chain ->
            gate.await(10, TimeUnit.SECONDS)
            chain.proceed(chain.request())
        }.build()
        val opened = CompletableDeferred<String>()
        val signIn = async { manager(slow, server, pageWaitMillis = 100L).signInWithLoopback { opened.complete(it) } }
        val sent = params(opened.await())
        val page = withTimeout(5_000) { get(sent.getValue("redirect_uri"), "code=c1&client_id=oaiapp_1&state=${sent["state"]}") }
        assertTrue(page, page.endsWith("STILL_WORKING"))
        gate.countDown()
        assertTrue(withTimeout(10_000) { signIn.await() } is ChatGptAuthResult.Success)
        server.close()
    }

    @Test
    fun withoutNetwork_theErrorNamesChatGptAndHidesTheTechnicalPart() = runBlocking {
        val server = MockWebServer().apply { start() }
        val attempts = AtomicInteger()
        val result = manager(clientThatFails(99, attempts), server)
            .exchangeAuthorizationCode("c", "oaiapp_1", "v", "http://127.0.0.1/auth/callback") as ChatGptAuthResult.Error
        assertEquals(4, attempts.get())
        assertTrue(result.message.startsWith("ChatGPT:"))
        assertFalse(result.message.contains("resolve host") || result.message.contains("OAuth"))
        assertTrue(result.detail!!.contains("UnknownHostException"))
        server.close()
    }

    @Test
    fun cancelling_stopsWaitingForTheBrowserAtOnce() = runBlocking {
        val server = MockWebServer().apply { start() }
        val opened = CompletableDeferred<String>()
        val job = launch { manager(OkHttpClient(), server).signInWithLoopback { opened.complete(it) } }
        opened.await()
        withTimeout(3_000) { job.cancelAndJoin() }
        server.close()
    }

    private fun expiredSession() = ChatGptOAuthSession(
        email = "a@b.c", subject = "s", issuedClientId = "oaiapp_1", extAgentHostId = "h", idToken = null,
        accessToken = "viejo", refreshToken = "ref", expiresAtMillis = 0L, scopes = emptySet()
    )

    @Test
    fun renewingWithoutNetwork_isNotAnExpiredSession() = runBlocking {
        val server = MockWebServer().apply { start() }
        val noNetwork = manager(clientThatFails(99), server, InMemoryChatGptSessionStore(expiredSession()))
        assertEquals(ChatGptTokenResult.Unavailable(ChatGptOAuthManager.NETWORK_ERROR), noNetwork.accessToken())

        val manager = manager(OkHttpClient(), server, InMemoryChatGptSessionStore(expiredSession()))
        server.answer(503)
        val busy = manager.accessToken() as ChatGptTokenResult.Unavailable
        assertFalse(busy.message.contains("caducado"))
        server.answer(400, """{"error":"invalid_grant"}""")
        assertEquals(ChatGptTokenResult.Unavailable(ChatGptOAuthManager.SESSION_EXPIRED), manager.accessToken())
        server.answer(200, """{"access_token":"nuevo","expires_in":3600}""")
        assertEquals(ChatGptTokenResult.Valid("nuevo"), manager.accessToken())
        server.close()
    }

    @Test
    fun aNetworkCutInATask_keepsTheNameOfTheSource() {
        val detail = ChatGptResponsesConnector.describeNetworkError(UnknownHostException("Unable to resolve host"))
        val shown = AiOpinionLabeler.friendlyRemoteErrorMessage(detail)
        assertTrue(shown.startsWith("ChatGPT:"))
        assertFalse(shown.contains("Exception"))
        // Los códigos de OpenAI sí se siguen viendo: sirven para saber qué pasó.
        val http = ChatGptResponsesConnector.describeHttpError(429, "{}")
        assertEquals(http, AiOpinionLabeler.friendlyRemoteErrorMessage(http))
    }

    @Test
    fun aTimeout_saysWhichSourceWasSlow() = runBlocking {
        val slow = object : AIHubConnector {
            override suspend fun executeTask(task: AITaskType, preference: AIExecutionPreference): AIResult<String> =
                AIResult.Error(AIException.ExecutionTimeout(45_000))
        }
        val composite = CompositeAiConnector(slow, slow, { dev.cpsaul.noticias.data.local.AiSourceMode.CHATGPT_OAUTH })
        val error = (composite.executeTask(AITaskType.Summarize("a", "t")) as AIResult.Error).exception
        assertEquals("ChatGPT", (error as AIException.ExecutionTimeout).sourceName)
        assertTrue(SourceContrastBuilder.unavailableMessage(error).startsWith("ChatGPT"))
    }
}
