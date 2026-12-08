package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.ArticleEntity
import java.time.Instant
import java.time.ZoneOffset

/** Qué clase de pieza es un artículo, según su medio y su sección (sin IA). */
enum class PieceKind { NEWS, OPINION, SATIRE }

/**
 * Lo que la app sabe del artículo y la IA no: medio, fecha, si es opinión o sátira y si el texto está
 * completo (1.8.1, prueba de plantillas: sin esto la IA resumía una columna como hechos y una sátira
 * como noticia). Va en una línea fuera de los delimitadores, porque la escribe la app, no el medio.
 */
data class ArticleMeta(
    val outlet: String,
    val publishedDate: String?,
    val kind: PieceKind,
    val truncated: Boolean
) {
    fun promptLine(): String {
        val type = when (kind) {
            PieceKind.NEWS -> "news"
            PieceKind.OPINION -> "opinion piece"
            PieceKind.SATIRE -> "satire"
        }
        val date = publishedDate?.let { "; published: $it" }.orEmpty()
        val complete = if (truncated) "no (excerpt or cut off)" else "yes"
        return "Article info from the app: outlet: $outlet$date; type: $type; text complete: $complete"
    }

    companion object {
        fun of(article: ArticleEntity, outletName: String? = null): ArticleMeta {
            val host = PieceKindDetector.hostOf(article.url)
            return ArticleMeta(
                outlet = outletName?.trim()?.takeIf { it.isNotEmpty() } ?: host ?: "unknown",
                publishedDate = article.publishedAt.takeIf { it > 0 }
                    ?.let { Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate().toString() },
                kind = PieceKindDetector.detect(article),
                truncated = article.isTruncated
            )
        }
    }
}

object PieceKindDetector {

    /**
     * Medios satíricos conocidos. Es una lista hecha a mano, como `assets/medios/perfiles.json`: se
     * amplía en METODOLOGIA.md, nunca la decide la IA.
     */
    val satireDomains = setOf(
        "dietagespresse.com", "der-postillon.com", "elmundotoday.com", "theonion.com", "legorafi.fr",
        "lercio.it", "babylonbee.com", "thebeaverton.com", "waterfordwhispers.news", "eldiariodelfuturo.com",
        "the-postillon.com", "titanic-magazin.de"
    )

    private val opinionPath = Regex("""(?i)/(opinion|opiniones|opinión|tribuna|tribunas|columnas?|editorial(es)?|meinung|kommentare?|gastkommentare?|kolumnen?|leitartikel|blogs?/opinion)(/|$)""")
    private val opinionTitle = Regex("""(?i)^\s*(tribuna|opinión|opinion|editorial|columna|carta del director|kommentar|gastkommentar|kolumne|leitartikel|meinung|op-ed|comment)\s*[|:·–—-]""")

    fun hostOf(url: String): String? =
        runCatching { java.net.URI(url.trim()).host }.getOrNull()?.lowercase()?.removePrefix("www.")?.removePrefix("m.")

    fun detect(article: ArticleEntity): PieceKind = detect(article.url, article.title)

    fun detect(url: String, title: String): PieceKind {
        val host = hostOf(url)
        if (host != null && satireDomains.any { host == it || host.endsWith(".$it") }) return PieceKind.SATIRE
        val path = runCatching { java.net.URI(url.trim()).path }.getOrNull().orEmpty()
        if (opinionPath.containsMatchIn(path) || opinionTitle.containsMatchIn(title)) return PieceKind.OPINION
        return PieceKind.NEWS
    }
}
