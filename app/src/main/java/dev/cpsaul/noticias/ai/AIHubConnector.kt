package dev.cpsaul.noticias.ai

import android.content.Context
import dev.cpsaul.conectoria.AiOption
import dev.cpsaul.conectoria.AppRules
import dev.cpsaul.conectoria.ChatMessage
import dev.cpsaul.conectoria.ChatRequest
import dev.cpsaul.conectoria.ConectorIa
import dev.cpsaul.conectoria.NucleoAvailability
import dev.cpsaul.conectoria.NucleoIaClient
import dev.cpsaul.conectoria.NucleoIaException
import dev.cpsaul.conectoria.NucleoTarget
import dev.cpsaul.conectoria.Origin
import dev.cpsaul.conectoria.Privacy
import dev.cpsaul.conectoria.ResponseFormat
import dev.cpsaul.conectoria.TaskRule
import dev.cpsaul.noticias.BuildConfig

/**
 * Contrato de servicio IPC para el AI Hub según la sección 5 del Manifiesto Técnico.
 */
sealed class AITaskType {
    data class Summarize(
        val articleId: String,
        val content: String,
        val preference: AIExecutionPreference = AIExecutionPreference.PREFER_LOCAL
    ) : AITaskType()

    data class RewriteHeadline(
        val originalHeadline: String,
        val context: String
    ) : AITaskType()

    data class QuickAction(
        val action: ActionKind,
        val textSegment: String
    ) : AITaskType()

    data class FetchCoverageMatrix(
        val clusterId: String,
        val headlinesBySource: Map<String, String> = emptyMap()
    ) : AITaskType()
}

enum class ActionKind {
    EXPLAIN_CONCEPT,
    EXTRACTION_FACTS,
    TRANSLATE,
    SOURCE_AUDIT,
    BACKGROUND_CONTEXT
}

enum class AIExecutionPreference {
    LOCAL_ONLY,
    PREFER_LOCAL,
    CLOUD_ONLY
}

enum class ExecutionTarget {
    LOCAL_ONNX_GEMMA,
    CLOUD_GATEWAY,
    CHATGPT_OAUTH,
    DETERMINISTIC_FALLBACK
}

sealed class AIException(message: String) : Exception(message) {
    object CloudPolicyBlocked : AIException("Cloud execution blocked by user or AiHub policy") {
        private fun readResolve(): Any = CloudPolicyBlocked
    }

    object OfflineAndCloudRequired : AIException("Task requires cloud connectivity") {
        private fun readResolve(): Any = OfflineAndCloudRequired
    }

    object LocalModelOutOfMemory : AIException("Local model ran out of memory") {
        private fun readResolve(): Any = LocalModelOutOfMemory
    }

    data class ExecutionTimeout(val timeoutMs: Long) : AIException("AI execution timed out after ${timeoutMs}ms")

    data class RemoteError(val detail: String) : AIException(detail)
}

sealed class AIResult<out T> {
    data class Success<T>(val data: T, val executedOn: ExecutionTarget) : AIResult<T>()
    data class Error(val exception: AIException) : AIResult<Nothing>()
}

interface AIHubConnector {
    suspend fun executeTask(
        task: AITaskType,
        preference: AIExecutionPreference = AIExecutionPreference.PREFER_LOCAL
    ): AIResult<String>

    suspend fun isCloudGranted(): Boolean = false

    suspend fun checkHealth(): Boolean = false
}

/**
 * Reglas oficiales del Lector de Noticias para AiHub (`docs/IA-TAREAS.md`).
 */
object NewsAiRules {
    const val TASK_SUMMARIZE = "resumen_ejecutivo"
    const val TASK_REWRITE_HEADLINE = "reescribir_titular"
    const val TASK_QUICK_EXPLAIN = "accion_rapida_explicar"
    const val TASK_QUICK_FACTS = "accion_rapida_datos"
    const val TASK_QUICK_TRANSLATE = "accion_rapida_traducir"
    const val TASK_QUICK_SOURCE_AUDIT = "accion_rapida_fuentes"
    const val TASK_QUICK_CONTEXT = "accion_rapida_contexto"
    const val TASK_COVERAGE_MATRIX = "matriz_cobertura"

    fun appRules(): AppRules = AppRules(
        listOf(
            TaskRule(TASK_SUMMARIZE, AiOption.LOCAL, Privacy.ALLOW_CLOUD, maxWaitMillis = 45_000L),
            TaskRule(TASK_REWRITE_HEADLINE, AiOption.LOCAL, Privacy.LOCAL_ONLY, maxWaitMillis = 20_000L),
            TaskRule(TASK_QUICK_EXPLAIN, AiOption.LOCAL, Privacy.LOCAL_ONLY, maxWaitMillis = 25_000L),
            TaskRule(TASK_QUICK_FACTS, AiOption.LOCAL, Privacy.LOCAL_ONLY, maxWaitMillis = 25_000L),
            TaskRule(TASK_QUICK_TRANSLATE, AiOption.LOCAL, Privacy.LOCAL_ONLY, maxWaitMillis = 25_000L),
            TaskRule(TASK_QUICK_SOURCE_AUDIT, AiOption.LOCAL, Privacy.LOCAL_ONLY, maxWaitMillis = 30_000L),
            TaskRule(TASK_QUICK_CONTEXT, AiOption.LOCAL, Privacy.LOCAL_ONLY, maxWaitMillis = 30_000L),
            TaskRule(TASK_COVERAGE_MATRIX, AiOption.COMPLEX, Privacy.ALLOW_CLOUD, maxWaitMillis = 60_000L)
        )
    )
}

