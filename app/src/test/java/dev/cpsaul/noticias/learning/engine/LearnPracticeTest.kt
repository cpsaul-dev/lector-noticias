package dev.cpsaul.noticias.learning.engine

import dev.cpsaul.noticias.learning.model.FsrsRating
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale
import kotlin.random.Random

class LearnPracticeTest {

    private val dayMs = 86_400_000L

    @Test
    fun reviewSession_requeuesAgainAndFinishesWhenAllPassed() {
        var session = ReviewSessionState.start(listOf("a", "b", "a"))
        assertEquals(2, session.totalCards)
        assertEquals("a", session.current)

        session = session.afterGrade(FsrsRating.AGAIN)
        assertEquals(listOf("b", "a"), session.queue)
        assertEquals(1, session.failed)

        session = session.afterGrade(FsrsRating.GOOD)
        session = session.afterGrade(FsrsRating.EASY)
        assertTrue(session.isFinished)
        assertEquals(3, session.reviewed)
        assertNull(session.current)
    }

    @Test
    fun fsrsAgain_isARelearningStepTheSameDay_andPreviewsGrowWithTheGrade() {
        val now = 10 * dayMs
        val learned = FsrsScheduler.review(FsrsCardState(), FsrsRating.GOOD, now)
        val failed = FsrsScheduler.review(learned, FsrsRating.AGAIN, now + 3 * dayMs)
        assertEquals(now + 3 * dayMs + FsrsScheduler.RELEARN_STEP_MILLIS, failed.nextReviewMillis)
        assertEquals(1, failed.lapses)

        val previews = FsrsScheduler.previewNextReviewMillis(learned, now + 3 * dayMs)
        assertEquals(FsrsScheduler.RELEARN_STEP_MILLIS, previews.getValue(FsrsRating.AGAIN))
        assertTrue(previews.getValue(FsrsRating.HARD) <= previews.getValue(FsrsRating.GOOD))
        assertTrue(previews.getValue(FsrsRating.GOOD) <= previews.getValue(FsrsRating.EASY))
        assertTrue(previews.getValue(FsrsRating.GOOD) >= dayMs)
    }

    @Test
    fun dictation_blanksTheWordAndOffersFourDistinctOptions() {
        val exercise = DictationEngine.build(
            vocabId = "v1",
            sentence = "Die Regierung plant neue Steuern für das nächste Jahr.",
            answer = "Steuern",
            translation = "impuestos",
            distractorPool = listOf("Straßen", "steuern", "Wahlen", "Schulen", "Regierung", "Preise", "a b"),
            locale = Locale.GERMAN,
            random = Random(7)
        )!!
        assertEquals("Die Regierung plant neue _____ für das nächste Jahr.", exercise.clozeSentence)
        assertEquals(DictationEngine.OPTION_COUNT, exercise.options.size)
        assertEquals(exercise.options.size, exercise.options.map { it.lowercase() }.toSet().size)
        assertEquals("Steuern", exercise.options[exercise.correctIndex])
        // No se ofrece la propia palabra en otra forma ni palabras que ya están en la frase
        assertFalse(exercise.options.any { it == "Regierung" })
        assertFalse(exercise.options.any { it.contains(' ') })
    }

    @Test
    fun dictation_returnsNullWithoutTheWordOrEnoughDistractors() {
        assertNull(
            DictationEngine.build("v1", "Ein Satz ohne das Wort.", "Steuern", "", listOf("a", "b", "c"), Locale.GERMAN, Random(1))
        )
        assertNull(
            DictationEngine.build("v1", "Neue Steuern kommen.", "Steuern", "", listOf("Preise"), Locale.GERMAN, Random(1))
        )
    }

