package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.json.JSONObject

/** Un punto de vista que aporta algo a la noticia. Lo escribe la IA; [quotes] dice de dónde sale. */
data class ContrastView(
    /** Lo que aporta, como un titular corto. */
    val idea: String,
    /** Quién lo dice. */
    val holder: String,
    val text: String,
    /** Qué cambia en la noticia que se está leyendo. */
    val bearing: String,
    val quotes: List<SourceQuote>
)

/** Lo que ha comprobado un verificador sobre algo que dice el artículo. La frase es de la IA. */
data class ContrastFactCheck(val text: String, val quote: SourceQuote)

/**
 * «Contrastar» (2.10.0, Saúl): la app reúne textos de otros medios y de verificadores y se los manda a la IA
 * con las instrucciones. Qué viene a cuento y qué dice cada postura lo decide la IA; la app no lo comprueba:
 * enseña qué frase es de la IA y qué cita es del medio, con su enlace, para que lo compruebe quien lee.
 */
data class SourceContrast(
    val views: List<ContrastView>,
    val factChecks: List<ContrastFactCheck> = emptyList(),
    /** false si no se pudo preguntar a ningún verificador. */
    val factCheckersReached: Boolean = true,
    /** Falló la búsqueda en internet: solo tus fuentes. */
    val webFailed: Boolean = false,
    val origin: ExecutionTarget? = null,
    /** Idioma del artículo si ningún verificador consultado publica en él. */
    val verifierGap: String? = null,
    /** Cuántos textos de otros medios leyó la IA. */
    val outletsRead: Int = 0
) {
    val isEmpty: Boolean get() = views.isEmpty() && factChecks.isEmpty()
}

object SourceContrastBuilder {

    const val MAX_VIEWS = 5
    const val MAX_FACT_CHECKS = 3

    /**
     * Lee la respuesta y pone a cada cita su texto de origen. Lo único que se exige es que el número sea de un
     * texto que se mandó, porque sin él no habría enlace que abrir, y que la IA diga qué cambia en la
     * noticia: sin eso no aporta nada (2.10.1). null si la respuesta no es el JSON pedido.
     */
    fun parse(raw: String, sources: List<SourceText>): SourceContrast? {
        val obj = AiJson.objectIn(raw) ?: return null
        val views = obj.optJSONArray("visiones") ?: return null
        val byNumber = sources.filter { it.number != SourceText.OPEN }.associateBy { it.number }
        fun quote(item: JSONObject): SourceQuote? =
            byNumber[item.optInt("fuente", -1)]?.let { SourceQuote(it, AiJson.quote(item, "cita")) }
        return SourceContrast(
            views = AiJson.objects(views).mapNotNull { item ->
                val text = AiJson.text(item, "texto")
                val bearing = AiJson.text(item, "cambia")
                val quotes = AiJson.objects(item.optJSONArray("citas")).mapNotNull(::quote).distinct()
                if (text.isBlank() || bearing.isBlank() || quotes.isEmpty()) null
                else ContrastView(AiJson.text(item, "idea"), AiJson.text(item, "quien"), text, bearing, quotes)
            }.take(MAX_VIEWS),
            factChecks = AiJson.objects(obj.optJSONArray("verificadores")).mapNotNull { item ->
                val text = AiJson.text(item, "texto")
                quote(item)?.takeIf { text.isNotBlank() }?.let { ContrastFactCheck(text, it) }
            }.take(MAX_FACT_CHECKS)
        )
    }

    /** Dominio del artículo sin «www.» (o el nombre del medio si no hay URL). */
    fun outletKey(article: ArticleEntity, sourceName: String): String {
        val host = runCatching { java.net.URI(article.url.trim()).host }.getOrNull()
            ?.lowercase()?.removePrefix("www.")?.removePrefix("m.")
        if (!host.isNullOrBlank()) return registrableDomain(host)
        return sourceName.trim().lowercase()
    }

    /** «feeds.elpais.com» y «elpais.com» son el mismo medio; «bbc.co.uk» guarda sus dos últimas partes. */
    internal fun registrableDomain(host: String): String {
        val parts = host.split('.').filter { it.isNotBlank() }
        if (parts.size <= 2) return parts.joinToString(".")
        val secondLevel = parts[parts.size - 2]
        val keep = if (secondLevel in setOf("co", "com", "org", "gv", "or", "ac", "gob", "net") && secondLevel.length <= 3) 3 else 2
        return parts.takeLast(keep).joinToString(".")
    }

    fun unavailableMessage(exception: AIException): String = when (exception) {
        is AIException.CloudPolicyBlocked ->
            "AiHub no tiene permitida la nube para el contraste. Permítela en AiHub o conecta ChatGPT en Ajustes › IA."
        is AIException.OfflineAndCloudRequired ->
            "No hay conexión para pedir el contraste a la IA."
        is AIException.LocalModelOutOfMemory ->
            "El modelo local de AiHub no tiene memoria suficiente en este momento."
        is AIException.ExecutionTimeout ->
            "${exception.sourceName ?: "La IA"} tardó demasiado en responder. Inténtalo de nuevo en unos segundos."
        is AIException.RemoteError -> AiOpinionLabeler.friendlyRemoteErrorMessage(exception.detail)
    }
}