/**
 * Implementación del conector IPC respaldada por `dev.cpsaul.conectoria:client`
 * con degradación determinista (*Zero-Crash Guarantee*) y alineada al estándar AiHub.
 */
class DefaultAiHubConnector(
    private val client: NucleoIaClient,
    private val userAllowsCloud: () -> Boolean = { true }
) : AIHubConnector {

    init {
        client.setRules(NewsAiRules.appRules())
    }

    override suspend fun checkHealth(): Boolean =
        client.availability.value == NucleoAvailability.Ready

    val availabilityFlow: kotlinx.coroutines.flow.Flow<Boolean>
        get() = kotlinx.coroutines.flow.flow {
            client.availability.collect { emit(it == NucleoAvailability.Ready) }
        }

    override suspend fun isCloudGranted(): Boolean = try {
        userAllowsCloud() && client.info().grants?.cloud == true
    } catch (_: Exception) {
        false
    }

    override suspend fun executeTask(
        task: AITaskType,
        preference: AIExecutionPreference
    ): AIResult<String> {
        val effectivePref = if (task is AITaskType.FetchCoverageMatrix) {
            AIExecutionPreference.CLOUD_ONLY
        } else {
            preference
        }

        if (client.availability.value is NucleoAvailability.NotInstalled) {
            return DeterministicAiFallback.resolve(task, effectivePref, cloudPolicyBlocked = !userAllowsCloud())
        }

        // §5 Protocolo de Manejo de Excepciones: Control de Bloqueo de Nube
        if (effectivePref == AIExecutionPreference.CLOUD_ONLY && !isCloudGranted()) {
            return AIResult.Error(AIException.CloudPolicyBlocked)
        }

        val request = buildRequest(task, effectivePref)
        return try {
            val result = kotlinx.coroutines.withTimeoutOrNull(45_000L) {
                client.complete(request)
            } ?: return AIResult.Error(AIException.ExecutionTimeout(45_000L))
            val target = when (result.origin) {
                Origin.CLOUD -> ExecutionTarget.CLOUD_GATEWAY
                else -> ExecutionTarget.LOCAL_ONNX_GEMMA
            }
            AIResult.Success(result.text.trim(), target)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: NucleoIaException) {
            DeterministicAiFallback.resolve(task, effectivePref, cloudPolicyBlocked = !userAllowsCloud())
        } catch (_: Exception) {
            DeterministicAiFallback.resolve(task, effectivePref, cloudPolicyBlocked = !userAllowsCloud())
        }
    }

    private fun buildRequest(task: AITaskType, preference: AIExecutionPreference): ChatRequest {
        val allowCloud = preference == AIExecutionPreference.CLOUD_ONLY
        val prompt = AiPromptBuilder.build(task, redactForCloud = allowCloud)
        val privacy = if (allowCloud) Privacy.ALLOW_CLOUD else Privacy.LOCAL_ONLY
        val option = when (task) {
            is AITaskType.FetchCoverageMatrix -> AiOption.COMPLEX
            is AITaskType.Summarize -> if (task.content.length > 6_000 && preference != AIExecutionPreference.LOCAL_ONLY) AiOption.COMPLEX else AiOption.LOCAL
            else -> AiOption.LOCAL
        }
        return ChatRequest(
            messages = listOf(
                ChatMessage.system(prompt.systemPrompt),
                ChatMessage.user(prompt.userPrompt)
            ),
            privacy = privacy,
            option = option,
            maxOutputTokens = prompt.maxOutputTokens,
            waitInQueue = true,
            responseFormat = if (prompt.expectJson) ResponseFormat.Json else ResponseFormat.Text,
            task = prompt.taskId
        )
    }

    companion object {
        fun create(context: Context): DefaultAiHubConnector {
            val appCtx = context.applicationContext
            val target = resolveInstalledTarget(appCtx)
            val client = ConectorIa.client(appCtx, target)
            return DefaultAiHubConnector(client)
        }

        private fun resolveInstalledTarget(context: Context): NucleoTarget {
            val preferred = when {
                BuildConfig.DEBUG -> listOf(NucleoTarget.DEBUG, NucleoTarget.ALPHA, NucleoTarget.RELEASE)
                BuildConfig.STAGE == "alpha" -> listOf(NucleoTarget.ALPHA, NucleoTarget.RELEASE, NucleoTarget.DEBUG)
                else -> listOf(NucleoTarget.RELEASE, NucleoTarget.ALPHA, NucleoTarget.DEBUG)
            }
            val pm = context.packageManager
            for (candidate in preferred) {
                val pkg = when (candidate) {
                    NucleoTarget.RELEASE -> "dev.cpsaul.aihub"
                    NucleoTarget.ALPHA -> "dev.cpsaul.aihub.alpha"
                    NucleoTarget.DEBUG -> "dev.cpsaul.aihub.debug"
                }
                val installed = runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
                if (installed) return candidate
            }
            return preferred.first()
        }
    }
}

@Deprecated("Usa DefaultAiHubConnector", ReplaceWith("DefaultAiHubConnector"))
typealias NucleoAIHubConnector = DefaultAiHubConnector
