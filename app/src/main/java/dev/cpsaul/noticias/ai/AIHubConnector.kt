package dev.cpsaul.noticias.ai

import android.content.Context
import dev.cpsaul.conectoria.AiOption
import dev.cpsaul.conectoria.AppRules
import dev.cpsaul.conectoria.ChatMessage
import dev.cpsaul.conectoria.ChatRequest
import dev.cpsaul.conectoria.ConsentReason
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
    /** Idioma de la respuesta (código ISO 639-1, p. ej. «es» o «de»): el del sistema del móvil. */
    abstract val outputLanguageCode: String

    data class Summarize(
        val articleId: String,
        val content: String,
        val preference: AIExecutionPreference = AIExecutionPreference.PREFER_LOCAL,
        override val outputLanguageCode: String = DEFAULT_OUTPUT_LANGUAGE,
        /** Titular del artículo: el cuerpo de los feeds casi nunca lo trae. */
        val title: String = "",
        /** Medio, fecha, tipo de pieza y si el texto está completo (1.8.1). */
        val meta: ArticleMeta? = null
    ) : AITaskType()

    data class QuickAction(
        val action: ActionKind,
        val textSegment: String,
        override val outputLanguageCode: String = DEFAULT_OUTPUT_LANGUAGE,
        /** Titular del artículo (no se usa al traducir, que va por bloques del cuerpo). */
        val title: String = "",
        /** Medio, fecha, tipo de pieza y si el texto está completo (1.8.1). */
        val meta: ArticleMeta? = null
    ) : AITaskType()

    /**
     * Primer paso de «Contrastar» y «Contexto» (2.10.0): la IA lee el artículo y dice qué hay que buscar. Es la
     * misma tarea de AiHub que el paso siguiente, para no pedir permisos nuevos.
     */
    data class PlanSearch(
        val articleId: String,
        val title: String,
        val content: String,
        val forContrast: Boolean,
        override val outputLanguageCode: String = DEFAULT_OUTPUT_LANGUAGE
    ) : AITaskType()

    /**
     * «Contrastar» (2.10.0): el artículo abierto ([SourceText.OPEN]) y los textos de otros medios y de
     * verificadores que ha reunido la app, sin filtrar. La IA decide cuáles dan otro punto de vista y lo cuenta.
     */
    data class ContrastSources(
        val clusterId: String,
        val sources: List<SourceText> = emptyList(),
        override val outputLanguageCode: String = DEFAULT_OUTPUT_LANGUAGE
    ) : AITaskType()

    /**
     * «Preguntar» (1.12.0): pregunta abierta del lector sobre el artículo. Se responde solo con el texto;
     * [previous] son las últimas respuestas ya comprobadas, para entender preguntas de seguimiento.
     */
    data class AskArticle(
        val articleId: String,
        val question: String,
        val content: String,
        override val outputLanguageCode: String = DEFAULT_OUTPUT_LANGUAGE,
        val title: String = "",
        val meta: ArticleMeta? = null,
        val previous: List<AskContext> = emptyList()
    ) : AITaskType()

    /**
     * «Buscar también fuera» (2.3.0): la misma pregunta, respondida solo con [pages], que la app ya ha
     * descargado. Es la misma tarea de AiHub que [AskArticle], para no pedir permisos nuevos.
     */
    data class AskWeb(
        val articleId: String,
        val question: String,
        val articleTitle: String,
        val pages: List<WebPage>,
        val charsPerPage: Int,
        override val outputLanguageCode: String = DEFAULT_OUTPUT_LANGUAGE,
        val previous: List<AskContext> = emptyList()
    ) : AITaskType()

    /**
     * «Contexto» (2.10.0): el artículo abierto ([SourceText.OPEN]) y las noticias que ha encontrado la app en
     * internet y entre las guardadas, sin filtrar. La IA elige las que ayudan a entenderlo. [compact] recorta los
     * textos para que quepan en el modelo del móvil.
     */
    data class RelatedNews(
        val articleId: String,
        val sources: List<SourceText>,
        val compact: Boolean = false,
        override val outputLanguageCode: String = DEFAULT_OUTPUT_LANGUAGE
    ) : AITaskType()

    /** Resumen combinado de una historia contada por varios medios (solo titulares y entradillas). */
    data class SummarizeStory(
        val storyId: String,
        val sources: List<StorySourceItem>,
        override val outputLanguageCode: String = DEFAULT_OUTPUT_LANGUAGE
    ) : AITaskType()

    /** Los dos pasos de «Contrastar», que en AiHub van siempre por la nube. */
    val isContrast: Boolean get() = this is ContrastSources || (this is PlanSearch && forContrast)

    companion object {
        const val DEFAULT_OUTPUT_LANGUAGE = "es"
    }
}

