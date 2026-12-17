package dev.cpsaul.noticias.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** «Buscar en el artículo»: coincidencias sin mayúsculas ni tildes, en los textos que se ven. */
class ReaderFindTest {

    @Test
    fun ignoresCaseAndAccents() {
        val hits = ReaderFind.hits(listOf("El Ministério y el MINISTERIO."), "ministerio")
        assertEquals(2, hits.size)
        assertEquals(ReaderFind.Hit(0, 0, 3, 13), hits[0])
    }

    @Test
    fun foldingKeepsPositions() {
        val text = "Àustria, Österreich, ñandú"
        assertEquals(text.length, ReaderFind.foldText(text).length)
        assertEquals(listOf(9..13), ReaderFind.rangesIn(text, "oster"))
    }

    @Test
    fun positionsAreOnTheVisibleTextWithoutMarkdown() {
        // El lector pinta «Dijo que la reforma llega» sin los asteriscos ni el enlace.
        val block = "Dijo **que** la [reforma](https://x.at) llega"
        val hits = ReaderFind.hits(listOf(block), "reforma")
        assertEquals(1, hits.size)
        assertEquals("reforma", ReaderFind.segments(block)[0].substring(hits[0].start, hits[0].end))
    }

    @Test
    fun listsCountEachLineAsItsOwnSegment() {
        val blocks = listOf("# Título", "- uno y dos\n- dos y tres", "1. dos\n2. cuatro")
        val hits = ReaderFind.hits(blocks, "dos")
        assertEquals(
            listOf(ReaderFind.Hit(1, 0, 6, 9), ReaderFind.Hit(1, 1, 0, 3), ReaderFind.Hit(2, 0, 0, 3)),
            hits
        )
    }

    @Test
    fun tooShortQueriesAndDividersFindNothing() {
        assertTrue(ReaderFind.hits(listOf("a b c"), "a").isEmpty())
        assertTrue(ReaderFind.hits(listOf("---", "```\ncódigo\n```"), "código").isEmpty())
    }

    @Test
    fun stepWrapsAround() {
        assertEquals(0, ReaderFind.step(2, 3, 1))
        assertEquals(2, ReaderFind.step(0, 3, -1))
        assertEquals(-1, ReaderFind.step(0, 0, 1))
    }
}
