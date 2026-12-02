package dev.cpsaul.noticias.learning.ai

import dev.cpsaul.conectoria.AiOption
import dev.cpsaul.conectoria.ChatMessage
import dev.cpsaul.conectoria.ChatRequest
import dev.cpsaul.conectoria.NucleoIaClient
import dev.cpsaul.conectoria.NucleoIaException
import dev.cpsaul.conectoria.Origin
import dev.cpsaul.conectoria.Privacy
import dev.cpsaul.conectoria.ResponseFormat
import dev.cpsaul.noticias.ai.ChatGptOAuthManager
import dev.cpsaul.noticias.ai.ChatGptResponsesConnector
import dev.cpsaul.noticias.data.local.AiSourceMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class LinguisticRequest(
    val task: String,
    val system: String,
    val untrustedBlock: String,
    val jsonSchema: String,
    val maxOutputTokens: Int,
    val maxWaitMillis: Long,
    val noCloud: Boolean = false,
    val requestKey: String
)

data class LinguisticResult(
    val json: String,
    val modelId: String?,
    val origin: Origin,
    val usage: Any?
)

sealed interface AiProgress {
    data object Queued : AiProgress
    data object LoadingModel : AiProgress
    data class Partial(val text: String) : AiProgress
}

sealed class LinguisticException(message: String) : Exception(message) {
    data class Typed(val code: String, val reason: String? = null) : LinguisticException("$code: ${reason.orEmpty()}")
    data class InvalidOutput(val detail: String) : LinguisticException(detail)
    data object Disabled : LinguisticException("AI disabled")
    data object OfflineOrUnavailable : LinguisticException("AI unavailable")
    data class Timeout(val timeoutMs: Long) : LinguisticException("Timeout after ${timeoutMs}ms")
}

interface LinguisticAiConnector {
    suspend fun run(request: LinguisticRequest, onEvent: (AiProgress) -> Unit = {}): LinguisticResult
}

/**
 * Adaptador de AiHub sobre `client.complete()` con `ResponseFormat.Json`,
 * propagación de `NucleoIaException` y cancelación cooperativa (F.4 / D.6).
 */
