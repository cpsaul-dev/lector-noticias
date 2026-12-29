package dev.cpsaul.noticias.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Notas de los verificadores bajo el párrafo donde está su frase (1.8.0). Desde la 2.9.0 no hay otras. */
class ArticleNotesTest {

    private val article = """
        **Bruselas.** La red eléctrica europea cerró el tercer trimestre con un 62 % de la electricidad procedente de fuentes renovables, según el informe trimestral que publicó este martes la asociación de operadores de transporte.

        El informe atribuye parte del avance a las interconexiones entre países. Los enlaces reforzados entre España, Francia y Alemania permitieron recortar un 18 % los vertidos.

        «Tenemos la energía, pero no siempre la red para moverla», declaró la presidenta de la asociación, Marta Lindqvist.

        Los operadores prevén instalar 22 gigavatios hora (GWh) de baterías antes de 2030. Fuentes del sector aseguran que el plan se retrasará un año.
    """.trimIndent()

    @Test
    fun notesGoUnderTheirParagraphAndForeignSentencesGetNothing() {
        val verifiers = listOf(
            VerifierHit("Maldita.es", "https://maldita.es/z", null, "Fuentes del sector aseguran que el plan se retrasará un año."),
            VerifierHit("Full Fact", "https://fullfact.org/x", "Engañoso", "El informe atribuye parte del avance a las interconexiones entre países."),
            VerifierHit("Maldita.es", "https://maldita.es/y", null, "Una frase que no está en el artículo de ninguna manera.")
        )
        val notes = ArticleNotesBuilder.build(ArticleNotesBuilder.blocks(article), verifiers)
        assertEquals(listOf(1, 3), notes.map { it.blockIndex })
        assertEquals(listOf(NoteKind.VERIFIER_VERDICT, NoteKind.VERIFIER_RELATED), notes.map { it.kind })
        assertEquals("Engañoso", notes.first().verdict)
        assertNotNull(notes.first().url)
    }

    @Test
    fun neverMoreThanFiveNotes() {
        val hits = ArticleNotesBuilder.blocks(article).flatMap { block ->
            block.split(Regex("""(?<=\.)\s+""")).filter { it.split(' ').size >= 6 }
                .map { VerifierHit("Maldita.es", "https://maldita.es/x", null, it.trim().trimEnd('.')) }
        }
        assertTrue(hits.size > ArticleNotesBuilder.MAX_NOTES)
        assertEquals(ArticleNotesBuilder.MAX_NOTES, ArticleNotesBuilder.build(ArticleNotesBuilder.blocks(article), hits).size)
    }
}
