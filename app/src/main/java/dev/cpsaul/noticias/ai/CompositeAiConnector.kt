package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.AiSourceMode

/**
 * Conector compuesto que despacha según la fuente elegida en Ajustes:
 * - AIHUB (AiHub vía IPC)
 * - CHATGPT_OAUTH (Sign in with ChatGPT Open Source Token Sharing)
 * - DISABLED (degradación determinista Nivel 0 sin IA generativa)
 *
 * Sin conmutación automática: si la fuente elegida falla, no se prueba con la otra
 * (decisión del propietario, 2026-12-02). Los errores llevan el nombre de la fuente que falló, para no culpar a AiHub de un fallo de ChatGPT.
 */
class CompositeAiConnector(
    private val aiHubConnector: AIHubConnector,
    private val chatGptConnector: AIHubConnector,
    private val activeSourceProvider: () -> AiSourceMode,
    /** Motivo legible por el que AiHub no está disponible (sin instalar, sin conectar…); null si está lista. */
    private val aiHubUnavailableReason: () -> String? = { null },
    /** ¿Hay red? (1.34.0) Sin ella no se llama a la nube; el modelo del móvil de AiHub sí sigue. */
    private val isOnline: () -> Boolean = { true }
) : AIHubConnector {

    override suspend fun checkHealth(): Boolean = when (activeSourceProvider()) {
        AiSourceMode.AIHUB -> aiHubConnector.checkHealth()
        AiSourceMode.CHATGPT_OAUTH -> chatGptConnector.checkHealth()
        AiSourceMode.DISABLED -> false
    }

    override suspend fun isCloudGranted(): Boolean = when (activeSourceProvider()) {
        AiSourceMode.AIHUB -> aiHubConnector.isCloudGranted()
        AiSourceMode.CHATGPT_OAUTH -> chatGptConnector.isCloudGranted()
        AiSourceMode.DISABLED -> false
    }

    override suspend fun executeTask(
        task: AITaskType,
        preference: AIExecutionPreference
    ): AIResult<String> = when (activeSourceProvider()) {
        // El contraste de AiHub va siempre por la nube.
        AiSourceMode.AIHUB -> if (task is AITaskType.ContrastSources && !isOnline()) {
            offline(SOURCE_AIHUB)
        } else {
            label(aiHubConnector.executeTask(task, preference), SOURCE_AIHUB)
        }
        AiSourceMode.CHATGPT_OAUTH -> if (isOnline()) {
            label(chatGptConnector.executeTask(task, preference), SOURCE_CHATGPT)
        } else {
            offline(SOURCE_CHATGPT)
        }
        AiSourceMode.DISABLED -> DeterministicAiFallback.resolve(task, preference, cloudPolicyBlocked = true)
    }

    override suspend fun searchWeb(query: WebSearchQuery): AIResult<List<WebLink>>? = when (activeSourceProvider()) {
        AiSourceMode.AIHUB -> aiHubConnector.searchWeb(query)
        AiSourceMode.CHATGPT_OAUTH -> if (isOnline()) {
            chatGptConnector.searchWeb(query)?.let { label(it, SOURCE_CHATGPT) }
        } else {
            offline(SOURCE_CHATGPT)
        }
        AiSourceMode.DISABLED -> AIResult.Error(AIException.CloudPolicyBlocked)
    }

    private fun offline(sourceName: String): AIResult<Nothing> =
        AIResult.Error(AIException.RemoteError("$sourceName: $NO_CONNECTION"))

    private fun <T> label(result: AIResult<T>, sourceName: String): AIResult<T> = when (result) {
        is AIResult.Success -> result
        is AIResult.Error -> AIResult.Error(labelError(result.exception, sourceName))
    }

    private fun labelError(exception: AIException, sourceName: String): AIException {
        if (sourceName == SOURCE_CHATGPT && exception is AIException.CloudPolicyBlocked) {
            return AIException.RemoteError(
                "$SOURCE_CHATGPT: falta iniciar sesión o aceptar el envío a OpenAI en Ajustes › IA."
            )
        }
        if (exception is AIException.ExecutionTimeout) return exception.copy(sourceName = sourceName)
        if (exception !is AIException.RemoteError) return exception
        val reason = if (sourceName == SOURCE_AIHUB) aiHubUnavailableReason() else null
        val detail = reason ?: exception.detail
        return if (detail.startsWith(sourceName)) {
            AIException.RemoteError(detail)
        } else {
            AIException.RemoteError("$sourceName: $detail")
        }
    }

    companion object {
        const val SOURCE_AIHUB = "AiHub"
        const val SOURCE_CHATGPT = "ChatGPT"
        const val NO_CONNECTION = "sin conexión a internet. Prueba otra vez cuando vuelva la red."
    }
}
