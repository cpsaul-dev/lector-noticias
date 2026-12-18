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

    @Test
    fun reviewSession_usesArticleSentence_andFailedCardComesBackTheSameDay() = runBlocking {
        val dao = FakeLearningDaoForUnsave()
        val repo = LearningRepository(appContext = null, dao = dao, db = null)
        val lookup = dev.cpsaul.noticias.learning.model.LexicalLookupResult(
            selectedText = "Wahl",
            spanStart = 4,
            spanEnd = 8,
            lemma = "Wahl",
            contextualTranslation = "elección",
            partOfSpeech = "NOUN",
            grammarFeatures = mapOf("gender" to "f")
        )
        val sentence = "Die Wahl in Wien findet im Herbst statt."
        val saved = repo.recordLookup(lookup, sentence, "a1", "de", "es", nowMillis = 1_000L)
        repo.toggleSaveVocabulary(saved.id, save = true, nowMillis = 1_000L)

        val items = repo.getReviewSessionItems("de", nowMillis = 2_000L)
        assertEquals(1, items.size)
        assertEquals(sentence, items.single().contextSentence)
        assertEquals("f", items.single().grammar["gender"])

        // «Otra vez» deja la tarjeta para dentro de 10 minutos, no para mañana
        repo.submitReview(saved.id, dev.cpsaul.noticias.learning.model.FsrsRating.AGAIN, nowMillis = 2_000L)
        val card = dao.getReviewCard(saved.id)!!
        assertEquals(
            2_000L + dev.cpsaul.noticias.learning.engine.FsrsScheduler.RELEARN_STEP_MILLIS,
            card.nextReviewMillis
        )
        assertTrue(repo.getReviewSessionItems("de", nowMillis = 2_000L + 11 * 60_000L).isNotEmpty())

        // Racha y repasos de hoy salen de los eventos de repaso
        val activity = repo.getDailyActivity("de", nowMillis = 3_000L, zone = java.time.ZoneOffset.UTC)
        assertEquals(1, activity.reviewsToday)
        assertEquals(1, activity.streakDays)

        // La palabra aún no dominada se marca al leer
        assertTrue("wahl" in repo.wordsToMark("de"))
    }

    @Test
    fun knownWords_comeOnlyFromYourData() = runBlocking {
        val dao = FakeLearningDaoForUnsave()
        val repo = LearningRepository(appContext = null, dao = dao, db = null)
        fun lookup(word: String) = dev.cpsaul.noticias.learning.model.LexicalLookupResult(
            selectedText = word,
            spanStart = 0,
            spanEnd = word.length,
            lemma = word,
            contextualTranslation = "t-$word",
            partOfSpeech = "NOUN"
        )
        val now = 10L * 86_400_000L
        val looked = repo.recordLookup(lookup("Steuer"), "Die Steuer steigt.", "a1", "de", "es", nowMillis = now)
        val saved = repo.recordLookup(lookup("Wahl"), "Die Wahl kommt.", "a1", "de", "es", nowMillis = now)
        val passed = repo.recordLookup(lookup("Regierung"), "Die Regierung plant.", "a1", "de", "es", nowMillis = now)
        repo.toggleSaveVocabulary(saved.id, save = true, nowMillis = now)
        repo.toggleSaveVocabulary(passed.id, save = true, nowMillis = now)
        repo.submitReview(passed.id, dev.cpsaul.noticias.learning.model.FsrsRating.GOOD, nowMillis = now)
        // Un solo acierto aún no basta para darla por conocida
        assertFalse("regierung" in repo.knownWordSets("de", nowMillis = now + 1_000L).known)
        val later = now + 5L * 86_400_000L
        repo.submitReview(passed.id, dev.cpsaul.noticias.learning.model.FsrsRating.GOOD, nowMillis = later)

        val sets = repo.knownWordSets("de", nowMillis = later + 1_000L)
        // Solo consultada: ni conocida ni subrayada
        assertFalse("steuer" in sets.known || "steuer" in sets.learning)
        // Guardada sin repasar: la estás aprendiendo
        assertTrue("wahl" in sets.learning)
        // Acertada dos veces seguidas y aún sin tocar: conocida
        assertTrue("regierung" in sets.known)
        assertEquals(1, sets.knownCount)

        val stats = repo.articleWordStats("Die Regierung und die Wahl", "de", nowMillis = later + 1_000L)
        assertEquals(1, stats.knownWords)
        assertEquals(1, stats.learningWords)
        assertNull(stats.knownPercentAtLeast)
        assertTrue(looked.id.isNotBlank())
    }

    @Test
    fun rounds_areShort_andOnlyTenNewWordsEnterPerDay() = runBlocking {
        val dao = FakeLearningDaoForUnsave()
        val repo = LearningRepository(appContext = null, dao = dao, db = null)
        val zone = java.time.ZoneOffset.UTC
        val now = 10L * 86_400_000L + 9L * 3_600_000L
        repeat(25) { i ->
            val word = "Wort$i"
            val entry = repo.recordLookup(
                dev.cpsaul.noticias.learning.model.LexicalLookupResult(
                    selectedText = word, spanStart = 0, spanEnd = word.length, lemma = word,
                    contextualTranslation = "palabra $i", partOfSpeech = "NOUN", senseKey = "k$i"
                ),
                "Das $word ist neu.", "a1", "de", "es", nowMillis = now
            )
            repo.toggleSaveVocabulary(entry.id, save = true, nowMillis = now)
        }
        val round = repo.getReviewSessionItems("de", nowMillis = now + 1_000L, zone = zone)
        assertEquals(dev.cpsaul.noticias.learning.engine.ReviewSessionPlanner.SESSION_SIZE, round.size)
        assertEquals(10, repo.reviewOutlook("de", nowMillis = now + 1_000L, zone = zone).availableNow)

        // Tras repasar 6 nuevas, hoy solo caben 4 más; el resto espera a mañana
        round.take(6).forEach {
            repo.submitReview(it.vocab.id, dev.cpsaul.noticias.learning.model.FsrsRating.GOOD, nowMillis = now + 2_000L)
        }
        val outlook = repo.reviewOutlook("de", nowMillis = now + 3_000L, zone = zone)
        assertEquals(4, outlook.availableNow)
        assertEquals(11L * 86_400_000L, outlook.nextReviewMillis)
    }

    @Test
    fun dictation_countsForTodayAndAMissBringsTheCardBack() = runBlocking {
        val dao = FakeLearningDaoForUnsave()
        val repo = LearningRepository(appContext = null, dao = dao, db = null)
        val zone = java.time.ZoneOffset.UTC
        val now = 10L * 86_400_000L
        val entry = repo.recordLookup(
            dev.cpsaul.noticias.learning.model.LexicalLookupResult(
                selectedText = "Wahl", spanStart = 4, spanEnd = 8, lemma = "Wahl",
                contextualTranslation = "elección", partOfSpeech = "NOUN"
            ),
            "Die Wahl kommt.", "a1", "de", "es", nowMillis = now
        )
        repo.toggleSaveVocabulary(entry.id, save = true, nowMillis = now)
        repo.submitReview(entry.id, dev.cpsaul.noticias.learning.model.FsrsRating.GOOD, nowMillis = now)
        val scheduled = dao.getReviewCard(entry.id)!!.nextReviewMillis

        // Acierto antes de tiempo: cuenta para hoy, pero no cambia el calendario
        repo.recordPracticeResult(entry.id, correct = true, nowMillis = now + 1_000L)
        assertEquals(scheduled, dao.getReviewCard(entry.id)!!.nextReviewMillis)
        assertEquals(2, repo.getDailyActivity("de", nowMillis = now + 2_000L, zone = zone).reviewsToday)

        // Fallo antes de tiempo: vuelve al repaso de hoy, sin hundir la memoria de la tarjeta
        val before = dao.getReviewCard(entry.id)!!
        repo.recordPracticeResult(entry.id, correct = false, nowMillis = now + 3_000L)
        val after = dao.getReviewCard(entry.id)!!
        assertEquals(now + 3_000L, after.nextReviewMillis)
        assertEquals(before.stabilityDays, after.stabilityDays, 1e-9)
        assertEquals(before.lapses, after.lapses)
    }

    @Test
    fun recordLookup_reusesTheSameSenseEvenIfTheKeyChanges() = runBlocking {
        val dao = FakeLearningDaoForUnsave()
        val repo = LearningRepository(appContext = null, dao = dao, db = null)
        fun lookup(key: String, meaning: String) = dev.cpsaul.noticias.learning.model.LexicalLookupResult(
            selectedText = "Wahlen", spanStart = 0, spanEnd = 6, lemma = "Wahl",
            contextualTranslation = meaning, partOfSpeech = "NOUN", senseKey = key
        )
        val first = repo.recordLookup(lookup("election", "la elección"), "Die Wahlen kommen.", "a1", "de", "es", nowMillis = 1L)
        val second = repo.recordLookup(lookup("vote", "elecciones"), "Nach den Wahlen.", "a2", "de", "es", nowMillis = 2L)
        assertEquals(first.id, second.id)
        assertEquals(1, dao.getVocabulary("de").size)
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
