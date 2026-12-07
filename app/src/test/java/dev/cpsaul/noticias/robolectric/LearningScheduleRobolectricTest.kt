package dev.cpsaul.noticias.robolectric

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.learning.data.LearningDatabase
import dev.cpsaul.noticias.learning.data.LearningRepository
import dev.cpsaul.noticias.learning.data.ReviewCardEntity
import dev.cpsaul.noticias.learning.data.VocabularyKnowledgeEntity
import dev.cpsaul.noticias.learning.engine.FsrsScheduler
import dev.cpsaul.noticias.learning.model.FsrsRating
import dev.cpsaul.noticias.learning.model.VocabState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneOffset

/**
 * Calendario de repasos con SQLite de verdad (comité, iteración 1): el dictado no castiga ni gasta el
 * cupo de nuevas, «Ya la conozco» saca la palabra del repaso y la retención solo mide lo repasado.
 */
@RunWith(AndroidJUnit4::class)
class LearningScheduleRobolectricTest {

    private lateinit var db: LearningDatabase
    private lateinit var repo: LearningRepository
    private val dayMs = 86_400_000L
    private val now = 1_000L * dayMs + 12L * 3_600_000L // mediodía UTC
    private val utc = ZoneOffset.UTC

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(RobolectricDb.context(), LearningDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = LearningRepository(RobolectricDb.context(), db)
    }

    @After
    fun tearDown() = db.close()

    private fun vocab(id: String, known: Boolean = false) = VocabularyKnowledgeEntity(
        id = id,
        targetLang = "de",
        explanationLang = "es",
        lemma = id,
        surfaceForm = id,
        senseKey = id,
        contextualMeaning = "t-$id",
        partOfSpeech = "NOUN",
        isSaved = true,
        declaredKnown = known,
        state = if (known) VocabState.CONSOLIDATED.name else VocabState.LEARNING.name,
        updatedAt = 0L
    )

    private fun card(id: String, reps: Int, stability: Double, next: Long, version: String = FsrsScheduler.VERSION) =
        ReviewCardEntity(
            vocabId = id,
            targetLang = "de",
            stabilityDays = stability,
            difficulty = 5.0,
            reps = reps,
            lapses = 0,
            consecutiveGood = reps,
            lastReviewMillis = if (reps > 0) now - 5 * dayMs else 0L,
            nextReviewMillis = next,
            fsrsVersion = version
        )

    private suspend fun seed(vararg pairs: Pair<VocabularyKnowledgeEntity, ReviewCardEntity>) {
        val dao = db.learningDao()
        pairs.forEach { (v, c) ->
            dao.upsertVocabulary(v)
            dao.upsertReviewCard(c)
        }
    }

    @Test
    fun dictationMissOnACardNotYetDue_onlyBringsItBackToday() = runBlocking {
        seed(vocab("Staat") to card("Staat", reps = 3, stability = 20.0, next = now + 10 * dayMs))
        repo.recordPracticeResult("Staat", correct = false, nowMillis = now)
        val after = db.learningDao().getReviewCard("Staat")!!
        assertEquals(20.0, after.stabilityDays, 1e-9)
        assertEquals(3, after.reps)
        assertEquals(0, after.lapses)
        assertEquals(now, after.nextReviewMillis)
    }

    @Test
    fun dictationOnADueCard_countsAsAReview() = runBlocking {
        seed(vocab("Wahl") to card("Wahl", reps = 2, stability = 5.0, next = now - dayMs))
        repo.recordPracticeResult("Wahl", correct = true, nowMillis = now)
        val after = db.learningDao().getReviewCard("Wahl")!!
        assertEquals(3, after.reps)
        assertTrue(after.nextReviewMillis > now + dayMs)
    }

    @Test
    fun dictationOnANewCard_doesNotStartItNorSpendTheNewWordsCap() = runBlocking {
        seed(vocab("Gesetz") to card("Gesetz", reps = 0, stability = 0.0, next = now - 1))
        repo.recordPracticeResult("Gesetz", correct = false, nowMillis = now)
        repo.recordPracticeResult("Gesetz", correct = true, nowMillis = now, affectsSchedule = false)
        val after = db.learningDao().getReviewCard("Gesetz")!!
        assertEquals(0, after.reps)
        val startOfDay = now - 12L * 3_600_000L
        assertEquals(0, db.learningDao().countVocabFirstReviewedSince("de", startOfDay))
        // Sigue siendo nueva y disponible en el repaso de hoy
        val outlook = repo.reviewOutlook("de", nowMillis = now, zone = utc)
        assertEquals(1, outlook.availableNow)
    }

    @Test
    fun realFirstReview_stillCountsAsANewWordStartedToday() = runBlocking {
        seed(vocab("Bürger") to card("Bürger", reps = 0, stability = 0.0, next = now - 1))
        repo.submitReview("Bürger", FsrsRating.GOOD, nowMillis = now)
        assertEquals(1, db.learningDao().countVocabFirstReviewedSince("de", now - 12L * 3_600_000L))
    }

    @Test
    fun declaredKnown_leavesTheReview_andUnmarkingKeepsItLearning() = runBlocking {
        seed(
            vocab("Jänner") to card("Jänner", reps = 2, stability = 3.0, next = now - dayMs),
            vocab("heuer") to card("heuer", reps = 1, stability = 2.0, next = now - dayMs)
        )
        repo.markDeclaredKnown("Jänner", known = true, nowMillis = now)
        val ids = repo.getReviewSessionItems("de", nowMillis = now, zone = utc).map { it.vocab.id }
        assertEquals(listOf("heuer"), ids)

        repo.markDeclaredKnown("Jänner", known = false, nowMillis = now)
        assertEquals(VocabState.LEARNING.name, db.learningDao().getVocabularyById("Jänner")!!.state)
        assertTrue("Jänner" in repo.getReviewSessionItems("de", nowMillis = now, zone = utc).map { it.vocab.id })
    }

    @Test
    fun averageRetention_ignoresCardsNeverReviewed() = runBlocking {
        seed(vocab("a") to card("a", reps = 3, stability = 30.0, next = now + 20 * dayMs))
        (1..9).forEach { seed(vocab("n$it") to card("n$it", reps = 0, stability = 0.0, next = now)) }
        val summary = repo.getProgressSummary("de", nowMillis = now)
        assertTrue("retención ${summary.averageDerivedRetentionPercent}", summary.averageDerivedRetentionPercent >= 90)
    }

    @Test
    fun legacyCard_isRepairedOnItsNextReview() = runBlocking {
        seed(vocab("Regierung") to card("Regierung", reps = 3, stability = 10.0, next = now - 1, version = "fsrs-4.5-default").copy(difficulty = 1.0))
        repo.submitReview("Regierung", FsrsRating.GOOD, nowMillis = now)
        val after = db.learningDao().getReviewCard("Regierung")!!
        assertEquals(FsrsScheduler.VERSION, after.fsrsVersion)
        assertEquals(FsrsScheduler.DEFAULT_DIFFICULTY, after.difficulty, 0.01)
        assertFalse(after.difficulty < 2.0)
    }

    @Test
    fun cardWithoutARealSentence_saysItIsAnExample() = runBlocking {
        seed(vocab("heuer").copy(exampleSentence = "Heuer fahren wir nach Tirol.") to card("heuer", reps = 1, stability = 2.0, next = now - 1))
        val item = repo.getReviewSessionItems("de", nowMillis = now, zone = utc).single()
        assertEquals("Heuer fahren wir nach Tirol.", item.contextSentence)
        assertTrue(item.contextIsExample)
    }
}
