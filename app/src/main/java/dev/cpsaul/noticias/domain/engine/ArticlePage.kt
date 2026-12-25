package dev.cpsaul.noticias.domain.engine

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/**
 * Texto de un artículo sacado de su página web (1.42.0), sin ejecutar JavaScript.
 *
 * Muchos medios pintan parte del texto con JavaScript («Seguir leyendo»), pero mandan el artículo
 * entero en los datos estructurados de la página (schema.org `articleBody`), que es lo que leen los
 * buscadores. Se comparan los dos y se usa el más completo.
 *
 * Si el medio marca la noticia como solo para suscriptores (`isAccessibleForFree: false`), no se
 * usa ese otro texto: Pulse enseña lo mismo que la web y lo marca como extracto.
 */
data class ArticlePage(
    val markdown: String,
    /** El medio dice que la noticia no es de acceso libre. */
    val subscribersOnly: Boolean
) {
    companion object {
        /** El texto de los datos estructurados tiene que ser bastante más largo para preferirlo. */
        private const val MIN_GAIN = 1.15

        /** Párrafos que se forman con frases cuando los datos estructurados vienen de corrido. */
        private const val PARAGRAPH_CHARS = 420

        private val articleTypes = setOf(
            "article", "newsarticle", "reportagenewsarticle", "analysisnewsarticle", "opinionnewsarticle",
            "reviewnewsarticle", "backgroundnewsarticle", "blogposting", "liveblogposting", "report"
        )
        private val sentenceEnd = Regex("""(?<=[.!?…][»”"’)]?)\s+(?=[\p{Lu}¿¡«“"„])""")

        fun extract(html: String): ArticlePage {
            val doc = Jsoup.parse(html)
            val data = structuredArticles(doc)
            val subscribersOnly = data.any { isFalse(it.opt("isAccessibleForFree")) }
            val fromHtml = ReadabilityMarkdownExtractor.htmlToMarkdown(doc)
            if (subscribersOnly) return ArticlePage(fromHtml, true)
            val body = data.mapNotNull { it.optString("articleBody").takeIf(String::isNotBlank) }
                .map(::bodyToMarkdown)
                .maxByOrNull { it.length }
                .orEmpty()
            val useBody = body.length >= MIN_BODY && body.length > fromHtml.length * MIN_GAIN
            return ArticlePage(if (useBody) body else fromHtml, false)
        }

        private val longWord = Regex("""\p{L}{5,}""")

        /**
         * ¿Habla [pageText] de lo mismo que el extracto del feed? Evita guardar como artículo una pantalla
         * de cookies, la portada del medio u otra noticia.
         */
        fun covers(pageText: String, excerpt: String): Boolean {
            val words = longWord.findAll(excerpt.lowercase()).mapTo(HashSet()) { it.value }
            if (words.isEmpty()) return true
            val inPage = longWord.findAll(pageText.lowercase()).mapTo(HashSet()) { it.value }
            return words.count { it in inPage } * 100 >= words.size * 30
        }

        /** Menos que esto en `articleBody` suele ser la entradilla, no el artículo. */
        private const val MIN_BODY = 400

        private fun bodyToMarkdown(raw: String): String {
            // Algunos medios meten HTML en el campo.
            if (Regex("""</?(p|br|h2|h3)\b""", RegexOption.IGNORE_CASE).containsMatchIn(raw)) {
                return ReadabilityMarkdownExtractor.htmlToMarkdown(raw)
            }
            val text = org.jsoup.parser.Parser.unescapeEntities(raw, false).replace('\u00A0', ' ')
            val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val paragraphs = if (lines.size > 1) lines else lines.flatMap(::groupSentences)
            return PageChromeFilter.clean(paragraphs.joinToString("\n\n"))
        }

        private fun groupSentences(text: String): List<String> {
            val out = mutableListOf<String>()
            val current = StringBuilder()
            for (sentence in text.split(sentenceEnd)) {
                if (current.isNotEmpty()) current.append(' ')
                current.append(sentence.trim())
                if (current.length >= PARAGRAPH_CHARS) {
                    out += current.toString()
                    current.clear()
                }
            }
            if (current.isNotEmpty()) out += current.toString()
            return out
        }

        private fun structuredArticles(doc: Document): List<JSONObject> =
            doc.select("script[type*=ld+json]").flatMap { script ->
                val text = script.data().trim()
                val node: Any? = runCatching {
                    if (text.startsWith("[")) JSONArray(text) else JSONObject(text)
                }.getOrNull()
                mutableListOf<JSONObject>().also { collect(node, it, 0) }
            }

        private fun collect(node: Any?, into: MutableList<JSONObject>, depth: Int) {
            if (depth > 4) return
            when (node) {
                is JSONArray -> for (i in 0 until node.length()) collect(node.opt(i), into, depth + 1)
                is JSONObject -> {
                    if (isArticle(node.opt("@type"))) into += node
                    collect(node.opt("@graph"), into, depth + 1)
                    collect(node.opt("mainEntity"), into, depth + 1)
                }
            }
        }

        private fun isArticle(type: Any?): Boolean = when (type) {
            is String -> type.substringAfterLast('/').lowercase() in articleTypes
            is JSONArray -> (0 until type.length()).any { isArticle(type.opt(it)) }
            else -> false
        }

        private fun isFalse(value: Any?): Boolean = when (value) {
            is Boolean -> !value
            is String -> value.substringAfterLast('/').equals("false", ignoreCase = true)
            else -> false
        }
    }
}
