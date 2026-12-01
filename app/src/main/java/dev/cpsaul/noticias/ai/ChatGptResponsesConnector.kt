package dev.cpsaul.noticias.ai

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
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Conector de inferencia sobre OpenAI Responses API usando la sesión OAuth de
 * Sign in with ChatGPT (Open Source Token Sharing), con `store: false`, `stream: true`
 * y cancelación cooperativa inmediata (Botón Stop §7).
 */
class ChatGptResponsesConnector(
    private val oauthManager: ChatGptOAuthManager,
    private val httpClient: OkHttpClient = defaultInferenceClient(),
    private val responsesEndpoint: String = DEFAULT_RESPONSES_ENDPOINT,
    private val defaultModel: String = DEFAULT_MODEL,
    private val isEnabled: () -> Boolean = { true },
    private val hasConsent: () -> Boolean = { true },
    private val selectedModelProvider: () -> String = { defaultModel }
) : AIHubConnector {

    @Volatile
    private var activeModel: String = defaultModel

    override suspend fun checkHealth(): Boolean = isEnabled() && hasConsent() && isCloudGranted()

    override suspend fun isCloudGranted(): Boolean {
        if (!isEnabled() || !hasConsent()) return false
        val session = oauthManager.session.value ?: return false
        return session.hasPlanUsagePermission
    }

    override suspend fun executeTask(
        task: AITaskType,
        preference: AIExecutionPreference
    ): AIResult<String> {
        if (!isEnabled() || !hasConsent()) {
            return AIResult.Error(AIException.CloudPolicyBlocked)
        }
        if (preference == AIExecutionPreference.LOCAL_ONLY) {
            return DeterministicAiFallback.resolve(task, preference)
        }
        val token = oauthManager.getValidAccessToken()
        if (token.isNullOrBlank()) {
            return if (oauthManager.session.value != null) {
                AIResult.Error(AIException.RemoteError("La sesión de ChatGPT ha caducado o no tiene token válido. Reconéctala en Ajustes."))
            } else {
                DeterministicAiFallback.resolve(task, preference)
            }
        }

        val prompt = AiPromptBuilder.build(task, redactForCloud = true)
        val preferred = selectedModelProvider().ifBlank { activeModel }
        val candidates = if (defaultModel == DEFAULT_MODEL) {
            (listOf(preferred, activeModel) + FALLBACK_MODELS).distinct()
        } else {
            listOf(defaultModel)
        }

        var lastError: AIException.RemoteError? = null
        for (model in candidates) {
            val inputArray = JSONArray().put(
                JSONObject()
                    .put("role", "user")
                    .put("content", prompt.userPrompt)
            )
            val payload = JSONObject()
                .put("model", model)
                .put("store", false)
                .put("stream", true)
                .put("max_output_tokens", prompt.maxOutputTokens)
                .put("instructions", prompt.systemPrompt)
                .put("input", inputArray)

            val request = Request.Builder()
                .url(responsesEndpoint)
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            try {
                val output = withTimeoutOrNull(45_000L) {
                    executeCancellableRequest(request)
                } ?: return AIResult.Error(AIException.ExecutionTimeout(45_000L))
                if (output.isBlank()) {
                    lastError = AIException.RemoteError("ChatGPT devolvió una respuesta vacía.")
                    continue
                }
                activeModel = model
                return AIResult.Success(output.trim(), ExecutionTarget.CHATGPT_OAUTH)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: IOException) {
                val msg = e.message ?: "Error de conexión con ChatGPT"
                lastError = AIException.RemoteError(msg)
                val isModelUnsupported = msg.contains("not supported", ignoreCase = true) ||
                    msg.contains("model_not_found", ignoreCase = true)
                if (!isModelUnsupported) {
                    return AIResult.Error(lastError)
                }
            } catch (e: Exception) {
                return AIResult.Error(AIException.RemoteError(e.message ?: e::class.java.simpleName))
            }
        }
        return AIResult.Error(lastError ?: AIException.RemoteError("No hay ningún modelo compatible disponible en tu cuenta de ChatGPT."))
    }

    private suspend fun executeCancellableRequest(request: Request): String? = withContext(Dispatchers.IO) {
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
                                cont.resumeWithException(
                                    IOException("ChatGPT API HTTP ${res.code}${if (errMsg.isNotBlank()) ": $errMsg" else ""}")
                                )
                            }
                            return
                        }
                        val contentType = res.header("Content-Type").orEmpty()
                        val body = res.body
                        val parsed = if (contentType.contains("text/event-stream", ignoreCase = true)) {
                            parseSseResponsesStream(body.source().readUtf8())
                        } else {
                            parseJsonResponseText(body.string())
                        }
                        if (cont.isActive) cont.resume(parsed)
                    }
                }
            })
        }
    }

    companion object {
        const val DEFAULT_RESPONSES_ENDPOINT = "https://api.openai.com/v1/responses"
        const val DEFAULT_MODEL = "gpt-6-luna"
        private val FALLBACK_MODELS = listOf(
            "gpt-6-luna",
            "gpt-5.6-luna",
            "gpt-6.1-sol",
            "gpt-5.4-mini",
            "gpt-5-mini"
        )
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        internal fun parseSseResponsesStream(ssePayload: String): String {
            val deltaBuilder = StringBuilder()
            var completedFallback = ""
            for (line in ssePayload.lineSequence()) {
                val trimmed = line.trim()
                if (!trimmed.startsWith("data:")) continue
                val data = trimmed.removePrefix("data:").trim()
                if (data.isBlank() || data == "[DONE]") continue
                runCatching {
                    val obj = JSONObject(data)
                    when (obj.optString("type")) {
                        "response.output_text.delta" -> deltaBuilder.append(obj.optString("delta"))
                        "response.output_text.done" -> {
                            val text = obj.optString("text")
                            if (text.isNotBlank()) completedFallback = text
                        }
                        "response.completed" -> {
                            val resp = obj.optJSONObject("response")
                            if (resp != null) {
                                val text = extractTextFromResponseObject(resp)
                                if (text.isNotBlank()) completedFallback = text
                            }
                        }
                    }
                }
            }
            return deltaBuilder.toString().ifBlank { completedFallback }
        }

        internal fun parseJsonResponseText(jsonText: String): String = runCatching {
            extractTextFromResponseObject(JSONObject(jsonText))
        }.getOrDefault("")

        private fun extractTextFromResponseObject(obj: JSONObject): String {
            val direct = obj.optString("output_text")
            if (direct.isNotBlank()) return direct
            val output = obj.optJSONArray("output") ?: return ""
            val sb = StringBuilder()
            for (i in 0 until output.length()) {
                val item = output.optJSONObject(i) ?: continue
                val content = item.optJSONArray("content") ?: continue
                for (j in 0 until content.length()) {
                    val part = content.optJSONObject(j) ?: continue
                    val text = part.optString("text")
                    if (text.isNotBlank()) {
                        if (sb.isNotEmpty()) sb.append("\n")
                        sb.append(text)
                    }
                }
            }
            return sb.toString()
        }

        fun defaultInferenceClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
