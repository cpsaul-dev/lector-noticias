package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.domain.engine.ClaimReviewEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** «Contrastar» (2.10.0): la app no comprueba lo que dice la IA; solo le pone a cada cita su medio y su enlace. */
class SourceContrastTest {

    private fun source(n: Int, factCheck: Boolean = false) =
        SourceText(n, "Medio $n", "Titular $n", "Texto $n", "https://m$n.example/a", 0L, isFactCheck = factCheck, verdict = "Falso".takeIf { factCheck })

    private val sources = listOf(source(1), source(2), source(3), source(4, factCheck = true))

    private fun parse(raw: String) = SourceContrastBuilder.parse(raw, sources)

    private fun side(source: Int, quote: String = "c", argument: String = "Porque sí.") = """[{"quien": "Q$source", "argumento": "$argument", "fuente": $source, "cita": "$quote"}]"""
    private fun debate(yes: String, no: String) = """{"debates": [{"pregunta": "¿Ayuda la ley?", "si": $yes, "no": $no}], "verificadores": []}"""

    @Test
    fun aDebateHasBothSidesWithTheirOutlet() {
        val contrast = parse(
            """```json
            {"debates": [{"pregunta": "¿Ayuda la ley a quien alquila?", "si": [{"quien": "El Gobierno", "argumento": "Frena las subidas.", "fuente": 1, "cita": "«Subirá menos»"}],
             "no": [{"quien": "Los caseros", "argumento": "Habrá menos pisos.", "fuente": 3, "cita": ""}]}],
             "verificadores": [{"fuente": 4, "texto": "El verificador lo da por falso.", "cita": "No es cierto"}]}
            ```"""
        )!!
        val found = contrast.debates.single()
        assertEquals("¿Ayuda la ley a quien alquila?", found.question)
        assertEquals(Triple("El Gobierno", "Frena las subidas.", "Subirá menos"), found.yes.single().let { Triple(it.holder, it.argument, it.quote.text) })
        assertEquals("https://m3.example/a" to null, found.no.single().quote.let { it.source.url to it.text })
        assertEquals("Falso", contrast.factChecks.single().quote.source.verdict)
    }

    /** Lo decidió Saúl: la cita se enseña aunque no esté en el texto; lo comprueba quien lee, con el enlace. */
    @Test
    fun quotesAreNotChecked() {
        assertEquals("frase que no está", parse(debate(side(2, "frase que no está"), side(3)))!!.debates.single().yes.single().quote.text)
    }

    /** 2.10.1 (Saúl): opiniones enfrentadas. Con un solo lado, o sin nadie de fuera del artículo, no hay debate. */
    @Test
    fun oneSideAloneIsNotADebate() {
        assertTrue(parse(debate(side(2), "[]"))!!.isEmpty)
        assertTrue(parse(debate(side(2), side(3, argument = "")))!!.isEmpty)
        assertTrue(parse(debate(side(1), side(1)))!!.isEmpty)
        // Un texto que no se mandó no tiene enlace que enseñar.
        assertTrue(parse(debate(side(2), side(9)))!!.isEmpty)
        assertEquals(1, parse(debate(side(1), side(3)))!!.debates.size)
    }

    @Test
    fun onlyTheQuotationMarksAroundTheWholeQuoteAreRemoved() {
        fun quote(text: String) = AiJson.quote(org.json.JSONObject().put("cita", text), "cita")
        assertEquals("Habrá menos pisos", quote("“Habrá menos pisos”"))
        assertEquals("“¡Basta!”: los caseros protestan", quote("“¡Basta!”: los caseros protestan"))
        assertEquals("«Uno» y «dos»", quote("«Uno» y «dos»"))
        assertNull(quote(""))
    }

    @Test
    fun anAnswerThatIsNotTheJsonIsNull() {
        assertNull(parse("No encontré puntos de vista distintos."))
        assertNull(parse("""{"debates": [{"pregunta": "cortada", "si": "sin acab"""))
        assertTrue(parse("""{"debates": [], "verificadores": []}""")!!.isEmpty)
    }

    @Test
    fun outletsAreDomainsAndSavedArticlesOpenInTheApp() {
        val saved = ArticleEntity(id = "s", feedId = "f", title = " Titular ", contentMarkdown = "**Hola** [mundo](https://x.example)", url = "https://www.diario.es/a", publishedAt = 1L)
        assertEquals("diario.es", SourceContrastBuilder.outletKey(saved, "Diario"))
        assertEquals("bbc.co.uk", SourceContrastBuilder.registrableDomain("feeds.bbc.co.uk"))
        assertEquals("orf.at", SourceContrastBuilder.registrableDomain("rss.orf.at"))
        val text = SourceText.of(2, saved, "Diario")
        assertEquals(listOf("Titular", "Hola mundo", saved), listOf(text.title, text.text, text.saved))
        assertNull(SourceText.of(2, saved.copy(id = "web:ES:es:1"), "Diario").saved)
        val claim = SourceText.of(3, ClaimReviewEntry("1", "Un bulo", "Verificación publicada", "Verificador", "https://v.example/1", publishedDate = "2026-12-18"))
        assertEquals(listOf(true, null, "2026-12-18"), listOf(claim.isFactCheck, claim.verdict, java.time.Instant.ofEpochMilli(claim.publishedAt).toString().take(10)))
    }

    @Test
    fun theSearchPlanIsCleanedAndHasAFallback() {
        val plan = SearchPlan.parse(
            """{"busquedas": [{"texto": "\"caseros\" ley vivienda site:x.es before:2026-01-01", "idioma": "es"}, {"texto": "housing law Spain", "idioma": "EN"}, {"texto": "Mieten", "idioma": "xx"}, {"texto": ""}],
            "verificadores": "ley vivienda"}""", "de"
        )!!
        assertEquals(listOf("caseros ley vivienda" to "es", "housing law Spain" to "en", "Mieten" to "de"), plan.searches.map { it.query to it.language })
        assertEquals("ley vivienda", plan.factCheckQuery)
        val abroad = SearchPlan.parse("""{"busquedas": [{"texto": "rent cap landlords", "idioma": "en", "pais": "in"}, {"texto": "loyers", "idioma": "fr", "pais": null}]}""", "es")!!
        assertEquals(listOf("en" to "IN", "fr" to null), abroad.searches.map { it.language to it.country })
        assertNull(SearchPlan.parse("no sé", "es"))
        assertEquals("Titular de la noticia", SearchPlan.byHeadline("«Titular de la noticia»", "es").searches.single().query)
    }
}
