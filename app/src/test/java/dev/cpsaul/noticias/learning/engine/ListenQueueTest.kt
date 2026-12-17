package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListenQueueTest {
    @Test
    fun goesToTheNextInTheList() {
        assertEquals("b", ListenQueue.next(listOf("a", "b", "c"), "a"))
        assertEquals("c", ListenQueue.next(listOf("a", "b", "c"), "b"))
    }

    @Test
    fun stopsAtTheEndOrOutsideTheList() {
        assertNull(ListenQueue.next(listOf("a", "b"), "b"))
        assertNull(ListenQueue.next(listOf("a", "b"), "z"))
        assertNull(ListenQueue.next(emptyList(), "a"))
    }
}
