package dev.cpsaul.noticias.ai

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit

data class ChatGptOAuthSession(
    val email: String?,
    val subject: String?,
    val issuedClientId: String,
    val extAgentHostId: String,
    val idToken: String?,
    val accessToken: String,
    val refreshToken: String?,
    val expiresAtMillis: Long,
    val scopes: Set<String>
) {
    val hasPlanUsagePermission: Boolean
        get() = accessToken.isNotBlank() && (
            scopes.isEmpty() ||
                ChatGptOAuthConfig.SCOPE_DIRECT_TOKENS in scopes ||
                "resource.invoke" in scopes
            )

    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
        nowMillis >= (expiresAtMillis - 60_000L)
}

interface ChatGptSessionStore {
    fun loadSession(): ChatGptOAuthSession?
    fun saveSession(session: ChatGptOAuthSession)
    fun clearSession()
    fun getOrCreateHostId(): String
}

object ChatGptOAuthConfig {
    const val EXPECTED_ISSUER = "https://auth.openai.com"
    const val AUTHORIZE_ENDPOINT = "https://auth.openai.com/api/accounts/authorize"
    const val TOKEN_ENDPOINT = "https://auth.openai.com/api/accounts/oauth/token"
    const val JWKS_ENDPOINT = "https://auth.openai.com/.well-known/jwks.json"
    const val RESOURCE_API_V1 = "https://api.openai.com/v1"
    const val DYNAMIC_CLIENT_ID = "dynamic_agent_client"
    // Sin apóstrofo: es un identificador que valida OpenAI, no texto visible.
    const val AGENT_NAME_HINT = "DVoile"
    const val CALLBACK_PATH = "/auth/callback"
    const val SCOPE_DIRECT_TOKENS = "chatgpt.tokens.use.direct"
    val DEFAULT_SCOPES = listOf(
        "openid",
        "profile",
        "email",
        "offline_access",
        "resource.invoke",
        SCOPE_DIRECT_TOKENS
    )
}

object PkceHelper {
    private val secureRandom = SecureRandom()

    fun generateVerifier(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return base64UrlNoPadding(bytes)
    }

    fun generateChallengeS256(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        return base64UrlNoPadding(digest)
    }

    fun generateRandomToken(byteCount: Int = 24): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return base64UrlNoPadding(bytes)
    }

    internal fun base64UrlNoPadding(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}

/**
 * Almacenamiento cifrado con Android Keystore (AES-256-GCM) para la sesión OAuth de ChatGPT.
 */
class AndroidKeystoreChatGptSessionStore(context: Context) : ChatGptSessionStore {
    private val appContext = context.applicationContext
    private val sessionFile = File(appContext.filesDir, "chatgpt_siwc_session.enc")
    private val hostPrefs = appContext.getSharedPreferences("chatgpt_siwc_host", Context.MODE_PRIVATE)
    private val secretStore = dev.cpsaul.noticias.data.security.SecretStore(KEY_ALIAS)

