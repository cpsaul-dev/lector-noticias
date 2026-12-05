package dev.cpsaul.noticias.data

import dev.cpsaul.noticias.data.local.RecentSearches
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentSearchesTest {
    @Test
    fun newestFirstWithoutDuplicates() {
        val list = RecentSearches.add(listOf("Wien", "energía"), "  wien ")
        assertEquals(listOf("wien", "energía"), list)
    }

    @Test
    fun keepsOnlyTheLastFive() {
        var list = emptyList<String>()
        listOf("uno", "dos", "tres", "cuatro", "cinco", "seis").forEach { list = RecentSearches.add(list, it) }
        assertEquals(listOf("seis", "cinco", "cuatro", "tres", "dos"), list)
    }

    @Test
    fun ignoresTooShortQueries() {
        assertEquals(listOf("Wien"), RecentSearches.add(listOf("Wien"), " a "))
    }
}
