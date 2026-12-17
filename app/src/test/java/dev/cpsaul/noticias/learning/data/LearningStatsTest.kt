package dev.cpsaul.noticias.learning.data

import dev.cpsaul.noticias.learning.model.VocabState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningStatsTest {

    @Test
    fun recordPlausibleParagraphExposure_savesSessionAndIncrementsExposures() = runBlocking {
        val dao = FakeLearningDaoForStats()
        dao.upsertVocabulary(
            VocabularyKnowledgeEntity(
                id = "v1",
                targetLang = "de",
                explanationLang = "es",
                lemma = "Zeitung",
                surfaceForm = "Zeitung",
                senseKey = "newspaper",
                contextualMeaning = "periódico",
                partOfSpeech = "NOUN",
                grammarJson = "{}",
                exampleSentence = "Die Zeitung liegt hier.",
                sourceArticleId = "a1",
                state = VocabState.LEARNING.name,
                exposureCount = 0,
                updatedAt = 1_000L
            )
        )
        val repo = LearningRepository(appContext = null, dao = dao, db = null)

        val paragraph = "Die neue Zeitung berichtet heute über europäische Energieprojekte und lokale Netze in Wien."

        // Demasiado poco visible -> no cuenta
        assertFalse(
            repo.recordPlausibleParagraphExposure(
                articleId = "a1",
                paragraphIndex = 0,
                paragraphText = paragraph,
                targetLang = "de",
                dwellMillis = 5_000L,
                visibleFraction = 0.2f
            )
        )

        // Lectura plausible (14 palabras, 65s para > 1 min acumulado, 100% visible)
        assertTrue(
            repo.recordPlausibleParagraphExposure(
                articleId = "a1",
                paragraphIndex = 1,
                paragraphText = paragraph,
                targetLang = "de",
                dwellMillis = 6_000L,
                visibleFraction = 1.0f,
                nowMillis = 10_000L
            )
        )
        assertEquals(1, dao.getVocabularyById("v1")!!.exposureCount)

        // Mismo párrafo en la misma sesión no se duplica
        assertFalse(
            repo.recordPlausibleParagraphExposure(
                articleId = "a1",
                paragraphIndex = 1,
                paragraphText = paragraph,
                targetLang = "de",
                dwellMillis = 6_000L,
                visibleFraction = 1.0f
            )
        )

        // Segunda lectura acumulada (60s) para verificar minutos > 0 en estadísticas
        repo.recordReadingSession(
            ReadingSessionEntity(
                id = "s2",
                articleId = "a1",
                targetLang = "de",
                activeMillis = 60_000L,
                lookupsCount = 2,
                wordsRead = 100,
                startedAtMillis = 20_000L
            )
        )

        val summary = repo.getProgressSummary("de", nowMillis = 20_000L)
        assertTrue(summary.totalActiveReadingMinutes >= 1)
        assertTrue(summary.lookupsPer100Words > 0.0)
    }
}

private class FakeLearningDaoForStats : LearningDao {
    private val profiles = mutableMapOf<String, LearningProfileEntity>()
    private val vocabFlow = MutableStateFlow<List<VocabularyKnowledgeEntity>>(emptyList())
    private val contexts = mutableListOf<VocabularyContextEntity>()
    private val cards = mutableMapOf<String, ReviewCardEntity>()
    private val events = mutableListOf<ReviewEventEntity>()
    private val sessions = mutableListOf<ReadingSessionEntity>()

    override suspend fun getProfile(targetLang: String) = profiles[targetLang]
    override fun observeProfiles(): Flow<List<LearningProfileEntity>> = MutableStateFlow(profiles.values.toList())
    override suspend fun upsertProfile(profile: LearningProfileEntity) { profiles[profile.targetLang] = profile }