    override fun getOrCreateHostId(): String {
        val existing = hostPrefs.getString(KEY_HOST_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = "urn:uuid:${UUID.randomUUID()}"
        hostPrefs.edit().putString(KEY_HOST_ID, created).apply()
        return created
    }

    override fun loadSession(): ChatGptOAuthSession? {
        if (!sessionFile.exists()) return null
        return runCatching {
            val encrypted = sessionFile.readBytes()
            val plain = secretStore.decryptBytes(encrypted).toString(Charsets.UTF_8)
            decodeSessionJson(plain)
        }.getOrNull()
    }

    override fun saveSession(session: ChatGptOAuthSession) {
        val plain = encodeSessionJson(session).toByteArray(Charsets.UTF_8)
        val encrypted = secretStore.encryptBytes(plain)
        val tmp = File(sessionFile.parentFile, "${sessionFile.name}.tmp")
        tmp.writeBytes(encrypted)
        tmp.renameTo(sessionFile)
    }

    override fun clearSession() {
        if (sessionFile.exists()) sessionFile.delete()
    }

    companion object {
        private const val KEY_ALIAS = "pulso_chatgpt_siwc_aes"
        private const val KEY_HOST_ID = "ext_agent_host_id"

        internal fun encodeSessionJson(session: ChatGptOAuthSession): String {
            val scopesArr = JSONArray().apply { session.scopes.forEach { put(it) } }
            return JSONObject()
                .put("email", session.email)
                .put("subject", session.subject)
                .put("client_id", session.issuedClientId)
                .put("ext_agent_host_id", session.extAgentHostId)
                .put("id_token", session.idToken)
                .put("access_token", session.accessToken)
                .put("refresh_token", session.refreshToken)
                .put("expires_at", session.expiresAtMillis)
                .put("scopes", scopesArr)
                .toString()
        }

        internal fun decodeSessionJson(json: String): ChatGptOAuthSession {
            val obj = JSONObject(json)
            val scopesArr = obj.optJSONArray("scopes")
            val scopes = mutableSetOf<String>()
            if (scopesArr != null) {
                for (i in 0 until scopesArr.length()) {
                    val s = scopesArr.optString(i)
                    if (s.isNotBlank()) scopes += s
                }
            }
            return ChatGptOAuthSession(
                email = obj.optString("email").takeIf { it.isNotBlank() },
                subject = obj.optString("subject").takeIf { it.isNotBlank() },
                issuedClientId = obj.getString("client_id"),
                extAgentHostId = obj.getString("ext_agent_host_id"),
                idToken = obj.optString("id_token").takeIf { it.isNotBlank() },
                accessToken = obj.getString("access_token"),
                refreshToken = obj.optString("refresh_token").takeIf { it.isNotBlank() },
                expiresAtMillis = obj.optLong("expires_at", 0L),
                scopes = scopes
            )
        }
    }
}

sealed interface ChatGptAuthResult {
    data class Success(val session: ChatGptOAuthSession) : ChatGptAuthResult
    /** [message] es para el usuario; [detail], el motivo técnico, solo para el informe de errores. */
    data class Error(val message: String, val detail: String? = null) : ChatGptAuthResult
}

/** Lo que hay para llamar a OpenAI: un token que vale, o por qué no lo hay (2.7.1). */
sealed interface ChatGptTokenResult {
    data class Valid(val token: String) : ChatGptTokenResult

