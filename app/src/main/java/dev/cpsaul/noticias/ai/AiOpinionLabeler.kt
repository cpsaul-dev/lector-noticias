package dev.cpsaul.noticias.ai

/**
 * Etiqueta explícita de contenido sintético no contrastado con datos (EU AI Act / transparencia)
 * y mensajes amables cuando Núcleo IA no está disponible.
 */
object AiOpinionLabeler {
    const val LABEL_AI_UNVERIFIED = "Análisis de IA, no verificado con datos"

    fun labelQuickAction(action: ActionKind, text: String): String {
        val trimmed = text.trim()
        if (action != ActionKind.SOURCE_AUDIT || trimmed.isBlank()) return trimmed
        if (trimmed.startsWith(LABEL_AI_UNVERIFIED)) return trimmed
        return "$LABEL_AI_UNVERIFIED\n\n$trimmed"
    }

    fun labelCoverageMatrix(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return trimmed
        if (trimmed.startsWith(LABEL_AI_UNVERIFIED)) return trimmed
        return "$LABEL_AI_UNVERIFIED\n\n$trimmed"
    }

    fun friendlyNucleoUnavailableMessage(): String =
        "Núcleo IA no está disponible en este momento. Abre Núcleo IA para activar un modelo local o revisar el servicio."
}
