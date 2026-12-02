package dev.cpsaul.noticias.learning.data

import dev.cpsaul.noticias.learning.model.VocabState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningUnsaveCardTest {

    @Test
    fun unsavingVocabulary_deletesReviewCardAndRemovesFromDueReviews() = runBlocking {
        val dao = FakeLearningDaoForUnsave()
        val vocab = VocabularyKnowledgeEntity(
            id = "v1",
            targetLang = "de",
            explanationLang = "es",
            lemma = "Nachricht",
            surfaceForm = "Nachrichten",
            senseKey = "news",
            contextualMeaning = "noticias",
            partOfSpeech = "NOUN",
            grammarJson = "{}",
            exampleSentence = "Die Nachrichten sind neu.",
            sourceArticleId = "a1",
            state = VocabState.ENCOUNTERED.name,
            isSaved = false,
            updatedAt = 1_000L
        )
        dao.upsertVocabulary(vocab)

        val repo = LearningRepository(appContext = null, dao = dao, db = null)

        // Guardar crea la tarjeta FSRS
        repo.toggleSaveVocabulary("v1", save = true, nowMillis = 2_000L)
        assertTrue(dao.getVocabularyById("v1")!!.isSaved)
        assertEquals(1, repo.getDueReviewItems("de", nowMillis = 2_000L).size)

        // Quitar de guardadas borra la tarjeta FSRS y no aparece en repasos
        repo.toggleSaveVocabulary("v1", save = false, nowMillis = 3_000L)
        assertFalse(dao.getVocabularyById("v1")!!.isSaved)
        assertNull(dao.getReviewCard("v1"))
        assertTrue(repo.getDueReviewItems("de", nowMillis = 3_000L).isEmpty())
    }
}

private class FakeLearningDaoForUnsave : LearningDao {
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
    override suspend fun setVocabularySaved(id: String, saved: Boolean, now: Long) {
        vocabFlow.value = vocabFlow.value.map {
            if (it.id == id) it.copy(isSaved = saved, updatedAt = now) else it
        }
    }
    override suspend fun setDeclaredKnown(id: String, known: Boolean, state: String, now: Long) {
        vocabFlow.value = vocabFlow.value.map {
            if (it.id == id) it.copy(declaredKnown = known, state = state, updatedAt = now) else it
        }
    }
    override suspend fun incrementExposureCount(id: String, now: Long) {}
    override suspend fun deleteVocabularyById(id: String) {
        vocabFlow.value = vocabFlow.value.filterNot { it.id == id }
    }

    override suspend fun insertContext(ctx: VocabularyContextEntity) { contexts += ctx }
    override suspend fun getContextsForVocab(vocabId: String) = contexts.filter { it.vocabId == vocabId }

    override suspend fun getDueReviewCards(targetLang: String, nowMillis: Long, limit: Int): List<ReviewCardEntity> =
        cards.values.filter { it.targetLang == targetLang && it.nextReviewMillis <= nowMillis }.take(limit)
    override suspend fun getReviewCard(vocabId: String) = cards[vocabId]
    override suspend fun getAllReviewCards(targetLang: String) = cards.values.filter { it.targetLang == targetLang }
    override suspend fun upsertReviewCard(card: ReviewCardEntity) { cards[card.vocabId] = card }
    override suspend fun deleteReviewCard(vocabId: String) { cards.remove(vocabId) }

    override suspend fun insertReviewEvent(event: ReviewEventEntity) { events += event }
    override suspend fun upsertReadingSession(session: ReadingSessionEntity) { sessions += session }
    override suspend fun getReadingSessions(targetLang: String) = sessions.filter { it.targetLang == targetLang }

    override suspend fun deleteProfileData(targetLang: String) { profiles.remove(targetLang) }
    override suspend fun deleteVocabularyByLang(targetLang: String) {
        vocabFlow.value = vocabFlow.value.filterNot { it.targetLang == targetLang }
    }
    override suspend fun deleteSessionsByLang(targetLang: String) { sessions.removeAll { it.targetLang == targetLang } }
    override suspend fun clearAllProfiles() { profiles.clear() }
    override suspend fun clearAllVocabulary() { vocabFlow.value = emptyList() }
    override suspend fun clearAllSessions() { sessions.clear() }
}