    /** [message] nombra a ChatGPT y dice qué hacer. */
    data class Unavailable(val message: String) : ChatGptTokenResult
}

/**
 * Implementación del flujo oficial Sign in with ChatGPT (Open Source Token Sharing)
 * mediante OAuth 2.0 Authorization Code + PKCE S256 y loopback en 127.0.0.1.
 */
class ChatGptOAuthManager(
    private val store: ChatGptSessionStore,
    private val httpClient: OkHttpClient = defaultOAuthHttpClient(),
    private val authorizeEndpoint: String = ChatGptOAuthConfig.AUTHORIZE_ENDPOINT,
    private val tokenEndpoint: String = ChatGptOAuthConfig.TOKEN_ENDPOINT,
    private val idTokenVerifier: JwksIdTokenVerifier? = JwksIdTokenVerifier(httpClient),
    /** Esperas entre intentos si se corta la red; tantas como reintentos. */
    private val networkRetryDelaysMillis: List<Long> = listOf(1_000L, 2_000L, 4_000L),
    /** Lo que espera el navegador antes de recibir la página de «aún estamos en ello». */
    private val pageWaitMillis: Long = 5_000L
) {
    private val _session = MutableStateFlow(store.loadSession())
    val session: StateFlow<ChatGptOAuthSession?> = _session.asStateFlow()
    private val refreshMutex = Mutex()

    fun buildAuthorizationUrl(
        redirectUri: String,
        state: String,
        nonce: String,
        codeChallenge: String,
        existingSession: ChatGptOAuthSession? = _session.value
    ): String {
        val hostId = store.getOrCreateHostId()
        val returningSession = existingSession?.takeIf { it.issuedClientId.isNotBlank() }
        val params = linkedMapOf(
            "client_id" to (returningSession?.issuedClientId ?: ChatGptOAuthConfig.DYNAMIC_CLIENT_ID),
            "ext_agent_host_id" to hostId,
            "response_type" to "code",
            "redirect_uri" to redirectUri,
            "scope" to ChatGptOAuthConfig.DEFAULT_SCOPES.joinToString(" "),
            "resource" to ChatGptOAuthConfig.RESOURCE_API_V1,
            "state" to state,
            "nonce" to nonce,
            "code_challenge_method" to "S256",
            "code_challenge" to codeChallenge
        )
        if (returningSession == null) {
            params["agent_name_hint"] = ChatGptOAuthConfig.AGENT_NAME_HINT
        } else {
            returningSession.idToken?.let { params["id_token_hint"] = it }
            returningSession.email?.let { params["login_hint"] = it }
        }
        val query = params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        return "$authorizeEndpoint?$query"
    }

    /**
     * Inicia un listener loopback en 127.0.0.1, invoca `onLaunchBrowser(authUrl)` y completa el intercambio PKCE.
     * [page] es el HTML que ve el usuario en el navegador al acabar: se manda cuando ya se sabe si ha ido bien.
     */
    suspend fun signInWithLoopback(
        timeoutMillis: Int = SIGN_IN_TIMEOUT_MS,
        page: (ChatGptSignInStep) -> String = { it.name },
        onLaunchBrowser: (String) -> Unit
    ): ChatGptAuthResult = withContext(Dispatchers.IO) {
        val verifier = PkceHelper.generateVerifier()
        val challenge = PkceHelper.generateChallengeS256(verifier)
        val state = PkceHelper.generateRandomToken(24)
        val nonce = PkceHelper.generateRandomToken(24)
        val existing = _session.value

        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { server ->
            // Espera a trozos cortos: así «cancelar» y el tope de tiempo se notan enseguida (2.7.1).
            server.soTimeout = ACCEPT_POLL_MS
            val redirectUri = "http://127.0.0.1:${server.localPort}${ChatGptOAuthConfig.CALLBACK_PATH}"
            val authUrl = buildAuthorizationUrl(redirectUri, state, nonce, challenge, existing)
            onLaunchBrowser(authUrl)

            val (browser, params) = awaitCallback(server, System.currentTimeMillis() + timeoutMillis)
                ?: return@withContext ChatGptAuthResult.Error("ChatGPT: no llegó la respuesta del navegador a tiempo. Vuelve a iniciar sesión.")
            browser.use {
                val signIn = async { finishSignIn(params, state, nonce, verifier, redirectUri, existing) }
                // Lo normal es menos de un segundo. Si la red va lenta, el navegador no se queda en blanco esperando.
                val quick = withTimeoutOrNull(pageWaitMillis) { signIn.await() }
                val step = when (quick) {
                    is ChatGptAuthResult.Success -> ChatGptSignInStep.DONE
                    is ChatGptAuthResult.Error -> ChatGptSignInStep.FAILED
                    null -> ChatGptSignInStep.STILL_WORKING
                }
                // Si cerró la pestaña no hay a quién contestar, pero la sesión vale igual.
                runCatching { respond(browser, "200 OK", page(step)) }
                quick ?: signIn.await()
            }
        }
    }

    /** Espera la vuelta de OpenAI y deja su conexión abierta para contestarla; null si se acaba el tiempo. */
    private suspend fun awaitCallback(server: ServerSocket, deadline: Long): Pair<Socket, Map<String, String>>? {
        while (System.currentTimeMillis() < deadline) {
            currentCoroutineContext().ensureActive()
            val client = try {
                server.accept()
            } catch (_: SocketTimeoutException) {
                continue
            }
            val requestLine = runCatching { readRequest(client) }.getOrNull()
            val path = requestLine.orEmpty().split(" ").getOrNull(1).orEmpty()
            if (path.startsWith(ChatGptOAuthConfig.CALLBACK_PATH)) {
                return client to parseQueryFromHttpRequestLine(requestLine.orEmpty())
            }
            // Lo demás (el icono de la página, una conexión que el navegador abre y no usa) no cuenta.
            client.use { if (requestLine != null) runCatching { respond(it, "404 Not Found", "") } }
        }
        return null
    }

    /**
     * La primera línea de la petición; null si no llega. Lee también las cabeceras: si se cierra con datos sin leer,
     * el navegador recibe un corte y no enseña la página.
     */
    private fun readRequest(client: Socket): String? {
        client.soTimeout = CLIENT_READ_TIMEOUT_MS
        val reader = BufferedReader(InputStreamReader(client.getInputStream()))
        val requestLine = reader.readLine() ?: return null
        runCatching { while (!reader.readLine().isNullOrEmpty()) Unit }
        return requestLine
    }

    private fun respond(client: Socket, status: String, html: String) {
        val body = html.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n"
        client.getOutputStream().apply {
            write(head.toByteArray(Charsets.UTF_8))
            write(body)
            flush()
        }
        client.shutdownOutput()
    }

    private suspend fun finishSignIn(
        params: Map<String, String>,
        state: String,
        nonce: String,
        verifier: String,
        redirectUri: String,
        existing: ChatGptOAuthSession?
    ): ChatGptAuthResult {
        if (params["state"] != state) return failed("state distinto del enviado")
        val oauthError = params["error"]
        if (!oauthError.isNullOrBlank()) {
            return if (oauthError == "access_denied") {
                ChatGptAuthResult.Error("ChatGPT: no se dio permiso en la página de OpenAI.")
            } else {
                failed("error de OpenAI: $oauthError")
            }
        }
        val code = params["code"] ?: return failed("la vuelta no trae código")

        val returnedClientId = params["client_id"]?.takeIf { it.isNotBlank() }
        if (existing != null && returnedClientId != null && returnedClientId != existing.issuedClientId) {
            return failed("client_id distinto del registrado")
        }
        val issuedClientId = returnedClientId
            ?: existing?.issuedClientId
            ?: return failed("falta el client_id emitido")

        return exchangeAuthorizationCode(
            code = code,
            issuedClientId = issuedClientId,
            codeVerifier = verifier,
            redirectUri = redirectUri,
            expectedNonce = nonce,
            expectedSubject = existing?.subject
        )
    }

    suspend fun exchangeAuthorizationCode(
        code: String,
        issuedClientId: String,
        codeVerifier: String,
        redirectUri: String,
        expectedNonce: String? = null,
        expectedSubject: String? = null
    ): ChatGptAuthResult = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("client_id", issuedClientId)
            .add("code", code)
            .add("code_verifier", codeVerifier)
            .add("redirect_uri", redirectUri)
            .add("resource", ChatGptOAuthConfig.RESOURCE_API_V1)
            .build()

        val req = Request.Builder()
            .url(tokenEndpoint)
            .post(form)
            .header("Accept", "application/json")
            .build()

        try {
            // Con la app aún detrás del navegador, Android puede cortarle la red (Android 15+): se reintenta.
            val (ok, httpCode, body) = retryOnNetworkError {
                httpClient.newCall(req).execute().use { res -> Triple(res.isSuccessful, res.code, res.body.string()) }
            }
            if (!ok) return@withContext failed("canje del código, HTTP $httpCode")
            val json = JSONObject(body)
            val accessToken = json.optString("access_token")
            if (accessToken.isBlank()) {
                return@withContext failed("respuesta sin access_token")
            }
            val idToken = json.optString("id_token").takeIf { it.isNotBlank() }
            val refreshToken = json.optString("refresh_token").takeIf { it.isNotBlank() }
            val expiresIn = json.optLong("expires_in", 3600L)
            val grantedScopes = json.optString("scope")
                .split(" ")
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .toSet()

            val validated = if (idToken != null && idTokenVerifier != null) {
                when (val check = retryOnNetworkError { idTokenVerifier.verify(idToken, issuedClientId, expectedNonce) }) {
                    is IdTokenValidationResult.Valid -> check.token
                    is IdTokenValidationResult.Invalid -> {
                        return@withContext failed("ID token rechazado: ${check.reason}")
                    }
                }
            } else {
                val claims = idToken?.let { decodeJwtClaimsUnverified(it) }
                claims?.let {
                    ValidatedIdToken(
                        subject = it.optString("sub"),
                        email = it.optString("email").takeIf { e -> e.isNotBlank() },
                        issuer = it.optString("iss")
                    )
                }
            }

            if (!expectedSubject.isNullOrBlank() && validated != null && validated.subject != expectedSubject) {
                return@withContext ChatGptAuthResult.Error("ChatGPT: has entrado con otra cuenta. Cierra sesión en Ajustes › IA y vuelve a iniciarla.")
            }

            val session = ChatGptOAuthSession(
                email = validated?.email,
                subject = validated?.subject?.takeIf { it.isNotBlank() },
                issuedClientId = issuedClientId,
                extAgentHostId = store.getOrCreateHostId(),
                idToken = idToken,
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAtMillis = System.currentTimeMillis() + expiresIn * 1000L,
                scopes = grantedScopes
            )
            store.saveSession(session)
            _session.value = session
            ChatGptAuthResult.Success(session)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            ChatGptAuthResult.Error(NETWORK_ERROR, "${e::class.java.simpleName}: ${e.message}")
        } catch (e: Exception) {
            failed("${e::class.java.simpleName}: ${e.message}")
        }
    }