data class StorySourceItem(
    val sourceName: String,
    val title: String,
    val lead: String
)

enum class ActionKind {
    TRANSLATE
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
    DETERMINISTIC_FALLBACK,
    /** Traducción con DeepL (1.13.0): no es IA generativa, pero el lector dice de dónde salió. */
    DEEPL,
    /** Traducción en el móvil con ML Kit de Google (1.38.0): sin conexión o sin cupo de DeepL. */
    GOOGLE_ON_DEVICE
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

    /** [sourceName] es la fuente de IA que tardó demasiado (la pone [CompositeAiConnector]). */
    data class ExecutionTimeout(val timeoutMs: Long, val sourceName: String? = null) : AIException("AI execution timed out after ${timeoutMs}ms")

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

    /**
     * Busca en internet páginas para una pregunta (2.3.0). null = esta fuente de IA no sabe buscar
     * (AiHub) y busca la app. Solo devuelve enlaces: el texto lo baja y lo comprueba la app.
     */
    suspend fun searchWeb(query: WebSearchQuery): AIResult<List<WebLink>>? = null
}

/**
 * Reglas oficiales del Lector de Noticias para AiHub (`docs/IA-TAREAS.md`).
 */
object NewsAiRules {
    const val TASK_SUMMARIZE = "resumen_ejecutivo"
    const val TASK_QUICK_TRANSLATE = "accion_rapida_traducir"
    /** «Contexto»: noticias relacionadas (2.10.0). Conserva el nombre del contexto rápido para no pedir permisos nuevos en AiHub. */
    const val TASK_QUICK_CONTEXT = "accion_rapida_contexto"
    /** «Preguntar» sobre la noticia (1.12.0). */
    const val TASK_QUICK_ASK = "accion_rapida_preguntar"
    /** Contraste de puntos de vista. Conserva el nombre de la antigua matriz para no pedir permisos nuevos en AiHub. */
    const val TASK_CONTRAST = "matriz_cobertura"
    const val TASK_STORY_SUMMARY = "resumen_combinado_fuentes"
    const val TASK_LEARN_WORD = "aprender_palabra"
    const val TASK_LEARN_SENTENCE = "aprender_frase"
    const val TASK_LEARN_TRANSLATE = "aprender_traducir"
    const val TASK_LEARN_ADAPT = "aprender_adaptar"
    const val TASK_LEARN_QUESTIONS = "aprender_preguntas"
    const val TASK_LEARN_GRAMMAR = "aprender_gramatica"
    const val TASK_LEARN_WRITING = "aprender_escribir"
    /** «Añadir 5 palabras de este texto» al terminar un artículo (1.7.1). */
    const val TASK_LEARN_PICK_WORDS = "aprender_elegir_palabras"

