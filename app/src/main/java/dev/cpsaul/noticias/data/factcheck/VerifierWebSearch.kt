package dev.cpsaul.noticias.data.factcheck

import dev.cpsaul.noticias.data.local.ClaimReviewEntity
import dev.cpsaul.noticias.data.remote.OutsideSearch
import dev.cpsaul.noticias.data.remote.Scope
import dev.cpsaul.noticias.data.remote.WebNewsSearch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.time.Instant

/** Un verificador y dónde publica: [path] es la sección de verificaciones si su web tiene también otras cosas. */
data class VerifierSite(val name: String, val domain: String, val language: String, val path: String? = null)

/**
 * Busca verificaciones de una noticia en las webs de los verificadores (2.9.0). Los feeds solo traen lo último
 * que publicaron y ninguno es en alemán; aquí se pregunta por el tema en Google News, solo dentro de esas
 * webs. Se baja cada página: el veredicto sale únicamente de su ClaimReview, y sin él es una «verificación
 * relacionada». Que coincida con el artículo lo decide después ClaimReviewMatcher, sin IA.
 */
class VerifierWebSearch(
    private val client: OkHttpClient = OutsideSearch.defaultClient(),
    private val news: WebNewsSearch = WebNewsSearch(client)
) {
    /** Lanza [IOException] si no se pudo buscar. Sin verificadores en [language], lista vacía. */
    suspend fun find(terms: List<String>, language: String, nowMillis: Long = System.currentTimeMillis()): List<ClaimReviewEntity> =
        coroutineScope {
            val sites = sitesFor(language)
            if (sites.isEmpty() || terms.size < 2) return@coroutineScope emptyList()
            val (hl, gl) = WebNewsSearch.regionFor(language)
            val query = terms.joinToString(" ") + " (" + sites.joinToString(" OR ") { "site:${it.domain}" } + ")"
            news.searchAnyDate(query, Scope(hl, gl, language, foreign = false))
                .mapNotNull { hit -> sites.firstOrNull { matches(it, hit.domain) }?.let { hit to it } }
                .filter { (hit, _) -> WebNewsSearch.countKeywords(terms, hit.title) >= 1 }
                .take(MAX_PAGES)
                .map { (hit, site) ->
                    async {
                        withTimeoutOrNull(PAGE_TIMEOUT_MS) {
                            try {
                                runInterruptible(Dispatchers.IO) { read(hit, site, nowMillis) }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                        }
                    }
                }.awaitAll().filterNotNull().flatten().distinctBy { it.id }
        }

    private fun read(hit: WebNewsSearch.Hit, site: VerifierSite, nowMillis: Long): List<ClaimReviewEntity> {
        val url = news.resolve(hit.link)?.takeIf { isFactCheck(it, site) } ?: return emptyList()
        val html = client.newCall(Request.Builder().url(url).header("User-Agent", WebNewsSearch.USER_AGENT).build()).execute().use { res ->
            if (!res.isSuccessful) return emptyList()
            val source = res.body.source()
            source.request(MAX_PAGE_BYTES)
            source.buffer.readUtf8(minOf(source.buffer.size, MAX_PAGE_BYTES))
        }
        val claims = ClaimReviewJsonLdParser.extractFromHtml(html, sourceProvider = site.name, fallbackUrl = url, nowMillis = nowMillis)
        if (claims.isNotEmpty()) return claims
        return listOf(
            ClaimReviewEntity(
                id = ClaimReviewJsonLdParser.stableClaimId(hit.title, url, site.name),
                claimText = hit.title,
                ratingLabel = "Verificación publicada",
                publisherName = site.name,
                reviewUrl = url,
                sourceProvider = "${site.name} (web)",
                publishedDate = hit.publishedAt.takeIf { it > 0L }?.let { Instant.ofEpochMilli(it).toString().take(10) },
                syncedAt = nowMillis
            )
        )
    }

    companion object {
        private const val MAX_PAGES = 6
        private const val PAGE_TIMEOUT_MS = 15_000L
        private const val MAX_PAGE_BYTES = 2L * 1024 * 1024

        val SITES = listOf(
            VerifierSite("Maldita.es", "maldita.es", "es"),
            VerifierSite("Newtral", "newtral.es", "es"),
            VerifierSite("EFE Verifica", "verifica.efe.com", "es"),
            VerifierSite("AFP Factual", "factual.afp.com", "es"),
            VerifierSite("Chequeado", "chequeado.com", "es"),
            VerifierSite("APA Faktencheck", "apa.at", "de", path = "/faktencheck/"),
            VerifierSite("CORRECTIV", "correctiv.org", "de", path = "/faktencheck/"),
            VerifierSite("dpa-Faktencheck", "dpa-factchecking.com", "de"),
            VerifierSite("AFP Faktencheck", "faktencheck.afp.com", "de"),
            VerifierSite("Mimikama", "mimikama.org", "de"),
            VerifierSite("Full Fact", "fullfact.org", "en"),
            VerifierSite("AFP Fact Check", "factcheck.afp.com", "en"),
            VerifierSite("PolitiFact", "politifact.com", "en", path = "/factchecks/")
        )

        fun sitesFor(language: String): List<VerifierSite> = SITES.filter { it.language == language.lowercase().take(2) }

        private fun matches(site: VerifierSite, host: String): Boolean = host == site.domain || host.endsWith(".${site.domain}")

        /** true si la dirección es una pieza concreta de la sección de verificaciones de [site]. */
        internal fun isFactCheck(url: String, site: VerifierSite): Boolean {
            val parsed = url.toHttpUrlOrNull() ?: return false
            if (!matches(site, WebNewsSearch.domainOf(url).orEmpty())) return false
            val path = parsed.encodedPath
            if (path.trim('/').isEmpty()) return false
            return site.path == null || (path.startsWith(site.path) && path.length > site.path.length)
        }
    }
}