    private fun failed(detail: String): ChatGptAuthResult.Error =
        ChatGptAuthResult.Error("ChatGPT: no se pudo completar el inicio de sesión. Inténtalo otra vez.", detail)

    private suspend fun <T> retryOnNetworkError(block: suspend () -> T): T {
        for (delayMillis in networkRetryDelaysMillis) {
            try {
                return block()
            } catch (e: IOException) {
                if (!ChatGptResponsesConnector.isTransientNetworkError(e)) throw e
                delay(delayMillis)
            }
        }
        return block()
    }

    suspend fun getValidAccessToken(): String? = (accessToken() as? ChatGptTokenResult.Valid)?.token

    /** El token para llamar a OpenAI, renovado si hace falta; sin red no se da la sesión por caducada (2.7.1). */
    suspend fun accessToken(): ChatGptTokenResult = refreshMutex.withLock {
        withContext(Dispatchers.IO) {
            val current = _session.value ?: return@withContext ChatGptTokenResult.Unavailable(NOT_SIGNED_IN)
            if (!current.isExpired()) return@withContext ChatGptTokenResult.Valid(current.accessToken)
            val refresh = current.refreshToken ?: return@withContext ChatGptTokenResult.Unavailable(SESSION_EXPIRED)

            val form = FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("client_id", current.issuedClientId)
                .add("refresh_token", refresh)
                .add("resource", ChatGptOAuthConfig.RESOURCE_API_V1)
                .build()

            val req = Request.Builder().url(tokenEndpoint).post(form).build()
            try {
                httpClient.newCall(req).execute().use { res ->
                    // 4xx: OpenAI ya no acepta esta sesión. Lo demás (5xx, 429) es un fallo pasajero suyo.
                    if (!res.isSuccessful) {
                        val expired = res.code in 400..499 && res.code != 408 && res.code != 429
                        return@use ChatGptTokenResult.Unavailable(if (expired) SESSION_EXPIRED else "$OPENAI_FAILED [HTTP ${res.code}]")
                    }
                    val json = JSONObject(res.body.string())
                    val newAccess = json.optString("access_token").takeIf { it.isNotBlank() }
                        ?: return@use ChatGptTokenResult.Unavailable(SESSION_EXPIRED)
                    val newRefresh = json.optString("refresh_token").takeIf { it.isNotBlank() } ?: current.refreshToken
                    val expiresIn = json.optLong("expires_in", 3600L)
                    val newScopes = json.optString("scope")
                        .split(" ")
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .toSet()
                        .ifEmpty { current.scopes }
                    val updated = current.copy(
                        accessToken = newAccess,
                        refreshToken = newRefresh,
                        expiresAtMillis = System.currentTimeMillis() + expiresIn * 1000L,
                        scopes = newScopes
                    )
                    store.saveSession(updated)
                    _session.value = updated
                    ChatGptTokenResult.Valid(newAccess)
                }
            } catch (_: IOException) {
                ChatGptTokenResult.Unavailable(NETWORK_ERROR)
            } catch (_: org.json.JSONException) {
                ChatGptTokenResult.Unavailable(OPENAI_FAILED)
            }
        }
    }

