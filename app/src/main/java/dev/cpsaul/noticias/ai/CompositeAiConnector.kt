package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.AiSourceMode

/**
 * Conector compuesto que despacha según la fuente elegida en Ajustes:
 * - AIHUB (AiHub vía IPC)
 * - CHATGPT_OAUTH (Sign in with ChatGPT Open Source Token Sharing)
 * - DISABLED (degradación determinista Nivel 0 sin IA generativa)
 *
 * Respaldo entre fuentes: si la fuente elegida falla (o solo da el texto determinista) y la otra
 * está lista, se usa la otra. ChatGPT solo entra de respaldo si el usuario lo tiene conectado,
 * activado y con el consentimiento de envío aceptado (`checkHealth()`), así que nunca se manda
 * texto a OpenAI sin ese permiso explícito. El origen real queda en `ExecutionTarget`.
 *
 * Los errores llevan el nombre de la fuente que falló, para no culpar a AiHub de un fallo de ChatGPT.
 */
class CompositeAiConnector(
    private val aiHubConnector: AIHubConnector,
    private val chatGptConnector: AIHubConnector,
    private val activeSourceProvider: () -> AiSourceMode,
    /** Motivo legible por el que AiHub no está disponible (sin instalar, sin conectar…); null si está lista. */
    private val aiHubUnavailableReason: () -> String? = { null }
) : AIHubConnector {

    override suspend fun checkHealth(): Boolean = when (activeSourceProvider()) {
        AiSourceMode.AIHUB -> aiHubConnector.checkHealth() || chatGptConnector.checkHealth()
        AiSourceMode.CHATGPT_OAUTH -> chatGptConnector.checkHealth() || aiHubConnector.checkHealth()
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
        AiSourceMode.AIHUB -> runWithBackup(
            primary = aiHubConnector,
            primaryName = SOURCE_AIHUB,
            backup = chatGptConnector,
            backupName = SOURCE_CHATGPT,
            task = task,
            preference = preference
        )
        AiSourceMode.CHATGPT_OAUTH -> runWithBackup(
            primary = chatGptConnector,
            primaryName = SOURCE_CHATGPT,
            backup = aiHubConnector,
            backupName = SOURCE_AIHUB,
            task = task,
            preference = preference
        )
        AiSourceMode.DISABLED -> DeterministicAiFallback.resolve(task, preference, cloudPolicyBlocked = true)
    }

    private suspend fun runWithBackup(
        primary: AIHubConnector,
        primaryName: String,
        backup: AIHubConnector,
        backupName: String,
        task: AITaskType,
        preference: AIExecutionPreference
    ): AIResult<String> {
        val first = primary.executeTask(task, preference)
        if (first is AIResult.Success && first.executedOn != ExecutionTarget.DETERMINISTIC_FALLBACK) {
            return first
        }
        if (runCatching { backup.checkHealth() }.getOrDefault(false)) {
            val second = backup.executeTask(task, preference)
            if (second is AIResult.Success && second.executedOn != ExecutionTarget.DETERMINISTIC_FALLBACK) {
                return second
            }
        }
        return when (first) {
            is AIResult.Success -> first
            is AIResult.Error -> AIResult.Error(labelError(first.exception, primaryName))
        }
    }

    private fun labelError(exception: AIException, sourceName: String): AIException {
        if (sourceName == SOURCE_CHATGPT && exception is AIException.CloudPolicyBlocked) {
            return AIException.RemoteError(
                "$SOURCE_CHATGPT: está desactivado o falta aceptar el envío a OpenAI en Ajustes › IA."
            )
        }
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
    }
}
