package dev.cpsaul.noticias.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * Convierte la respuesta JSON de la tarea `matriz_cobertura` en texto legible
 * estructurado por medio (medio, qué dice, qué omite) sin exponer JSON crudo en la UI.
 */
object CoverageMatrixFormatter {

    fun parseAndFormat(rawResponse: String): String {
        val cleaned = stripCodeFences(rawResponse).trim()
        if (cleaned.isBlank()) return ""

        val formatted = runCatching {
            when {
                cleaned.startsWith("{") -> formatJsonObject(JSONObject(cleaned))
                cleaned.startsWith("[") -> formatJsonArray(JSONArray(cleaned))
                else -> null
            }
        }.getOrNull()

        return formatted?.takeIf { it.isNotBlank() } ?: cleaned
    }

    fun unavailableMessage(exception: AIException): String = when (exception) {
        is AIException.CloudPolicyBlocked ->
            "Núcleo IA bloqueó la ejecución en la nube según tu configuración de privacidad."
        is AIException.OfflineAndCloudRequired ->
            "No hay conexión para consultar la matriz de cobertura en la nube."
        is AIException.LocalModelOutOfMemory ->
            "El modelo local de Núcleo IA no tiene memoria suficiente en este momento."
        is AIException.ExecutionTimeout ->
            "Núcleo IA tardó demasiado en responder. Inténtalo de nuevo en unos segundos."
        is AIException.RemoteError ->
            "Núcleo IA no está disponible en este momento. Abre Núcleo IA para comprobar el servicio o el modelo activo."
    }

    private fun formatJsonObject(obj: JSONObject): String? {
        val sb = StringBuilder()

        val themes = obj.optJSONArray("ejes_tematicos") ?: obj.optJSONArray("themes")
        if (themes != null && themes.length() > 0) {
            val themeList = (0 until themes.length())
                .mapNotNull { themes.optString(it).takeIf { s -> s.isNotBlank() } }
            if (themeList.isNotEmpty()) {
                sb.appendLine("Ejes temáticos: ${themeList.joinToString(" · ")}")
                sb.appendLine()
            }
        }

        val items = obj.optJSONArray("medios")
            ?: obj.optJSONArray("sources")
            ?: obj.optJSONArray("diferencias_enfoque")
            ?: obj.optJSONArray("coverage")
            ?: obj.optJSONArray("entries")

        if (items != null && items.length() > 0) {
            val formattedItems = formatJsonArray(items)
            if (!formattedItems.isNullOrBlank()) {
                sb.append(formattedItems)
                return sb.toString().trim()
            }
        }

        // Mapa plano { "Medio": { ... } } o { "Medio": "resumen" }
        val keys = obj.keys().asSequence()
            .filterNot { it == "ejes_tematicos" || it == "themes" }
            .toList()
        if (keys.isEmpty()) return null

        for (key in keys) {
            val value = obj.opt(key)
            if (value is JSONObject) {
                val says = extractSays(value)
                val omits = extractOmits(value)
                appendEntry(sb, key, says, omits)
            } else if (value != null) {
                appendEntry(sb, key, value.toString(), null)
            }
        }
        return sb.toString().trim().takeIf { it.isNotBlank() }
    }

    private fun formatJsonArray(arr: JSONArray): String? {
        if (arr.length() == 0) return null
        val sb = StringBuilder()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val outlet = item.optString("medio")
                .ifBlank { item.optString("source") }
                .ifBlank { item.optString("outlet") }
                .ifBlank { item.optString("name") }
                .ifBlank { "Medio ${i + 1}" }
                .trim()
            val says = extractSays(item)
            val omits = extractOmits(item)
            appendEntry(sb, outlet, says, omits)
        }
        return sb.toString().trim().takeIf { it.isNotBlank() }
    }

    private fun extractSays(obj: JSONObject): String =
        obj.optString("que_dice")
            .ifBlank { obj.optString("dice") }
            .ifBlank { obj.optString("enfoque") }
            .ifBlank { obj.optString("says") }
            .ifBlank { obj.optString("framing") }
            .ifBlank { obj.optString("summary") }
            .trim()
            .ifBlank { "Sin detalle disponible." }

    private fun extractOmits(obj: JSONObject): String? =
        obj.optString("que_omite")
            .ifBlank { obj.optString("omite") }
            .ifBlank { obj.optString("omits") }
            .ifBlank { obj.optString("missing") }
            .trim()
            .takeIf { it.isNotBlank() }

    private fun appendEntry(sb: StringBuilder, outlet: String, says: String, omits: String?) {
        sb.appendLine("• $outlet")
        sb.appendLine("  Qué dice: $says")
        sb.appendLine("  Qué omite: ${omits ?: "Sin omisiones destacadas."}")
        sb.appendLine()
    }

    private fun stripCodeFences(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        return trimmed
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    }
}
