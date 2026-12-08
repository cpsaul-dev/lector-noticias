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
        // Solo cuenta el veredicto de ClaimReview (1.6.0). Antes también se deducía de etiquetas,
        // palabras clave o clases CSS: una etiqueta «bulos» acababa como veredicto «Bulo».
        return null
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
            // Un ratingValue numérico (1, 2…) no es un veredicto que se pueda enseñar.
            val ratingLabel = ratingObj?.optString("alternateName").orEmpty().trim()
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