class AiHubLinguisticConnector(
    private val client: NucleoIaClient
) : LinguisticAiConnector {

    override suspend fun run(
        request: LinguisticRequest,
        onEvent: (AiProgress) -> Unit
    ): LinguisticResult {
        val systemWithSchema = "${request.system}\nJSON Schema:\n${request.jsonSchema}"
        val chatReq = ChatRequest(
            messages = listOf(
                ChatMessage.system(systemWithSchema),
                ChatMessage.user(request.untrustedBlock)
            ),
            privacy = if (request.noCloud) Privacy.LOCAL_ONLY else Privacy.ALLOW_CLOUD,
            option = if (request.maxOutputTokens > 800) AiOption.COMPLEX else AiOption.LOCAL,
            maxOutputTokens = request.maxOutputTokens,
            waitInQueue = true,
            responseFormat = ResponseFormat.Json,
            task = request.task
        )

        onEvent(AiProgress.Queued)
        return try {
            val result = withTimeoutOrNull(request.maxWaitMillis) {
                client.complete(chatReq)
            } ?: throw LinguisticException.Timeout(request.maxWaitMillis)

            val raw = result.text.trim()
            if (raw.isBlank()) throw LinguisticException.InvalidOutput("Respuesta vacía de AiHub")
            onEvent(AiProgress.Partial(raw))

            LinguisticResult(
                json = raw,
                modelId = result.modelId,
                origin = result.origin,
                usage = result.usage
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: NucleoIaException) {
            val msg = e.message.orEmpty()
            if (msg.contains("INVALID_OUTPUT", ignoreCase = true)) {
                throw LinguisticException.InvalidOutput(msg)
            }
            throw LinguisticException.Typed("AIHUB_ERROR", msg)
        } catch (le: LinguisticException) {
            throw le
        } catch (_: Exception) {
            throw LinguisticException.OfflineOrUnavailable
        }
    }
}

/**
 * Adaptador de ChatGPT OAuth (OpenAI Responses API) para consultas lingüísticas estructuradas.
 */
class ChatGptLinguisticConnector(
    private val oauthManager: ChatGptOAuthManager,
    private val httpClient: OkHttpClient = ChatGptResponsesConnector.defaultInferenceClient(),
    private val responsesEndpoint: String = ChatGptResponsesConnector.DEFAULT_RESPONSES_ENDPOINT,
    /** El modelo elegido en Ajustes › IA (el mismo que usan resumen y traducción). */
    private val selectedModelProvider: () -> String = { "" }
) : LinguisticAiConnector {

    @Volatile
    private var activeModel: String = ChatGptResponsesConnector.DEFAULT_MODEL

    override suspend fun run(
        request: LinguisticRequest,
        onEvent: (AiProgress) -> Unit
    ): LinguisticResult {
        val token = oauthManager.getValidAccessToken()
        if (token.isNullOrBlank()) {
            throw LinguisticException.Typed("AUTH_REQUIRED", "Sesión ChatGPT no iniciada o caducada")
        }

        val preferred = selectedModelProvider().ifBlank { activeModel }
        val candidates = (listOf(preferred, activeModel) + FALLBACK_MODELS).distinct()
        var lastErr: LinguisticException = LinguisticException.OfflineOrUnavailable

        for (model in candidates) {
            val systemWithSchema = "${request.system}\nResponde ÚNICAMENTE con un objeto JSON válido que cumpla este esquema:\n${request.jsonSchema}"
            val inputArray = org.json.JSONArray().put(
                JSONObject()
                    .put("role", "user")
                    .put("content", request.untrustedBlock)
            )
            val payload = JSONObject()
                .put("model", model)
                .put("store", false)
                .put("stream", true)
                .put("max_output_tokens", request.maxOutputTokens)
                .put("instructions", systemWithSchema)
                .put("input", inputArray)

            val httpReq = Request.Builder()
                .url(responsesEndpoint)
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            try {
                val raw = withTimeoutOrNull(request.maxWaitMillis) {
                    executeHttp(httpReq)
                } ?: throw LinguisticException.Timeout(request.maxWaitMillis)

                if (raw.isBlank()) {
                    lastErr = LinguisticException.InvalidOutput("Respuesta vacía de ChatGPT")
                    continue
                }
                activeModel = model
                onEvent(AiProgress.Partial(raw))
                return LinguisticResult(
                    json = raw.trim(),
                    modelId = model,
                    origin = Origin.CLOUD,
                    usage = null
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: IOException) {
                val msg = e.message.orEmpty()
                lastErr = LinguisticException.Typed("CHATGPT_HTTP", msg)
                val isModelUnsupported = msg.contains("not supported", ignoreCase = true) ||
                    msg.contains("model_not_found", ignoreCase = true)
                if (!isModelUnsupported) throw lastErr
            }
        }
        throw lastErr
    }

    private suspend fun executeHttp(request: Request): String = withContext(Dispatchers.IO) {
        val call = httpClient.newCall(request)
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { res ->
                        if (!res.isSuccessful) {
                            val errBody = runCatching { res.body.string() }.getOrDefault("")
                            val errMsg = runCatching {
                                val json = JSONObject(errBody)
                                json.optJSONObject("error")?.optString("message")
                                    ?.takeIf { it.isNotBlank() }
                                    ?: json.optString("detail")
                            }.getOrNull().orEmpty()
                            if (cont.isActive) {
                                cont.resumeWithException(IOException("HTTP ${res.code}: $errMsg"))
                            }
                            return
                        }
                        val ct = res.header("Content-Type").orEmpty()
                        val body = res.body
                        val parsed = if (ct.contains("text/event-stream", ignoreCase = true)) {
                            ChatGptResponsesConnector.parseSseResponsesStream(body.source().readUtf8())
                        } else {
                            ChatGptResponsesConnector.parseJsonResponseText(body.string())
                        }
                        if (cont.isActive) cont.resume(parsed)
                    }
                }
            })
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val FALLBACK_MODELS = listOf(
            "gpt-6-luna",
            "gpt-5.6-luna",
            "gpt-6.1-sol",
            "gpt-5.4-mini",
            "gpt-5-mini"
        )
    }
}

