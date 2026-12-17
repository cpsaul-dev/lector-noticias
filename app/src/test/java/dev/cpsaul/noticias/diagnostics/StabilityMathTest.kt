package dev.cpsaul.noticias.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StabilityMathTest {

    @Test
    fun onlyRealFailuresCount() {
        assertEquals("Bloqueo (ANR)", StabilityMath.kindOf(6, 100))
        assertEquals("Cierre nativo", StabilityMath.kindOf(5, 400))
        assertEquals("Sin memoria en primer plano", StabilityMath.kindOf(3, 100))
        // Android libera memoria con Pulse en segundo plano: normal.
        assertNull(StabilityMath.kindOf(3, 400))
        // El usuario la cerró (REASON_USER_REQUESTED = 10) o salió con normalidad (1).
        assertNull(StabilityMath.kindOf(10, 100))
        assertNull(StabilityMath.kindOf(1, 100))
    }

    @Test
    fun startTimesKeepTheLastOnesAndGiveTheMedian() {
        var starts = StabilityMath.parseLongs("900, 1100,x,")
        assertEquals(listOf(900L, 1100L), starts)
        starts = StabilityMath.pushBounded(starts, 5000, 2)
        assertEquals(listOf(1100L, 5000L), starts)
        assertEquals(3050L, StabilityMath.median(starts))
        assertEquals(1000L, StabilityMath.median(listOf(3000, 1000, 500)))
        assertEquals(0L, StabilityMath.median(emptyList()))
    }
}
