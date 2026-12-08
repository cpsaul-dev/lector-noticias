package dev.cpsaul.noticias.data.factcheck

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** V4.4: con un artículo en alemán se avisa de que ningún verificador consultado lo cubre. */
class VerifierCoverageTest {
    @Test
    fun germanHasNoCoverageButSpanishAndEnglishDo() {
        assertTrue(VerifierCoverage.hasGap("de"))
        assertTrue(VerifierCoverage.hasGap("de-AT"))
        assertFalse(VerifierCoverage.hasGap("es"))
        assertFalse(VerifierCoverage.hasGap("en"))
        assertFalse(VerifierCoverage.hasGap("unknown"))
        assertFalse(VerifierCoverage.hasGap(""))
    }
}
