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
        CuratedFeedSource("ORF.at News", "https://rss.orf.at/news.xml", "Austria", "de"),
        CuratedFeedSource("Der Standard", "https://www.derstandard.at/rss", "Austria", "de"),
        CuratedFeedSource("Die Presse", "https://www.diepresse.com/rss/", "Austria", "de"),
        CuratedFeedSource("Kurier", "https://kurier.at/xml/rss", "Austria", "de")
    )

    val defaultInitialSources: List<CuratedFeedSource> = listOf(
        curatedSources[0], // BBC News Mundo
        curatedSources[1], // El País
        curatedSources[4]  // Xataka
    )
}
