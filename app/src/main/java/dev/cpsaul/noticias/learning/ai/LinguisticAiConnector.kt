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
import dev.cpsaul.noticias.ai.ChatGptTokenResult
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
    private val selectedModelProvider: () -> String = { "" },
    /** Los modelos de la cuenta (`/v1/models`); vacía si aún no se saben. */
    private val accountModels: suspend () -> List<String> = { emptyList() }
) : LinguisticAiConnector {

    @Volatile
    private var activeModel: String = ChatGptResponsesConnector.DEFAULT_MODEL

    override suspend fun run(
        request: LinguisticRequest,
        onEvent: (AiProgress) -> Unit
    ): LinguisticResult {
        val token = when (val access = oauthManager.accessToken()) {
            is ChatGptTokenResult.Valid -> access.token
            is ChatGptTokenResult.Unavailable -> throw LinguisticException.Typed("AUTH_REQUIRED", access.message)
        }

        val preferred = selectedModelProvider().ifBlank { activeModel }
        val available = runCatching { accountModels() }.getOrDefault(emptyList())
        val candidates = if (available.isNotEmpty()) {
            (listOfNotNull(preferred.takeIf { it in available }) + available).distinct().take(3)
        } else {
            (listOf(preferred, activeModel) + FALLBACK_MODELS).distinct()
        }
        var lastErr: LinguisticException = LinguisticException.OfflineOrUnavailable

        val systemWithSchema = "${request.system}\nResponde ÚNICAMENTE con un objeto JSON válido que cumpla este esquema:\n${request.jsonSchema}"
        for (model in candidates) {
            // 1.25.0: razonamiento bajo en las consultas cortas; si el modelo no lo admite, se repite sin él.
            var withReasoning = true
            while (true) {
                val payload = JSONObject()
                    .put("model", model)
                    .put("store", false)
                    .put("stream", true)
                    .put("instructions", systemWithSchema)
                    .put(
                        "input",
                        org.json.JSONArray().put(
                            JSONObject()
                                .put("role", "user")
                                .put("content", request.untrustedBlock)
                        )
                    )
                val reasoning = if (withReasoning) ChatGptResponsesConnector.reasoningFor(model, request.maxOutputTokens) else null
                if (reasoning != null) payload.put("reasoning", reasoning)

                val httpReq = Request.Builder()
                    .url(responsesEndpoint)
                    .header("Authorization", "Bearer $token")
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                try {
                    val raw = withTimeoutOrNull(request.maxWaitMillis) {
                        ChatGptResponsesConnector.retryOnTransientNetworkError { executeHttp(httpReq) }
                    } ?: throw LinguisticException.Timeout(request.maxWaitMillis)

                    if (raw.isBlank()) {
                        lastErr = LinguisticException.InvalidOutput("Respuesta vacía de ChatGPT")
                        break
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
                } catch (e: dev.cpsaul.noticias.ai.EmptyResponseException) {
                    lastErr = LinguisticException.InvalidOutput("${e.message} (modelo $model)")
                    break
                } catch (e: IOException) {
                    val msg = e.message.orEmpty()
                    if (reasoning != null && ChatGptResponsesConnector.isReasoningRejected(msg)) {
                        ChatGptResponsesConnector.rememberReasoningRejected(model)
                        withReasoning = false
                        continue
                    }
                    lastErr = LinguisticException.Typed("CHATGPT_HTTP", msg)
                    if (!ChatGptResponsesConnector.isModelError(msg)) throw lastErr
                    break
                }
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
                            if (cont.isActive) {
                                cont.resumeWithException(
                                    IOException(ChatGptResponsesConnector.describeHttpError(res.code, errBody))
                                )
                            }
                            return
                        }
                        val outcome = runCatching {
                            ChatGptResponsesConnector.readResponseText(res.header("Content-Type").orEmpty(), res.body.string())
                        }
                        if (!cont.isActive) return
                        outcome.fold(onSuccess = { cont.resume(it) }, onFailure = { cont.resumeWithException(it) })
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
 * Enrutador lingüístico sin conmutación automática entre fuentes (regla D.1 / D.6, confirmada por el
 * propietario el 2026-12-02): usa solo la fuente elegida. ChatGPT solo se usa si está activado y con el
 * envío aceptado. Los errores se traducen a un texto que dice qué fuente falló y por qué.
 */
class CompositeLinguisticConnector(
    private val aiHubConnector: LinguisticAiConnector,
    private val chatGptConnector: LinguisticAiConnector,
    private val activeSourceProvider: () -> AiSourceMode,
    private val chatGptReady: suspend () -> Boolean = { true },
    private val aiHubUnavailableReason: () -> String? = { null },
    /** ¿Hay red? (1.34.0) Sin ella ChatGPT ni se llama; AiHub puede responder con el modelo del móvil. */
    private val isOnline: () -> Boolean = { true }
) : LinguisticAiConnector {
    override suspend fun run(request: LinguisticRequest, onEvent: (AiProgress) -> Unit): LinguisticResult =
        when (activeSourceProvider()) {
            AiSourceMode.AIHUB -> runSource(SOURCE_AIHUB, request, onEvent)
            AiSourceMode.CHATGPT_OAUTH -> {
                if (!isOnline()) {
                    throw LinguisticException.Typed(
                        "OFFLINE",
                        "$SOURCE_CHATGPT: ${dev.cpsaul.noticias.ai.CompositeAiConnector.NO_CONNECTION}"
                    )
                }
                if (request.noCloud || !runCatching { chatGptReady() }.getOrDefault(false)) {
                    throw LinguisticException.Typed(
                        "CHATGPT_OFF",
                        "$SOURCE_CHATGPT: falta iniciar sesión o aceptar el envío a OpenAI en Ajustes › IA."
                    )
                }
                runSource(SOURCE_CHATGPT, request, onEvent)
            }
            AiSourceMode.DISABLED -> throw LinguisticException.Disabled
        }

    private suspend fun runSource(
        source: String,
        request: LinguisticRequest,
        onEvent: (AiProgress) -> Unit
    ): LinguisticResult = try {
        if (source == SOURCE_AIHUB) aiHubConnector.run(request, onEvent) else chatGptConnector.run(request, onEvent)
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: LinguisticException.InvalidOutput) {
        // Una salida no válida se propaga tal cual: LinguisticService decide si reintenta (regla D.6).
        throw e
    } catch (e: Exception) {
        throw LinguisticException.Typed("AI_UNAVAILABLE", describe(source, e))
    }

    private fun describe(source: String, error: Throwable?): String {
        if (source == SOURCE_AIHUB) {
            aiHubUnavailableReason()?.let { return if (it.startsWith(SOURCE_AIHUB)) it else "$SOURCE_AIHUB: $it" }
        }
        val detail = when (error) {
            is LinguisticException.Typed -> error.reason?.takeIf { it.isNotBlank() } ?: error.code
            is LinguisticException.Timeout -> "tardó demasiado en responder (${error.timeoutMs / 1000} s). Inténtalo de nuevo."
            is LinguisticException.OfflineOrUnavailable -> "no está disponible ahora."
            null -> "no está disponible ahora."
            else -> error.message?.takeIf { it.isNotBlank() } ?: "no está disponible ahora."
        }
        return if (detail.startsWith(source)) detail.take(240) else "$source: ${detail.take(240)}"
    }

    companion object {
        const val SOURCE_AIHUB = "AiHub"
        const val SOURCE_CHATGPT = "ChatGPT"
    }
}
