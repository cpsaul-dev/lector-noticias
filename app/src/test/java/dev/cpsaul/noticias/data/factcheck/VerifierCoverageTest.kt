package dev.cpsaul.noticias.data.factcheck

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** V4.4: se avisa cuando ningún verificador consultado publica en el idioma del artículo. Desde la 2.9.0, el alemán sí. */
class VerifierCoverageTest {
    @Test
    fun spanishEnglishAndGermanAreCovered() {
        assertTrue(VerifierCoverage.hasGap("fr"))
        assertFalse(VerifierCoverage.hasGap("de-AT"))
        assertFalse(VerifierCoverage.hasGap("es"))
        assertFalse(VerifierCoverage.hasGap("en"))
        assertFalse(VerifierCoverage.hasGap("unknown"))
        assertFalse(VerifierCoverage.hasGap(""))
    }
}
