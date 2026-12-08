package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class PracticePriorityTest {

    private fun item(id: String, known: Boolean = false, started: Boolean = false, due: Boolean = false, lapses: Int = 0) =
        PracticePriority.Item(id, known, started, due, lapses)

    @Test
    fun dueFirst_thenMostLapses_thenLearning_knownLast() {
        val items = listOf(
            item("conocida", known = true, started = true, due = true),
            item("nueva"),
            item("falla1", started = true, lapses = 1),
            item("toca", started = true, due = true),
            item("falla3", started = true, lapses = 3)
        )
        repeat(5) { seed ->
            assertEquals(
                listOf("toca", "falla3", "falla1", "nueva", "conocida"),
                PracticePriority.order(items, Random(seed))
            )
        }
    }

    @Test
    fun sameTier_isShuffled_butDeterministicWithTheSameSeed() {
        val items = (1..8).map { item("p$it") }
        assertEquals(PracticePriority.order(items, Random(7)), PracticePriority.order(items, Random(7)))
        val orders = (0 until 10).map { PracticePriority.order(items, Random(it)) }.toSet()
        assert(orders.size > 1)
    }
}
