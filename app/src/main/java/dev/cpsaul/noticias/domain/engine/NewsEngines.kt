package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import kotlin.math.sqrt

/**
 * 10.A Motor de lectura offline completo (Readability HTML a Markdown)
 * y fallback determinista de primer párrafo (lead) y cifras clave.
 */
object ReadabilityMarkdownExtractor {

    fun htmlToMarkdown(html: String): String = htmlToMarkdown(Jsoup.parse(html))

    /** Modifica [doc]: le quita guiones, menús y avisos. */
    fun htmlToMarkdown(doc: Document): String {
        doc.select("script, style, nav, footer, iframe, aside, noscript").remove()
        // 1.13.2: menús y avisos de la web (escuchar, favoritos, compartir, suscripción…)
        PageChromeFilter.removeChrome(doc)
        val root = articleRoot(doc)
        val blocks = mutableListOf<String>()
        for (el in root.select("h1, h2, h3, p, blockquote, li")) {
            val text = el.text().trim()
            if (text.isEmpty()) continue
            when (el.tagName().lowercase()) {
                "h1" -> blocks += "# $text"
                "h2" -> blocks += "## $text"
                "h3" -> blocks += "### $text"
                "blockquote" -> blocks += "> $text"
                "li" -> blocks += "- $text"
                else -> blocks += text
            }
        }
        return if (blocks.isNotEmpty()) {
            PageChromeFilter.clean(blocks.distinct().joinToString("\n\n"))
        } else {
            root.text().trim()
        }
    }

    /**
     * El elemento con el texto de la noticia (1.42.0). Antes era el primer `<article>`, que en muchas
     * webs es la tarjeta de otra noticia: ahora, el que tiene más texto en párrafos.
     */
    private fun articleRoot(doc: Document): Element {
        val best = doc.select("article, [itemprop=articleBody]").maxByOrNull(::paragraphChars)
        val main = doc.selectFirst("main, [role=main]")
        if (best == null) return main ?: doc.body()
        // Un <article> con solo una parte (el texto va fuera o en varios trozos): el contenedor entero.
        return if (main != null && paragraphChars(best) * 2 < paragraphChars(main)) main else best
    }

    private fun paragraphChars(el: Element): Int = el.select("p").sumOf { it.text().length }

    /**
     * Extrae el primer párrafo informativo (lead) como fallback determinista (§2.1 y §4).
     */
    fun extractLeadParagraph(markdown: String): String {
        val paragraphs = markdown
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()
        return paragraphs.firstOrNull { it.length >= 40 }
            ?: paragraphs.firstOrNull()
            ?: markdown.trim().take(280)
    }

    /**
     * Extrae cifras, porcentajes y años de un texto de forma determinista offline.
     */
    fun extractKeyFigures(text: String): String {
        val regex = Regex("""\b\d+(?:[.,]\d+)?(?:\s*%|\s*millones|\s*miles|\s*€|\s*\$|\s*km|\s*años)?\b""", RegexOption.IGNORE_CASE)
        val matches = regex.findAll(text).map { it.value.trim() }.distinct().toList()
        return if (matches.isEmpty()) "Sin cifras destacadas" else matches.joinToString(" · ")
    }
}

/**
 * 2.B Story Clustering exclusivamente visual mediante TF-IDF + Similitud Coseno (< 50 ms).
 * Agrupa artículos sobre un mismo suceso sin sintetizar textos cruzados.
 */
data class StoryCluster(
    val clusterId: String,
    val primaryTitle: String,
    val articles: List<ArticleEntity>
)

object VisualStoryClusterer {

    private val stopWords = setOf(
        "el", "la", "los", "las", "un", "una", "de", "del", "en", "y", "a", "por", "para", "con", "se", "su", "al", "es",
        "the", "of", "in", "and", "to", "for", "on", "with", "at", "by", "from", "is", "are"
    )

