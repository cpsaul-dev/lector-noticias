package dev.cpsaul.noticias.learning.data

import dev.cpsaul.noticias.learning.model.VocabState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LearningLanguageSwitchTest {

    @Test
    fun observeVocabularyForLanguage_updatesImmediatelyWhenActiveLanguageChanges() = runBlocking {
        val dao = FakeLearningDaoForLangSwitch()
        dao.upsertVocabulary(sampleVocab("v-de", "de", "Zeitung"))
        dao.upsertVocabulary(sampleVocab("v-fr", "fr", "journal"))

        val repo = LearningRepository(appContext = null, dao = dao, db = null)
        val activeLang = MutableStateFlow("de")
        val emissions = mutableListOf<List<String>>()
        val firstEmitted = kotlinx.coroutines.CompletableDeferred<Unit>()

        kotlinx.coroutines.withTimeout(5_000L) {
            val collector = launch {
                repo.observeVocabularyForLanguage(activeLang)
                    .take(2)
                    .collect { list ->
                        emissions += list.map { it.lemma }
                        firstEmitted.complete(Unit)
                    }
            }

            firstEmitted.await()
            activeLang.value = "fr"
            collector.join()
        }

        assertEquals(listOf(listOf("Zeitung"), listOf("journal")), emissions)
    }

    private fun sampleVocab(id: String, lang: String, lemma: String) = VocabularyKnowledgeEntity(
        id = id,
        targetLang = lang,
        explanationLang = "es",
        lemma = lemma,
        surfaceForm = lemma,
        senseKey = "s1",
        contextualMeaning = "periódico",
        partOfSpeech = "NOUN",
        grammarJson = "{}",
        exampleSentence = "Ejemplo",
        sourceArticleId = "a1",
        state = VocabState.ENCOUNTERED.name,
        updatedAt = 1_000L
    )
}

private class FakeLearningDaoForLangSwitch : LearningDao {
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
    override suspend fun incrementExposureCount(id: String, now: Long) {}
    override suspend fun deleteVocabularyById(id: String) {
        vocabFlow.value = vocabFlow.value.filterNot { it.id == id }
    }

    override suspend fun insertContext(ctx: VocabularyContextEntity) { contexts += ctx }
    override suspend fun getContextsForVocab(vocabId: String) = contexts.filter { it.vocabId == vocabId }
    override suspend fun getVocabIdsForArticle(articleId: String) = contexts.filter { it.articleId == articleId }.map { it.vocabId }.distinct()
    override suspend fun getVocabArticlePairs() = contexts.map { VocabArticlePair(it.vocabId, it.articleId) }.distinct()

    override suspend fun getDueReviewCards(targetLang: String, nowMillis: Long, limit: Int): List<ReviewCardEntity> =
        cards.values.filter { it.targetLang == targetLang && it.nextReviewMillis <= nowMillis }.take(limit)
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

    override suspend fun deleteProfileData(targetLang: String) { profiles.remove(targetLang) }
    override suspend fun deleteVocabularyByLang(targetLang: String) {
        vocabFlow.value = vocabFlow.value.filterNot { it.targetLang == targetLang }
    }
    override suspend fun deleteSessionsByLang(targetLang: String) { sessions.removeAll { it.targetLang == targetLang } }
    override suspend fun clearAllProfiles() { profiles.clear() }
    override suspend fun clearAllVocabulary() { vocabFlow.value = emptyList() }
    override suspend fun clearAllSessions() { sessions.clear() }
}