    fun appRules(): AppRules = AppRules(
        listOf(
            TaskRule(TASK_SUMMARIZE, AiOption.LOCAL, Privacy.ALLOW_CLOUD, maxWaitMillis = 45_000L),
            TaskRule(TASK_QUICK_TRANSLATE, AiOption.LOCAL, Privacy.LOCAL_ONLY, maxWaitMillis = 25_000L),
            TaskRule(TASK_QUICK_CONTEXT, AiOption.LOCAL, Privacy.LOCAL_ONLY, maxWaitMillis = 30_000L),
            TaskRule(TASK_QUICK_ASK, AiOption.LOCAL, Privacy.LOCAL_ONLY, maxWaitMillis = 45_000L),
            TaskRule(TASK_CONTRAST, AiOption.COMPLEX, Privacy.ALLOW_CLOUD, maxWaitMillis = 60_000L),
            TaskRule(TASK_STORY_SUMMARY, AiOption.COMPLEX, Privacy.ALLOW_CLOUD, maxWaitMillis = 60_000L),
            TaskRule(TASK_LEARN_WORD, AiOption.LOCAL, Privacy.ALLOW_CLOUD, maxWaitMillis = 30_000L),
            TaskRule(TASK_LEARN_SENTENCE, AiOption.LOCAL, Privacy.ALLOW_CLOUD, maxWaitMillis = 30_000L),
            TaskRule(TASK_LEARN_TRANSLATE, AiOption.COMPLEX, Privacy.ALLOW_CLOUD, maxWaitMillis = 120_000L),
            TaskRule(TASK_LEARN_ADAPT, AiOption.COMPLEX, Privacy.ALLOW_CLOUD, maxWaitMillis = 120_000L),
            TaskRule(TASK_LEARN_QUESTIONS, AiOption.LOCAL, Privacy.ALLOW_CLOUD, maxWaitMillis = 60_000L),
            TaskRule(TASK_LEARN_GRAMMAR, AiOption.LOCAL, Privacy.ALLOW_CLOUD, maxWaitMillis = 30_000L),
            TaskRule(TASK_LEARN_WRITING, AiOption.LOCAL, Privacy.ALLOW_CLOUD, maxWaitMillis = 45_000L),
            TaskRule(TASK_LEARN_PICK_WORDS, AiOption.LOCAL, Privacy.ALLOW_CLOUD, maxWaitMillis = 45_000L)
        )
    )

    /** Espera máxima declarada para la tarea; 45 s si no está declarada. */
    fun maxWaitMillis(taskId: String): Long =
        appRules().tasks.firstOrNull { it.task == taskId }?.maxWaitMillis ?: DEFAULT_MAX_WAIT_MILLIS

    const val DEFAULT_MAX_WAIT_MILLIS = 45_000L

    /**
     * Tiempo total que la app espera una respuesta, generación incluida (1.12.7). El `maxWaitMs` de las
     * reglas solo cuenta hasta que el modelo empieza a generar (CONTRATO §reglas: «si ya está generando, no
     * se corta»), pero la app cortaba la llamada entera a los 25 s de «Traducir»: un bloque de 1.500
     * caracteres en el modelo del móvil puede tardar más que el titular, y se perdía. Para las tareas
     * que devuelven un texto largo se da margen de generación sin tocar las reglas declaradas a AiHub.
     */
    fun callTimeoutMillis(taskId: String): Long =
        maxWaitMillis(taskId) + (GENERATION_MARGIN_MILLIS[taskId] ?: 0L)

    private val GENERATION_MARGIN_MILLIS = mapOf(TASK_QUICK_TRANSLATE to 65_000L, TASK_QUICK_CONTEXT to 60_000L)
}

/** Por qué AiHub no está lista (2.7.1). */
enum class AiHubIssue { NOT_INSTALLED, INCOMPATIBLE, NOT_PAIRED, CERT_CHANGED, RULES_EXPANDED, NOT_RESPONDING }

/**
 * Implementación del conector IPC respaldada por `dev.cpsaul.conectoria:client`
 * con degradación determinista (*Zero-Crash Guarantee*) y alineada al estándar AiHub.
 */