    fun cluster(articles: List<ArticleEntity>, similarityThreshold: Double = 0.28): List<StoryCluster> {
        if (articles.isEmpty()) return emptyList()
        val tokensByArticle = articles.associate { article ->
            article.id to tokenize("${article.title} ${article.contentMarkdown.take(300)}")
        }
        val docFreq = mutableMapOf<String, Int>()
        tokensByArticle.values.forEach { tokens ->
            tokens.keys.forEach { term -> docFreq[term] = (docFreq[term] ?: 0) + 1 }
        }
        val n = articles.size.toDouble()
        val vectors = tokensByArticle.mapValues { (_, tf) ->
            tf.mapValues { (term, count) ->
                val df = (docFreq[term] ?: 1).toDouble()
                count * (kotlin.math.ln((n + 1.0) / (df + 1.0)) + 1.0)
            }
        }

        val assigned = mutableSetOf<String>()
        val clusters = mutableListOf<StoryCluster>()

        for (anchor in articles) {
            if (!assigned.add(anchor.id)) continue
            val group = mutableListOf(anchor)
            val anchorVec = vectors[anchor.id].orEmpty()
            for (candidate in articles) {
                if (candidate.id in assigned) continue
                val sameTimeline = anchor.timelineId != null && anchor.timelineId == candidate.timelineId
                val sim = cosineSimilarity(anchorVec, vectors[candidate.id].orEmpty())
                if (sameTimeline || sim >= similarityThreshold) {
                    assigned.add(candidate.id)
                    group += candidate
                }
            }
            clusters += StoryCluster(
                clusterId = anchor.timelineId ?: "cluster-${anchor.id}",
                primaryTitle = anchor.title,
                articles = group.sortedByDescending { it.publishedAt }
            )
        }
        return clusters
    }

    private fun tokenize(text: String): Map<String, Int> {
        val counts = mutableMapOf<String, Int>()
        Regex("""[\p{L}\p{N}]{3,}""").findAll(text.lowercase()).forEach { match ->
            val word = match.value
            if (word !in stopWords) {
                counts[word] = (counts[word] ?: 0) + 1
            }
        }
        return counts
    }

    internal fun cosineSimilarity(a: Map<String, Double>, b: Map<String, Double>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var dot = 0.0
        for ((k, v) in a) {
            val bv = b[k] ?: continue
            dot += v * bv
        }
        if (dot == 0.0) return 0.0
        val normA = sqrt(a.values.sumOf { it * it })
        val normB = sqrt(b.values.sumOf { it * it })
        return if (normA == 0.0 || normB == 0.0) 0.0 else dot / (normA * normB)
    }
}

/**
 * 3.A Reconstrucción de cronología dinámica para eventos en desarrollo (`timeline_id`).
 */
object TimelineReconstructor {
    fun buildChronology(articles: List<ArticleEntity>, timelineId: String): List<ArticleEntity> =
        articles
            .filter { it.timelineId == timelineId }
            .sortedBy { it.publishedAt }
}

/**
 * 9.A Modo Edición / Briefing Diario (Anti-Doomscrolling):
 * Selecciona entre 5 y 7 artículos clave al día priorizando diversidad de feeds y artículos no leídos.
 */
object DailyBriefingSelector {
    const val MIN_BRIEFING_ITEMS = 5
    const val MAX_BRIEFING_ITEMS = 7

    fun selectBriefing(
        articles: List<ArticleEntity>,
        maxItems: Int = MAX_BRIEFING_ITEMS
    ): List<ArticleEntity> = selectRanked(articles.sortedByDescending { score(it) }, maxItems)

    /** Aplica el tope y la diversidad por feed a una lista ya ordenada por relevancia. */
    fun selectRanked(
        ranked: List<ArticleEntity>,
        maxItems: Int = MAX_BRIEFING_ITEMS
    ): List<ArticleEntity> {
        val cap = maxItems.coerceIn(MIN_BRIEFING_ITEMS, MAX_BRIEFING_ITEMS)
        if (ranked.size <= cap) return ranked

        val selected = mutableListOf<ArticleEntity>()
        val seenFeeds = mutableSetOf<String>()

        // Primera pasada: diversidad por feed
        for (article in ranked) {
            if (selected.size >= cap) break
            if (seenFeeds.add(article.feedId)) {
                selected += article
            }
        }
        // Segunda pasada: completar hasta el tope de la edición diaria
        for (article in ranked) {
            if (selected.size >= cap) break
            if (article !in selected) {
                selected += article
            }
        }
        return selected
    }

