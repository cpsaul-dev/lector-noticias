package dev.cpsaul.noticias.domain.engine

import java.net.URI
import org.json.JSONArray
import org.json.JSONObject

/** Un hecho comprobable sobre un medio (propiedad, editor), con su fuente. */
data class OutletFact(val textEs: String, val textEn: String, val sourceUrl: String, val checkedOn: String)

/** La línea que el propio medio declara (en Austria, la «grundlegende Richtung» del § 25 MedienG). */
data class DeclaredLine(val quote: String, val sourceUrl: String, val checkedOn: String)

/** Una medición publicada de la orientación, con su método, autor y año. Nunca la escribe la IA. */
data class OutletMeasurement(
    val textEs: String,
    val textEn: String,
    val methodEs: String,
    val methodEn: String,
    val sourceName: String,
    val year: Int,
    val sourceUrl: String,
    val checkedOn: String
)

data class OutletProfile(
    val domains: List<String>,
    val name: String,
    val country: String,
    val language: String,
    val facts: List<OutletFact>,
    val declaredLine: DeclaredLine?,
    val measurements: List<OutletMeasurement>
) {
    /** true si no hay ningún dato: la ficha dice «Sin dato». */
    val isEmpty: Boolean get() = facts.isEmpty() && declaredLine == null && measurements.isEmpty()
}

/**
 * Ficha de los medios (1.8.0, P0.a): solo datos externos, citables y fechados, escritos a mano en
 * `assets/medios/perfiles.json`. Este código no depende de la IA y la IA no lo lee ni lo escribe.
 * Un medio que no está, o sin datos, no lleva ninguna etiqueta.
 */
object OutletProfiles {

    const val ASSET_PATH = "medios/perfiles.json"

    /** Años a partir de los que una medición se marca como antigua. */
    const val OLD_AFTER_YEARS = 5

    fun parse(json: String): List<OutletProfile> {
        val root = JSONObject(json)
        val list = root.optJSONArray("medios") ?: return emptyList()
        return (0 until list.length()).mapNotNull { i -> list.optJSONObject(i)?.let(::parseOne) }
    }

    private fun parseOne(obj: JSONObject): OutletProfile? {
        val domains = obj.optJSONArray("dominios").strings().map { it.lowercase().removePrefix("www.") }
        val name = obj.optString("nombre").trim()
        if (domains.isEmpty() || name.isEmpty()) return null
        val facts = obj.optJSONArray("hechos").objects().mapNotNull { f ->
            val es = f.optString("es").trim()
            val url = f.optString("fuente").trim()
            if (es.isEmpty() || !url.startsWith("https://")) null
            else OutletFact(es, f.optString("en").trim().ifEmpty { es }, url, f.optString("consultado"))
        }
        val line = obj.optJSONObject("linea_declarada")?.let { l ->
            val quote = l.optString("cita").trim()
            val url = l.optString("fuente").trim()
            if (quote.isEmpty() || !url.startsWith("https://")) null else DeclaredLine(quote, url, l.optString("consultado"))
        }
        val measurements = obj.optJSONArray("mediciones").objects().mapNotNull { m ->
            val es = m.optString("es").trim()
            val url = m.optString("fuente").trim()
            val year = m.optInt("anio", 0)
            val source = m.optString("fuente_nombre").trim()
            val method = m.optString("metodo_es").trim()
            // Sin fuente, año, método o enlace no es una medición: no se enseña.
            if (es.isEmpty() || !url.startsWith("https://") || year < 1990 || source.isEmpty() || method.isEmpty()) null
            else OutletMeasurement(
                textEs = es,
                textEn = m.optString("en").trim().ifEmpty { es },
                methodEs = method,
                methodEn = m.optString("metodo_en").trim().ifEmpty { method },
                sourceName = source,
                year = year,
                sourceUrl = url,
                checkedOn = m.optString("consultado")
            )
        }
        return OutletProfile(
            domains = domains,
            name = name,
            country = obj.optString("pais").trim(),
            language = obj.optString("idioma").trim(),
            facts = facts,
            declaredLine = line,
            measurements = measurements
        )
    }

    /** La ficha del medio de [url], o null si Pulse no tiene datos de él. */
    fun forUrl(profiles: List<OutletProfile>, url: String): OutletProfile? {
        val host = runCatching { URI(url.trim()).host }.getOrNull()?.lowercase()?.removePrefix("www.") ?: return null
        return profiles.firstOrNull { p -> p.domains.any { host == it || host.endsWith(".$it") } }
    }

    fun isOld(measurement: OutletMeasurement, currentYear: Int): Boolean = currentYear - measurement.year > OLD_AFTER_YEARS

    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optString(it).takeIf(String::isNotBlank) }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
}
