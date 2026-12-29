package dev.cpsaul.noticias.ai

/**
 * Mensajes amables cuando la IA (AiHub o ChatGPT) no está disponible.
 */
object AiOpinionLabeler {
    fun friendlyNucleoUnavailableMessage(): String =
        "La IA no está disponible en este momento. Conecta AiHub o ChatGPT en Ajustes › IA."

    /**
     * Quita el error técnico entre corchetes del final («… [UnknownHostException: …]»): ya va en el informe
     * de errores. Antes esa coletilla hacía que un corte de red saliera como «La IA no está disponible» (2.7.1).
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
