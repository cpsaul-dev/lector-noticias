package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.domain.engine.ReadabilityMarkdownExtractor

/**
 * Política centralizada de degradación determinista Nivel 0 (Zero-Crash Guarantee).
 * Compartida por DefaultAiHubConnector, ChatGptResponsesConnector y CompositeAiConnector.
 */
object DeterministicAiFallback {

    fun resolve(
        task: AITaskType,
        preference: AIExecutionPreference = AIExecutionPreference.PREFER_LOCAL,
        cloudPolicyBlocked: Boolean = false
    ): AIResult<String> = when (task) {
        is AITaskType.Summarize -> {
            val lead = ReadabilityMarkdownExtractor.extractLeadParagraph(task.content)
            AIResult.Success(lead, ExecutionTarget.DETERMINISTIC_FALLBACK)
        }
        is AITaskType.QuickAction -> when (task.action) {
            ActionKind.EXTRACTION_FACTS -> {
                val figures = ReadabilityMarkdownExtractor.extractKeyFigures(task.textSegment)
                AIResult.Success(figures, ExecutionTarget.DETERMINISTIC_FALLBACK)
            }
            else -> AIResult.Error(AIException.LocalModelOutOfMemory)
        }
        is AITaskType.FetchCoverageMatrix -> {
            if (cloudPolicyBlocked) AIResult.Error(AIException.CloudPolicyBlocked)
            else AIResult.Error(AIException.OfflineAndCloudRequired)
        }
        // Sin motor de IA la vista de historia muestra la comparación determinista (ClusterComparator).
        is AITaskType.SummarizeStory -> AIResult.Error(AIException.LocalModelOutOfMemory)
        is AITaskType.RewriteHeadline -> {
            if (preference == AIExecutionPreference.CLOUD_ONLY) {
                AIResult.Error(AIException.OfflineAndCloudRequired)
            } else {
                AIResult.Error(AIException.LocalModelOutOfMemory)
            }
        }
    }
}
