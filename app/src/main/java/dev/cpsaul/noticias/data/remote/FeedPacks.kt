package dev.cpsaul.noticias.data.remote

/**
 * Paquete de medios de un país para añadir de un toque (1.15.0, Saúl: «plantillas de medios por
 * país»). Cada paquete va a su propia categoría (estanca, como todas) y reúne varias redacciones
 * distintas, para que una misma noticia llegue contada por más de un medio (pluralidad, P4).
 *
 * - Austria: solo política y actualidad (Saúl, 2026-12-05). Las secciones de política y el filtro
 *   de deporte de [AustriaFeedPolicy] siguen valiendo.
 * - Alemania: secciones de política, para que tampoco entre deporte.
 * - España: portadas y secciones de España de medios con líneas editoriales distintas.
 *
 * Direcciones tomadas de los directorios de feeds (FeedSpot y Feeder, diciembre de 2026); desde el
 * contenedor de desarrollo no se pueden abrir. Si una deja de responder, la fuente entra en espera
 * como cualquier otra y se puede editar o borrar en Perfil › Fuentes y categorías.
 */
data class FeedPack(
    val id: String,
    /** Nombre de la categoría donde caen sus fuentes. */
    val category: String,
    val sources: List<CuratedFeedSource>
)

object FeedPacks {
    const val AUSTRIA = "austria"
    const val GERMANY = "alemania"
    const val SPAIN = "espana"

    val austria = FeedPack(
        id = AUSTRIA,
        category = AustriaFeedPolicy.CATEGORY,
        sources = listOf(
            CuratedFeedSource("ORF.at News", "https://rss.orf.at/news.xml", AustriaFeedPolicy.CATEGORY, "de"),
            AustriaFeedPolicy.derStandardInland,
            AustriaFeedPolicy.diePresseInnenpolitik,
            AustriaFeedPolicy.kurierPolitik,
            CuratedFeedSource("Falter", "https://www.falter.at/rss", AustriaFeedPolicy.CATEGORY, "de")
        )
    )

    val germany = FeedPack(
        id = GERMANY,
        category = "Alemania",
        sources = listOf(
            CuratedFeedSource("tagesschau · Inland", "https://www.tagesschau.de/inland/index~rss2.xml", "Alemania", "de"),
            CuratedFeedSource("tagesschau · Ausland", "https://www.tagesschau.de/ausland/index~rss2.xml", "Alemania", "de"),
            CuratedFeedSource("DER SPIEGEL · Politik", "https://www.spiegel.de/politik/index.rss", "Alemania", "de"),
            CuratedFeedSource("ZEIT · Politik", "https://newsfeed.zeit.de/politik/index", "Alemania", "de"),
            CuratedFeedSource("FAZ · Politik", "https://www.faz.net/rss/aktuell/politik/", "Alemania", "de"),
            CuratedFeedSource("taz", "https://taz.de/!p4608;rss/", "Alemania", "de")
        )
    )

    val spain = FeedPack(
        id = SPAIN,
        category = "España",
        sources = listOf(
            CuratedFeedSource("El País", "https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/portada", "España", "es"),
            CuratedFeedSource("El Mundo", "https://e00-elmundo.uecdn.es/rss/portada.xml", "España", "es"),
            CuratedFeedSource("ABC", "https://www.abc.es/rss/2.0/portada/", "España", "es"),
            CuratedFeedSource("La Vanguardia · Política", "https://www.lavanguardia.com/rss/politica.xml", "España", "es"),
            CuratedFeedSource("El Confidencial · España", "https://rss.elconfidencial.com/espana/", "España", "es"),
            CuratedFeedSource("elDiario.es", "https://www.eldiario.es/rss/", "España", "es"),
            CuratedFeedSource("RTVE Noticias", "https://api2.rtve.es/rss/temas_noticias.xml", "España", "es")
        )
    )

    val all: List<FeedPack> = listOf(austria, germany, spain)

    fun byId(id: String): FeedPack? = all.firstOrNull { it.id == id }

    /** Fuentes del paquete que aún no están (por dirección, sin barra final ni mayúsculas). */
    fun missing(pack: FeedPack, existingUrls: Collection<String>): List<CuratedFeedSource> {
        val have = existingUrls.map(::normalize).toSet()
        return pack.sources.filter { normalize(it.url) !in have }
    }

    internal fun normalize(url: String): String =
        url.trim().lowercase().removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/')
}