    @Test
    fun streak_countsConsecutiveDaysAndSurvivesUntilTheEndOfToday() {
        fun at(day: Int, hour: Int) =
            LocalDateTime.of(2026, 12, day, hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

        val events = listOf(at(1, 9), at(2, 23), at(3, 8), at(3, 20))
        val today = LearningStreak.compute(events, at(3, 22), ZoneOffset.UTC)
        assertEquals(2, today.reviewsToday)
        assertEquals(3, today.streakDays)

        // Al día siguiente sin repasar todavía, la racha sigue (cuenta hasta ayer)
        val nextMorning = LearningStreak.compute(events, at(4, 7), ZoneOffset.UTC)
        assertEquals(0, nextMorning.reviewsToday)
        assertEquals(3, nextMorning.streakDays)

        // Un día sin practicar se perdona (uno por semana): la racha sigue
        assertEquals(3, LearningStreak.compute(events, at(5, 7), ZoneOffset.UTC).streakDays)
        // Dos días seguidos sin practicar la cortan, pero quedan los días del mes
        val cut = LearningStreak.compute(events, at(6, 7), ZoneOffset.UTC)
        assertEquals(0, cut.streakDays)
        assertEquals(3, cut.activeDaysThisMonth)
    }

    @Test
    fun streak_readingKeepsItAlive_butOnlyReviewsCountForTodaysGoal() {
        fun at(day: Int, hour: Int) =
            LocalDateTime.of(2026, 12, day, hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val activity = LearningStreak.compute(
            reviewTimestamps = listOf(at(1, 9), at(3, 9)),
            nowMillis = at(3, 20),
            zone = ZoneOffset.UTC,
            otherActivityTimestamps = listOf(at(2, 21))
        )
        assertEquals(3, activity.streakDays)
        assertEquals(1, activity.reviewsToday)
    }

    @Test
    fun streak_forgivesOnlyOneMissedDayPerWeek() {
        fun at(day: Int) = LocalDateTime.of(2026, 12, day, 9, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        // Huecos el 7 y el 4: el del 7 se perdona y el del 4 cae en la misma semana, así que corta
        val events = listOf(at(1), at(2), at(3), at(5), at(6), at(8), at(9))
        assertEquals(4, LearningStreak.compute(events, at(9), ZoneOffset.UTC).streakDays)
    }

    @Test
    fun planner_roundsAreShort_reviewsFirst_andNewCardsAreCappedPerDay() {
        val due = (1..15).map { ReviewSessionPlanner.Candidate("r$it", isNew = false, dueMillis = it.toLong()) } +
            (1..30).map { ReviewSessionPlanner.Candidate("n$it", isNew = true, dueMillis = it.toLong()) }
        val round = ReviewSessionPlanner.nextRound(due, newAlreadyToday = 0)
        assertEquals(ReviewSessionPlanner.SESSION_SIZE, round.size)
        assertTrue(round.all { it.startsWith("r") })

        val available = ReviewSessionPlanner.availableToday(due, newAlreadyToday = 4)
        assertEquals(15 + ReviewSessionPlanner.NEW_CARDS_PER_DAY - 4, available.size)
        assertTrue(ReviewSessionPlanner.availableToday(due.filter { it.isNew }, newAlreadyToday = 10).isEmpty())
    }

    @Test
    fun dictation_nounOnlyCompetesWithNouns_withoutFunctionWords() {
        val pool = listOf(
            DistractorCandidate("Wahlen", "noun"),
            DistractorCandidate("Schulen", "NOUN"),
            DistractorCandidate("Preise", "Substantiv"),
            DistractorCandidate("Zeitung", "noun"),
            DistractorCandidate("plant", "verb"),
            DistractorCandidate("schnell", "adjective"),
            DistractorCandidate("und"),
            DistractorCandidate("nicht")
        )
        repeat(10) { seed ->
            val exercise = DictationEngine.build(
                vocabId = "v1",
                sentence = "Die Regierung erhöht die Steuern im nächsten Jahr.",
                answer = "Steuern",
                translation = "impuestos",
                answerPartOfSpeech = "noun",
                candidates = pool,
                locale = Locale.GERMAN,
                random = Random(seed)
            )!!
            assertTrue(exercise.options.all { it.first().isUpperCase() })
            assertFalse(exercise.options.any { it in setOf("Plant", "Schnell", "Und", "Nicht") })
        }
    }

    @Test
    fun dictation_nonNounNeverOffersCapitalisedNouns() {
        val pool = listOf(
            DistractorCandidate("Regierung", "noun"),
            DistractorCandidate("Wahlen", "noun"),
            DistractorCandidate("senkt", "verb"),
            DistractorCandidate("plant", "verb"),
            DistractorCandidate("fordert", "verb"),
            DistractorCandidate("und"),
            DistractorCandidate("prüft")
        )
        val exercise = DictationEngine.build(
            vocabId = "v1",
            sentence = "Die Stadt erhöht die Gebühren.",
            answer = "erhöht",
            translation = "sube",
            answerPartOfSpeech = "verb",
            candidates = pool,
            locale = Locale.GERMAN,
            random = Random(3)
        )!!
        assertTrue(exercise.options.all { it.first().isLowerCase() })
        assertFalse("und" in exercise.options)
    }

    @Test
    fun dictation_fillsNounsFromFrequencyListBySuffixWhenVocabularyIsShort() {
        val pool = listOf(
            DistractorCandidate("Wahlen", "noun"),
            DistractorCandidate("forderung"),
            DistractorCandidate("freiheit"),
            DistractorCandidate("gegen")
        )
        val exercise = DictationEngine.build(
            vocabId = "v1",
            sentence = "Die Regierung plant neue Steuern.",
            answer = "Steuern",
            translation = "",
            answerPartOfSpeech = "noun",
            candidates = pool,
            locale = Locale.GERMAN,
            random = Random(1)
        )!!
        assertEquals(setOf("Wahlen", "Forderung", "Freiheit", "Steuern"), exercise.options.toSet())
    }

    @Test
    fun productionStep_onlyForMasteredCards_andBlanksTheWord() {
        assertFalse(ProductionStep.shouldAsk("v1", reps = 2, consecutiveGood = 2, epochDay = 1))
        assertFalse(ProductionStep.shouldAsk("v1", reps = 5, consecutiveGood = 1, epochDay = 1))
        // Una de cada tres días, más o menos, para la misma palabra
        val asked = (0L until 30L).count { ProductionStep.shouldAsk("v1", reps = 5, consecutiveGood = 3, epochDay = it) }
        assertEquals(10, asked)
        assertEquals(
            "Die _____ war knapp.",
            ProductionStep.cloze("Die Wahl war knapp.", setOf("Wahl"), Locale.GERMAN)
        )
        assertNull(ProductionStep.cloze("Ohne das Wort.", setOf("Wahl"), Locale.GERMAN))
    }

    @Test
    fun unknownWordMarker_findsWholeWordsCaseInsensitively() {
        val text = "Die Wahl war knapp. Wahlen sind wichtig."
        val spans = UnknownWordMarker.spansToMark(text, setOf("wahl"), Locale.GERMAN)
        assertEquals(listOf(4 until 8), spans)
        assertTrue(UnknownWordMarker.spansToMark(text, emptySet(), Locale.GERMAN).isEmpty())
    }

    @Test
    fun articleWordCounter_onlyCountsYourWords_andHidesPercentWithoutEnoughData() {
        val text = "Die Regierung plant neue Steuern. Die Steuern steigen."
        val few = ArticleWordCounter.compute(
            text = text,
            locale = Locale.GERMAN,
            knownForms = setOf("regierung"),
            learningForms = setOf("steuern", "regierung"),
            knownVocabularySize = 12
        )
        assertEquals(1, few.knownWords)
        assertEquals(1, few.learningWords)
        // «die», «plant» o «neue» no cuentan aunque sean frecuentes: no están en tu vocabulario
        assertNull(few.knownPercentAtLeast)

        val nothing = ArticleWordCounter.compute(text, Locale.GERMAN, emptySet(), emptySet(), 0)
        assertTrue(nothing.isEmpty)

        val enough = ArticleWordCounter.compute(
            text = text,
            locale = Locale.GERMAN,
            knownForms = setOf("die", "steuern"),
            learningForms = emptySet(),
            knownVocabularySize = ArticleWordCounter.MIN_KNOWN_WORDS_FOR_PERCENT
        )
        // 4 de 8 palabras del texto: die, Steuern, Die, Steuern
        assertEquals(50, enough.knownPercentAtLeast)
    }
}
