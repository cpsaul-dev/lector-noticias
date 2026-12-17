package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.local.ArticleEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverageSignalsTest {

    private val t0 = 1_765_000_000_000L
    private val hour = 60L * 60 * 1000

    private fun art(id: String, url: String, body: String, at: Long = t0, author: String? = null, title: String = "Titel") =
        ArticleEntity(id = id, feedId = "f-$id", title = title, contentMarkdown = body, url = url, publishedAt = at, author = author)

    private val wire = "Wien (APA) - Bei einem schweren Busunglück in der Steiermark sind am Dienstagabend mehrere Menschen " +
        "verletzt worden. Der Bus kam laut Polizei auf der Landesstraße von der Fahrbahn ab und stürzte eine Böschung hinunter. " +
        "Die Ursache ist noch unklar, die Ermittlungen laufen. Die Feuerwehr war mit einem Großaufgebot im Einsatz."

    @Test
    fun sameWireCopyInSeveralOutletsIsOneGroupWithTheAgency() {
        val a = art("a", "https://www.derstandard.at/story/1", wire)
        val b = art("b", "https://www.diepresse.com/2", wire + " Mehr dazu in Kürze.")
        val c = art("c", "https://orf.at/stories/3", "Ein eigener Bericht über das Unglück mit Stimmen aus dem Ort und einer ganz anderen Darstellung des Hergangs, die die Redaktion selbst recherchiert hat.")
        val groups = CoverageSignalsEngine.sameTextGroups(listOf(a, b, c))
        assertEquals(1, groups.size)
        assertEquals(listOf("a", "b"), groups.single().articleIds)
        assertEquals("APA", groups.single().agency)
    }

    @Test
    fun differentFiguresForTheSameThingShowEachOutletsSentence() {
        val a = art("a", "https://www.derstandard.at/1", "Bei dem Unglück gab es 12 Verletzte, sagte die Polizei am Abend.", at = t0)
        val b = art("b", "https://orf.at/2", "Laut Rettung wurden 15 Verletzte in Spitäler gebracht.", at = t0 + 2 * hour)
        val c = art("c", "https://www.krone.at/3", "Die Feuerwehr spricht von 12 Verletzten und zwei Toten im Bus.", at = t0 + hour)
        val diffs = CoverageSignalsEngine.figureDifferences(listOf(a, b, c))
        assertEquals(1, diffs.size)
        assertEquals("Verletzte", diffs.single().noun)
        assertEquals(listOf("12", "15"), diffs.single().mentions.map { it.figure })
        assertEquals(listOf("a", "b"), diffs.single().mentions.map { it.articleId })
    }

    @Test
    fun sameFiguresOrTimeWordsAreNoDifference() {
        val a = art("a", "https://elpais.com/1", "El incendio dejó 3 heridos tras 5 horas de trabajo de los bomberos en la zona.")
        val b = art("b", "https://elmundo.es/2", "Los bomberos atendieron a 3 heridos después de 7 horas de extinción en el monte.")
        assertTrue(CoverageSignalsEngine.figureDifferences(listOf(a, b)).isEmpty())
    }

    @Test
    fun countryFromProfileOrDomainAndSingleCountryNotice() {
        val at1 = art("a", "https://www.derstandard.at/1", "Die Regierung und die Opposition streiten über das Budget für das nächste Jahr.")
        val at2 = art("b", "https://orf.at/2", "Die Regierung und die Opposition sind sich beim Budget nicht einig, heißt es.")
        val signals = CoverageSignalsEngine.analyze(listOf(at1, at2))
        assertEquals("AT", signals.singleCountry)
        assertEquals(OutletOrigin("AT", "de"), signals.origins["a"])
        val es = art("c", "https://elpais.com/3", "El Gobierno de Austria y la oposición discuten por el presupuesto del año que viene.")
        val mixed = CoverageSignalsEngine.analyze(listOf(at1, es))
        assertNull(mixed.singleCountry)
        // elpais.com no dice el país por el dominio: sin ficha, queda sin país (no se inventa).
        assertNull(mixed.origins["c"]?.country)
        assertEquals("es", mixed.origins["c"]?.language)
    }

    @Test
    fun oneArticleHasNoSignals() {
        assertTrue(CoverageSignalsEngine.analyze(listOf(art("a", "https://orf.at/1", wire))).isEmpty)
    }
}
