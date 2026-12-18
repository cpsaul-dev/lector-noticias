package dev.cpsaul.noticias.learning.engine

import dev.cpsaul.noticias.learning.audio.SpeechVoices
import dev.cpsaul.noticias.learning.audio.VoiceCandidate
import dev.cpsaul.noticias.learning.model.FsrsRating
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class LeechAndWeeklyTest {

    @Test
    fun leechStartsAtFiveLapsesAndNeverForKnownWords() {
        assertFalse(LeechPolicy.isLeech(4))
        assertTrue(LeechPolicy.isLeech(5))
        assertFalse(LeechPolicy.isLeech(9, declaredKnown = true))
    }

    @Test
    fun snoozeIsTwoWeeks() {
        assertEquals(14L * 86_400_000L, LeechPolicy.snoozedUntil(0L))
    }

    @Test
    fun otherSentenceSkipsTheShownOneAndBlanks() {
        val shown = "Die Regierung hat das Gesetz beschlossen."
        val other = LeechPolicy.otherSentence(listOf(" $shown ", "", "Das Gesetz gilt ab Jänner."), shown)
        assertEquals("Das Gesetz gilt ab Jänner.", other)
        assertNull(LeechPolicy.otherSentence(listOf(shown), shown))
    }

    @Test
    fun snoozedCardLeavesTheRoundWithoutCountingAsReviewed() {
        val s = ReviewSessionState.start(listOf("a", "b")).afterGrade(FsrsRating.AGAIN) // b, a
        val skipped = s.skipCurrent() // quita b
        assertEquals(listOf("a"), skipped.queue)
        assertEquals(s.reviewed, skipped.reviewed)
        assertEquals(s.step + 1, skipped.step)
        // Si la apartada estaba también al final de la cola (por «Otra vez»), sale del todo
        val requeued = ReviewSessionState.start(listOf("a", "b")).afterGrade(FsrsRating.AGAIN).afterGrade(FsrsRating.GOOD)
        assertEquals(listOf("a"), requeued.queue)
        assertTrue(requeued.skipCurrent().isFinished)
    }

    @Test
    fun practiceMinutesUseTheMedianOnlyWithEnoughSessions() {
        val min = 60_000L
        assertEquals(3, PracticeDurations.minutes(listOf(10 * min, 2 * min), defaultMinutes = 3))
        assertEquals(4, PracticeDurations.minutes(listOf(2 * min, 4 * min, 30 * min), defaultMinutes = 3))
        // Nunca menos de 1 ni más de 10
        assertEquals(10, PracticeDurations.minutes(listOf(40 * min, 50 * min, 55 * min), defaultMinutes = 3))
        assertEquals(1, PracticeDurations.minutes(listOf(20_000L, 25_000L, 30_000L), defaultMinutes = 3))
        // Sesiones de segundos o de horas no cuentan
        assertEquals(3, PracticeDurations.minutes(listOf(1_000L, 2 * 60 * min, 5 * min), defaultMinutes = 3))
    }

    @Test
    fun practiceSamplesKeepTheLastTen() {
        var list = emptyList<Long>()
        repeat(12) { list = PracticeDurations.append(list, 60_000L + it) }
        assertEquals(10, list.size)
        assertEquals(60_011L, list.last())
        assertEquals(list, PracticeDurations.append(list, 500L))
    }

    @Test
    fun weeklyGoalCountsDistinctDaysFromMonday() {
        val zone = ZoneId.of("Europe/Vienna")
        fun at(date: String, hour: Int) = LocalDate.parse(date).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        // Miércoles 16 de diciembre de 2026; el lunes es el 14
        val now = at("2026-12-16", 20)
        val ts = listOf(at("2026-12-13", 10), at("2026-12-14", 9), at("2026-12-14", 21), at("2026-12-16", 8))
        assertEquals(2, WeeklyGoal.activeDaysThisWeek(ts, now, zone))
        val activity = LearningStreak.compute(ts, now, zone)
        assertEquals(2, activity.activeDaysThisWeek)
    }

    @Test
    fun knownSetsCacheLastsOneMinute() {
        assertTrue(KnownSetsCache.isFresh(1_000L, 1_000L))
        assertTrue(KnownSetsCache.isFresh(1_000L, 60_999L))
        assertFalse(KnownSetsCache.isFresh(1_000L, 61_000L))
        assertFalse(KnownSetsCache.isFresh(5_000L, 1_000L))
    }

    @Test
    fun austrianVoiceCanWinOverAnOfflineGermanOne() {
        val voices = listOf(
            VoiceCandidate("de-de-local", "de", "DE", 400, false, false),
            VoiceCandidate("de-at-network", "de", "AT", 400, true, false)
        )
        assertEquals("de-de-local", SpeechVoices.chooseVoice(voices, "de", "AT")?.name)
        assertEquals("de-at-network", SpeechVoices.chooseVoice(voices, "de", "AT", preferCountryEvenIfOnline = true)?.name)
    }
}
