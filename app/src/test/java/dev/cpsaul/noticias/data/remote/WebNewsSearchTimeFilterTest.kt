package dev.cpsaul.noticias.data.remote

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class WebNewsSearchTimeFilterTest {

    private fun ms(date: LocalDate) = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() + 12 * 3_600_000L

    @Test
    fun recentStoriesUseTheLastWeek() {
        val now = ms(LocalDate.of(2026, 12, 17))
        assertEquals("when:7d", WebNewsSearch.timeFilter(ms(LocalDate.of(2026, 12, 15)), now))
        assertEquals("when:7d", WebNewsSearch.timeFilter(0L, now))
    }

    @Test
    fun olderSavedStoriesSearchAroundTheirOwnDate() {
        val now = ms(LocalDate.of(2026, 12, 17))
        assertEquals("after:2026-11-06 before:2026-11-15", WebNewsSearch.timeFilter(ms(LocalDate.of(2026, 11, 10)), now))
    }
}
