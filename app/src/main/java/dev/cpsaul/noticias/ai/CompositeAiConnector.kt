package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.AiSourceMode

/**
 * Conector compuesto que despacha según la fuente elegida en Ajustes:
 * - AIHUB (AiHub vía IPC)
 * - CHATGPT_OAUTH (Sign in with ChatGPT Open Source Token Sharing)
 * - DISABLED (degradación determinista Nivel 0 sin IA generativa)
 */
class CompositeAiConnector(
    private val aiHubConnector: AIHubConnector,
    private val chatGptConnector: AIHubConnector,
    private val activeSourceProvider: () -> AiSourceMode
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
        AiSourceMode.AIHUB -> aiHubConnector.executeTask(task, preference)
        AiSourceMode.CHATGPT_OAUTH -> chatGptConnector.executeTask(task, preference)
        AiSourceMode.DISABLED -> DeterministicAiFallback.resolve(task, preference, cloudPolicyBlocked = true)
    }
}
