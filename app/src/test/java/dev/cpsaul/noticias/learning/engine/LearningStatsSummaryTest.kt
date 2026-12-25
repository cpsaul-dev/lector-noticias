package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class LearningStatsSummaryTest {
    private val zone = ZoneId.of("Europe/Vienna")
    private val today = LocalDate.of(2026, 12, 17)
    private fun at(day: LocalDate, hour: Int = 10): Long = day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private val now = at(today, 12)

    @Test
    fun overdueCardsCountToday() {
        val load = LearningStatsCalculator.dailyLoad(
            listOf(at(today.minusDays(3)), at(today, 20), at(today.plusDays(1)), at(today.plusDays(6)), at(today.plusDays(7))),
            now, zone
        )
        assertEquals(listOf(2, 1, 0, 0, 0, 0, 1), load)
    }

    @Test
    fun bestStreakUsesOneForgivenDayPerWeek() {
        // 5 días, un hueco perdonado, 3 días más = 8; luego hueco doble que corta
        val days = (0L..4L).map { today.minusDays(20 + it) } + (0L..2L).map { today.minusDays(16 + it) } +
            listOf(today.minusDays(1))
        assertEquals(8, LearningStatsCalculator.bestStreak(days.toSet()))
    }

    @Test
    fun summaryOnlyFromOwnData() {
        val s = LearningStatsCalculator.compute(
            activityTimestamps = listOf(at(today), at(today.minusDays(1)), at(today.minusDays(40))),
            cards = listOf(
                LearningStatsCalculator.ScheduledCard(at(today.plusDays(2)), started = true),
                LearningStatsCalculator.ScheduledCard(at(today.minusDays(1)), started = false)
            ),
            masteredWords = 3,
            totalWords = 12,
            nowMillis = now,
            zone = zone
        )
        assertEquals(2, s.streakDays)
        assertEquals(2, s.bestStreakDays)
        assertEquals(listOf(0, 0, 1, 0, 0, 0, 0), s.dailyLoad)
        assertEquals(1, s.newWaiting)
        assertEquals(2, s.activeDaysLast30)
        assertTrue(s.hasData)
    }

    @Test
    fun shareTextHasWordMeaningAndSentence() {
        val text = CardShareText.build("die Regierung, -en", "el gobierno", "Die Regierung tritt zurück.", null, "The Voile")
        assertEquals("die Regierung, -en — el gobierno\n«Die Regierung tritt zurück.»\nThe Voile", text)
    }
}
