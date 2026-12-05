package dev.cpsaul.noticias.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryRowScrollTest {

    @Test
    fun itemAlreadyCenteredNeedsNoScroll() {
        assertEquals(0f, centerScrollDelta(itemOffset = 450, itemSize = 100, viewportStart = 0, viewportEnd = 1000), 0.001f)
    }

    @Test
    fun itemCutAtTheRightEdgeScrollsTowardsTheEnd() {
        // Como en la captura: «General» asomando por el borde derecho.
        val delta = centerScrollDelta(itemOffset = 950, itemSize = 160, viewportStart = 0, viewportEnd = 1000)
        assertEquals(530f, delta, 0.001f)
    }

    @Test
    fun itemOnTheLeftScrollsBack() {
        val delta = centerScrollDelta(itemOffset = -80, itemSize = 100, viewportStart = 0, viewportEnd = 1000)
        assertEquals(-530f, delta, 0.001f)
    }

    @Test
    fun contentPaddingShiftsTheViewportCenter() {
        // Con contentPadding la parte visible empieza antes de 0 (viewportStartOffset negativo).
        val delta = centerScrollDelta(itemOffset = 400, itemSize = 100, viewportStart = -40, viewportEnd = 960)
        assertEquals(-10f, delta, 0.001f)
    }
}
