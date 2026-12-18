package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.ai.GroundingChecker
import java.net.URI
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import org.jsoup.Jsoup

/** Lo que respondió la web del medio al pedir la página del artículo (null = sin respuesta). */
data class RawPage(val statusCode: Int, val finalUrl: String, val html: String?)

enum class PageStatus {
    /** La página responde con el artículo. */
    PUBLISHED,

    /** 404 o 410: el medio ya no la publica. */
    GONE,

    /** Redirige a la portada o a una sección: puede haberse retirado. */
    REDIRECTED_AWAY,

    /** El medio no deja leerla desde la app (401, 403, 429…): no se sabe. */
    BLOCKED,

    /** Sin red o sin respuesta. */
    UNREACHABLE
}

/**
 * Comprobar la página original (1.22.0): ¿sigue publicada?, ¿cambió el titular?, ¿dice el medio que
 * corrigió o actualizó la pieza? Es lo que hacen los verificadores con una pieza (Trust Project: «¿corrige
 * el medio sus errores?»), sin IA: se compara lo guardado con lo que responde la web ahora.
 */
data class PageCheckResult(
    val status: PageStatus,
    val checkedAt: Long,
    /** Titular de la página ahora, si cambió respecto al guardado. */
    val newTitle: String? = null,
    /** Frase de la página en la que el medio dice que corrigió o actualizó. */
    val correctionNote: String? = null,
    /** Fecha de modificación que declara la página, si es posterior a la publicación (más de una hora). */
    val modifiedAt: Long? = null,
    /** Copias guardadas en el Internet Archive (se abren en el navegador). */
    val archiveUrl: String
)

object PageChecks {

    private const val HOUR_MS = 60L * 60 * 1000

    fun archiveUrl(articleUrl: String): String =
        "https://web.archive.org/web/*/" + articleUrl.trim()

    fun evaluate(
        articleUrl: String,
        storedTitle: String,
        publishedAt: Long,
        page: RawPage?,
        nowMs: Long = System.currentTimeMillis()
    ): PageCheckResult {
        val archive = archiveUrl(articleUrl)
        if (page == null) return PageCheckResult(PageStatus.UNREACHABLE, nowMs, archiveUrl = archive)
        val status = when (page.statusCode) {
            404, 410 -> PageStatus.GONE
            401, 402, 403, 429, 451 -> PageStatus.BLOCKED
            in 200..299 -> if (redirectedAway(articleUrl, page.finalUrl)) PageStatus.REDIRECTED_AWAY else PageStatus.PUBLISHED
            else -> PageStatus.UNREACHABLE
        }
        if (status != PageStatus.PUBLISHED || page.html.isNullOrBlank()) return PageCheckResult(status, nowMs, archiveUrl = archive)
        val doc = runCatching { Jsoup.parse(page.html, page.finalUrl) }.getOrNull()
            ?: return PageCheckResult(status, nowMs, archiveUrl = archive)
        val liveTitle = doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()?.takeIf { it.isNotEmpty() }
            ?: doc.selectFirst("h1")?.text()?.trim()?.takeIf { it.isNotEmpty() }
            ?: doc.title().trim()
        val bodyText = doc.select("article").text().ifBlank { doc.body()?.text().orEmpty() }
        val modified = listOfNotNull(
            doc.selectFirst("meta[property=article:modified_time]")?.attr("content"),
            doc.selectFirst("meta[itemprop=dateModified]")?.attr("content"),
            Regex(""""dateModified"\s*:\s*"([^"]+)"""").find(page.html)?.groupValues?.get(1)
        ).firstNotNullOfOrNull(::parseInstant)
        return PageCheckResult(
            status = status,
            checkedAt = nowMs,
            newTitle = liveTitle.takeIf { titleChanged(storedTitle, it) },
            correctionNote = TextReports.correctionNoteIn(bodyText),
            modifiedAt = modified?.takeIf { publishedAt > 0 && it - publishedAt > HOUR_MS },
            archiveUrl = archive
        )
    }

    /** La URL final es la portada o una ruta mucho más corta que no contiene la del artículo. */
    fun redirectedAway(original: String, final: String): Boolean {
        val a = runCatching { URI(original.trim()) }.getOrNull() ?: return false
        val b = runCatching { URI(final.trim()) }.getOrNull() ?: return false
        val pathA = a.path.orEmpty().trimEnd('/')
        val pathB = b.path.orEmpty().trimEnd('/')
        if (pathA.isEmpty() || pathA == pathB) return false
        if (pathB.isEmpty()) return true
        val slugA = pathA.substringAfterLast('/')
        return !pathB.contains(slugA) && pathB.count { it == '/' } < pathA.count { it == '/' }
    }

    /** Titulares distintos de verdad: sin la coletilla del medio («… | El País»), sin mayúsculas ni tildes. */
    fun titleChanged(stored: String, live: String): Boolean {
        fun core(t: String) = GroundingChecker.fold(t.split(" | ", " - ", " – ", " — ", " :: ").first())
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()
        val a = core(stored)
        val b = core(live)
        if (a.isEmpty() || b.isEmpty()) return false
        return !a.contains(b) && !b.contains(a)
    }

    private fun parseInstant(raw: String): Long? {
        val text = raw.trim()
        return runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { ZonedDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
    }
}
