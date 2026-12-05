package dev.cpsaul.noticias.data.remote

data class CuratedFeedSource(
    val title: String,
    val url: String,
    val category: String,
    val language: String
)

/**
 * Directorio curado de fuentes RSS/Atom reales y públicas para añadir en 1 toque.
 */
object FeedCatalog {
    val curatedSources: List<CuratedFeedSource> = listOf(
        CuratedFeedSource("BBC News Mundo", "https://feeds.bbci.co.uk/mundo/rss.xml", "Actualidad", "es"),
        CuratedFeedSource("El País", "https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/portada", "Actualidad", "es"),
        CuratedFeedSource("elDiario.es", "https://www.eldiario.es/rss/", "Actualidad", "es"),
        CuratedFeedSource("RTVE Noticias", "https://api2.rtve.es/rss/temas_noticias.xml", "Actualidad", "es"),
        CuratedFeedSource("Xataka", "https://www.xataka.com/feedburner.xml", "Tecnología", "es"),
        CuratedFeedSource("Genbeta", "https://www.genbeta.com/feedburner.xml", "Tecnología", "es"),
        CuratedFeedSource("Agencia SINC", "https://www.agenciasinc.es/rss/noticias", "Ciencia", "es"),
        CuratedFeedSource("Maldita.es", "https://maldita.es/feed/", "Verificación", "es"),
        CuratedFeedSource("Full Fact", "https://fullfact.org/feed/all/", "Verificación", "en"),
        CuratedFeedSource("Ars Technica", "https://feeds.arstechnica.com/arstechnica/index", "Tecnología", "en"),
        CuratedFeedSource("The Verge", "https://www.theverge.com/rss/index.xml", "Tecnología", "en"),
        CuratedFeedSource("Hacker News", "https://hnrss.org/frontpage", "Tecnología", "en"),
        // Austria: todos estos feeds traen solo un resumen (sin content:encoded); el texto
        // completo lo descarga FeedNetworkFetcher. Comprobados el 2026-12-02.
        // ORF, Kontrast y MeinBezirk: abiertos. Der Standard: casi todo abierto.
        // Die Presse, Kurier y Falter: muchos artículos tras muro de pago (solo teaser).
        // Solo política y actualidad, sin deportes (2026-12-05): secciones de política y
        // filtro de deporte en AustriaFeedPolicy. ORF news.xml no trae deporte (va en sport.orf.at).
        CuratedFeedSource("ORF.at News", "https://rss.orf.at/news.xml", "Austria", "de"),
        AustriaFeedPolicy.derStandardInland,
        AustriaFeedPolicy.diePresseInnenpolitik,
        AustriaFeedPolicy.kurierPolitik,
        CuratedFeedSource("Falter", "https://www.falter.at/rss", "Austria", "de"),
        // Kontrast.at lo edita el club parlamentario del SPÖ: medio de opinión, no neutral.
        CuratedFeedSource("Kontrast.at", "https://kontrast.at/feed/", "Austria", "de"),
        CuratedFeedSource("MeinBezirk Margareten (Wien 5.)", "https://www.meinbezirk.at/margareten/rss", "Austria", "de")
    )

    val defaultInitialSources: List<CuratedFeedSource> = listOf(
        curatedSources[0], // BBC News Mundo
        curatedSources[1], // El País
        curatedSources[4]  // Xataka
    )
}