class DefaultAiHubConnector(
    private val client: NucleoIaClient,
    private val userAllowsCloud: () -> Boolean = { true }
) : AIHubConnector {

    internal val nucleoClient: NucleoIaClient
        get() = client

    init {
        client.setRules(NewsAiRules.appRules())
    }

    override suspend fun checkHealth(): Boolean = isPaired()

    /** true solo si la última consulta `info()` a AiHub respondió y confirmó el emparejamiento. */
    @Volatile
    private var infoConfirmed: Boolean = false

    /** Error de la última consulta `info()` (AiHub no responde, servicio no enlazado…); null si fue bien. */
    @Volatile
    var lastInfoError: String? = null
        private set

    /**
     * D'Voile está emparejada de verdad: AiHub lo confirmó con `info()`. `availability` sola no basta,
     * porque empieza en `Ready` en cuanto AiHub está instalada.
     */
    fun isPaired(): Boolean = infoConfirmed && client.availability.value == NucleoAvailability.Ready

    val availabilityFlow: kotlinx.coroutines.flow.Flow<Boolean>
        get() = kotlinx.coroutines.flow.flow {
            client.availability.collect { emit(it == NucleoAvailability.Ready) }
        }

    /** Estado de AiHub tal como lo da el conector (instalada, emparejada, compatible…). */
    val availability: kotlinx.coroutines.flow.StateFlow<NucleoAvailability>
        get() = client.availability

    /**
     * Pide `info()` a AiHub para saber si D'Voile está emparejada de verdad: `availability` empieza en
     * `Ready` en cuanto AiHub está instalada, aunque no haya emparejamiento (INTEGRACION, paso 5).
     */
    suspend fun refreshInfo(): Boolean {
        if (client.availability.value is NucleoAvailability.NotInstalled) {
            infoConfirmed = false
            lastInfoError = null
            return false
        }
        return try {
            client.info()
            lastInfoError = null
            infoConfirmed = client.availability.value == NucleoAvailability.Ready
            infoConfirmed
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            infoConfirmed = false
            lastInfoError = e.message?.takeIf { it.isNotBlank() } ?: e::class.java.simpleName
            false
        }
    }

    /** Intent del emparejamiento «¿Añadir D'Voile?» de AiHub; null si AiHub no está instalada. */
    fun pairIntent(): android.content.Intent? = client.pairIntent()

    /** Intent para abrir AiHub (en la sección de apps si se pide). */
    fun openSettingsIntent(section: String? = null): android.content.Intent? =
        if (section == null) client.openSettingsIntent() else client.openSettingsIntent(section)

    /** Qué le falta a AiHub, para la fila de Ajustes (que tiene su texto corto y su botón); null si está lista. */
    fun issue(): AiHubIssue? = issueOf(client.availability.value, infoConfirmed, lastInfoError)

    /** Motivo legible por el que AiHub no puede atender ahora; null si está lista. */
    fun unavailableReason(): String? = describeStatus(client.availability.value, infoConfirmed, lastInfoError)

    override suspend fun isCloudGranted(): Boolean = try {
        userAllowsCloud() && client.info().grants?.cloud == true
    } catch (_: Exception) {
        false
    }

    override suspend fun executeTask(
        task: AITaskType,
        preference: AIExecutionPreference
    ): AIResult<String> {
        val effectivePref = if (task.isContrast) {
            AIExecutionPreference.CLOUD_ONLY
        } else {
            preference
        }

        // Sin respuestas de relleno (propietario, 2026-12-02): si AiHub no está, se dice, también al resumir.
        if (client.availability.value is NucleoAvailability.NotInstalled) {
            return AIResult.Error(AIException.RemoteError(describeAvailability(NucleoAvailability.NotInstalled).orEmpty()))
        }

        // §5 Protocolo de Manejo de Excepciones: Control de Bloqueo de Nube
        if (effectivePref == AIExecutionPreference.CLOUD_ONLY && !isCloudGranted()) {
            return AIResult.Error(AIException.CloudPolicyBlocked)
        }

        val request = buildRequest(task, effectivePref)
        return try {
            // Antes 45 s para todo: el resumen combinado y la comparación de medios declaran 60 s.
            val timeoutMs = NewsAiRules.callTimeoutMillis(request.task.orEmpty())
            val result = kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
                client.complete(request)
            } ?: return AIResult.Error(AIException.ExecutionTimeout(timeoutMs))
            val target = when (result.origin) {
                Origin.CLOUD -> ExecutionTarget.CLOUD_GATEWAY
                else -> ExecutionTarget.LOCAL_ONNX_GEMMA
            }
            AIResult.Success(result.text.trim(), target)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: NucleoIaException) {
            val detail = e.message.orEmpty()
            when {
                detail.contains("cloud", ignoreCase = true) &&
                    (detail.contains("disabled", ignoreCase = true) ||
                        detail.contains("blocked", ignoreCase = true) ||
                        detail.contains("grant", ignoreCase = true)) ->
                    AIResult.Error(AIException.CloudPolicyBlocked)
                e.consentReason != null ->
                    AIResult.Error(AIException.RemoteError(describeConsent(e.consentReason!!)))
                else ->
                    AIResult.Error(AIException.RemoteError(detail.ifBlank { e::class.java.simpleName }))
            }
        } catch (e: Exception) {
            AIResult.Error(AIException.RemoteError(e.message ?: e::class.java.simpleName))
        }
    }

    private fun buildRequest(task: AITaskType, preference: AIExecutionPreference): ChatRequest {
        val allowCloud = preference == AIExecutionPreference.CLOUD_ONLY
        val prompt = AiPromptBuilder.build(task, redactForCloud = allowCloud)
        val privacy = if (allowCloud) Privacy.ALLOW_CLOUD else Privacy.LOCAL_ONLY
        val option = when (task) {
            is AITaskType.SummarizeStory -> AiOption.COMPLEX
            else -> if (task.isContrast) AiOption.COMPLEX else AiOption.LOCAL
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
        /** Texto para el usuario según el estado de AiHub; null si está lista. */
        fun describeAvailability(availability: NucleoAvailability): String? = when (availability) {
            NucleoAvailability.Ready -> null
            NucleoAvailability.NotInstalled ->
                "AiHub no está instalada en este móvil."
            NucleoAvailability.Incompatible ->
                "La versión de AiHub no es compatible con D'Voile. Actualiza AiHub."
            is NucleoAvailability.NeedsConsent -> describeConsent(availability.reason)
        }

        /**
         * Como [describeAvailability], pero sin dar AiHub por conectada si `info()` no lo confirmó:
         * si AiHub no respondió, se dice; si respondió sin emparejamiento, se pide conectar.
         */
        fun describeStatus(availability: NucleoAvailability, confirmed: Boolean, infoError: String?): String? {
            describeAvailability(availability)?.let { return it }
            if (confirmed) return null
            return if (infoError != null) {
                "AiHub no responde ($infoError). Ábrela una vez y vuelve a intentarlo, o conéctala en Ajustes › IA."
            } else {
                describeConsent(ConsentReason.NOT_PAIRED)
            }
        }

        fun issueOf(availability: NucleoAvailability, confirmed: Boolean, infoError: String?): AiHubIssue? = when (availability) {
            NucleoAvailability.NotInstalled -> AiHubIssue.NOT_INSTALLED
            NucleoAvailability.Incompatible -> AiHubIssue.INCOMPATIBLE
            is NucleoAvailability.NeedsConsent -> when (availability.reason) {
                ConsentReason.NOT_PAIRED -> AiHubIssue.NOT_PAIRED
                ConsentReason.CERT_CHANGED -> AiHubIssue.CERT_CHANGED
                ConsentReason.RULES_EXPANDED -> AiHubIssue.RULES_EXPANDED
            }
            NucleoAvailability.Ready -> when {
                confirmed -> null
                infoError != null -> AiHubIssue.NOT_RESPONDING
                else -> AiHubIssue.NOT_PAIRED
            }
        }

        fun describeConsent(reason: ConsentReason): String = when (reason) {
            ConsentReason.NOT_PAIRED ->
                "D'Voile no está conectada con AiHub. Conéctala en Ajustes › IA."
            ConsentReason.CERT_CHANGED ->
                "Hay que volver a conectar D'Voile con AiHub (cambió la firma de la app). Hazlo en Ajustes › IA."
            ConsentReason.RULES_EXPANDED ->
                "AiHub tiene pendiente aprobar los nuevos permisos de D'Voile. Revísalos en AiHub."
        }

        fun create(
            context: Context,
            userAllowsCloud: () -> Boolean = { true }
        ): DefaultAiHubConnector {
            val appCtx = context.applicationContext
            val target = resolveTargetFromBuild(appCtx.packageName)
            val client = ConectorIa.client(appCtx, target)
            return DefaultAiHubConnector(client, userAllowsCloud = userAllowsCloud)
        }

        internal fun resolveTargetFromBuild(
            packageName: String = "",
            isDebug: Boolean = BuildConfig.DEBUG,
            stage: String = BuildConfig.STAGE
        ): NucleoTarget = when {
            packageName.endsWith(".debug") -> NucleoTarget.DEBUG
            packageName.endsWith(".alpha") -> NucleoTarget.ALPHA
            isDebug -> NucleoTarget.DEBUG
            stage == "alpha" -> NucleoTarget.ALPHA
            else -> NucleoTarget.RELEASE
        }
    }
}

@Deprecated("Usa DefaultAiHubConnector", ReplaceWith("DefaultAiHubConnector"))
typealias NucleoAIHubConnector = DefaultAiHubConnector
