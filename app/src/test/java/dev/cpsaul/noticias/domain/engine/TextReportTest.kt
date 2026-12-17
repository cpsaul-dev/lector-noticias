package dev.cpsaul.noticias.domain.engine

import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextReportTest {

    private val published = LocalDate.of(2026, 12, 17).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    private val hour = 60L * 60 * 1000

    private fun report(
        body: String,
        title: String = "Titular de prueba",
        url: String = "https://www.elpais.com/espana/2026-12-17/noticia.html",
        author: String? = "Ana Pérez",
        publishedAt: Long = published,
        truncated: Boolean = false,
        imageUrl: String? = null,
        now: Long = published + 10 * hour
    ) = TextReports.analyze(title, body, url, author, publishedAt, truncated, imageUrl, now)

    @Test
    fun anonymousSourcesAreQuotedLiterallyInSpanishGermanAndEnglish() {
        val r = report(
            "El Gobierno prepara una subida del salario mínimo, según fuentes cercanas al Ministerio de Trabajo. " +
                "Die Koalition einigt sich, heißt es aus Regierungskreisen in Wien. " +
                "The deal was agreed, according to people familiar with the talks."
        )
        assertEquals(3, r.anonymousSourceSentences.size)
        assertTrue(r.anonymousSourceSentences.first().startsWith("El Gobierno prepara"))
    }

    @Test
    fun namedAttributionCountsWhenThereIsANameAndAVerb() {
        val r = report(
            "La inflación bajó en noviembre, según el Instituto Nacional de Estadística. " +
                "«No habrá recortes», dijo Carlos Cuerpo en el Congreso. " +
                "El tiempo será soleado durante toda la semana en el norte."
        )
        assertEquals(2, r.namedSourceSentences)
        assertTrue(r.anonymousSourceSentences.isEmpty())
        assertEquals(1, r.quotes)
    }

    @Test
    fun figureWithSourceInThePreviousSentenceIsNotFlagged() {
        val r = report(
            "Eurostat publicó este martes sus datos de empleo de la zona euro. " +
                "El paro se situó en el 6,3 % en octubre, una décima menos que en septiembre. " +
                "Unos 3.000 manifestantes recorrieron después el centro de la ciudad con pancartas."
        )
        assertEquals(2, r.figureSentences)
        assertEquals(1, r.figuresWithoutSourceCount)
        assertTrue(r.figuresWithoutSource.single().startsWith("Unos 3.000"))
    }

    @Test
    fun yearsAloneAreNotFigures() {
        val r = report("La reforma de 2019 sigue vigente en todo el país y nadie la ha cambiado desde entonces.")
        assertEquals(0, r.figureSentences)
    }

    @Test
    fun primarySourcePrefersTheArticlesOwnLinkToTheInstitution() {
        val body = "Según el [INE](https://www.ine.es/dyngs/Prensa/IPC1125.htm), los precios subieron un 2,9 %. " +
            "Lo publica también [otro diario](https://www.elmundo.es/economia.html) y lo recoge el [blog propio](https://elpais.com/blog)."
        val r = report(body)
        val ine = r.primarySources.single { it.name == "INE" }
        assertTrue(ine.linkedByArticle)
        assertEquals("https://www.ine.es/dyngs/Prensa/IPC1125.htm", ine.url)
        // Los enlaces al propio medio no cuentan.
        assertEquals(listOf("ine.es", "elmundo.es"), r.linkedSites.map { it.host })
    }

    @Test
    fun primarySourceWithoutLinkUsesTheOfficialHomepage() {
        val r = report("Laut Statistik Austria stieg die Inflation im November auf 4,1 Prozent, so die Daten der Behörde.")
        val stat = r.primarySources.single()
        assertEquals("https://www.statistik.at", stat.url)
        assertFalse(stat.linkedByArticle)
    }

    @Test
    fun acronymsInsideWordsAreNotInstitutions() {
        val r = report("La línea ferroviaria funciona de nuevo y el tráfico circula con normalidad en la zona.")
        assertTrue(r.primarySources.isEmpty())
    }

    @Test
    fun headlineFigureMissingFromBodyIsShown() {
        val body = "El Gobierno ha aprobado un plan de vivienda con ayudas para el alquiler joven. ".repeat(8)
        val r = report(body, title = "El Gobierno aprueba 5.000 millones para vivienda")
        assertTrue(r.headlineFiguresNotInBody.isNotEmpty())
    }

    @Test
    fun headlineIsNotComparedWithAnExcerpt() {
        val r = report("Entradilla corta del feed sobre vivienda.", title = "El Gobierno aprueba 5.000 millones", truncated = true)
        assertTrue(r.headlineFiguresNotInBody.isEmpty())
    }

    @Test
    fun questionHeadline() {
        assertTrue(report("Cuerpo del texto con suficiente longitud para analizar.", title = "¿Subirán los precios en 2027?").headlineIsQuestion)
    }

    @Test
    fun sponsoredAndPressReleaseMarkers() {
        val austrian = report("Entgeltliche Einschaltung\nDie neue Kampagne des Landes startet im Jänner mit vielen Angeboten.")
        assertEquals(PaidKind.SPONSORED, austrian.paidOrPress?.kind)
        val path = report("Texto normal de la pieza sobre un producto nuevo.", url = "https://www.elmundo.es/contenido-patrocinado/2026/x.html")
        assertEquals(PaidKind.SPONSORED, path.paidOrPress?.kind)
        val ots = report("Die Gewerkschaft fordert mehr Lohn für alle Beschäftigten im Handel.\nRückfragehinweis: Pressestelle", url = "https://www.ots.at/presseaussendung/OTS_1")
        assertEquals(PaidKind.PRESS_RELEASE, ots.paidOrPress?.kind)
        // «Anzeige» como denuncia no es publicidad.
        assertNull(report("Die Polizei hat Anzeige gegen den Fahrer erstattet, wie ein Sprecher bestätigte.").paidOrPress)
    }

    @Test
    fun agencyBylineAtTheEdges() {
        assertEquals(listOf("APA"), report("Wien (APA) - Die Regierung hat sich auf ein Budget geeinigt und es vorgestellt.").agencies)
        assertEquals(listOf("EFE"), report("Texto largo de la noticia sobre política exterior.", author = "EFE").agencies)
        assertEquals(listOf("agencias"), report("Texto de la noticia sobre el temporal en el norte.\nRedacción / Agencias").agencies)
        assertTrue(report("La Asociación de Prensa APAesta no existe y no es una agencia real del todo.").agencies.isEmpty())
    }

    @Test
    fun correctionNoteIsQuoted() {
        val r = report("El alcalde presentó el presupuesto municipal ayer. Corrección: una versión anterior decía que eran 30 millones.")
        assertNotNull(r.correctionNote)
        assertTrue(r.correctionNote!!.startsWith("Corrección:"))
    }

    @Test
    fun oldDatesNeedTwoFullDatesAllOlderThanAYear() {
        val old = report("El 12 de marzo de 2021 se aprobó la ley. El 3 de abril de 2021 entró en vigor en todo el país.")
        assertEquals(2021, old?.oldDates?.newestYear)
        val recent = report("El 12 de marzo de 2021 se aprobó la ley. El 15 de diciembre de 2026 se reformó de nuevo en el Congreso.")
        assertNull(recent.oldDates)
        val single = report("El 12 de marzo de 2021 se aprobó la ley que hoy se discute de nuevo.")
        assertNull(single.oldDates)
        val german = report("Am 5. März 2020 begann der Lockdown. Am 14. Dezember 2020 folgte der nächste in ganz Österreich.")
        assertEquals(2020, german.oldDates?.newestYear)
    }

    @Test
    fun breakingNewsUnderTwoHours() {
        assertTrue(report("Texto de última hora sobre el incendio.", now = published + hour).isBreaking)
        assertFalse(report("Texto de última hora sobre el incendio.", now = published + 3 * hour).isBreaking)
    }

    @Test
    fun imageSearchLinksEncodeThePhotoAddress() {
        val links = report("Texto con foto de la manifestación en el centro.", imageUrl = "https://img.example.com/a b.jpg?x=1").imageSearch
        assertEquals(listOf("Google Lens", "TinEye", "Bing"), links.map { it.name })
        assertTrue(links.all { it.url.contains("https%3A%2F%2Fimg.example.com%2Fa+b.jpg%3Fx%3D1") })
        assertTrue(report("Texto sin foto.", imageUrl = null).imageSearch.isEmpty())
    }

    @Test
    fun baseDomainKeepsCountrySecondLevels() {
        assertEquals("orf.at", TextReports.baseDomain("wien.orf.at"))
        assertEquals("bbc.co.uk", TextReports.baseDomain("news.bbc.co.uk"))
        assertEquals("parlament.gv.at", TextReports.baseDomain("www2.parlament.gv.at"))
    }

    @Test
    fun reportTextsDescribeAndNeverJudge() {
        // V0.3 y V8.4: ni «fiable» ni «manipula» ni «sin sesgo»; y la hoja dice que no es una verificación.
        val banned = listOf("fiable", "reliab", "manipul", "omite", "oculta", "sesgad", "biased", "neutral", "bulo", "fake", "engañ", "mislead")
        listOf("values", "values-en").forEach { dir ->
            val file = listOf(File("src/main/res/$dir/strings_verificacion_texto.xml"), File("app/src/main/res/$dir/strings_verificacion_texto.xml"))
                .first { it.isFile }
            val text = file.readText().lowercase()
            banned.forEach { word -> assertFalse("«$word» en $dir", text.contains(word)) }
            assertTrue(text.contains("text_report_footer"))
        }
    }
}
