package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.data.remote.FeedCatalog
import dev.cpsaul.noticias.data.remote.FeedNetworkFetcher
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeExtractorTest {

    private fun page(jsonLd: String) = """
        <html><head><title>Receta</title>
        <script type="application/ld+json">$jsonLd</script>
        </head><body><article><p>Historia de la receta que cuenta la autora antes de ir al grano, con consejos.</p></article></body></html>
    """.trimIndent()

    // Como lo publica Yoast + WP Recipe Maker: la receta dentro de @graph, con secciones.
    private val yoastGraph = """
        {"@context":"https://schema.org","@graph":[
          {"@type":"WebPage","name":"Página"},
          {"@type":["Recipe"],"name":"Lentejas con espinacas",
           "image":["https://example.org/lentejas.jpg"],
           "recipeYield":["4","4 raciones"],
           "prepTime":"PT15M","cookTime":"PT45M",
           "recipeIngredient":["300 g de lentejas pardinas","1 cebolla","200 g de espinacas &amp; acelgas"],
           "recipeInstructions":[
             {"@type":"HowToSection","name":"El sofrito","itemListElement":[
               {"@type":"HowToStep","text":"Pica la cebolla y póchala."}]},
             {"@type":"HowToSection","name":"Las lentejas","itemListElement":[
               {"@type":"HowToStep","text":"Añade las lentejas y cubre de agua."},
               {"@type":"HowToStep","text":"Cuece 40 minutos y añade las <b>espinacas</b>."}]}
           ]}
        ]}
    """.trimIndent()

    @Test
    fun leeLaRecetaDentroDeGraphConSecciones() {
        val r = RecipeExtractor.extract(page(yoastGraph))
        assertNotNull(r)
        r!!
        assertEquals("Lentejas con espinacas", r.name)
        assertEquals("4 raciones", r.servings)
        assertEquals(60, r.totalMinutes)
        assertEquals(listOf("300 g de lentejas pardinas", "1 cebolla", "200 g de espinacas & acelgas"), r.ingredients)
        assertEquals(
            listOf(
                "## El sofrito", "Pica la cebolla y póchala.",
                "## Las lentejas", "Añade las lentejas y cubre de agua.", "Cuece 40 minutos y añade las espinacas."
            ),
            r.steps
        )
        assertEquals("https://example.org/lentejas.jpg", r.imageUrl)
    }

    @Test
    fun laFichaEnMarkdownTraeDatosIngredientesYPasosNumerados() {
        val md = RecipeExtractor.toMarkdown(RecipeExtractor.extract(page(yoastGraph))!!)
        assertTrue(md, md.startsWith("**Para 4 raciones · 1 h**"))
        assertTrue(md, md.contains("## Ingredientes\n\n- 300 g de lentejas pardinas\n- 1 cebolla"))
        assertTrue(md, md.contains("## Preparación"))
        assertTrue(md, md.contains("### El sofrito\n\n1. Pica la cebolla y póchala."))
        // La numeración sigue entre partes.
        assertTrue(md, md.contains("### Las lentejas\n\n2. Añade las lentejas y cubre de agua.\n3. Cuece"))
    }

    @Test
    fun instruccionesEnUnSoloTextoYTipoSuelto() {
        val json = """
            [{"@context":"https://schema.org","@type":"Recipe","name":"Kaiserschmarrn",
              "recipeYield":"2 Portionen","totalTime":"PT35M",
              "recipeIngredient":["4 Eier","250 ml Milch"],
              "recipeInstructions":"Eier trennen.\nTeig rühren.<br>In der Pfanne backen."}]
        """.trimIndent()
        val r = RecipeExtractor.extract(page(json))!!
        assertEquals("2 Portionen", r.servings)
        assertEquals(35, r.totalMinutes)
        assertEquals(listOf("Eier trennen.", "Teig rühren.", "In der Pfanne backen."), r.steps)
    }

    @Test
    fun sinRecetaCompletaNoHayFicha() {
        assertNull(RecipeExtractor.extract("<html><body>Noticia normal</body></html>"))
        assertNull(RecipeExtractor.extract(page("""{"@type":"NewsArticle","headline":"x"}""")))
        // Una receta sin pasos no sirve como ficha.
        assertNull(RecipeExtractor.extract(page("""{"@type":"Recipe","name":"x","recipeIngredient":["a"]}""")))
        // JSON roto: sin ficha, sin fallo.
        assertNull(RecipeExtractor.extract(page("""{"@type":"Recipe",""")))
    }

    @Test
    fun duracionesIso() {
        assertEquals(90, RecipeExtractor.parseIsoMinutes("PT1H30M"))
        assertEquals(45, RecipeExtractor.parseIsoMinutes("P0DT0H45M"))
        assertEquals(1440, RecipeExtractor.parseIsoMinutes("P1D"))
        assertNull(RecipeExtractor.parseIsoMinutes("PT0M"))
        assertNull(RecipeExtractor.parseIsoMinutes("45 minutos"))
        assertEquals("1 h 30 min", RecipeExtractor.formatMinutes(90))
        assertEquals("2 h", RecipeExtractor.formatMinutes(120))
        assertEquals("20 min", RecipeExtractor.formatMinutes(20))
    }

    @Test
    fun fuentesDeRecetas() {
        val urls = FeedCatalog.recipeSourceUrls
        assertTrue(urls.size >= 4)
        assertTrue(FeedCatalog.curatedSources.filter { it.category == RecipeFeeds.CATEGORY }.any { it.language == "de" })
        assertTrue(FeedCatalog.curatedSources.filter { it.category == RecipeFeeds.CATEGORY }.any { it.language == "es" })
        assertTrue(FeedCatalog.defaultRecipeSources.isNotEmpty())
        assertTrue(FeedCatalog.defaultRecipeSources.all { it.url in urls })
        assertTrue(RecipeFeeds.isRecipeFeed("recetas", "https://otra.example/feed", urls))
        assertTrue(RecipeFeeds.isRecipeFeed("Cocina", urls.first(), urls))
        assertFalse(RecipeFeeds.isRecipeFeed("Austria", "https://rss.orf.at/news.xml", urls))
    }

    @Test
    fun alSincronizarUnaFuenteDeRecetasLaFichaVaArriba() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/feed.xml" -> MockResponse.Builder().code(200).body(
                    """
                    <rss version="2.0"><channel><title>Cocina</title>
                    <item><guid>r1</guid><title>Lentejas con espinacas</title><link>${server.url("/r1")}</link>
                    <description>Unas lentejas de cuchara para el invierno.</description></item>
                    <item><guid>n1</guid><title>Cinco cocinas pequeñas</title><link>${server.url("/n1")}</link>
                    <description>Un artículo sin receta.</description></item>
                    </channel></rss>
                    """.trimIndent()
                ).build()
                "/r1" -> MockResponse.Builder().code(200).body(page(yoastGraph)).build()
                else -> MockResponse.Builder().code(200).body("<html><body><p>Sin receta.</p></body></html>").build()
            }
        }
        server.start()
        try {
            val feed = FeedEntity(
                id = "cocina", title = "Cocina", url = server.url("/feed.xml").toString(),
                category = RecipeFeeds.CATEGORY, lastSyncedAt = 0L
            )
            val result = FeedNetworkFetcher().fetchFeed(feed, emptySet())
            assertNull(result.error)
            val recipe = result.newArticles.single { it.title == "Lentejas con espinacas" }
            assertTrue(recipe.contentMarkdown, recipe.contentMarkdown.startsWith("**Para 4 raciones · 1 h**"))
            assertTrue(recipe.contentMarkdown.contains("## Ingredientes"))
            assertFalse(recipe.isTruncated)
            // Sin receta en la página: se queda como artículo normal (la fuente no es «solo recetas»).
            val other = result.newArticles.single { it.title == "Cinco cocinas pequeñas" }
            assertFalse(other.contentMarkdown.contains("## Ingredientes"))
        } finally {
            server.close()
        }
    }

    @Test
    fun parecerRecetaPorSuApartadoDeIngredientes() {
        assertTrue(RecipeExtractor.looksLikeRecipe("Intro.\n\n## Ingredientes\n\n- 2 huevos"))
        assertTrue(RecipeExtractor.looksLikeRecipe("Text\n\n**Zutaten** für 4 Personen"))
        assertFalse(RecipeExtractor.looksLikeRecipe("Los colores que agrandan una cocina pequeña, sin ingredientes de por medio."))
    }

    @Test
    fun unaFuenteDeRecetasNoBajaMasPaginasDeLaCuenta() = runBlocking {
        val server = MockWebServer()
        val pageRequests = java.util.concurrent.atomic.AtomicInteger()
        val longText = "Texto completo de la receta en el propio feed, suficiente para no bajar la página. ".repeat(4)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                if (path == "/feed.xml") {
                    val items = (1..20).joinToString("\n") { i ->
                        "<item><guid>r$i</guid><title>Receta $i</title><link>${server.url("/r$i")}</link><description>$longText</description></item>"
                    }
                    return MockResponse.Builder().code(200)
                        .body("<rss version=\"2.0\"><channel><title>Cocina</title>$items</channel></rss>").build()
                }
                pageRequests.incrementAndGet()
                return MockResponse.Builder().code(200).body(page(yoastGraph)).build()
            }
        }
        server.start()
        try {
            val feed = FeedEntity(
                id = "cocina", title = "Cocina", url = server.url("/feed.xml").toString(),
                category = RecipeFeeds.CATEGORY, lastSyncedAt = 0L
            )
            val result = FeedNetworkFetcher().fetchFeed(feed, emptySet())
            // Solo entran las que dan tiempo a bajar, todas con ficha; el resto llega en la próxima.
            assertEquals(FeedNetworkFetcher.MAX_RECIPE_PAGES_PER_SYNC, pageRequests.get())
            assertEquals(FeedNetworkFetcher.MAX_RECIPE_PAGES_PER_SYNC, result.newArticles.size)
            assertTrue(result.newArticles.all { it.contentMarkdown.contains("## Ingredientes") })

            // La siguiente sincronización trae las siguientes.
            val second = FeedNetworkFetcher().fetchFeed(feed, result.newArticles.map { it.id }.toSet())
            assertEquals(FeedNetworkFetcher.MAX_RECIPE_PAGES_PER_SYNC, second.newArticles.size)
            assertTrue(second.newArticles.none { a -> result.newArticles.any { it.id == a.id } })
        } finally {
            server.close()
        }
    }
}
