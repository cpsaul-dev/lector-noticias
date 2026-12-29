package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.remote.WebNewsSearch
import dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

/** Un enlace que dio un buscador. Solo sirve para bajar la página: nunca es una fuente por sí mismo. */
data class WebLink(val url: String, val title: String = "")

/** Lo que se le pide a la IA cuando es ella la que busca. No lleva el texto del artículo. */
data class WebSearchQuery(
    val question: String,
    val articleTitle: String,
    val previousQuestions: List<String> = emptyList(),
    val outputLanguageCode: String = AITaskType.DEFAULT_OUTPUT_LANGUAGE
)

/** Una página que la app ha descargado y leído: lo único que cuenta como fuente fuera del artículo. */
data class WebPage(
    val url: String,
    val outlet: String,
    val title: String,
    val text: String,
    /** 0 si la página no dice su fecha. */
    val publishedAt: Long = 0L
)

/** Una frase de la respuesta, con la página que la respalda y su cita literal ya comprobada. */
data class WebPoint(val text: String, val quote: String, val page: WebPage)

enum class WebAskStatus {
    ANSWERED,

    /** Ninguna página responde a la pregunta. */
    NOT_FOUND,

    /** La IA respondió, pero nada de lo que dijo está en las páginas: no se enseña. */
    UNVERIFIED,

    /** La IA no devolvió el JSON pedido. */
    UNUSABLE,

    /** La búsqueda falló (sin red, sin permiso…): [WebAnswer.error] dice por qué. */
    FAILED
}

/** Lo que se enseña en la burbuja «Fuera del artículo». */
data class WebAnswer(
    val status: WebAskStatus,
    val points: List<WebPoint> = emptyList(),
    /** Frases que se quitaron porque no se pudieron comprobar en su página. */
    val dropped: Int = 0,
    /** Páginas leídas, para dejar los enlaces cuando no hay respuesta. */
    val pages: List<WebPage> = emptyList(),
    val error: String? = null,
    val origin: ExecutionTarget? = null
) {
    /** Todo lo que se enseña viene de un solo medio: se dice. */
    val singleOutlet: Boolean
        get() = points.isNotEmpty() && points.mapNotNull { WebNewsSearch.domainOf(it.page.url) }.distinct().size == 1
}

/**
 * «Buscar también fuera» (2.3.0, Saúl): preguntas que el artículo no responde. El buscador (ChatGPT, o
 * Google News y Wikipedia con AiHub) solo da enlaces; la app baja las páginas, la IA responde solo con
 * esos textos y cada frase lleva su cita. La app comprueba sin IA, frase a frase, que la cita esté en
 * esa página y que la frase no traiga cifras, nombres ni etiquetas que no estén en su párrafo. La que
 * no pasa se quita.
 */
object WebQuestions {
    const val MAX_PAGES = 4
    const val MAX_POINTS = 4

    /** Tope por página con ChatGPT; con AiHub las páginas se reparten lo que cabe en el modelo del móvil. */
    const val CLOUD_CHARS_PER_PAGE = 5_000
    const val LOCAL_TOTAL_CHARS = 6_800

    fun parse(raw: String, pages: List<WebPage>, outputLanguage: String): WebAnswer {
        val obj = runCatching {
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start < 0 || end <= start) null else JSONObject(raw.substring(start, end + 1))
        }.getOrNull()
        val array = obj?.optJSONArray("puntos") ?: return WebAnswer(WebAskStatus.UNUSABLE, pages = pages)
        val candidates = (0 until array.length()).mapNotNull { array.optJSONObject(it) }
            .filter { it.optString("texto").isNotBlank() }
        if (candidates.isEmpty()) return WebAnswer(WebAskStatus.NOT_FOUND, pages = pages)
        val points = candidates.mapNotNull { checkedPoint(it, pages, outputLanguage) }.distinctBy { it.text }
        return WebAnswer(
            status = if (points.isEmpty()) WebAskStatus.UNVERIFIED else WebAskStatus.ANSWERED,
            points = points.take(MAX_POINTS),
            dropped = candidates.size - points.size,
            pages = pages
        )
    }

    private fun checkedPoint(item: JSONObject, pages: List<WebPage>, outputLanguage: String): WebPoint? {
        val page = pages.getOrNull(item.optInt("fuente", 0) - 1) ?: return null
        val text = item.optString("texto").trim()
        val quote = item.optString("cita").trim().trim('"', '«', '»', '“', '”', '„').trim()
        // La cita tiene que estar en el texto de la página, no en su titular ni en otra página.
        if (!QuoteMatcher.appearsIn(quote, page.text)) return null
        val paragraph = QuoteMatcher.paragraphOf(quote, page.text) ?: return null
        val report = GroundingChecker.check(
            output = text,
            sources = listOf(page.title, paragraph),
            checkNames = GroundingChecker.namesComparable(outputLanguage, UnicodeTextTokenizer.detectLanguage(page.text)),
            outputLanguage = outputLanguage
        )
        if (!report.isGrounded) return null
        val sameLanguage = UnicodeTextTokenizer.detectLanguage(page.text) == outputLanguage.lowercase().take(2)
        if (sameLanguage && !EvidenceCheck.answers(text, listOf(page.title, paragraph), listOf(EvidenceCheck.citedSentence(quote, paragraph)))) return null
        return WebPoint(text, quote, page)
    }

    /**
     * Los párrafos de la página que más tienen que ver con la pregunta, en su orden, hasta [maxChars].
     * El primero va siempre: suele decir de quién o de qué se habla.
     */
    fun excerpt(text: String, keywords: List<String>, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val paragraphs = text.split(Regex("""\n\s*\n""")).filter { it.isNotBlank() }
        val byRelevance = paragraphs.indices.sortedWith(
            compareByDescending<Int> { it == 0 }
                .thenByDescending { i -> WebNewsSearch.countKeywords(keywords, paragraphs[i]) }
                .thenBy { it }
        )
        val chosen = sortedSetOf<Int>()
        var used = 0
        for (i in byRelevance) {
            val size = paragraphs[i].length + 2
            if (used + size > maxChars) continue
            chosen += i
            used += size
        }
        if (chosen.isEmpty()) return PromptData.smartTruncate(paragraphs.firstOrNull().orEmpty(), maxChars)
        return chosen.joinToString("\n\n") { paragraphs[it] }
    }

    /** La pregunta en Google, para quien quiera seguir buscando en el navegador. */
    fun googleUrl(question: String, articleTitle: String): String =
        "https://www.google.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", WebNewsSearch.questionQuery(question, articleTitle).ifBlank { question })
            .build().toString()
}
