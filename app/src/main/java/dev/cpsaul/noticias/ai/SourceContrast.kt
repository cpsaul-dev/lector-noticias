package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.json.JSONObject

/** Una opinión en un debate. La escribe la IA; [quote] dice de dónde sale. */
data class ContrastSide(val holder: String, val argument: String, val quote: SourceQuote)

/** Una pregunta de sí o no que plantea la noticia, con quien contesta cada cosa. Siempre hay alguien en los dos lados. */
data class ContrastDebate(val question: String, val yes: List<ContrastSide>, val no: List<ContrastSide>)

/** Lo que ha comprobado un verificador sobre algo que dice el artículo. La frase es de la IA. */
data class ContrastFactCheck(val text: String, val quote: SourceQuote)

/**
 * «Contrastar» (2.10.0, Saúl): la app reúne textos de otros medios y de verificadores y se los manda a la IA
 * con las instrucciones. Qué viene a cuento y qué dice cada postura lo decide la IA; la app no lo comprueba:
 * enseña qué frase es de la IA y qué cita es del medio, con su enlace, para que lo compruebe quien lee.
 */
data class SourceContrast(
    val debates: List<ContrastDebate>,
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
    val isEmpty: Boolean get() = debates.isEmpty() && factChecks.isEmpty()
}

object SourceContrastBuilder {

    const val MAX_DEBATES = 2
    private const val MAX_PER_SIDE = 2
    const val MAX_FACT_CHECKS = 3

    /**
     * Lee la respuesta y pone a cada cita su texto de origen. Lo único que se exige es que el número sea de un
     * texto que se mandó, porque sin él no habría enlace que abrir, y que haya alguien en los dos lados, con
     * al menos un texto que no sea el artículo abierto: sin eso no hay debate (2.10.1). null si la respuesta no es el JSON pedido.
     */
    fun parse(raw: String, sources: List<SourceText>): SourceContrast? {
        val obj = AiJson.objectIn(raw) ?: return null
        val debates = obj.optJSONArray("debates") ?: return null
        val byNumber = sources.associateBy { it.number }
        fun quote(item: JSONObject): SourceQuote? =
            byNumber[item.optInt("fuente", -1)]?.let { SourceQuote(it, AiJson.quote(item, "cita")) }
        fun side(debate: JSONObject, key: String): List<ContrastSide> =
            AiJson.objects(debate.optJSONArray(key)).mapNotNull { item ->
                val argument = AiJson.text(item, "argumento")
                quote(item)?.takeIf { argument.isNotBlank() }?.let { ContrastSide(AiJson.text(item, "quien"), argument, it) }
            }.take(MAX_PER_SIDE)
        return SourceContrast(
            debates = AiJson.objects(debates).mapNotNull { item ->
                val debate = ContrastDebate(AiJson.text(item, "pregunta"), side(item, "si"), side(item, "no"))
                val others = (debate.yes + debate.no).any { it.quote.source.number != SourceText.OPEN }
                debate.takeIf { it.question.isNotBlank() && it.yes.isNotEmpty() && it.no.isNotEmpty() && others }
            }.take(MAX_DEBATES),
            factChecks = AiJson.objects(obj.optJSONArray("verificadores")).mapNotNull { item ->
                val text = AiJson.text(item, "texto")
                quote(item)?.takeIf { text.isNotBlank() && it.source.number != SourceText.OPEN }?.let { ContrastFactCheck(text, it) }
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
