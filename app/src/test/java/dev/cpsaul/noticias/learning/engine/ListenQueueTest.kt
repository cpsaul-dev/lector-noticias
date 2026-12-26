package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListenQueueTest {
    private val list = listOf("a", "b", "c", "d")

    private fun next(
        queue: List<String> = emptyList(),
        anchor: String? = "a",
        continuous: Boolean = true,
        alreadyPlayed: Set<String> = emptySet(),
        exists: (String) -> Boolean = { true }
    ) = ListenQueue.next(queue, list, anchor, continuous, alreadyPlayed, exists)

    @Test
    fun withoutAQueueItFollowsTheList() {
        assertEquals("b", next()?.articleId)
        assertEquals("c", next(anchor = "b")?.articleId)
    }

    @Test
    fun stopsAtTheEndOutsideTheListOrWithContinuousListeningOff() {
        assertNull(next(anchor = "d"))
        assertNull(next(anchor = "z"))
        assertNull(next(anchor = null))
        assertNull(next(continuous = false))
    }

    @Test
    fun theQueueGoesFirstEvenWithContinuousListeningOff() {
        assertEquals(ListenQueue.Step("x", listOf("y"), fromQueue = true), next(queue = listOf("x", "y"), continuous = false))
    }

    @Test
    fun afterTheQueueItReturnsToTheListWithoutRepeating() {
        assertEquals("c", next(alreadyPlayed = setOf("b", "x"))?.articleId)
    }

    @Test
    fun deletedArticlesAreSkipped() {
        assertEquals(ListenQueue.Step("y", emptyList(), fromQueue = true), next(queue = listOf("x", "y"), exists = { it != "x" }))
        assertEquals("c", next(exists = { it != "b" })?.articleId)
    }

    @Test
    fun addRemoveAndMoveUp() {
        assertEquals(listOf("a", "b"), ListenQueue.toggle(listOf("a"), "b"))
        assertEquals(listOf("b"), ListenQueue.toggle(listOf("a", "b"), "a"))
        assertEquals(listOf("a", "c", "b"), ListenQueue.moveUp(listOf("a", "b", "c"), "c"))
        assertEquals(listOf("a", "b"), ListenQueue.moveUp(listOf("a", "b"), "a"))
    }
}
