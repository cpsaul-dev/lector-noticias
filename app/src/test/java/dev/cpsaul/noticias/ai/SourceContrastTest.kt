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
    private val aproboPais = """{"fuente": 1, "cita": "aprobó este martes la reforma de las pensiones con el apoyo de los sindicatos"}"""
    private val elevaRtve = """{"fuente": 2, "cita": "eleva las cotizaciones de las rentas más altas a partir de 2027"}"""
    private val protegeDiario = """{"fuente": 3, "cita": "CCOO y UGT consideran que la reforma \"protege a los pensionistas\" frente a la inflación"}"""
    private fun point(kind: String, text: String, vararg quotes: String) =
        """{"tipo": "$kind", "texto": "$text", "citas": [${quotes.joinToString(",")}]}"""
    private fun parse(vararg points: String, first: Int = 1) =
        SourceContrastBuilder.parse("""{"puntos": [${points.joinToString(",")}]}""", candidates, "es", first)!!

    @Test
    fun everySentenceCarriesItsNumberedQuotesAndSharedQuotesKeepTheirNumber() {
        val result = parse(
            point("anade", "La reforma eleva las cotizaciones de las rentas más altas a partir de 2027.", elevaRtve),
            point("añade", "CCOO y UGT consideran que protege a los pensionistas frente a la inflación.", protegeDiario),
            point("anade", "Las rentas más altas pagarán más cotizaciones.", elevaRtve),
            first = 3
        )
        assertEquals(listOf(listOf(3), listOf(4), listOf(3)), result.claims.map { it.citations })
        assertEquals(listOf(3, 4), result.citations.map { it.number })
        assertEquals("RTVE", result.citations.first().sourceName)
        assertEquals("2", result.citations.first().article.id)
        assertEquals(0, result.dropped)
    }

    @Test
    fun inventedQuotesAndUnknownOutletsAreDropped() {
        val result = parse(
            point("anade", "La reforma castiga a la clase media.", """{"fuente": 2, "cita": "la reforma castiga a la clase media con nuevos impuestos"}"""),
            point("anade", "Un medio que no existe.", """{"fuente": 9, "cita": "aprobó este martes la reforma de las pensiones"}"""),
            // La cita es real, pero de otro medio.
            point("anade", "La reforma eleva las cotizaciones.", """{"fuente": 3, "cita": "eleva las cotizaciones de las rentas más altas a partir de 2027"}"""),
            point("anade", "Sin cita.")
        )
        assertTrue(result.claims.isEmpty())
        assertTrue(result.citations.isEmpty())
        assertEquals(4, result.dropped)
    }

    /** Una cita real no vale de percha: la frase tiene que contar lo que dice su párrafo. */
    @Test
    fun aRealQuoteCannotCarryAnotherStory() {
        val result = parse(
            point("anade", "La reforma eleva las cotizaciones un 4 %.", elevaRtve),
            point("anade", "Los hospitales públicos cerrarán varias plantas durante las vacaciones.", elevaRtve),
            point("anade", "La reforma no eleva las cotizaciones de las rentas más altas.", elevaRtve)
        )
        assertTrue(result.claims.toString(), result.claims.isEmpty())
        assertEquals(3, result.dropped)
    }

    @Test
    fun agreementNeedsTwoOutletsThatEachSayIt() {
        val result = parse(
            point("coincide", "Se aprobó la reforma de las pensiones con el apoyo de los sindicatos.", aproboPais),
            // RTVE no habla del apoyo sindical: no es una coincidencia.
            point("coincide", "Los sindicatos apoyaron la reforma aprobada este martes.", aproboPais, elevaRtve)
        )
        assertTrue(result.claims.toString(), result.claims.isEmpty())
        val body = "El Consejo de Ministros aprobó la reforma de las pensiones este martes, con el apoyo de los sindicatos y sin la patronal."
        val both = SourceContrastBuilder.selectSources(pais, listOf(article("5", "rtve", "Reforma", body)), nameOf)
        val ok = SourceContrastBuilder.parse(
            """{"puntos": [${point("coincide", "El Consejo de Ministros aprobó la reforma de las pensiones con el apoyo de los sindicatos.", aproboPais,
                """{"fuente": 2, "cita": "aprobó la reforma de las pensiones este martes, con el apoyo de los sindicatos"}""")}]}""",
            both, "es"
        )!!
        assertEquals(listOf(1, 2), ok.claims.single().citations)
    }

    /** En lo que difieren, las cifras las dan las citas: la frase no puede repartirlas entre los medios. */
    @Test
    fun differencesNameTheTopicAndLetTheQuotesSpeak() {
        val a = article("a", "pais", "Incendio en la nave", "El incendio de la nave dejó 12 heridos leves, según los bomberos de la ciudad.")
        val b = article("b", "rtve", "Fuego en una nave", "El incendio de la nave dejó 15 heridos, según fuentes del hospital comarcal.")
        val two = SourceContrastBuilder.selectSources(a, listOf(b), nameOf)
        val q = arrayOf("""{"fuente": 1, "cita": "dejó 12 heridos leves, según los bomberos"}""", """{"fuente": 2, "cita": "dejó 15 heridos, según fuentes del hospital"}""")
        fun run(text: String) = SourceContrastBuilder.parse("""{"puntos": [${point("difiere", text, *q)}]}""", two, "es")!!
        assertEquals(1, run("El número de heridos del incendio de la nave.").claims.size)
        assertTrue(run("Hubo 15 heridos según El País y 12 según RTVE en el incendio.").claims.isEmpty())
    }

    @Test
    fun whatAnotherOutletAddsCannotComeFromTheOpenArticle() {
        assertTrue(parse(point("anade", "El Consejo de Ministros aprobó la reforma de las pensiones.", aproboPais)).claims.isEmpty())
    }

    @Test
    fun parseReturnsNullOnlyWhenTheAnswerIsNotTheJson() {
        assertNull(SourceContrastBuilder.parse("no es JSON", candidates, "es"))
        assertNull(SourceContrastBuilder.parse("""{"coincidencias": []}""", candidates, "es"))
        val empty = SourceContrastBuilder.parse("```json\n{\"puntos\": []}\n```", candidates, "es")
        assertNotNull(empty)
        assertTrue(empty!!.claims.isEmpty())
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