    fun signOut() {
        store.clearSession()
        _session.value = null
    }

    companion object {
        /** Menos que los 3 minutos que Android deja vivo a [ChatGptSignInService]. */
        const val SIGN_IN_TIMEOUT_MS = 170_000
        private const val ACCEPT_POLL_MS = 500
        private const val CLIENT_READ_TIMEOUT_MS = 1_000

        const val NOT_SIGNED_IN = "ChatGPT: no has iniciado sesión. Hazlo en Ajustes › IA."
        const val SESSION_EXPIRED = "ChatGPT: la sesión ha caducado. Ciérrala y vuelve a iniciarla en Ajustes › IA."
        const val NETWORK_ERROR = "ChatGPT: no se pudo conectar con OpenAI. Revisa la red y vuelve a intentarlo."
        private const val OPENAI_FAILED = "ChatGPT: OpenAI no responde bien ahora. Inténtalo en unos minutos."

        internal fun parseQueryFromHttpRequestLine(requestLine: String): Map<String, String> {
            val parts = requestLine.split(" ")
            if (parts.size < 2) return emptyMap()
            val pathAndQuery = parts[1]
            val idx = pathAndQuery.indexOf('?')
            if (idx < 0 || idx + 1 >= pathAndQuery.length) return emptyMap()
            return pathAndQuery.substring(idx + 1)
                .split("&")
                .mapNotNull { pair ->
                    val eq = pair.indexOf('=')
                    if (eq <= 0) null
                    else URLDecoder.decode(pair.substring(0, eq), "UTF-8") to
                        URLDecoder.decode(pair.substring(eq + 1), "UTF-8")
                }
                .toMap()
        }

        internal fun decodeJwtClaimsUnverified(jwt: String): JSONObject? = runCatching {
            val segments = jwt.split(".")
            if (segments.size < 2) return null
            val decoded = Base64.getUrlDecoder().decode(segments[1]).toString(Charsets.UTF_8)
            JSONObject(decoded)
        }.getOrNull()

        fun defaultOAuthHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }
}
