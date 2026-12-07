package dev.cpsaul.noticias.learning.engine

import dev.cpsaul.noticias.learning.model.FsrsRating
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fórmulas de FSRS-4.5 con los pesos por defecto (comité de vocabulario, iteración 1). */
class FsrsSchedulerTest {

    private val dayMs = 86_400_000L

    @Test
    fun initialDifficulty_followsFsrs45_andNeverCollapsesToTheMinimum() {
        assertEquals(5.1618, FsrsScheduler.initDifficulty(FsrsRating.GOOD), 1e-4)
        assertEquals(7.6214, FsrsScheduler.initDifficulty(FsrsRating.AGAIN), 1e-4)
        assertEquals(6.3916, FsrsScheduler.initDifficulty(FsrsRating.HARD), 1e-4)
        assertEquals(3.9320, FsrsScheduler.initDifficulty(FsrsRating.EASY), 1e-4)

        val first = FsrsScheduler.review(FsrsCardState(), FsrsRating.GOOD, 0L)
        assertEquals(5.1618, first.difficulty, 1e-4)
    }

    @Test
    fun twoGoodsOnTime_giveAboutTwoWeeks_notThreeWeeks() {
        val now = 100 * dayMs
        val first = FsrsScheduler.review(FsrsCardState(), FsrsRating.GOOD, now)
        val second = FsrsScheduler.review(first, FsrsRating.GOOD, first.nextReviewMillis)
        assertTrue("S=${second.stabilityDays}", second.stabilityDays in 13.0..15.5)
        // Con «Bien» la dificultad se queda donde estaba (reversión a la media hacia D0(Bien))
        assertEquals(first.difficulty, second.difficulty, 1e-6)
    }

    @Test
    fun againRaisesDifficulty_goodAfterwardsBringsItBackSlowly() {
        val now = 100 * dayMs
        val learned = FsrsScheduler.review(FsrsCardState(), FsrsRating.GOOD, now)
        val failed = FsrsScheduler.review(learned, FsrsRating.AGAIN, learned.nextReviewMillis)
        assertTrue(failed.difficulty > learned.difficulty + 1.0)
        val recovered = FsrsScheduler.review(failed, FsrsRating.GOOD, failed.nextReviewMillis)
        assertTrue(recovered.difficulty < failed.difficulty)
        assertTrue(recovered.difficulty > learned.difficulty)
    }

    @Test
    fun manyGoods_neverPushDifficultyToTheFloor() {
        var card = FsrsScheduler.review(FsrsCardState(), FsrsRating.GOOD, 0L)
        repeat(8) { card = FsrsScheduler.review(card, FsrsRating.GOOD, card.nextReviewMillis) }
        assertTrue("D=${card.difficulty}", card.difficulty > 4.0)
    }

    @Test
    fun notKnowingItTheFirstTime_isNotALapse() {
        val first = FsrsScheduler.review(FsrsCardState(), FsrsRating.AGAIN, 0L)
        assertEquals(0, first.lapses)
        val forgot = FsrsScheduler.review(
            FsrsScheduler.review(first, FsrsRating.GOOD, first.nextReviewMillis),
            FsrsRating.AGAIN,
            10 * dayMs
        )
        assertEquals(1, forgot.lapses)
    }

    @Test
    fun legacyCards_areRepairedOnce_keepingStabilityAndDates() {
        val legacy = FsrsCardState(stabilityDays = 21.0, difficulty = 1.0, reps = 3, nextReviewMillis = 5L)
        val repaired = FsrsScheduler.repairLegacy(legacy, "fsrs-4.5-default")
        assertEquals(FsrsScheduler.DEFAULT_DIFFICULTY, repaired.difficulty, 1e-9)
        assertEquals(21.0, repaired.stabilityDays, 1e-9)
        assertEquals(5L, repaired.nextReviewMillis)
        assertEquals(legacy, FsrsScheduler.repairLegacy(legacy, FsrsScheduler.VERSION))
        val fresh = FsrsCardState()
        assertEquals(fresh, FsrsScheduler.repairLegacy(fresh, "fsrs-4.5-default"))
    }

    @Test
    fun againIsLimitedPerRound_soADifficultWordCannotLoopForever() {
        var session = ReviewSessionState.start(listOf("dura", "fácil"))
        repeat(ReviewSessionState.MAX_REQUEUES + 1) {
            while (session.current != "dura") session = session.afterGrade(FsrsRating.GOOD)
            session = session.afterGrade(FsrsRating.AGAIN)
        }
        assertFalse("dura" in session.queue)
        assertTrue(session.isFinished)
    }

    @Test
    fun fuzz_spreadsWordsSavedTogether_withinFivePercent() {
        val now = 100 * dayMs
        val base = FsrsScheduler.review(FsrsCardState(), FsrsRating.GOOD, now)
        val seconds = (1..20).map { id ->
            FsrsScheduler.review(base, FsrsRating.GOOD, base.nextReviewMillis, fuzzSeed = "v$id".hashCode()).nextReviewMillis
        }
        assertTrue(seconds.toSet().size > 10)
        val plain = FsrsScheduler.review(base, FsrsRating.GOOD, base.nextReviewMillis)
        val plainDays = (plain.nextReviewMillis - base.nextReviewMillis).toDouble() / dayMs
        seconds.forEach {
            val days = (it - base.nextReviewMillis).toDouble() / dayMs
            assertTrue("$days vs $plainDays", days in plainDays * 0.95..plainDays * 1.05)
        }
        // Los intervalos cortos no se tocan y la misma semilla da lo mismo
        assertEquals(1.0, FsrsScheduler.fuzz(1.0, 7, 1), 0.0)
        assertEquals(FsrsScheduler.fuzz(10.0, 7, 2), FsrsScheduler.fuzz(10.0, 7, 2), 0.0)
    }
}
