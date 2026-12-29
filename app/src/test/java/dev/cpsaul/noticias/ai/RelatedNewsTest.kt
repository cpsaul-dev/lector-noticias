package dev.cpsaul.noticias.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

/** «Contexto» (2.10.0): relacionadas siempre; línea temporal solo con al menos tres sucesos de días distintos. */
class RelatedNewsTest {

    private fun source(n: Int, day: String) =
        SourceText(n, "Medio $n", "Titular $n", "", "https://m$n.example/a", Instant.parse("${day}T10:00:00Z").toEpochMilli())

    private val sources = listOf(
        source(1, "2026-12-20"), source(2, "2026-12-10"), source(3, "2026-10-02"), source(4, "2026-11-11"), source(5, "2026-12-10"), source(6, "2026-12-21")
    )

    private fun items(vararg numbers: Int) = numbers.joinToString(",", "[", "]") { """{"fuente": $it, "texto": "Frase $it"}""" }
    private fun parse(steps: String, related: String) =
        RelatedNewsBuilder.parse("""{"antecedentes": $steps, "relacionadas": $related}""", sources, ZoneOffset.UTC)!!

    @Test
    fun threeStepsMakeATimelineInDateOrder() {
        val related = parse(items(2, 3, 4), items(6, 5))
        assertEquals(listOf(3, 4, 2), related.timeline.map { it.source.number })
        assertEquals(listOf(6, 5), related.items.map { it.source.number })
        assertEquals("Frase 3", related.timeline.first().text)
    }

    @Test
    fun withFewerStepsThereIsOnlyTheList() {
        val two = parse(items(4, 3), items(6))
        assertTrue(two.timeline.isEmpty())
        assertEquals(listOf(3, 4, 6), two.items.map { it.source.number })
        // Tres noticias de solo dos días tampoco son una secuencia.
        assertTrue(parse(items(2, 5, 3), items()).timeline.isEmpty())
    }

    @Test
    fun unknownRepeatedAndOpenStoriesAreLeftOut() {
        val related = parse(items(2, 3, 4, 4), items(1, 9, 2, 6))
        assertEquals(listOf(3, 4, 2), related.timeline.map { it.source.number })
        assertEquals(listOf(6), related.items.map { it.source.number })
    }

    @Test
    fun anAnswerThatIsNotTheJsonIsNull() {
        assertNull(RelatedNewsBuilder.parse("Antecedentes: …", sources))
        assertNull(RelatedNewsBuilder.parse("""{"otra": []}""", sources))
        assertTrue(parse("[]", "[]").isEmpty)
    }
}
