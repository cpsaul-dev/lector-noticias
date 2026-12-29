package dev.cpsaul.noticias.ai

/**
 * Etiqueta explícita de contenido sintético no contrastado con datos (EU AI Act / transparencia)
 * y mensajes amables cuando la IA (AiHub o ChatGPT) no está disponible.
 */
object AiOpinionLabeler {
    const val LABEL_AI_UNVERIFIED = "Análisis de IA, no verificado con datos. Basado solo en este texto."

    fun labelQuickAction(action: ActionKind, text: String): String {
        val trimmed = text.trim()
        if (action != ActionKind.SOURCE_AUDIT || trimmed.isBlank()) return trimmed
        if (trimmed.startsWith(LABEL_AI_UNVERIFIED)) return trimmed
        return "$LABEL_AI_UNVERIFIED\n\n$trimmed"
    }

    fun friendlyNucleoUnavailableMessage(): String =
        "La IA no está disponible en este momento. Conecta AiHub o ChatGPT en Ajustes › IA."

    /**
     * Quita el error técnico entre corchetes del final («… [UnknownHostException: …]»): ya va en el informe
     * de errores. Antes esa coletilla hacía que un corte de red saliera como «La IA no está disponible» (2.6.1).
     */
    fun withoutTechnicalDetail(text: String): String {
        val clean = text.trim()
        val tail = clean.indexOf(" [")
        return if (tail > 0 && clean.indexOf("Exception", tail) > 0) clean.substring(0, tail).trim() else clean
    }

    /**
     * Mensaje para un `RemoteError`: si el conector ya dice qué fuente falló y por qué
     * («AiHub: …», «ChatGPT: …»), se enseña tal cual; si no, el mensaje genérico.
     */
    fun friendlyRemoteErrorMessage(detail: String): String {
        val clean = withoutTechnicalDetail(detail)
        val labeled = clean.startsWith(CompositeAiConnector.SOURCE_AIHUB) ||
            clean.startsWith(CompositeAiConnector.SOURCE_CHATGPT) ||
            clean.startsWith("D'Voile ")
        return if (labeled && !clean.contains("Exception")) clean.take(300) else friendlyNucleoUnavailableMessage()
    }
}
