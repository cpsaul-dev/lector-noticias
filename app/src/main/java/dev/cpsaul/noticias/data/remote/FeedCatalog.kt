package dev.cpsaul.noticias.data.remote

data class CuratedFeedSource(
    val title: String,
    val url: String,
    val category: String,
    val language: String,
    /** Solo guarda los artículos que traen receta (para medios de cocina que mezclan otros temas). */
    val onlyRecipes: Boolean = false
)

/**
 * Directorio curado de fuentes RSS/Atom reales y públicas para añadir en 1 toque.
 */
object FeedCatalog {
    const val RECIPES = dev.cpsaul.noticias.domain.engine.RecipeFeeds.CATEGORY

    val curatedSources: List<CuratedFeedSource> = listOf(
        CuratedFeedSource("BBC News Mundo", "https://feeds.bbci.co.uk/mundo/rss.xml", "Actualidad", "es"),
        CuratedFeedSource("El País", "https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/portada", "Actualidad", "es"),
        CuratedFeedSource("elDiario.es", "https://www.eldiario.es/rss/", "Actualidad", "es"),
        CuratedFeedSource("RTVE Noticias", "https://api2.rtve.es/rss/temas_noticias.xml", "Actualidad", "es"),
        CuratedFeedSource("Xataka", "https://www.xataka.com/feedburner.xml", "Tecnología", "es"),
        CuratedFeedSource("Genbeta", "https://www.genbeta.com/feedburner.xml", "Tecnología", "es"),
        CuratedFeedSource("Agencia SINC", "https://www.agenciasinc.es/feed/Noticias", "Ciencia", "es"),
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
    ) + recipeSources()

    /**
     * Recetas (2026-12-06): medios de cocina con receta completa en la página (datos
     * schema.org Recipe), en español y en alemán de Austria. Comprobados el 2026-12-06.
     * - Bon Viveur: casi todo recetas, con el texto completo en el feed.
     * - ichkoche.at «Was koche ich heute?»: el recetario austriaco más grande.
     * - Cooking Catrin: blog austriaco de cocina casera; el feed trae solo un resumen.
     * - Directo al Paladar mezcla recetas con viajes, salud o decoración: solo entran recetas.
     * - Recetas de Rechupete: recetas con algún artículo de nutrición.
     */
    private fun recipeSources(): List<CuratedFeedSource> = listOf(
        CuratedFeedSource("Bon Viveur", "https://bonviveur.com/es/rss", RECIPES, "es"),
        CuratedFeedSource("Directo al Paladar", "https://www.directoalpaladar.com/feedburner.xml", RECIPES, "es", onlyRecipes = true),
        CuratedFeedSource("Recetas de Rechupete", "https://www.recetasderechupete.com/feed/", RECIPES, "es", onlyRecipes = true),
        CuratedFeedSource("ichkoche.at", "https://www.ichkoche.at/rss/rezepte/1", RECIPES, "de"),
        CuratedFeedSource("Cooking Catrin", "https://cookingcatrin.at/feed/", RECIPES, "de")
    )

    /**
     * Feeds que cambiaron de dirección (comprobado desde CI con `scripts/validar_feeds.py`). Las
     * fuentes ya guardadas con la vieja se pasan a la nueva al abrir la app.
     * - Agencia SINC: `/rss/noticias` da 404 desde diciembre de 2026; ahora es `/feed/Noticias`.
     */
    val movedUrls: Map<String, String> = mapOf(
        "https://www.agenciasinc.es/rss/noticias" to "https://www.agenciasinc.es/feed/Noticias"
    )

    val recipeSourceUrls: Set<String> get() = curatedSources.filter { it.category == RECIPES }.map { it.url }.toSet()

    /** Fuentes de recetas que se añaden una vez (también a quien ya usa la app). */
    val defaultRecipeSources: List<CuratedFeedSource>
        get() = curatedSources.filter { it.title in setOf("Bon Viveur", "Directo al Paladar", "ichkoche.at") }

    fun onlyRecipes(url: String): Boolean = curatedSources.any { it.url == url && it.onlyRecipes }

    val defaultInitialSources: List<CuratedFeedSource> = listOf(
        curatedSources[0], // BBC News Mundo
        curatedSources[1], // El País
        curatedSources[4]  // Xataka
    )
}
