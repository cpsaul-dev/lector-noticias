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

    @Test
    fun parseDropsInventedQuotesAndTheirAngle() {
        val candidates = SourceContrastBuilder.selectSources(pais, listOf(rtve, diario), nameOf)
        val raw = """
            ```json
            {"coincidencias": [
                {"hecho": "Se aprobó la reforma de las pensiones.", "fuentes": [1, 2, 3]},
                {"hecho": "Algo que solo dice un medio.", "fuentes": [2]}
             ],
             "medios": [
                {"fuente": 1, "enfoque": "El apoyo sindical.", "cita": "aprobó este martes la reforma de las pensiones con el apoyo de los sindicatos"},
                {"fuente": 2, "enfoque": "Inventado.", "cita": "la reforma castiga a la clase media con nuevos impuestos"},
                {"fuente": 9, "enfoque": "Medio que no existe.", "cita": "no importa"}
             ],
             "falta": "Solo RTVE habla de las cotizaciones."}
            ```
        """.trimIndent()

        val contrast = SourceContrastBuilder.parse(raw, candidates)
        assertNotNull(contrast)
        contrast!!
        assertEquals(1, contrast.points.size)
        assertEquals(listOf("El País", "RTVE", "elDiario.es"), contrast.points.first().sources)

        val (first, second, third) = contrast.entries
        assertEquals("El apoyo sindical.", first.focus)
        assertNotNull(first.quote)
        assertNull(second.quote)
        assertNull(second.focus)
        assertTrue(second.quoteRejected)
        assertNull(third.quote)
        assertFalse(third.quoteRejected)
        assertEquals("Solo RTVE habla de las cotizaciones.", contrast.missing)
    }

    @Test
    fun parseReturnsNullWhenNothingCanBeChecked() {
        val candidates = SourceContrastBuilder.selectSources(pais, listOf(rtve), nameOf)
        assertNull(SourceContrastBuilder.parse("no es JSON", candidates))
        assertNull(
            SourceContrastBuilder.parse(
                """{"coincidencias": [], "medios": [{"fuente": 1, "enfoque": "x", "cita": "una frase que no está en ningún texto real"}]}""",
                candidates
            )
        )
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
