package dev.cpsaul.noticias.ai

import java.time.Instant
import java.time.ZoneId

/** Una noticia elegida por la IA: el titular, el medio, la fecha y el enlace son suyos; [text], de la IA. */
data class RelatedItem(val source: SourceText, val text: String)

data class RelatedNews(
    /** Sucesos que llevan hasta la noticia abierta, del más antiguo al más nuevo. Vacía si no dan para una línea. */
    val timeline: List<RelatedItem>,
    /** Otras noticias relacionadas, en el orden de la IA. */
    val items: List<RelatedItem>,
    /** Falló la búsqueda en internet: solo noticias guardadas en la app. */
    val webFailed: Boolean = false,
    val origin: ExecutionTarget? = null
) {
    val isEmpty: Boolean get() = timeline.isEmpty() && items.isEmpty()
}

/**
 * «Contexto» (2.10.0, Saúl): noticias relacionadas siempre, y encima una línea temporal solo si hay sucesos para
 * ella. La app busca en internet y entre las guardadas y se lo manda todo a la IA con las instrucciones; la IA
 * elige, ordena y dice qué aporta cada una. La app no lo comprueba: separa a la vista lo que escribe la IA del
 * titular y el enlace del medio.
 */
object RelatedNewsBuilder {

    const val MAX_ITEMS = 5
    const val MAX_STEPS = 6

    /** Con menos sucesos, o casi todos del mismo día, no hay línea temporal (Saúl, 29 de diciembre). */
    const val MIN_STEPS = 3

    /**
     * Pone a cada elegida su noticia. Los sucesos que no llegan para una línea temporal pasan a la lista de
     * relacionadas. null si la respuesta no es el JSON pedido.
     */
    fun parse(raw: String, sources: List<SourceText>, zone: ZoneId = ZoneId.systemDefault()): RelatedNews? {
        val obj = AiJson.objectIn(raw) ?: return null
        if (!obj.has("antecedentes") && !obj.has("relacionadas")) return null
        val byNumber = sources.filter { it.number != SourceText.OPEN }.associateBy { it.number }
        fun read(key: String) = AiJson.objects(obj.optJSONArray(key)).mapNotNull { item ->
            byNumber[item.optInt("fuente", -1)]?.let { RelatedItem(it, AiJson.text(item, "texto")) }
        }.distinctBy { it.source.number }
        val steps = read("antecedentes").take(MAX_STEPS).sortedBy { it.source.publishedAt }
        val days = steps.map { Instant.ofEpochMilli(it.source.publishedAt).atZone(zone).toLocalDate() }.distinct().size
        val timeline = if (days >= MIN_STEPS) steps else emptyList()
        val used = timeline.map { it.source.number }.toSet()
        val items = ((if (timeline.isEmpty()) steps else emptyList()) + read("relacionadas"))
            .distinctBy { it.source.number }.filter { it.source.number !in used }.take(MAX_ITEMS)
        return RelatedNews(timeline, items)
    }
}
