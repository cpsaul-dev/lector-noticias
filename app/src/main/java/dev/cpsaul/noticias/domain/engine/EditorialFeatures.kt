package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.local.ArticleEntity
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * N8 — Exportación abierta en Markdown estándar con frontmatter YAML (compatible Obsidian/Logseq).
 */
object MarkdownExporter {

    fun exportArticle(
        article: ArticleEntity,
        feedTitle: String,
        summary: String? = article.summary
    ): String = buildString {
        val isoDate = Instant.ofEpochMilli(article.publishedAt)
            .atOffset(ZoneOffset.UTC)
            .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

        appendLine("---")
        appendLine("title: \"${escapeYaml(article.title)}\"")
        appendLine("source: \"${escapeYaml(feedTitle)}\"")
        if (!article.author.isNullOrBlank()) {
            appendLine("author: \"${escapeYaml(article.author)}\"")
        }
        appendLine("url: \"${escapeYaml(article.url)}\"")
        appendLine("published_at: \"$isoDate\"")
        if (!article.summaryOrigin.isNullOrBlank()) {
            appendLine("ai_origin: \"${escapeYaml(article.summaryOrigin.substringBefore('|'))}\"")
        }
        appendLine("tags: [pulso, news]")
        appendLine("---")
        appendLine()
        appendLine("# ${article.title}")
        appendLine()
        if (!summary.isNullOrBlank()) {
            appendLine("> **Resumen** (${article.summaryOrigin?.substringBefore('|') ?: "local"}): ${summary.trim()}")
            appendLine()
        }
        appendLine(article.contentMarkdown.trim())
    }.trimEnd() + "\n"

    private fun escapeYaml(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").trim()
}

/**
 * N3 — Comparador multi-fuente determinista en clúster:
 * identifica hechos/términos compartidos entre fuentes y ángulos únicos por medio.
 */
data class ClusterComparison(
    val primaryTitle: String,
    val sourceCount: Int,
    val sharedTerms: List<String>,
    val uniqueBySource: Map<String, List<String>>
)

object ClusterComparator {

    private val stopWords = setOf(
        "el", "la", "los", "las", "un", "una", "de", "del", "en", "y", "a", "por", "para", "con", "se", "su", "al", "es",
        "the", "of", "in", "and", "to", "for", "on", "with", "at", "by", "from", "is", "are", "that", "this", "sobre", "como"
    )

    fun compare(cluster: StoryCluster, feedTitles: Map<String, String>): ClusterComparison {
        val bySource = cluster.articles.groupBy { feedTitles[it.feedId] ?: it.author ?: it.feedId }
        val tokensPerSource = bySource.mapValues { (_, list) ->
            list.flatMap { tokenize("${it.title} ${it.contentMarkdown.take(500)}") }.toSet()
        }

        val termSourceFreq = mutableMapOf<String, Int>()
        tokensPerSource.values.forEach { tokens ->
            tokens.forEach { term -> termSourceFreq[term] = (termSourceFreq[term] ?: 0) + 1 }
        }

        val shared = termSourceFreq.entries
            .filter { it.value >= 2 }
            .sortedByDescending { it.value }
            .map { it.key }
            .take(8)

        val uniqueBySource = tokensPerSource.mapValues { (_, tokens) ->
            tokens.filter { (termSourceFreq[it] ?: 0) == 1 }.take(5)
        }

        return ClusterComparison(
            primaryTitle = cluster.primaryTitle,
            sourceCount = bySource.size,
            sharedTerms = shared,
            uniqueBySource = uniqueBySource
        )
    }

    private fun tokenize(text: String): List<String> =
        Regex("""[\p{L}\p{N}]{4,}""")
            .findAll(text.lowercase())
            .map { it.value }
            .filter { it !in stopWords }
            .toList()
}

/**
 * N4 — Q&A con cita verificada contra los párrafos originales del artículo.
 */
data class VerifiedQaResult(
    val supportingQuote: String?,
    val confidenceScore: Double
)

object VerifiedCitationMatcher {

    fun findSupportingParagraph(query: String, articleMarkdown: String): VerifiedQaResult {
        val queryTokens = tokenize(query)
        if (queryTokens.isEmpty() || articleMarkdown.isBlank()) {
            return VerifiedQaResult(supportingQuote = null, confidenceScore = 0.0)
        }

        val paragraphs = articleMarkdown
            .split(Regex("""\n\s*\n"""))
            .map { it.trim() }
            .filter { it.length >= 25 && !it.startsWith("#") }

        var bestParagraph: String? = null
        var bestScore = 0.0

        for (p in paragraphs) {
            val pTokens = tokenize(p)
            if (pTokens.isEmpty()) continue
            val overlap = queryTokens.count { it in pTokens }
            val score = overlap.toDouble() / queryTokens.size.toDouble()
            if (score > bestScore) {
                bestScore = score
                bestParagraph = p
            }
        }

        return if (bestScore >= 0.30 && bestParagraph != null) {
            VerifiedQaResult(supportingQuote = bestParagraph, confidenceScore = bestScore)
        } else {
            VerifiedQaResult(supportingQuote = null, confidenceScore = bestScore)
        }
    }

    private fun tokenize(text: String): Set<String> =
        Regex("""[\p{L}\p{N}]{4,}""")
            .findAll(text.lowercase())
            .map { it.value }
            .toSet()
}
