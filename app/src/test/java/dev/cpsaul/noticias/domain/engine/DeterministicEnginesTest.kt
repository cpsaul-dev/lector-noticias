package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeterministicEnginesTest {

    private fun article(
        id: String,
        feedId: String = "f1",
        title: String = "Título $id",
        markdown: String = "Contenido extenso de prueba para el artículo $id.",
        publishedAt: Long = 10_000L,
        isRead: Boolean = false
    ) = ArticleEntity(
        id = id,
        feedId = feedId,
        title = title,
        author = "Autor",
        contentMarkdown = markdown,
        url = "https://example.com/$id",
        imageLocalPath = null,
        publishedAt = publishedAt,
        isRead = isRead
    )

    @Test
    fun readabilityMarkdownExtractor_convertsSemanticBlocksAndStripsNoise() {
        val html = """
            <html><body>
              <nav><a href="/home">Menú</a></nav>
              <article>
                <h1>Titular Principal</h1>
                <h2>Subtítulo</h2>
                <h3>Sección</h3>
                <p>Este es el primer párrafo informativo suficientemente largo para ser lead.</p>
                <blockquote>Cita literal relevante</blockquote>
                <li>Punto uno</li>
              </article>
              <script>alert('x')</script>
              <footer>Pie de página</footer>
            </body></html>
        """.trimIndent()

        val md = ReadabilityMarkdownExtractor.htmlToMarkdown(html)
        assertTrue(md.contains("# Titular Principal"))
        assertTrue(md.contains("## Subtítulo"))
        assertTrue(md.contains("### Sección"))
        assertTrue(md.contains("> Cita literal relevante"))
        assertTrue(md.contains("- Punto uno"))
        assertFalse(md.contains("Menú"))
        assertFalse(md.contains("alert"))
        assertFalse(md.contains("Pie de página"))

        val lead = ReadabilityMarkdownExtractor.extractLeadParagraph(md)
        assertTrue(lead.startsWith("Este es el primer párrafo"))
    }

    @Test
    fun readabilityMarkdownExtractor_extractsKeyFiguresOrReturnsFallback() {
        val figures = ReadabilityMarkdownExtractor.extractKeyFigures(
            "La inflación bajó al 2,4% en 2026 con 150 millones de ahorro y 300 € por hogar."
        )
        assertTrue(figures.contains("2,4"))
        assertTrue(figures.contains("2026"))
        assertTrue(figures.contains("150 millones"))

        assertEquals(
            "Sin cifras destacadas",
            ReadabilityMarkdownExtractor.extractKeyFigures("Texto sin números ni porcentajes.")
        )
    }

    @Test
    fun visualStoryClusterer_groupsSimilarArticlesWithinLatencyBudget() {
        val a1 = article(
            id = "a1",
            feedId = "f1",
            title = "Banco Central Europeo recorta tipos interés hipotecas",
            markdown = "El Banco Central Europeo decide bajar los tipos de interés en 25 puntos básicos."
        )
        val a2 = article(
            id = "a2",
            feedId = "f2",
            title = "El Banco Central Europeo baja tipos de interés para hipotecas",
            markdown = "Nueva rebaja de tipos de interés por parte del Banco Central Europeo."
        )
        val a3 = article(
            id = "a3",
            feedId = "f3",
            title = "Descubren fósil marino en Patagonia",
            markdown = "Paleontólogos hallan restos fósiles del cretácico en Argentina."
        )

        val startNs = System.nanoTime()
        val clusters = VisualStoryClusterer.cluster(listOf(a1, a2, a3))
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertEquals(2, clusters.size)
        assertEquals(2, clusters.first().articles.size)
        assertTrue("Clustering took ${elapsedMs}ms", elapsedMs < 500L)
        assertTrue(VisualStoryClusterer.cluster(emptyList()).isEmpty())
    }

    @Test
    fun dailyBriefingSelector_enforcesCapAndSourceDiversity() {
        val articles = (1..12).map { i ->
            article(
                id = "b-$i",
                feedId = "feed-${i % 4}",
                publishedAt = 1_000L + i * 100L,
                isRead = i % 2 == 0
            )
        }
        val selected = DailyBriefingSelector.selectBriefing(articles, maxItems = 6)
        assertEquals(6, selected.size)
        assertEquals(4, selected.map { it.feedId }.distinct().size)

        val clampedMin = DailyBriefingSelector.selectBriefing(articles, maxItems = 1)
        assertEquals(DailyBriefingSelector.MIN_BRIEFING_ITEMS, clampedMin.size)
    }

    @Test
    fun claimReviewMatcher_matchesSpecificClaimAndIgnoresGenericHubTitles() {
        val catalog = listOf(
            ClaimReviewEntry(
                id = "hub-1",
                claimText = "Bulos, desinformaciones y contexto sobre impuestos energéticos",
                ratingLabel = "Contexto",
                publisherName = "Maldita.es",
                reviewUrl = "https://maldita.es/hub"
            ),
            ClaimReviewEntry(
                id = "claim-1",
                claimText = "España aprobó una subvención directa de 500 millones para trenes regionales",
                ratingLabel = "Falso",
                publisherName = "Maldita.es",
                reviewUrl = "https://maldita.es/trenes"
            )
        )

        val articleText = "Circularon mensajes diciendo que España aprobó una subvención directa de 500 millones para trenes regionales."
        val matches = ClaimReviewMatcher.findMatchingClaims(articleText, catalog)

        assertEquals(1, matches.size)
        assertEquals("claim-1", matches.first().id)
        assertTrue(ClaimReviewMatcher.computeMatchScore(ClaimReviewMatcher.normalizeTokens(articleText), catalog[1].claimText) >= 0.60)
    }

    @Test
    fun claimReviewMatcher_doesNotMatchOnPoliticianNameAlone() {
        val catalog = listOf(
            ClaimReviewEntry(
                id = "pensiones",
                claimText = "No, Alberto Núñez Feijóo no ha dicho que vaya a congelar las pensiones si gana las elecciones",
                ratingLabel = "Falso",
                publisherName = "Maldita.es",
                reviewUrl = "https://maldita.es/desinfo/20261101/feijoo-congelar-pensiones/"
            ),
            ClaimReviewEntry(
                id = "hub-feijoo",
                claimText = "Todo sobre Alberto Núñez Feijóo",
                ratingLabel = "Verificación publicada",
                publisherName = "Maldita.es",
                reviewUrl = "https://maldita.es/desinfo/20261101/feijoo/"
            ),
            ClaimReviewEntry(
                id = "solo-nombres",
                claimText = "Alberto Núñez Feijóo y Miguel Tellado en Génova",
                ratingLabel = "Verificación publicada",
                publisherName = "Maldita.es",
                reviewUrl = "https://maldita.es/desinfo/20261102/feijoo-tellado-genova/"
            )
        )

        val viviendaArticle = "Alberto Núñez Feijóo presenta en Génova su plan de vivienda junto a Miguel Tellado. " +
            "El líder del PP propone ayudas al alquiler para jóvenes y elecciones anticipadas."
        assertTrue(ClaimReviewMatcher.findMatchingClaims(viviendaArticle, catalog).isEmpty())

        val pensionesArticle = "Feijóo responde a los mensajes que le atribuyen que va a congelar las pensiones " +
            "si gana las elecciones: Alberto Núñez Feijóo lo niega."
        val matches = ClaimReviewMatcher.findMatchingClaims(pensionesArticle, catalog)
        assertEquals(listOf("pensiones"), matches.map { it.id })
    }

    @Test
    fun claimReviewMatcher_dropsTagSearchAndHomePageUrls() {
        val claim = "No, el Gobierno no ha aprobado una subvención de 500 millones para trenes regionales"
        val article = "El Gobierno ha aprobado una subvención de 500 millones para trenes regionales, según mensajes."
        val urls = listOf(
            "https://maldita.es/tag/feijoo/",
            "https://maldita.es/temas/alberto-nunez-feijoo",
            "https://maldita.es/buscar?q=feijoo",
            "https://maldita.es/?s=feijoo",
            "https://maldita.es/",
            ""
        )
        val catalog = urls.mapIndexed { index, url ->
            ClaimReviewEntry(id = "c$index", claimText = claim, ratingLabel = "Falso", publisherName = "Maldita.es", reviewUrl = url)
        }
        assertTrue(ClaimReviewMatcher.findMatchingClaims(article, catalog).isEmpty())

        assertTrue(ClaimReviewMatcher.isSpecificReviewUrl("https://maldita.es/desinfo/20261007/fotografia-alvise-abalos/"))
        assertTrue(ClaimReviewMatcher.isSpecificReviewUrl("https://www.newtral.es/feijoo-pensiones-bulo/20261101/"))
    }

    @Test
    fun claimReviewMatcher_detectsProperNamesButNotSentenceStarts() {
        val names = ClaimReviewMatcher.properNameTokens("No, esta imagen de Koldo y Ester Muñoz con el PSOE no es real")
        assertEquals(setOf("koldo", "ester", "munoz", "psoe"), names)
    }
}
