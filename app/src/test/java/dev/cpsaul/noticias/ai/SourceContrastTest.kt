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

    @Test
    fun everyViewKeepsItsTextAndTheOutletOfEachQuote() {
        val contrast = parse(
            """```json
            {"articulo": "La ley protege a los inquilinos.", "visiones": [{"idea": "El tope ya vació el mercado una vez", "quien": "Los caseros", "texto": "Creen que habrá menos pisos.", "cambia": "La ley puede dañar a quien alquila.", "citas": [{"fuente": 3, "cita": "«Habrá menos pisos»"}, {"fuente": 2, "cita": ""}]}],
             "verificadores": [{"fuente": 4, "texto": "El verificador lo da por falso.", "cita": "No es cierto"}]}
            ```"""
        )!!
        val view = contrast.views.single()
        assertEquals(listOf("El tope ya vació el mercado una vez", "Los caseros", "Creen que habrá menos pisos.", "La ley puede dañar a quien alquila."),
            listOf(view.idea, view.holder, view.text, view.bearing))
        assertEquals(listOf("https://m3.example/a" to "Habrá menos pisos", "https://m2.example/a" to null), view.quotes.map { it.source.url to it.text })
        assertEquals("Falso", contrast.factChecks.single().quote.source.verdict)
    }

    /** Lo decidió Saúl: la cita se enseña aunque no esté en el texto; lo comprueba quien lee, con el enlace. */
    @Test
    fun quotesAreNotChecked() {
        val view = parse("""{"visiones": [{"quien": "x", "texto": "Dice 900 millones.", "cambia": "y", "citas": [{"fuente": 2, "cita": "frase que no está en el texto"}]}]}""")!!.views.single()
        assertEquals("frase que no está en el texto", view.quotes.single().text)
    }

    @Test
    fun onlyTheQuotationMarksAroundTheWholeQuoteAreRemoved() {
        fun quote(text: String) = AiJson.quote(org.json.JSONObject().put("cita", text), "cita")
        assertEquals("Habrá menos pisos", quote("“Habrá menos pisos”"))
        assertEquals("“¡Basta!”: los caseros protestan", quote("“¡Basta!”: los caseros protestan"))
        assertEquals("«Uno» y «dos»", quote("«Uno» y «dos»"))
        assertNull(quote(""))
    }

    /** Sin un texto que se haya mandado no hay enlace que enseñar. El artículo abierto no es otro medio. */
    @Test
    fun aSourceThatWasNotSentHasNoLink() {
        val contrast = parse(
            """{"visiones": [{"quien": "a", "texto": "t", "cambia": "z", "citas": [{"fuente": 9, "cita": "c"}]}, {"quien": "b", "texto": "t", "cambia": "z", "citas": [{"fuente": 1, "cita": "c"}]},
            {"quien": "c", "texto": "t", "cambia": "z", "citas": []}], "verificadores": [{"fuente": 8, "texto": "t"}]}"""
        )!!
        assertTrue(contrast.isEmpty)
    }

    /** 2.10.1 (Saúl): un trozo de la misma noticia no aporta nada; la IA tiene que decir qué cambia. */
    @Test
    fun withoutSayingWhatItChangesItIsLeftOut() {
        val contrast = parse("""{"visiones": [{"quien": "Un abad", "texto": "La ceremonia une al país.", "cambia": "", "citas": [{"fuente": 2, "cita": "c"}]}]}""")!!
        assertTrue(contrast.views.isEmpty())
    }

    @Test
    fun anAnswerThatIsNotTheJsonIsNull() {
        assertNull(parse("No encontré puntos de vista distintos."))
        assertNull(parse("""{"visiones": [{"texto": "cortada", "texto": "sin acab"""))
        assertTrue(parse("""{"visiones": [], "verificadores": []}""")!!.isEmpty)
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
