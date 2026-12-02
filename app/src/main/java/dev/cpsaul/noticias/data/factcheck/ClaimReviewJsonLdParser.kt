package dev.cpsaul.noticias.data.factcheck

import dev.cpsaul.noticias.data.local.ClaimReviewEntity
import dev.cpsaul.noticias.domain.engine.ClaimReviewMatcher
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.security.MessageDigest

/**
 * Parser de documentos Schema.org `ClaimReview` en JSON-LD (Data Commons, ClaimReview Project
 * y bloques `<script type="application/ld+json">` embebidos en páginas de verificadores IFCN).
 */
object ClaimReviewJsonLdParser {

    /**
     * Extrae todos los bloques `<script type="application/ld+json">` con Schema.org `ClaimReview`
     * de un documento HTML real (p. ej. Full Fact, Maldita.es, Newtral, Chequeado).
     */
    fun extractFromHtml(
        html: String,
        sourceProvider: String,
        fallbackUrl: String = "",
        nowMillis: Long = System.currentTimeMillis()
    ): List<ClaimReviewEntity> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parse(html)
        val scripts = doc.select("script[type=application/ld+json]")
        val extracted = mutableListOf<ClaimReviewEntity>()
        for (script in scripts) {
            val rawJson = script.data().trim().ifBlank { script.html().trim() }
            if (rawJson.isBlank() || !rawJson.contains("ClaimReview", ignoreCase = true)) continue
            runCatching {
                extracted += parse(
                    jsonText = rawJson,
                    sourceProvider = sourceProvider,
                    fallbackUrl = fallbackUrl,
                    nowMillis = nowMillis
                )
            }
        }
        return extracted.distinctBy { it.id }
    }

    fun extractVerdictFromHtml(html: String): String? {
        if (html.isBlank()) return null
        val fromJsonLd = extractFromHtml(html, sourceProvider = "").firstOrNull()?.ratingLabel
        if (!fromJsonLd.isNullOrBlank() && fromJsonLd != "Verificado") {
            return fromJsonLd
        }
        val doc = Jsoup.parse(html)

        // 1. Metadatos explícitos (meta[name=verdict], article:tag, keywords)
        val metaCandidates = listOfNotNull(
            doc.selectFirst("meta[name=verdict]")?.attr("content"),
            doc.selectFirst("meta[property=verdict]")?.attr("content")
        ) + doc.select("meta[property=article:tag], meta[name=keywords]").map { it.attr("content") }
        for (raw in metaCandidates) {
            normalizeVerdictLabel(raw)?.let { return it }
        }

        // 2. Atributos o clases de veredicto en el DOM (p. ej. Maldita.es)
        val domCandidates = listOfNotNull(
            doc.selectFirst("[data-verdict]")?.attr("data-verdict")
        ) + doc.select(".verdict, .fact-check-verdict, .claim-verdict, [class*=verdict], [class*=rating]")
            .map { it.text() }
        for (raw in domCandidates) {
            normalizeVerdictLabel(raw)?.let { return it }
        }
        return null
    }

    private fun normalizeVerdictLabel(raw: String): String? {
        val text = raw.trim()
        if (text.isBlank()) return null
        val canonicalMap = listOf(
            Regex("""\bfalso\b""", RegexOption.IGNORE_CASE) to "Falso",
            Regex("""\bbulo\b""", RegexOption.IGNORE_CASE) to "Bulo",
            Regex("""\benga[ñn]oso\b""", RegexOption.IGNORE_CASE) to "Engañoso",
            Regex("""\bdescontextualizado\b""", RegexOption.IGNORE_CASE) to "Descontextualizado",
            Regex("""\bsin\s+pruebas\b""", RegexOption.IGNORE_CASE) to "Sin pruebas",
            Regex("""\bverdadero\b""", RegexOption.IGNORE_CASE) to "Verdadero",
            Regex("""\bfalse\b""", RegexOption.IGNORE_CASE) to "Falso",
            Regex("""\bmisleading\b""", RegexOption.IGNORE_CASE) to "Engañoso"
        )
        return canonicalMap.firstOrNull { (rx, _) -> rx.containsMatchIn(text) }?.second
    }

    fun parse(
        jsonText: String,
        sourceProvider: String = "ClaimReview / Data Commons",
        fallbackUrl: String = "",
        nowMillis: Long = System.currentTimeMillis()
    ): List<ClaimReviewEntity> {
        val trimmed = jsonText.trim()
        if (trimmed.isBlank()) return emptyList()

        val objects = mutableListOf<JSONObject>()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { objects += it }
            }
        } else if (trimmed.startsWith("{")) {
            val root = JSONObject(trimmed)
            val graph = root.optJSONArray("@graph")
                ?: root.optJSONArray("dataFeedElement")
                ?: root.optJSONArray("items")
            if (graph != null) {
                for (i in 0 until graph.length()) {
                    val item = graph.optJSONObject(i) ?: continue
                    val nested = item.optJSONObject("item") ?: item
                    objects += nested
                }
            } else {
                root.optJSONObject("mainEntity")?.let { objects += it }
                objects += root
            }
        }

        return objects.mapNotNull { obj ->
            val type = obj.optString("@type")
            if (type.isNotBlank() && !type.contains("ClaimReview", ignoreCase = true)) {
                return@mapNotNull null
            }
            val claim = obj.optString("claimReviewed").trim()
            if (claim.isBlank()) return@mapNotNull null

            // Si el JSON-LD apunta a una portada, etiqueta o búsqueda (p. ej. la página de un
            // político), se enlaza la página de la verificación que se ha descargado.
            val declaredUrl = obj.optString("url").trim()
            val url = when {
                ClaimReviewMatcher.isSpecificReviewUrl(declaredUrl) -> declaredUrl
                fallbackUrl.isNotBlank() -> fallbackUrl.trim()
                else -> declaredUrl
            }
            val ratingObj = obj.optJSONObject("reviewRating")
            val ratingLabel = ratingObj?.optString("alternateName").orEmpty().trim()
                .ifBlank { ratingObj?.optString("ratingValue").orEmpty().trim() }
                .ifBlank { "Verificado" }

            val authorObj = obj.optJSONObject("author") ?: obj.optJSONObject("publisher")
            val publisherName = authorObj?.optString("name").orEmpty().trim()
                .ifBlank { obj.optString("author").takeIf { !it.startsWith("{") }.orEmpty().trim() }
                .ifBlank { sourceProvider }

            val datePublished = obj.optString("datePublished").trim().takeIf { it.isNotBlank() }

            ClaimReviewEntity(
                id = stableClaimId(claim, url, publisherName),
                claimText = claim,
                ratingLabel = ratingLabel,
                publisherName = publisherName,
                reviewUrl = url,
                sourceProvider = sourceProvider,
                publishedDate = datePublished,
                syncedAt = nowMillis
            )
        }.distinctBy { it.id }
    }

    internal fun stableClaimId(claim: String, url: String, publisher: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("${claim.lowercase()}|${url.lowercase()}|${publisher.lowercase()}".toByteArray(Charsets.UTF_8))
        return "cr-" + digest.joinToString("") { "%02x".format(it) }.take(20)
    }
}
