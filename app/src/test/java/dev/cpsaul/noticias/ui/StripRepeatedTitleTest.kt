package dev.cpsaul.noticias.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class StripRepeatedTitleTest {
    private val title = "Wien Modern: Gedenken an Friedrich und Gertraud Cerha"

    @Test
    fun removesHeadingThatRepeatsTheTitleAfterTheImage() {
        val md = "![foto](x.jpg)\n\n# $title\n\nHören Sie sich diesen Artikel an"
        assertEquals("![foto](x.jpg)\n\nHören Sie sich diesen Artikel an", stripRepeatedTitle(md, title))
    }

    @Test
    fun keepsBodyWhenFirstLineIsDifferent() {
        val md = "## Otra cosa\n\nTexto"
        assertEquals(md, stripRepeatedTitle(md, title))
    }
}