/**
 * Enrutador lingüístico con respaldo entre fuentes, con las mismas reglas que `CompositeAiConnector`:
 * si la fuente elegida falla y la otra está lista, se usa la otra. ChatGPT solo se usa (como fuente
 * elegida o de respaldo) si está conectado, activado y con el consentimiento de envío aceptado.
 * Los errores se traducen a un texto para el usuario que dice qué fuente falló y por qué.
 */
class CompositeLinguisticConnector(
    private val aiHubConnector: LinguisticAiConnector,
    private val chatGptConnector: LinguisticAiConnector,
    private val activeSourceProvider: () -> AiSourceMode,
    private val aiHubReady: suspend () -> Boolean = { true },
    private val chatGptReady: suspend () -> Boolean = { true },
    private val aiHubUnavailableReason: () -> String? = { null }
) : LinguisticAiConnector {
    override suspend fun run(request: LinguisticRequest, onEvent: (AiProgress) -> Unit): LinguisticResult =
        when (activeSourceProvider()) {
            AiSourceMode.AIHUB -> runWithBackup(request, onEvent, preferChatGpt = false)
            AiSourceMode.CHATGPT_OAUTH -> runWithBackup(request, onEvent, preferChatGpt = true)
            AiSourceMode.DISABLED -> throw LinguisticException.Disabled
        }

    private suspend fun runWithBackup(
        request: LinguisticRequest,
        onEvent: (AiProgress) -> Unit,
        preferChatGpt: Boolean
    ): LinguisticResult {
        val chatGptOk = !request.noCloud && runCatching { chatGptReady() }.getOrDefault(false)
        val order = if (preferChatGpt) listOf(SOURCE_CHATGPT, SOURCE_AIHUB) else listOf(SOURCE_AIHUB, SOURCE_CHATGPT)
        var firstError: Throwable? = null
        var firstSource: String? = null
        for ((index, source) in order.withIndex()) {
            val isPrimary = index == 0
            if (source == SOURCE_CHATGPT && !chatGptOk) {
                if (isPrimary) {
                    firstSource = source
                    firstError = LinguisticException.Typed(
                        "CHATGPT_OFF",
                        "está desactivado o falta aceptar el envío a OpenAI en Ajustes › IA."
                    )
                }
                continue
            }
            // AiHub solo entra de respaldo si está lista; como fuente elegida se intenta siempre.
            if (source == SOURCE_AIHUB && !isPrimary && !runCatching { aiHubReady() }.getOrDefault(false)) continue
            try {
                return if (source == SOURCE_AIHUB) aiHubConnector.run(request, onEvent) else chatGptConnector.run(request, onEvent)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (firstError == null) {
                    firstError = e
                    firstSource = source
                }
            }
        }
        // Una salida no válida se propaga tal cual: LinguisticService decide si reintenta (regla D.6).
        (firstError as? LinguisticException.InvalidOutput)?.let { throw it }
        throw LinguisticException.Typed(
            "AI_UNAVAILABLE",
            describe(firstSource ?: order.first(), firstError)
        )
    }

    private fun describe(source: String, error: Throwable?): String {
        if (source == SOURCE_AIHUB) {
            aiHubUnavailableReason()?.let { return if (it.startsWith(SOURCE_AIHUB)) it else "$SOURCE_AIHUB: $it" }
        }
        val detail = when (error) {
            is LinguisticException.Typed -> error.reason?.takeIf { it.isNotBlank() } ?: error.code
            is LinguisticException.Timeout -> "tardó demasiado en responder (${error.timeoutMs / 1000} s). Inténtalo de nuevo."
            is LinguisticException.InvalidOutput -> "la respuesta no tenía el formato esperado. Inténtalo de nuevo."
            is LinguisticException.OfflineOrUnavailable -> "no está disponible ahora."
            null -> "no está disponible ahora."
            else -> error.message?.takeIf { it.isNotBlank() } ?: "no está disponible ahora."
        }
        return "$source: ${detail.take(240)}"
    }

    companion object {
        const val SOURCE_AIHUB = "AiHub"
        const val SOURCE_CHATGPT = "ChatGPT"
    }
}