    internal fun score(article: ArticleEntity): Long {
        val unreadBonus = if (!article.isRead) 900_000L else 0L
        return baseScore(article) + unreadBonus
    }

    /** Puntuación sin el estado de lectura: estable aunque el usuario lea el artículo. */
    internal fun baseScore(article: ArticleEntity): Long {
        // 1.26.0: el largo entero, aunque la lista traiga el cuerpo recortado.
        val lengthBonus = (dev.cpsaul.noticias.data.local.ArticleBodies.fullLength(article).coerceAtMost(4_000) * 500).toLong()
        return article.publishedAt + lengthBonus
    }
}

/**
 * §3 Verificación local de afirmaciones contra catálogo offline Schema.org `ClaimReview`
 * (Data Commons / ClaimReview Project / Full Fact).
 */
data class ClaimReviewEntry(
    val id: String,
    val claimText: String,
    val ratingLabel: String,
    val publisherName: String,
    val reviewUrl: String,
    val sourceProvider: String = "ClaimReview",
    val publishedDate: String? = null
) {
    /** Veredicto solo si viene de ClaimReview; si no, es una «verificación relacionada». */
    val verdict: String?
        get() = ratingLabel.trim().takeIf { it.isNotBlank() && it !in NO_VERDICT_LABELS }

    companion object {
        val NO_VERDICT_LABELS = setOf("Verificado", "Verificación publicada")
    }
}

object ClaimReviewMatcher {
    private val stopWords = setOf(
        "el", "la", "los", "las", "un", "una", "unos", "unas", "de", "del", "en", "y", "o", "a",
        "por", "para", "con", "sin", "sobre", "entre", "desde", "hasta", "se", "su", "sus", "al",
        "es", "son", "fue", "han", "que", "como", "mas", "pero", "este", "esta", "estos", "estas",
        "esto", "eso", "esos", "esas", "ese", "esa", "tras", "ante", "contra", "segun", "porque",
        "cuando", "donde", "todo", "todos", "toda", "todas", "otro", "otra", "otros", "otras",
        "tiene", "tienen", "puede", "hace", "dice", "dijo", "haya", "habia", "sido", "estan",
        "the", "of", "in", "and", "or", "to", "for", "on", "with", "at", "by", "from", "is", "are", "that", "this",
        "what", "about", "have", "says", "said", "does", "were", "been",
        "eine", "einen", "einem", "einer", "eines", "nicht", "kein", "keine", "keinen", "wird", "werden", "wurde", "wurden",
        "sind", "haben", "hatte", "sich", "auch", "nach", "uber", "oder", "aber", "dass", "dieser", "diese", "dieses", "diesem",
        "durch", "gegen", "ohne", "beim", "noch", "mehr", "doch", "soll", "sollen", "kann", "konnen", "seit", "unter", "zwischen"
    )

    /** Palabras que delatan un titular en alemán, donde todos los sustantivos van en mayúscula. */
    private val germanMarkers = Regex("""(?i)\b(der|das|den|dem|und|nicht|ist|von|mit|für|kein|keine|keinen|wurde|wird|ein|eine|einen|auf|zu|im|sind|haben|hat)\b""")

    /**
     * Palabras propias del formato de una verificación («No, este vídeo no muestra…»). Aparecen en
     * casi todos los titulares de Maldita, Newtral o Full Fact y no dicen nada del tema concreto.
     */
    private val factCheckBoilerplate = setOf(
        "bulo", "bulos", "falso", "falsa", "falsos", "falsas", "real", "reales", "imagen", "imagenes",
        "video", "videos", "foto", "fotos", "fotografia", "fotografias", "muestra", "muestran",
        "circula", "circulan", "mensaje", "mensajes", "sabemos", "verificacion", "verificado",
        "desinformacion", "desinformaciones", "contexto", "captura", "supuesto",
        "supuesta", "supuestamente", "afirma", "afirmacion", "asegura", "claim", "claims", "false",
        "fake", "image", "shows", "viral",
        "faktencheck", "falsch", "falsche", "behauptung", "behauptungen", "falschbehauptung", "falschmeldung", "zeigt", "bild",
        "angeblich", "angebliche", "irrefuhrend", "umlauf", "kursiert"
    )

