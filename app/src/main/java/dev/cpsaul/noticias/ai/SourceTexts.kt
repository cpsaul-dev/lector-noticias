package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.remote.WebNewsSearch
import dev.cpsaul.noticias.domain.engine.ClaimReviewEntry
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/**
 * Un texto que se manda a la IA en «Contrastar» y «Contexto», con su número [n]. El [OPEN] es el artículo
 * abierto. Medio, fecha y enlace los pone la app: la IA solo dice de qué número sale cada cosa.
 */
data class SourceText(
    val number: Int,
    val outlet: String,
    val title: String,
    /** Vacío si solo se tiene el titular. */
    val text: String,
    val url: String,
    val publishedAt: Long,
    /** El artículo guardado, para abrirlo dentro de la app; null si se abre en el navegador. */
    val saved: ArticleEntity? = null,
    val isFactCheck: Boolean = false,
    /** Veredicto que publica el verificador, si lo publica. */
    val verdict: String? = null
) {
    companion object {
        const val OPEN = 1

        fun of(number: Int, article: ArticleEntity, outlet: String) = SourceText(
            number = number,
            outlet = outlet.trim(),
            title = article.title.trim(),
            text = plainText(article.contentMarkdown),
            url = article.url,
            publishedAt = article.publishedAt,
            saved = article.takeUnless(WebNewsSearch::isWebArticle)
        )

        fun of(number: Int, claim: ClaimReviewEntry) = SourceText(
            number = number,
            outlet = claim.publisherName,
            title = claim.claimText.trim(),
            text = "",
            url = claim.reviewUrl,
            publishedAt = claim.publishedDate?.take(10)?.let { day ->
                runCatching { Instant.parse("${day}T12:00:00Z").toEpochMilli() }.getOrNull()
            } ?: 0L,
            isFactCheck = true,
            verdict = claim.verdict
        )

        internal fun plainText(markdown: String): String =
            markdown
                .replace(Regex("""!\[[^\]]*]\([^)]*\)"""), " ")
                .replace(Regex("""\[([^\]]*)]\([^)]*\)"""), "$1")
                .replace(Regex("""(?m)^\s{0,3}(#{1,6}|>|[-*+])\s+"""), "")
                .replace(Regex("""[*_`]+"""), "")
                .replace(Regex("""[ \t]+"""), " ")
                .replace(Regex("""\n{2,}"""), "\n")
                .trim()
    }
}

/** De dónde sale una frase de la IA. Sin [text] se enseña el titular de ese medio, tal cual. */
data class SourceQuote(val source: SourceText, val text: String?)

/** Una búsqueda que propone la IA después de leer el artículo. */
data class PlannedSearch(
    val query: String,
    val language: String,
    /** País de la prensa en la que se busca («IN»); null para el habitual de ese idioma. */
    val country: String? = null
)

/** Qué hay que buscar para «Contrastar» o «Contexto». [factCheckQuery] es para las webs de los verificadores. */
data class SearchPlan(val searches: List<PlannedSearch>, val factCheckQuery: String) {
    companion object {
        const val MAX_SEARCHES = 4
        private const val MAX_QUERY_CHARS = 120
        private val LANGUAGES = setOf("es", "en", "de", "fr")

        /** null si la respuesta no trae ninguna búsqueda. */
        fun parse(raw: String, articleLanguage: String): SearchPlan? {
            val obj = AiJson.objectIn(raw) ?: return null
            val searches = AiJson.objects(obj.optJSONArray("busquedas")).mapNotNull { item ->
                val query = clean(item.optString("texto"))
                val language = item.optString("idioma").lowercase().take(2)
                val country = AiJson.text(item, "pais").uppercase().takeIf { it.length == 2 }
                if (query.isBlank()) null else PlannedSearch(query, language.takeIf { it in LANGUAGES } ?: articleLanguage, country)
            }.distinct().take(MAX_SEARCHES)
            if (searches.isEmpty()) return null
            return SearchPlan(searches, clean(obj.optString("verificadores")).ifBlank { searches.first().query })
        }

        /** Si la IA no da búsquedas que se puedan leer, se busca por el titular. */
        fun byHeadline(title: String, articleLanguage: String): SearchPlan =
            clean(title).let { SearchPlan(listOf(PlannedSearch(it, articleLanguage)), it) }

        /** Sin comillas ni operadores del buscador: las fechas y las webs las pone la app. */
        private fun clean(query: String): String =
            query.replace(Regex("""(?i)\b(site|before|after|when|intitle|inurl):\S*"""), " ")
                .replace(Regex("""["«»“”()]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .take(MAX_QUERY_CHARS)
    }
}

/** Lectura de las respuestas en JSON de la IA. */
internal object AiJson {
    fun objectIn(raw: String): JSONObject? = runCatching {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) null else JSONObject(raw.substring(start, end + 1))
    }.getOrNull()

    fun objects(array: JSONArray?): List<JSONObject> =
        if (array == null) emptyList() else (0 until array.length()).mapNotNull { array.optJSONObject(it) }

    fun text(item: JSONObject, key: String): String = if (item.isNull(key)) "" else item.optString(key).trim()

    /** La cita sin las comillas que la rodean entera (las de dentro se quedan); null si no hay. */
    fun quote(item: JSONObject, key: String): String? {
        val text = text(item, key)
        val inner = QUOTE_PAIRS.firstOrNull { (open, close) ->
            text.length > 2 && text.first() == open && text.last() == close && text.drop(1).dropLast(1).none { it == open || it == close }
        }?.let { text.drop(1).dropLast(1).trim() }
        return (inner ?: text).takeIf { it.isNotEmpty() }
    }

    private val QUOTE_PAIRS = listOf('"' to '"', '«' to '»', '“' to '”', '„' to '“')
}
