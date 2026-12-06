package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.data.local.FeedEntity
import java.net.URI
import java.util.Locale

/**
 * Austria = política y actualidad, sin deportes (lo pidió Saúl el 2026-12-05).
 *
 * - Los feeds generales de Der Standard, Die Presse y Kurier mezclaban deporte, así que el
 *   catálogo usa ahora sus secciones de política ([sectionReplacements]); las fuentes ya
 *   guardadas con la URL antigua se pasan a la nueva al arrancar.
 * - En las fuentes austriacas se descartan las noticias de deporte ([isSport]) por la
 *   sección que declara el feed o por la ruta de la URL.
 */
object AustriaFeedPolicy {
    const val CATEGORY = "Austria"

    val derStandardInland = CuratedFeedSource("Der Standard · Inland", "https://www.derstandard.at/rss/inland", CATEGORY, "de")
    val diePresseInnenpolitik = CuratedFeedSource("Die Presse · Innenpolitik", "https://www.diepresse.com/rss/innenpolitik", CATEGORY, "de")
    val kurierPolitik = CuratedFeedSource("Kurier · Politik", "https://kurier.at/politik/xml/rss", CATEGORY, "de")

    /** URL general antigua (normalizada) → sección de política que la sustituye. */
    val sectionReplacements: Map<String, CuratedFeedSource> = mapOf(
        normalize("https://www.derstandard.at/rss") to derStandardInland,
        normalize("https://www.diepresse.com/rss/") to diePresseInnenpolitik,
        normalize("https://kurier.at/xml/rss") to kurierPolitik
    )

    private val oldCatalogTitles = setOf("Der Standard", "Die Presse", "Kurier")

    /** Una fuente es austriaca si está en la categoría Austria o su dominio es .at. */
    fun isAustrian(feed: FeedEntity): Boolean =
        feed.category.trim().equals(CATEGORY, ignoreCase = true) ||
            (hostOf(feed.url)?.endsWith(".at") == true &&
                // Las recetas austriacas (ichkoche.at…) no son noticias: no se filtran como Austria.
                !feed.category.trim().equals(dev.cpsaul.noticias.domain.engine.RecipeFeeds.CATEGORY, ignoreCase = true))

    /** La fuente guardada con la sección nueva, o null si no hay que cambiarla. */
    fun migrated(feed: FeedEntity): FeedEntity? {
        val target = sectionReplacements[normalize(feed.url)] ?: return null
        return feed.copy(
            url = target.url,
            title = if (feed.title.trim() in oldCatalogTitles) target.title else feed.title,
            etag = null,
            lastModified = null,
            consecutiveFailures = 0,
            backoffUntil = 0L
        )
    }

    fun isSport(item: ParsedFeedItem): Boolean = isSport(item.url, item.categories)

    fun isSport(url: String, categories: List<String> = emptyList()): Boolean {
        if (categories.any { cat -> SPORT_WORDS.any { it in cat.lowercase(Locale.ROOT) } }) return true
        val host = hostOf(url) ?: return false
        if (host.startsWith("sport.") || host.contains(".sport.")) return true
        val path = runCatching { URI(url.trim()).path }.getOrNull().orEmpty().lowercase(Locale.ROOT)
        return path.split('/').any { it in SPORT_PATH_SEGMENTS }
    }

    private val SPORT_WORDS = listOf(
        "sport", "fußball", "fussball", "bundesliga", "champions league", "formel 1", "formel-1",
        "ski alpin", "skisport", "eishockey", "tennis", "handball", "basketball", "motorsport", "radsport"
    )

    // kurier.at/sport/…, meinbezirk.at/<bezirk>/c-sport/…, derstandard.at/sport/…
    private val SPORT_PATH_SEGMENTS = setOf("sport", "sports", "c-sport", "fussball", "fußball", "sportmix", "motorsport", "wintersport")

    private fun hostOf(url: String): String? =
        runCatching { URI(url.trim()).host?.lowercase(Locale.ROOT)?.removePrefix("www.") }.getOrNull()

    private fun normalize(url: String): String =
        url.trim().lowercase(Locale.ROOT)
            .removePrefix("https://").removePrefix("http://").removePrefix("www.")
            .trimEnd('/')
}
