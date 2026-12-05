package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class WritingDiffTest {
    private fun render(parts: List<DiffPart>) = parts.joinToString("") {
        when (it.kind) {
            DiffPart.Kind.SAME -> it.text
            DiffPart.Kind.REMOVED -> "[-${it.text.trim()}-] "
            DiffPart.Kind.ADDED -> "{+${it.text.trim()}+} "
        }
    }.trim()

    @Test
    fun marcaLaPalabraCambiada() {
        val parts = WritingDiff.words("Die Regierung hat beschliesst.", "Die Regierung hat beschlossen.")
        assertEquals("Die Regierung hat [-beschliesst.-] {+beschlossen.+}", render(parts))
    }

    @Test
    fun sinCambios_todoIgual() {
        val parts = WritingDiff.words("Das ist gut.", "Das ist gut.")
        assertEquals(listOf(DiffPart("Das ist gut.", DiffPart.Kind.SAME)), parts)
    }

    @Test
    fun palabraAnadidaYQuitada() {
        val parts = WritingDiff.words("Ich gehe Schule.", "Ich gehe in die Schule.")
        assertEquals("Ich gehe {+in die+} Schule.", render(parts))
        val removed = WritingDiff.words("Ich habe gestern gestern gearbeitet.", "Ich habe gestern gearbeitet.")
        assertEquals(1, removed.count { it.kind == DiffPart.Kind.REMOVED })
    }

    @Test
    fun espaciosRaros_noCuentanComoCambio() {
        val parts = WritingDiff.words("Das  ist gut.", "Das ist gut.")
        assertEquals(0, parts.count { it.kind != DiffPart.Kind.SAME })
    }
}