    private val genericHubPrefixes = listOf(
        "bulos, desinformaciones y contexto sobre",
        "bulos y desinformaciones sobre",
        "bulos sobre",
        "desinformaciones sobre",
        "recopilacion de bulos",
        "todo lo que sabemos sobre",
        "todo sobre",
        "lo que sabemos sobre",
        "preguntas y respuestas sobre",
        "las claves de",
        "minuto a minuto"
    )

    /** Rutas de páginas de etiqueta, autor, sección o búsqueda: no son una verificación concreta. */
    private val hubPathSegments = setOf(
        "tag", "tags", "temas", "tema", "etiqueta", "etiquetas", "category", "categoria", "categorias",
        "autor", "autores", "author", "search", "buscar", "busqueda", "topics", "topic", "personajes", "page"
    )

    private const val MIN_SCORE = 0.60
    private const val MIN_TOPIC_SCORE = 0.50

    /** Parte de las palabras del tema que tienen que estar juntas en una misma frase del artículo. */
    private const val MIN_SENTENCE_SCORE = 0.60

    /**
     * Cruza un artículo con el catálogo. Una verificación solo cuenta si coincide en el tema, no solo en
     * los nombres propios: «Feijóo» en el artículo no basta para enlazar cualquier verificación sobre Feijóo.
     * Además se descartan las páginas recopilatorias y las que no enlazan a una verificación concreta.
     */
    fun findMatchingClaims(articleText: String, catalog: List<ClaimReviewEntry>): List<ClaimReviewEntry> {
        if (articleText.isBlank() || catalog.isEmpty()) return emptyList()
        val articleTokens = normalizeTokens(articleText)
        if (articleTokens.isEmpty()) return emptyList()
        val sentences = sentencesOf(articleText).map(::normalizeTokens)

        return catalog
            .mapNotNull { entry ->
                if (isGenericHubTitle(entry.claimText)) return@mapNotNull null
                if (!isSpecificReviewUrl(entry.reviewUrl)) return@mapNotNull null
                val claimTokens = normalizeTokens(entry.claimText)
                if (claimTokens.isEmpty()) return@mapNotNull null
                val overlap = claimTokens.count { it in articleTokens }
                val score = overlap.toDouble() / claimTokens.size.toDouble()
                val minOverlap = minOf(4, claimTokens.size)
                if (score < MIN_SCORE || overlap < minOverlap) return@mapNotNull null

                // Tema: palabras de la afirmación que no son nombres propios ni muletillas de verificación.
                // En alemán los sustantivos comunes también van en mayúscula: no se pueden apartar los nombres
                // propios, así que se piden tres palabras del tema en vez de dos.
                val german = germanMarkers.containsMatchIn(entry.claimText)
                val names = if (german) emptySet() else properNameTokens(entry.claimText)
                val topicTokens = claimTokens - names - factCheckBoilerplate
                if (topicTokens.isEmpty()) return@mapNotNull null
                val topicOverlap = topicTokens.count { it in articleTokens }
                if (german && topicOverlap < 3) return@mapNotNull null
                val topicScore = topicOverlap.toDouble() / topicTokens.size.toDouble()
                if (topicOverlap < minOf(2, topicTokens.size) || topicScore < MIN_TOPIC_SCORE) {
                    return@mapNotNull null
                }
                // 2.10.0 (Saúl): palabras sueltas repartidas por un artículo largo no son el mismo tema. Las de
                // la afirmación tienen que coincidir en una frase, que es donde se enseña la nota.
                val together = sentences.maxOfOrNull { sentence -> topicTokens.count { it in sentence } } ?: 0
                if (together < minOf(2, topicTokens.size) || together < topicTokens.size * MIN_SENTENCE_SCORE) {
                    return@mapNotNull null
                }
                entry to (score + topicScore)
            }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    /**
     * La frase del artículo que más se parece a la afirmación verificada, para que el usuario juzgue
     * si de verdad hablan de lo mismo. Null si ninguna comparte al menos dos palabras con ella.
     */
    fun bestMatchingSentence(claimText: String, articleText: String): String? {
        val claimTokens = normalizeTokens(claimText)
        if (claimTokens.isEmpty()) return null
        return sentencesOf(articleText)
            .map { it to normalizeTokens(it).count { token -> token in claimTokens } }
            .filter { it.second >= 2 }
            .maxByOrNull { it.second }
            ?.first
    }

    /** Ordena por palabras en común con el artículo, sin quitar ninguna: solo decide cuáles caben en un prompt. */
    fun closestFirst(articleText: String, claims: List<ClaimReviewEntry>): List<ClaimReviewEntry> {
        val articleTokens = normalizeTokens(articleText)
        return claims.sortedByDescending { computeMatchScore(articleTokens, it.claimText) }
    }

    private fun sentencesOf(articleText: String): List<String> {
        val plain = articleText
            .replace(Regex("""!\[[^\]]*]\([^)]*\)"""), " ")
            .replace(Regex("""\[([^\]]*)]\([^)]*\)"""), "$1")
            .replace(Regex("""(?m)^\s{0,3}(#{1,6}|>|[-*+])\s+"""), "")
            .replace(Regex("""[*_`]+"""), "")
        return plain.split(Regex("""(?<=[.!?…])\s+|\n+"""))
            .map { it.trim() }
            .filter { it.length in 20..400 }
    }

    private fun isGenericHubTitle(claimText: String): Boolean {
        val normalized = stripAccents(claimText.trim().lowercase())
        return genericHubPrefixes.any { normalized.startsWith(it) }
    }

    /**
     * `true` si la URL apunta a una pieza concreta. Descarta portadas, páginas de etiqueta/tema
     * (p. ej. `maldita.es/tag/feijoo`), de autor y de búsqueda (`?s=`, `/buscar`).
     */
    fun isSpecificReviewUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
            return false
        }
        val afterScheme = trimmed.substringAfter("://")
        val query = afterScheme.substringAfter('?', "")
        if (query.split('&').any { it.substringBefore('=').lowercase() in setOf("s", "q", "query", "search", "tag") }) {
            return false
        }
        val path = afterScheme.substringAfter('/', "").substringBefore('?').substringBefore('#')
        val segments = path.split('/').filter { it.isNotBlank() }.map { stripAccents(it.lowercase()) }
        if (segments.isEmpty()) return false
        return segments.none { it in hubPathSegments }
    }

    internal fun computeMatchScore(articleTokens: Set<String>, claimText: String): Double {
        val claimTokens = normalizeTokens(claimText)
        if (claimTokens.isEmpty()) return 0.0
        val overlap = claimTokens.count { it in articleTokens }
        return overlap.toDouble() / claimTokens.size.toDouble()
    }

    internal fun normalizeTokens(text: String): Set<String> {
        return Regex("""[a-z0-9]{4,}""")
            .findAll(stripAccents(text.lowercase()))
            .map { it.value }
            .filter { it !in stopWords }
            .toSet()
    }

    /**
     * Palabras que en la afirmación solo aparecen con mayúscula fuera de inicio de frase:
     * nombres de personas, partidos o lugares («Feijóo», «PSOE», «Moncloa»).
     */
    internal fun properNameTokens(text: String): Set<String> {
        val capitalized = mutableSetOf<String>()
        val lowercase = mutableSetOf<String>()
        val words = Regex("""[\p{L}\p{N}]+""").findAll(text).toList()
        words.forEachIndexed { index, match ->
            val word = match.value
            val token = stripAccents(word.lowercase())
            val before = text.substring(0, match.range.first).trimEnd()
            val sentenceStart = before.isEmpty() || before.last() in ".:;!?¿¡\"«“'(—-"
            // Al inicio de frase la mayúscula no dice nada, salvo que siga otro nombre («Alberto Núñez…»).
            val startsName = sentenceStart && words.getOrNull(index + 1)?.let { next ->
                next.value.first().isUpperCase() && text.substring(match.range.last + 1, next.range.first).isBlank()
            } == true
            when {
                word.first().isUpperCase() && (!sentenceStart || startsName) -> capitalized += token
                word.first().isLowerCase() -> lowercase += token
            }
        }
        return capitalized - lowercase
    }

    private fun stripAccents(text: String): String =
        java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
}