    override fun observeVocabulary(targetLang: String): Flow<List<VocabularyKnowledgeEntity>> =
        vocabFlow.map { list -> list.filter { it.targetLang == targetLang } }
    override suspend fun getVocabulary(targetLang: String): List<VocabularyKnowledgeEntity> =
        vocabFlow.value.filter { it.targetLang == targetLang }
    override suspend fun findVocabulary(targetLang: String, lemma: String, senseKey: String) =
        vocabFlow.value.firstOrNull { it.targetLang == targetLang && it.lemma == lemma && it.senseKey == senseKey }
    override suspend fun getVocabularyById(id: String) = vocabFlow.value.firstOrNull { it.id == id }
    override suspend fun upsertVocabulary(entry: VocabularyKnowledgeEntity) {
        vocabFlow.value = vocabFlow.value.filterNot { it.id == entry.id } + entry
    }
    override suspend fun setVocabularySaved(id: String, saved: Boolean, now: Long) {}
    override suspend fun setDeclaredKnown(id: String, known: Boolean, state: String, now: Long) {}
    override suspend fun incrementExposureCount(id: String, now: Long) {
        vocabFlow.value = vocabFlow.value.map {
            if (it.id == id) it.copy(exposureCount = it.exposureCount + 1, updatedAt = now) else it
        }
    }
    override suspend fun deleteVocabularyById(id: String) {}

    override suspend fun insertContext(ctx: VocabularyContextEntity) { contexts += ctx }
    override suspend fun getContextsForVocab(vocabId: String) = contexts.filter { it.vocabId == vocabId }
    override suspend fun getVocabIdsForArticle(articleId: String) = contexts.filter { it.articleId == articleId }.map { it.vocabId }.distinct()
    override suspend fun getVocabArticlePairs() = contexts.map { VocabArticlePair(it.vocabId, it.articleId) }.distinct()

    override suspend fun getDueReviewCards(targetLang: String, nowMillis: Long, limit: Int) = emptyList<ReviewCardEntity>()
    override suspend fun getReviewCard(vocabId: String) = cards[vocabId]
    override suspend fun getAllReviewCards(targetLang: String) = cards.values.filter { it.targetLang == targetLang }
    override suspend fun upsertReviewCard(card: ReviewCardEntity) { cards[card.vocabId] = card }
    override suspend fun deleteReviewCard(vocabId: String) { cards.remove(vocabId) }

    override suspend fun insertReviewEvent(event: ReviewEventEntity) { events += event }
    override suspend fun deleteReviewEvent(id: String) { events.removeAll { it.id == id } }
    override suspend fun setVocabularyState(id: String, state: String, now: Long) {
        vocabFlow.value = vocabFlow.value.map { if (it.id == id) it.copy(state = state, updatedAt = now) else it }
    }
    override suspend fun getReviewTimestampsSince(targetLang: String, sinceMillis: Long): List<Long> =
        events.filter { it.targetLang == targetLang && it.reviewedAtMillis >= sinceMillis }.map { it.reviewedAtMillis }
    override suspend fun countVocabFirstReviewedSince(targetLang: String, sinceMillis: Long): Int =
        events.filter { it.targetLang == targetLang && cards.containsKey(it.vocabId) }
            .groupBy { it.vocabId }
            .count { (_, list) -> list.minOf { it.reviewedAtMillis } >= sinceMillis }
    override suspend fun getNextReviewAfter(targetLang: String, nowMillis: Long): Long? =
        cards.values.filter { it.targetLang == targetLang && it.nextReviewMillis > nowMillis }.minOfOrNull { it.nextReviewMillis }
    override suspend fun upsertReadingSession(session: ReadingSessionEntity) { sessions += session }
    override suspend fun getReadingSessions(targetLang: String) = sessions.filter { it.targetLang == targetLang }

    override suspend fun deleteProfileData(targetLang: String) {}
    override suspend fun deleteVocabularyByLang(targetLang: String) {}
    override suspend fun deleteSessionsByLang(targetLang: String) {}
    override suspend fun clearAllProfiles() {}
    override suspend fun clearAllVocabulary() {}
    override suspend fun clearAllSessions() {}
}
