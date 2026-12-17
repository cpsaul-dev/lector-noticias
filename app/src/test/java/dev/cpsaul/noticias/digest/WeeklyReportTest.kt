package dev.cpsaul.noticias.digest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class WeeklyReportTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val day = WeeklyReport.DAY_MS
    private val now = LocalDateTime.of(2026, 12, 14, 9, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private val feeds = mapOf(
        "std" to ("Der Standard" to "Austria"),
        "pais" to ("El País" to "España"),
        "orf" to ("ORF" to "Austria")
    )

    @Test
    fun countsArticlesOnceAndComparesWithTheWeekBefore() {
        val reads = listOf(
            ReadEntry(now - day, "a", "std"),
            ReadEntry(now - day + 1000, "a", "std"),
            ReadEntry(now - 2 * day, "b", "orf"),
            ReadEntry(now - 3 * day, "c", "pais"),
            ReadEntry(now - 9 * day, "d", "pais")
        )
        val r = WeeklyReport.build(now, zone, reads, feeds, emptyList(), emptyList(), emptyList())
        assertEquals(3, r.articlesRead)
        assertEquals(1, r.articlesReadPreviousWeek)
        assertEquals(listOf("Austria" to 2, "España" to 1), r.topCategories)
        assertEquals(3, r.activeDays)
    }

    @Test
    fun learningNumbersAndStreak() {
        val reviews = listOf(
            ReviewEntry(now - 2 * 3600_000, practice = false),
            ReviewEntry(now - day, practice = false),
            ReviewEntry(now - 2 * day, practice = false),
            ReviewEntry(now - 4 * day, practice = false),
            ReviewEntry(now - day, practice = true)
        )
        val sessions = listOf(SessionEntry(now - day, activeMillis = 600_000, listenedMillis = 120_000))
        val r = WeeklyReport.build(now, zone, emptyList(), feeds, reviews, listOf(now - day, now - 20 * day), sessions)
        assertEquals(4, r.cardReviews)
        assertEquals(1, r.practiceExercises)
        assertEquals(1, r.newWords)
        assertEquals(3, r.reviewStreakDays)
        assertEquals(10, r.learningMinutes)
        assertEquals(2, r.listeningMinutes)
    }

    @Test
    fun streakSurvivesUntilYouReviewToday() {
        val reviews = listOf(ReviewEntry(now - day, false), ReviewEntry(now - 2 * day, false))
        assertEquals(2, WeeklyReport.build(now, zone, emptyList(), feeds, reviews, emptyList(), emptyList()).reviewStreakDays)
    }

    @Test
    fun emptyWeek() {
        assertTrue(WeeklyReport.build(now, zone, emptyList(), feeds, emptyList(), emptyList(), emptyList()).isEmpty)
    }

    @Test
    fun readingLogRoundTripAndPrune() {
        val entries = listOf(ReadEntry(now, "a\tb", "std"), ReadEntry(now - 70 * day, "old", "orf"))
        val text = entries.joinToString("") { ReadingLogFormat.line(it) + "\n" } + "basura\n"
        val parsed = ReadingLogFormat.parse(text)
        assertEquals(listOf("a b", "old"), parsed.map { it.articleId })
        assertEquals(listOf("a b"), ReadingLogFormat.pruned(parsed, now).map { it.articleId })
    }

    @Test
    fun nextDigestTime() {
        val at = LocalDateTime.of(2026, 12, 14, 7, 30)
        assertEquals(30L, DigestTiming.delayUntil(at, 8, 0).toMinutes())
        assertEquals(23 * 60L + 30, DigestTiming.delayUntil(at, 7, 0).toMinutes())
    }
}
