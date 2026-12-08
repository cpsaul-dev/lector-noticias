package dev.cpsaul.noticias.ai

import org.json.JSONObject

/** Un punto de Contexto rápido: una frase de la IA y la cita literal del artículo que la respalda. */
data class ContextPoint(val text: String, val quote: String)

/** Resultado de leer Contexto rápido: los puntos que pasan las comprobaciones y si el JSON se pudo leer. */
data class QuickContext(val points: List<ContextPoint>, val dropped: Int)

/**
 * Contexto rápido (1.8.0, P0): la IA solo puede explicar lo que el propio texto dice. Cada punto
 * trae una cita literal del artículo; si la cita no está, o la frase trae cifras, nombres o
 * etiquetas que no están en el texto, el punto se quita.
 */
object QuickContextBuilder {

    const val MAX_POINTS = 3

    /** null si la respuesta no es el JSON pedido. */
    fun parse(rawResponse: String, articleText: String, outputLanguage: String, sourceLanguage: String): QuickContext? {
        val cleaned = rawResponse.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val obj = runCatching {
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) null else JSONObject(cleaned.substring(start, end + 1))
        }.getOrNull() ?: return null
        val array = obj.optJSONArray("puntos") ?: return null
        val checkNames = GroundingChecker.namesComparable(outputLanguage, sourceLanguage)
        var dropped = 0
        val points = (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val text = item.optString("texto").trim()
            val quote = item.optString("cita").trim().trim('"', '«', '»', '“', '”').trim()
            val ok = text.isNotBlank() &&
                QuoteMatcher.appearsIn(quote, articleText) &&
                GroundingChecker.check(text, listOf(articleText), checkNames).isGrounded
            if (ok) ContextPoint(text, quote) else {
                dropped++
                null
            }
        }.take(MAX_POINTS)
        return QuickContext(points, dropped)
    }

    /** Texto para la tarjeta: cada punto con su cita debajo. */
    fun format(context: QuickContext): String =
        context.points.joinToString("\n\n") { "${it.text}\n«${it.quote}»" }
}
