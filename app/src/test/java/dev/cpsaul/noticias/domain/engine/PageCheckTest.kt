package dev.cpsaul.noticias.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageCheckTest {

    private val url = "https://www.derstandard.at/story/3000000123/regierung-einigt-sich-auf-budget"
    private val published = 1_765_000_000_000L

    private fun check(page: RawPage?, title: String = "Regierung einigt sich auf Budget") =
        PageChecks.evaluate(url, title, published, page, nowMs = published + 86_400_000L)

    @Test
    fun noAnswerIsUnreachableAndStillOffersTheArchive() {
        val r = check(null)
        assertEquals(PageStatus.UNREACHABLE, r.status)
        assertEquals("https://web.archive.org/web/*/$url", r.archiveUrl)
    }

    @Test
    fun goneBlockedAndRedirectedHome() {
        assertEquals(PageStatus.GONE, check(RawPage(404, url, null)).status)
        assertEquals(PageStatus.GONE, check(RawPage(410, url, null)).status)
        assertEquals(PageStatus.BLOCKED, check(RawPage(403, url, null)).status)
        assertEquals(PageStatus.REDIRECTED_AWAY, check(RawPage(200, "https://www.derstandard.at/", "<html></html>")).status)
        // Una redirección a la misma noticia con otra ruta no es una retirada.
        assertFalse(PageChecks.redirectedAway(url, "https://www.derstandard.at/consent/tcf/story/3000000123/regierung-einigt-sich-auf-budget"))
    }

    @Test
    fun publishedWithSameTitleAndOutletSuffixIsNoChange() {
        val html = "<html><head><title>Regierung einigt sich auf Budget - derStandard.at</title></head><body><article>Text.</article></body></html>"
        val r = check(RawPage(200, url, html))
        assertEquals(PageStatus.PUBLISHED, r.status)
        assertNull(r.newTitle)
        assertNull(r.correctionNote)
    }

    @Test
    fun changedTitleCorrectionAndLaterModificationAreReported() {
        val html = """<html><head><meta property="og:title" content="Budget: Regierung verschiebt Einigung">
            <meta property="article:modified_time" content="2025-12-07T10:00:00+01:00"></head>
            <body><article><p>Die Regierung hat die Einigung verschoben.</p>
            <p>Korrektur: In einer früheren Version stand, dass das Budget beschlossen sei.</p></article></body></html>"""
        val r = check(RawPage(200, url, html))
        assertEquals("Budget: Regierung verschiebt Einigung", r.newTitle)
        assertNotNull(r.correctionNote)
        assertTrue(r.correctionNote!!.startsWith("Korrektur"))
        assertNotNull(r.modifiedAt)
    }

    @Test
    fun titleComparisonIgnoresCaseAccentsAndPunctuation() {
        assertFalse(PageChecks.titleChanged("El Gobierno aprueba la reforma", "El gobierno aprueba la reforma | EL PAÍS"))
        assertTrue(PageChecks.titleChanged("El Gobierno aprueba la reforma", "El Gobierno retira la reforma"))
    }
}
