package dev.cpsaul.noticias.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.13.2: los menús de la web del medio («Diesen Artikel anhören», «Merkliste» de KURIER) se colaban
 * en el texto del artículo, se leían y se traducían como si fueran parte de la noticia.
 */
class PageChromeFilterTest {

    private val body1 = "Manuela Schwesig will Parteivorsitzende der SPD werden. Die Ministerpräsidentin von " +
        "Mecklenburg-Vorpommern gab ihre Kandidatur am Abend auf Instagram bekannt."
    private val body2 = "„Diese Entscheidung habe ich bewusst jetzt getroffen“, sagte die 52-Jährige."

    /** Lo que se guardó en 1.13.0 de un artículo de KURIER (captura de Saúl). */
    private val storedKurier = """
        # Manuela Schwesig will SPD-Chefin werden

        ## Diesen Artikel anhören

        Um diesen Artikel anhören zu können, benötigen Sie ein KURIER-Abo.

        ## Merkliste

        Hier können Sie interessante Artikel speichern, um sie später zu lesen und wiederzufinden.

        $body1

        $body2
    """.trimIndent()

    @Test
    fun storedArticlesLoseTheSiteMenus() {
        val clean = PageChromeFilter.clean(storedKurier)
        assertEquals("# Manuela Schwesig will SPD-Chefin werden\n\n$body1\n\n$body2", clean)
    }

    @Test
    fun theSpanishTranslationOfTheMenusIsAlsoRecognised() {
        val translated = "## Escucha este artículo\n\nPara poder escuchar este artículo, necesitas una suscripción a KURIER.\n\n" +
            "## Lista de favoritos\n\nAquí puedes guardar artículos interesantes para leerlos más tarde y volver a encontrarlos.\n\n" +
            "Manuela Schwesig quiere ser presidenta del SPD."
        assertEquals("Manuela Schwesig quiere ser presidenta del SPD.", PageChromeFilter.clean(translated))
    }

    @Test
    fun htmlDialogsAndBookmarkBoxesAreNotExtracted() {
        val html = """
            <html><body><article class="article">
              <h1>Manuela Schwesig will SPD-Chefin werden</h1>
              <div class="audio-player-teaser" role="dialog">
                <h2>Diesen Artikel anhören</h2>
                <p>Um diesen Artikel anhören zu können, benötigen Sie ein KURIER-Abo.</p>
              </div>
              <div class="bookmark-tooltip">
                <h2>Merkliste</h2>
                <p>Hier können Sie interessante Artikel speichern, um sie später zu lesen und wiederzufinden.</p>
              </div>
              <div class="share-bar"><p>Artikel teilen</p></div>
              <p>$body1</p>
              <p>$body2</p>
            </article></body></html>
        """.trimIndent()
        val md = ReadabilityMarkdownExtractor.htmlToMarkdown(html)
        assertEquals("# Manuela Schwesig will SPD-Chefin werden\n\n$body1\n\n$body2", md)
    }

    @Test
    fun menusWithUnknownClassesAreCaughtByTheirText() {
        val html = """
            <html><body><article>
              <h2>Diesen Artikel anhören</h2>
              <p>Um diesen Artikel anhören zu können, benötigen Sie ein KURIER-Abo.</p>
              <p>$body1</p>
            </article></body></html>
        """.trimIndent()
        assertEquals(body1, ReadabilityMarkdownExtractor.htmlToMarkdown(html))
    }

    @Test
    fun aWrapperWithMostOfTheTextIsKeptEvenIfItsClassLooksLikeAMenu() {
        val long = (1..6).joinToString(" ") { body1 }
        val html = """<html><body><form id="aspnetForm"><article class="article-share-wrapper"><p>$long</p><p>$body2</p></article></form></body></html>"""
        val md = ReadabilityMarkdownExtractor.htmlToMarkdown(html)
        assertTrue(md.contains(body2))
        assertTrue(md.contains(body1))
    }

    @Test
    fun realParagraphsAreNeverRemoved() {
        val text = "Die Regierung will das Abo-Modell der ÖBB reformieren. Teilen wollen die Länder die Kosten nicht.\n\n" +
            "Hier können Sie nicht nur parken: die Stadt plant ein neues Viertel.\n\n" +
            "## Kommentar der Redaktion\n\nDas Budget wird teurer."
        assertEquals(text, PageChromeFilter.clean(text))
        assertFalse(PageChromeFilter.isChromeLine("Teilen wollen die Länder die Kosten nicht."))
        assertFalse(PageChromeFilter.isChromeLine("![Foto](https://example.org/a.jpg)"))
    }

    @Test
    fun ifEverythingLooksLikeAMenuTheTextIsLeftAlone() {
        assertEquals("## Merkliste", PageChromeFilter.clean("## Merkliste"))
    }
}
