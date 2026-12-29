package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceContrastTest {

    private fun article(id: String, feed: String, title: String, body: String, at: Long = 0L) =
        ArticleEntity(
            id = id, feedId = feed, title = title, contentMarkdown = body,
            url = "https://$feed.example/$id", publishedAt = at
        )

    private val names = mapOf("pais" to "El País", "rtve" to "RTVE", "eldiario" to "elDiario.es")
    private val nameOf: (ArticleEntity) -> String = { names[it.feedId] ?: it.feedId }

    private val pais = article(
        "1", "pais", "El Gobierno aprueba la reforma",
        "El Consejo de Ministros aprobó este martes la reforma de las pensiones con el apoyo de los sindicatos.\n\nLa patronal se opone."
    )
    private val rtve = article(
        "2", "rtve", "Luz verde a la reforma de las pensiones",
        "La reforma **eleva las cotizaciones** de las rentas más altas a partir de 2027, según el texto aprobado.", at = 5
    )
    private val diario = article(
        "3", "eldiario", "Los sindicatos celebran la reforma",
        "CCOO y UGT consideran que la reforma \"protege a los pensionistas\" frente a la inflación de los próximos años.", at = 3
    )

    @Test
    fun oneSourceIsNotEnoughForAContrast() {
        val sameOutlet = article("4", "pais", "Otra pieza", "Texto")
        val candidates = SourceContrastBuilder.selectSources(pais, listOf(pais, sameOutlet), nameOf)
        assertEquals(1, candidates.size)
        assertFalse(SourceContrastBuilder.hasEnoughSources(candidates))
    }

    @Test
    fun twoSectionsOfTheSameNewspaperAreOneOutlet() {
        // Dos feeds (portada e internacional) del mismo dominio no cuentan como dos medios.
        val portada = ArticleEntity(id = "a", feedId = "ep-portada", title = "Reforma", contentMarkdown = "Texto",
            url = "https://elpais.com/espana/a.html", publishedAt = 1L)
        val internacional = ArticleEntity(id = "b", feedId = "ep-inter", title = "Reforma II", contentMarkdown = "Texto largo",
            url = "https://www.elpais.com/internacional/b.html", publishedAt = 2L)
        val candidates = SourceContrastBuilder.selectSources(portada, listOf(internacional), { it.feedId })
        assertEquals(1, candidates.size)
        assertFalse(SourceContrastBuilder.hasEnoughSources(candidates))
        assertEquals("bbc.co.uk", SourceContrastBuilder.registrableDomain("feeds.bbci.co.uk".replace("bbci", "bbc")))
        assertEquals("orf.at", SourceContrastBuilder.registrableDomain("rss.orf.at"))
    }

    @Test
    fun selectSourcesKeepsOneArticlePerOutletWithTheOpenOneFirst() {
        val candidates = SourceContrastBuilder.selectSources(pais, listOf(rtve, diario, pais), nameOf)
        assertEquals(listOf("El País", "RTVE", "elDiario.es"), candidates.map { it.sourceName })
        assertEquals(listOf(1, 2, 3), candidates.map { it.number })
        assertEquals("1", candidates.first().article.id)
        assertTrue(SourceContrastBuilder.hasEnoughSources(candidates))
    }

    @Test
    fun quotesMustAppearVerbatimInTheirOwnArticle() {
        assertTrue(QuoteMatcher.appearsIn("eleva las cotizaciones de las rentas más altas", rtve))
        assertTrue(QuoteMatcher.appearsIn("la reforma «protege a los pensionistas» frente a la inflación", diario))
        // Una paráfrasis no vale
        assertFalse(QuoteMatcher.appearsIn("sube las cotizaciones de las rentas más altas", rtve))
        // Una cita demasiado corta no prueba nada
        assertFalse(QuoteMatcher.appearsIn("la reforma", rtve))
    }

    private val candidates = SourceContrastBuilder.selectSources(pais, listOf(rtve, diario), nameOf)
    private fun view(source: Int, quote: String, kind: String = "amplia", here: String = "") =
        """{"tipo": "$kind", "fuente": $source, "cita": "$quote", "aqui": "$here"}"""
    private fun parse(vararg views: String, first: Int = 1, among: List<ContrastCandidate> = candidates) =
        SourceContrastBuilder.parse("""{"visiones": [${views.joinToString(",")}]}""", among, first)!!

    @Test
    fun quotesAreShownAsWholeSentencesAndOutletsWithoutQuoteKeepTheirHeadline() {
        val result = parse(view(2, "eleva las cotizaciones de las rentas más altas"), first = 3)
        assertEquals(listOf(3, 4), result.views.map { it.number })
        assertEquals("La reforma eleva las cotizaciones de las rentas más altas a partir de 2027, según el texto aprobado.", result.views[0].quote)
        assertEquals(ViewKind.ENRICHES, result.views[0].kind)
        assertEquals(listOf("elDiario.es", null, null), result.views[1].let { listOf(it.sourceName, it.quote, it.kind) })
    }

    @Test
    fun inventedQuotesAndUnknownOutletsAreDropped() {
        val result = parse(
            view(2, "la reforma castiga a la clase media con nuevos impuestos"),
            view(9, "eleva las cotizaciones de las rentas más altas"),
            // La cita es real, pero de otro medio.
            view(3, "eleva las cotizaciones de las rentas más altas"),
            // El artículo abierto no es «otro medio».
            view(1, "aprobó este martes la reforma de las pensiones con el apoyo")
        )
        assertEquals(4, result.dropped)
        assertTrue(result.views.all { it.quote == null })
        assertEquals(listOf("RTVE", "elDiario.es"), result.views.map { it.sourceName })
    }

    /** Un recorte puede decir lo contrario que su frase: se enseña entera. */
    @Test
    fun aCutQuoteGetsItsWholeSentenceBack() {
        val denial = article("d", "rtve", "Pensiones", "El ministro negó que la reforma vaya a recortar las pensiones de los jubilados actuales. Habrá una comisión.")
        val two = SourceContrastBuilder.selectSources(pais, listOf(denial), nameOf)
        assertEquals(
            "El ministro negó que la reforma vaya a recortar las pensiones de los jubilados actuales.",
            parse(view(2, "la reforma vaya a recortar las pensiones de los jubilados"), among = two).views.single().quote
        )
    }

    @Test
    fun anotherVersionNeedsTheSentenceOfTheOpenArticle() {
        val a = article("a", "pais", "Incendio en la nave", "El incendio de la nave dejó 12 heridos leves, según los bomberos de la ciudad. La nave estaba vacía desde hace años.")
        val b = article("b", "rtve", "Fuego en una nave", "El incendio de la nave dejó 15 heridos, según fuentes del hospital comarcal.")
        val two = SourceContrastBuilder.selectSources(a, listOf(b), nameOf)
        fun run(here: String) = parse(view(2, "dejó 15 heridos, según fuentes del hospital", "contrapone", here), among = two).views.single()
        val good = run("dejó 12 heridos leves, según los bomberos")
        assertEquals(ViewKind.OPPOSES, good.kind)
        assertEquals("El incendio de la nave dejó 12 heridos leves, según los bomberos de la ciudad.", good.here)
        // Sin frase del artículo, o inventada, no se dice que lo contrapone.
        listOf("", "dejó 40 heridos graves, según los bomberos de la ciudad").forEach {
            assertEquals(ViewKind.ENRICHES, run(it).kind)
            assertNull(run(it).here)
        }
    }

    @Test
    fun whatTheOpenArticleAlreadySaysAddsNothing() {
        val copy = article("c", "rtve", "Reforma", pais.contentMarkdown)
        val two = SourceContrastBuilder.selectSources(pais, listOf(copy), nameOf)
        val result = parse(view(2, "aprobó este martes la reforma de las pensiones con el apoyo"), among = two)
        assertNull(result.views.single().quote)
        assertEquals(0, result.dropped)
    }

    @Test
    fun parseReturnsNullOnlyWhenTheAnswerIsNotTheJson() {
        assertNull(SourceContrastBuilder.parse("no es JSON", candidates))
        assertNull(SourceContrastBuilder.parse("""{"puntos": []}""", candidates))
        val empty = SourceContrastBuilder.parse("```json\n{\"visiones\": []}\n```", candidates)
        assertNotNull(empty)
        assertEquals(SourceContrastBuilder.headlines(candidates), empty!!.views)
    }

    @Test
    fun theSameTextInTwoOutletsIsOneSource() {
        val wire = "El Consejo de Ministros aprobó este martes la reforma de las pensiones con el apoyo de los sindicatos mayoritarios. " +
            "La patronal se opone y anuncia que estudiará acciones. El texto pasa ahora al Congreso, que lo votará antes del verano. " +
            "El Gobierno confía en sumar los apoyos necesarios entre sus socios habituales para que la norma entre en vigor en enero."
        val same = SourceContrastBuilder.selectSources(article("a", "pais", "Reforma", wire), listOf(article("b", "rtve", "Reforma", wire)), nameOf)
        assertEquals(listOf(listOf("El País", "RTVE")), SourceContrastBuilder.sameTextGroups(same).map { it.sorted() })
    }

    @Test
    fun promptCarriesEveryOutletNumberedWithItsText() {
        val candidates = SourceContrastBuilder.selectSources(pais, listOf(rtve, diario), nameOf)
        val spec = AiPromptBuilder.build(AITaskType.ContrastSources("c", SourceContrastBuilder.toPromptItems(candidates)))
        assertEquals(NewsAiRules.TASK_CONTRAST, spec.taskId)
        assertTrue(spec.expectJson)
        assertTrue(spec.systemPrompt.contains("excerpts from 3 different outlets"))
        assertTrue(spec.userPrompt.contains("[1] Source: El País"))
        assertTrue(spec.userPrompt.contains("[3] Source: elDiario.es"))
        assertTrue(spec.userPrompt.contains("eleva las cotizaciones"))
    }
}
