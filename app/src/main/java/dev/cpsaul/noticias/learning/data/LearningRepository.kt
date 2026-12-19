package dev.cpsaul.noticias.learning.data

import android.content.Context
import dev.cpsaul.noticias.learning.engine.ArticleWordCounter
import dev.cpsaul.noticias.learning.engine.ArticleWordStats
import dev.cpsaul.noticias.learning.engine.DictationEngine
import dev.cpsaul.noticias.learning.engine.ContextRotation
import dev.cpsaul.noticias.learning.engine.DictationExercise
import dev.cpsaul.noticias.learning.engine.FsrsCardState
import dev.cpsaul.noticias.learning.engine.LearningDailyActivity
import dev.cpsaul.noticias.learning.engine.LearningStreak
import dev.cpsaul.noticias.learning.engine.FsrsScheduler
import dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer
import dev.cpsaul.noticias.learning.engine.DistractorCandidate
import dev.cpsaul.noticias.learning.engine.ReviewSessionPlanner
import dev.cpsaul.noticias.learning.engine.VocabularyMatcher
import dev.cpsaul.noticias.learning.model.FsrsRating
import dev.cpsaul.noticias.learning.model.LexicalLookupResult
import dev.cpsaul.noticias.learning.model.VocabState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class LearningProgressSummary(
    val targetLang: String,
    val totalVocabulary: Int,
    val learningCount: Int,
    val consolidatedCount: Int,
    val dueCardsCount: Int,
    val averageDerivedRetentionPercent: Int,
    val totalActiveReadingMinutes: Int,
    val totalAudioOnlyMinutes: Int,
    val totalReadAndHeardMinutes: Int,
    val lookupsPer100Words: Double,
    /** Cuándo vuelve la próxima tarjeta si ahora no hay ninguna; null si no hay tarjetas. */
    val nextReviewMillis: Long? = null
)

/** Qué queda tras una ronda: tarjetas disponibles hoy y cuándo vuelve la siguiente. */
data class ReviewOutlook(
    val availableNow: Int,
    val nextReviewMillis: Long?
)

data class DueReviewItem(
    val vocab: VocabularyKnowledgeEntity,
    val card: ReviewCardEntity
)

/** Formas (en minúscula) de las palabras que conoces y de las que estás aprendiendo. */
data class KnownWordSets(
    val known: Set<String>,
    val learning: Set<String>,
    /** Cuántas entradas de vocabulario conoces. */
    val knownCount: Int
)

/** Una tarjeta de repaso: la palabra con la frase del artículo donde la encontraste. */
data class ReviewCardItem(
    val vocab: VocabularyKnowledgeEntity,
    val card: ReviewCardEntity,
    val contextSentence: String,
    /** La frase es el ejemplo que escribió la IA, no una frase real de tus lecturas. */
    val contextIsExample: Boolean = false,
    /** Palabra que se resiste (1.22.0): otra frase real tuya para verla en otro contexto, si la hay. */
    val otherSentence: String? = null,
    /** Palabra compuesta (1.24.0): sus partes, solo si todas son palabras tuyas («Bund», «Regierung»). */
    val compoundParts: List<String>? = null
) {
    /** Se resiste: muchos olvidos. El reverso lo dice sin cifras y deja apartarla 2 semanas. */
    val isLeech: Boolean
        get() = dev.cpsaul.noticias.learning.engine.LeechPolicy.isLeech(card.lapses, vocab.declaredKnown)

    val grammar: Map<String, String>
        get() = runCatching {
            val obj = JSONObject(vocab.grammarJson)
            obj.keys().asSequence().associateWith { obj.optString(it) }.filterValues { it.isNotBlank() }
        }.getOrDefault(emptyMap())

    fun fsrsState(): FsrsCardState = FsrsCardState(
        stabilityDays = card.stabilityDays,
        difficulty = card.difficulty,
        reps = card.reps,
        lapses = card.lapses,
        consecutiveGoodWithoutLapse = card.consecutiveGood,
        lastReviewMillis = card.lastReviewMillis,
        nextReviewMillis = card.nextReviewMillis,
        state = runCatching { VocabState.valueOf(vocab.state) }.getOrDefault(VocabState.LEARNING)
    )
}

class LearningRepository internal constructor(
    private val appContext: Context?,
    private val dao: LearningDao,
    private val db: LearningDatabase? = null
) {
    constructor(appContext: Context, db: LearningDatabase) : this(appContext, db.learningDao(), db)

    private companion object {
        const val STREAK_LOOKBACK_DAYS = 400L
        const val MAX_DICTATION_SENTENCE_CHARS = 220
        const val MAX_DUE_SCAN = 1_000

        /** Marca de los eventos de práctica que no tocan el calendario (no cuentan para el tope de nuevas). */
        const val PRACTICE_EVENT_ELAPSED_DAYS = -1.0
        const val GRAMMAR_ROUND_SIZE = 5
        const val MIN_GRAMMAR_SENTENCE_CHARS = 30
        const val WRITING_WORDS = 3

        /** Aciertos seguidos para dar una palabra por conocida mientras no le toque repaso. */
        const val KNOWN_MIN_CONSECUTIVE_GOOD = 2

        /** Con esta estabilidad (días) también se da por conocida. */
        const val KNOWN_MIN_STABILITY_DAYS = 7.0
    }

    private val freqCache = ConcurrentHashMap<String, Set<String>>()
    private val seenParagraphsInSession = ConcurrentHashMap.newKeySet<String>()

    fun observeVocabulary(targetLang: String): Flow<List<VocabularyKnowledgeEntity>> =
        dao.observeVocabulary(targetLang)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeVocabularyForLanguage(languageFlow: Flow<String>): Flow<List<VocabularyKnowledgeEntity>> =
        languageFlow
            .map { it.trim().lowercase().ifBlank { "de" } }
            .distinctUntilChanged()
            .flatMapLatest { lang -> dao.observeVocabulary(lang) }

    suspend fun recordLookup(
        lookup: LexicalLookupResult,
        sentence: String,
        articleId: String,
        targetLang: String,
        explanationLang: String,
        nowMillis: Long = System.currentTimeMillis()
    ): VocabularyKnowledgeEntity = withContext(Dispatchers.IO) {
        val senseKey = lookup.senseKey.ifBlank { lookup.contextualTranslation.take(32) }
        // La IA puede inventar otra clave para el mismo sentido: si ya tienes la palabra con un
        // significado equivalente, se reutiliza en vez de crear otra tarjeta
        val existing = dao.findVocabulary(targetLang, lookup.lemma, senseKey)
            ?: dao.getVocabulary(targetLang).firstOrNull {
                VocabularyMatcher.sameSense(
                    it.lemma, it.partOfSpeech, it.contextualMeaning,
                    lookup.lemma, lookup.partOfSpeech, lookup.contextualTranslation
                )
            }
        val grammarJson = JSONObject(lookup.grammarFeatures).toString()

        val updated = if (existing != null) {
            existing.copy(
                surfaceForm = lookup.selectedText,
                contextualMeaning = lookup.contextualTranslation,
                partOfSpeech = lookup.partOfSpeech,
                grammarJson = grammarJson,
                exampleSentence = lookup.exampleSentence.ifBlank { existing.exampleSentence },
                lookupCount = existing.lookupCount + 1,
                updatedAt = nowMillis
            )
        } else {
            VocabularyKnowledgeEntity(
                id = UUID.randomUUID().toString(),
                targetLang = targetLang,
                explanationLang = explanationLang,
                lemma = lookup.lemma,
                surfaceForm = lookup.selectedText,
                senseKey = senseKey,
                contextualMeaning = lookup.contextualTranslation,
                partOfSpeech = lookup.partOfSpeech,
                grammarJson = grammarJson,
                exampleSentence = lookup.exampleSentence.ifBlank { sentence },
                sourceArticleId = articleId,
                state = VocabState.ENCOUNTERED.name,
                lookupCount = 1,
                updatedAt = nowMillis
            )
        }
        dao.upsertVocabulary(updated)
        dao.insertContext(
            VocabularyContextEntity(
                id = UUID.randomUUID().toString(),
                vocabId = updated.id,
                articleId = articleId,
                sentence = sentence,
                createdAt = nowMillis
            )
        )
        invalidateKnownCache()
        updated
    }

    /** Lemas y formas de todo tu vocabulario en ese idioma (en minúsculas): lo que ya tienes, por tus datos. */
    suspend fun vocabularyForms(targetLang: String): Set<String> = withContext(Dispatchers.IO) {
        dao.getVocabulary(targetLang).flatMap { listOf(it.lemma, it.surfaceForm) }
            .filter { it.isNotBlank() }
            .map { it.lowercase(java.util.Locale.ROOT) }
            .toSet()
    }

    suspend fun toggleSaveVocabulary(vocabId: String, save: Boolean, nowMillis: Long = System.currentTimeMillis()) =
        withContext(Dispatchers.IO) {
            dao.setVocabularySaved(vocabId, save, nowMillis)
            if (save) {
                val vocab = dao.getVocabularyById(vocabId) ?: return@withContext
                if (dao.getReviewCard(vocabId) == null) {
                    dao.upsertReviewCard(
                        ReviewCardEntity(
                            vocabId = vocabId,
                            targetLang = vocab.targetLang,
                            stabilityDays = 0.0,
                            difficulty = 5.0,
                            reps = 0,
                            lapses = 0,
                            consecutiveGood = 0,
                            lastReviewMillis = 0L,
                            nextReviewMillis = nowMillis,
                            fsrsVersion = FsrsScheduler.VERSION
                        )
                    )
                }
            } else {
                dao.deleteReviewCard(vocabId)
            }
            invalidateKnownCache()
        }

    suspend fun markDeclaredKnown(vocabId: String, known: Boolean, nowMillis: Long = System.currentTimeMillis()) =
        withContext(Dispatchers.IO) {
            val existing = dao.getVocabularyById(vocabId) ?: return@withContext
            // Al desmarcarla, si ya tenía tarjeta en curso, sigue aprendiéndose (no vuelve a «vista»)
            val inProgress = (dao.getReviewCard(vocabId)?.reps ?: 0) > 0
            val nextState = when {
                known -> VocabState.CONSOLIDATED.name
                inProgress -> VocabState.LEARNING.name
                else -> VocabState.ENCOUNTERED.name
            }
            dao.setDeclaredKnown(vocabId, known, nextState, nowMillis)
            invalidateKnownCache()
        }

    suspend fun deleteVocabulary(vocabId: String) = withContext(Dispatchers.IO) {
        dao.deleteVocabularyById(vocabId)
        invalidateKnownCache()
    }

    suspend fun getDueReviewItems(
        targetLang: String,
        nowMillis: Long = System.currentTimeMillis(),
        limit: Int = 5
    ): List<DueReviewItem> = withContext(Dispatchers.IO) {
        val cards = dao.getDueReviewCards(targetLang, nowMillis, limit)
        cards.mapNotNull { card ->
            val vocab = dao.getVocabularyById(card.vocabId) ?: return@mapNotNull null
            DueReviewItem(vocab = vocab, card = card)
        }
    }

    /**
     * Tarjetas de la próxima ronda (como mucho [ReviewSessionPlanner.SESSION_SIZE]), cada una con su
     * frase de contexto. Primero los repasos y después las palabras nuevas que caben hoy.
     */
    suspend fun getReviewSessionItems(
        targetLang: String,
        nowMillis: Long = System.currentTimeMillis(),
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
        sessionSize: Int = ReviewSessionPlanner.SESSION_SIZE
    ): List<ReviewCardItem> = withContext(Dispatchers.IO) {
        val due = dao.getDueReviewCards(targetLang, nowMillis, MAX_DUE_SCAN)
        val ids = ReviewSessionPlanner.nextRound(
            due = due.map { it.toCandidate() },
            newAlreadyToday = newCardsStartedToday(targetLang, nowMillis, zone),
            sessionSize = sessionSize
        )
        val byId = due.associateBy { it.vocabId }
        ids.mapNotNull { id ->
            val card = byId[id] ?: return@mapNotNull null
            val vocab = dao.getVocabularyById(card.vocabId) ?: return@mapNotNull null
            reviewCardItem(vocab, card)
        }
    }

    private suspend fun reviewCardItem(vocab: VocabularyKnowledgeEntity, card: ReviewCardEntity): ReviewCardItem {
        val sentence = contextSentenceFor(vocab)
        val contexts = dao.getContextsForVocab(vocab.id).map { it.sentence }
        val isExample = sentence.isNotBlank() && sentence == vocab.exampleSentence.trim() &&
            contexts.none { it.trim() == sentence }
        val other = if (dev.cpsaul.noticias.learning.engine.LeechPolicy.isLeech(card.lapses, vocab.declaredKnown)) {
            dev.cpsaul.noticias.learning.engine.LeechPolicy.otherSentence(contexts, sentence)
        } else {
            null
        }
        return ReviewCardItem(
            vocab = vocab,
            card = card,
            contextSentence = sentence,
            contextIsExample = isExample,
            otherSentence = other,
            compoundParts = if (vocab.targetLang.startsWith("de")) {
                dev.cpsaul.noticias.learning.engine.CompoundSplitter.split(vocab.lemma.ifBlank { vocab.surfaceForm }, lemmasOf(vocab.targetLang))
            } else {
                null
            }
        )
    }

    /** Lemas de tu vocabulario, para partir compuestas. Se guardan un rato, como [knownWordSets]. */
    private suspend fun lemmasOf(targetLang: String, nowMillis: Long = System.currentTimeMillis()): List<String> {
        lemmaCache[targetLang]?.takeIf { db != null && dev.cpsaul.noticias.learning.engine.KnownSetsCache.isFresh(it.first, nowMillis) }
            ?.let { return it.second }
        val lemmas = dao.getVocabulary(targetLang).map { it.lemma.ifBlank { it.surfaceForm } }.filter { it.isNotBlank() }.distinct()
        if (db != null) lemmaCache[targetLang] = nowMillis to lemmas
        return lemmas
    }

    private val lemmaCache = ConcurrentHashMap<String, Pair<Long, List<String>>>()

    /** «Ordena la frase» (1.24.0): frases reales de tus palabras guardadas, primero las que estás aprendiendo. */
    suspend fun wordOrderRound(
        targetLang: String,
        seed: Long = System.currentTimeMillis()
    ): List<dev.cpsaul.noticias.learning.engine.WordOrder.Item> = withContext(Dispatchers.IO) {
        val vocab = dao.getVocabulary(targetLang).filter { it.isSaved || it.declaredKnown }
        val (known, learning) = vocab.partition { it.declaredKnown || it.state == VocabState.CONSOLIDATED.name }
        val random = kotlin.random.Random(seed)
        val pairs = (learning.shuffled(random) + known.shuffled(random)).mapNotNull { v ->
            val contexts = dao.getContextsForVocab(v.id).map { it.sentence.trim() }.filter { it.isNotBlank() }
            contexts.firstOrNull { dev.cpsaul.noticias.learning.engine.WordOrder.piecesOf(it) != null }?.let { v.id to it }
        }
        dev.cpsaul.noticias.learning.engine.WordOrder.build(pairs, random)
    }

    /** «Números al oído» (1.24.0): cifras de las frases de tus lecturas. */
    suspend fun numbersFromReading(targetLang: String): List<Long> = withContext(Dispatchers.IO) {
        val vocab = dao.getVocabulary(targetLang)
        val sentences = vocab.take(150).flatMap { v -> dao.getContextsForVocab(v.id).map { it.sentence } }
        dev.cpsaul.noticias.learning.engine.NumberDrill.numbersIn(sentences)
    }

    /**
     * «Apartar 2 semanas» (1.22.0): una palabra que se resiste deja de salir en el repaso durante
     * [dev.cpsaul.noticias.learning.engine.LeechPolicy.SNOOZE_DAYS] días. No cuenta como repaso ni
     * cambia su estabilidad: al volver, sigue donde estaba.
     */
    suspend fun snoozeCard(vocabId: String, nowMillis: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        val card = dao.getReviewCard(vocabId) ?: return@withContext
        dao.upsertReviewCard(card.copy(nextReviewMillis = dev.cpsaul.noticias.learning.engine.LeechPolicy.snoozedUntil(nowMillis)))
        invalidateKnownCache()
    }

    /** Cuántas tarjetas puedes repasar ahora (con el tope de nuevas) y cuándo vuelve la siguiente. */
    suspend fun reviewOutlook(
        targetLang: String,
        nowMillis: Long = System.currentTimeMillis(),
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault()
    ): ReviewOutlook = withContext(Dispatchers.IO) {
        val due = dao.getDueReviewCards(targetLang, nowMillis, MAX_DUE_SCAN)
        val available = ReviewSessionPlanner.availableToday(
            due = due.map { it.toCandidate() },
            newAlreadyToday = newCardsStartedToday(targetLang, nowMillis, zone)
        ).size
        val waitingNew = due.size - available
        val next = dao.getNextReviewAfter(targetLang, nowMillis)
        // Si solo esperan palabras nuevas por el tope del día, vuelven mañana
        val tomorrow = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate().plusDays(1)
            .atStartOfDay(zone).toInstant().toEpochMilli()
        val nextReview = when {
            next != null && waitingNew > 0 -> minOf(next, tomorrow)
            next != null -> next
            waitingNew > 0 -> tomorrow
            else -> null
        }
        ReviewOutlook(availableNow = available, nextReviewMillis = nextReview)
    }

    private suspend fun newCardsStartedToday(targetLang: String, nowMillis: Long, zone: java.time.ZoneId): Int {
        val startOfDay = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
            .atStartOfDay(zone).toInstant().toEpochMilli()
        return dao.countVocabFirstReviewedSince(targetLang, startOfDay)
    }

    private fun ReviewCardEntity.toCandidate() = ReviewSessionPlanner.Candidate(
        id = vocabId,
        isNew = reps == 0,
        dueMillis = nextReviewMillis
    )

    suspend fun getReviewCardItem(vocabId: String): ReviewCardItem? = withContext(Dispatchers.IO) {
        val vocab = dao.getVocabularyById(vocabId) ?: return@withContext null
        val card = dao.getReviewCard(vocabId) ?: return@withContext null
        reviewCardItem(vocab, card)
    }

    /**
     * Tarjetas de las palabras que buscaste y guardaste en un artículo (sin las que ya conoces), para
     * repasarlas al terminar de leerlo. Como mucho una ronda.
     */
    suspend fun articleReviewItems(
        articleId: String,
        limit: Int = ReviewSessionPlanner.SESSION_SIZE
    ): List<ReviewCardItem> = withContext(Dispatchers.IO) {
        dao.getVocabIdsForArticle(articleId).mapNotNull { id ->
            val vocab = dao.getVocabularyById(id) ?: return@mapNotNull null
            if (!vocab.isSaved || vocab.declaredKnown) return@mapNotNull null
            val card = dao.getReviewCard(id) ?: return@mapNotNull null
            reviewCardItem(vocab, card)
        }.take(limit)
    }

    /**
     * Práctica «Formas» (1.24.0): artículo o auxiliar de tus palabras guardadas, en tu frase. Sin IA.
     */
    suspend fun formsRound(
        targetLang: String,
        seed: Long = System.currentTimeMillis()
    ): List<dev.cpsaul.noticias.learning.engine.FormsQuiz.Item> = withContext(Dispatchers.IO) {
        val words = dao.getVocabulary(targetLang).filter { it.isSaved || it.declaredKnown }.map { v ->
            val grammar = runCatching {
                val obj = JSONObject(v.grammarJson)
                obj.keys().asSequence().associateWith { obj.optString(it) }
            }.getOrDefault(emptyMap())
            dev.cpsaul.noticias.learning.engine.FormsQuiz.Word(
                vocabId = v.id,
                lemma = v.lemma,
                surfaceForm = v.surfaceForm,
                partOfSpeech = v.partOfSpeech,
                grammar = grammar,
                sentence = contextSentenceFor(v).takeIf { it.length <= MAX_DICTATION_SENTENCE_CHARS }.orEmpty(),
                known = v.declaredKnown || v.state == VocabState.CONSOLIDATED.name
            )
        }
        dev.cpsaul.noticias.learning.engine.FormsQuiz.build(words, kotlin.random.Random(seed))
    }

    /**
     * Mazos por tema (1.24.0): [categoryOfArticle] dice la categoría de cada artículo que sigue en la
     * app. Palabras guardadas y aún no conocidas.
     */
    suspend fun themeDecks(
        targetLang: String,
        categoryOfArticle: Map<String, String>
    ): List<dev.cpsaul.noticias.learning.engine.ThemeDecks.Deck> = withContext(Dispatchers.IO) {
        val vocab = dao.getVocabulary(targetLang).filter { it.isSaved && !it.declaredKnown }
        val withCard = dao.getAllReviewCards(targetLang).map { it.vocabId }.toSet()
        val articlesByVocab = dao.getVocabArticlePairs().groupBy({ it.vocabId }, { it.articleId })
        val words = vocab.filter { it.id in withCard }.map { v ->
            val grammar = runCatching {
                val obj = JSONObject(v.grammarJson)
                obj.keys().asSequence().associateWith { obj.optString(it) }
            }.getOrDefault(emptyMap())
            dev.cpsaul.noticias.learning.engine.ThemeDecks.Word(
                vocabId = v.id,
                articleIds = (articlesByVocab[v.id].orEmpty() + listOfNotNull(v.sourceArticleId)).toSet(),
                austrian = dev.cpsaul.noticias.learning.engine.ThemeDecks.isAustrian(grammar)
            )
        }
        dev.cpsaul.noticias.learning.engine.ThemeDecks.build(words, categoryOfArticle)
    }

    /** Una ronda de un mazo: primero las que tocan antes. */
    suspend fun deckReviewItems(
        vocabIds: List<String>,
        limit: Int = ReviewSessionPlanner.SESSION_SIZE
    ): List<ReviewCardItem> = withContext(Dispatchers.IO) {
        vocabIds.mapNotNull { id ->
            val vocab = dao.getVocabularyById(id) ?: return@mapNotNull null
            if (!vocab.isSaved || vocab.declaredKnown) return@mapNotNull null
            val card = dao.getReviewCard(id) ?: return@mapNotNull null
            vocab to card
        }
            .sortedBy { it.second.nextReviewMillis }
            .take(limit)
            .map { (vocab, card) -> reviewCardItem(vocab, card) }
    }

    /** La frase de tus lecturas de cada palabra (la misma que enseña su tarjeta hoy), para «Escribir». */
    suspend fun contextSentences(words: List<VocabularyKnowledgeEntity>): Map<String, String> = withContext(Dispatchers.IO) {
        words.associate { it.id to contextSentenceFor(it) }.filterValues { it.isNotBlank() }
    }

    /**
     * Una frase real de tus lecturas que contiene la palabra; si hay varias (se guardan hasta 5), cambia
     * cada día para que se aprenda la palabra y no una frase de memoria. Si no hay ninguna, la de ejemplo.
     */
    private suspend fun contextSentenceFor(
        vocab: VocabularyKnowledgeEntity,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val contexts = dao.getContextsForVocab(vocab.id).map { it.sentence.trim() }.filter { it.isNotBlank() }
        val real = contexts.filter {
            it.contains(vocab.surfaceForm, ignoreCase = true) ||
                (vocab.lemma.isNotBlank() && it.contains(vocab.lemma, ignoreCase = true))
        }.distinct()
        return ContextRotation.pick(real, vocab.id, nowMillis / 86_400_000L)
            ?: vocab.exampleSentence.takeIf { it.isNotBlank() }
            ?: contexts.firstOrNull()
            ?: ""
    }

    suspend fun getDailyActivity(
        targetLang: String,
        nowMillis: Long = System.currentTimeMillis(),
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault()
    ): LearningDailyActivity = withContext(Dispatchers.IO) {
        val since = nowMillis - STREAK_LOOKBACK_DAYS * 86_400_000L
        // Leer también mantiene la racha (solo lectura plausible, ya filtrada al registrarla)
        val reading = dao.getReadingSessions(targetLang).map { it.startedAtMillis }.filter { it >= since }
        LearningStreak.compute(
            reviewTimestamps = dao.getReviewTimestampsSince(targetLang, since),
            nowMillis = nowMillis,
            zone = zone,
            otherActivityTimestamps = reading
        )
    }

    /** Estadísticas de Aprender: racha, mejor racha, palabras dominadas y carga de los próximos 7 días. */
    suspend fun statsSummary(
        targetLang: String,
        nowMillis: Long = System.currentTimeMillis(),
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault()
    ): dev.cpsaul.noticias.learning.engine.LearningStatsSummary = withContext(Dispatchers.IO) {
        val since = nowMillis - STREAK_LOOKBACK_DAYS * 86_400_000L
        val reading = dao.getReadingSessions(targetLang).map { it.startedAtMillis }.filter { it >= since }
        val activity = dao.getReviewTimestampsSince(targetLang, since) + reading
        val vocab = dao.getVocabulary(targetLang)
        val knownIds = vocab.filter { it.declaredKnown }.map { it.id }.toSet()
        val cards = dao.getAllReviewCards(targetLang)
            .filter { it.vocabId !in knownIds }
            .map { dev.cpsaul.noticias.learning.engine.LearningStatsCalculator.ScheduledCard(it.nextReviewMillis, it.reps > 0) }
        dev.cpsaul.noticias.learning.engine.LearningStatsCalculator.compute(
            activityTimestamps = activity,
            cards = cards,
            masteredWords = knownWordSets(targetLang, nowMillis).knownCount,
            totalWords = vocab.size,
            nowMillis = nowMillis,
            zone = zone
        )
    }

    /**
     * Qué palabras conoces de verdad, solo con tus datos:
     * - conocidas: marcadas «Ya la conozco», consolidadas en los repasos, o acertadas al menos dos
     *   veces seguidas (o ya estables una semana) y aún sin tocar repasarlas;
     * - aprendiendo: guardadas para repasar y todavía no conocidas.
     * Las listas de frecuencia no cuentan.
     */
    suspend fun knownWordSets(
        targetLang: String,
        nowMillis: Long = System.currentTimeMillis()
    ): KnownWordSets = withContext(Dispatchers.IO) {
        // 1.22.0: antes se cargaba todo el vocabulario y todas las tarjetas tras cada respuesta del
        // dictado y en cada párrafo leído. Ahora se guarda un rato y se olvida al cambiar los datos.
        // Sin base de datos de verdad (tests con un DAO falso) no se guarda nada.
        if (db == null) return@withContext computeKnownWordSets(targetLang, nowMillis)
        knownCache[targetLang]?.takeIf { dev.cpsaul.noticias.learning.engine.KnownSetsCache.isFresh(it.first, nowMillis) }?.let { return@withContext it.second }
        val computed = computeKnownWordSets(targetLang, nowMillis)
        knownCache[targetLang] = nowMillis to computed
        computed
    }

    private val knownCache = ConcurrentHashMap<String, Pair<Long, KnownWordSets>>()

    /** Se llama al escribir vocabulario o tarjetas; Room también lo avisa con su observador. */
    internal fun invalidateKnownCache() {
        knownCache.clear()
        lemmaCache.clear()
    }

    init {
        db?.invalidationTracker?.addObserver(
            object : androidx.room.InvalidationTracker.Observer(arrayOf("vocabulary_knowledge", "review_cards")) {
                override fun onInvalidated(tables: Set<String>) = invalidateKnownCache()
            }
        )
    }

    private suspend fun computeKnownWordSets(targetLang: String, nowMillis: Long): KnownWordSets {
        val locale = dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.localeForLanguage(targetLang)
        val cards = dao.getAllReviewCards(targetLang).associateBy { it.vocabId }
        val vocab = dao.getVocabulary(targetLang)
        val knownEntries = vocab.filter { entry ->
            val card = cards[entry.id]
            entry.declaredKnown ||
                entry.state == VocabState.CONSOLIDATED.name ||
                (
                    card != null && card.reps > 0 && card.nextReviewMillis > nowMillis &&
                        (card.consecutiveGood >= KNOWN_MIN_CONSECUTIVE_GOOD || card.stabilityDays >= KNOWN_MIN_STABILITY_DAYS)
                    )
        }
        val knownIds = knownEntries.map { it.id }.toSet()
        val learningEntries = vocab.filter { it.isSaved && it.id !in knownIds }
        fun forms(list: List<VocabularyKnowledgeEntity>) = list
            .flatMap { listOf(it.surfaceForm, it.lemma) }
            .map { it.trim().lowercase(locale) }
            .filter { it.isNotBlank() }
            .toSet()
        val known = forms(knownEntries)
        return KnownWordSets(
            known = known,
            learning = forms(learningEntries) - known,
            knownCount = knownEntries.size
        )
    }

    /**
     * Vocabulario nuevo (1.16.0): palabras guardadas que aún no has repasado nunca. En el artículo se
     * subrayan en otro color que las que ya repasas.
     */
    suspend fun newWordsToMark(targetLang: String): Set<String> = withContext(Dispatchers.IO) {
        val locale = dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.localeForLanguage(targetLang)
        val started = dao.getAllReviewCards(targetLang).filter { it.reps > 0 }.map { it.vocabId }.toSet()
        dao.getVocabulary(targetLang)
            .filter { it.isSaved && !it.declaredKnown && it.id !in started }
            .flatMap { listOf(it.surfaceForm, it.lemma) }
            .map { it.trim().lowercase(locale) }
            .filter { it.isNotBlank() }
            .toSet()
    }

    /**
     * Glosario personal: la palabra tocada si ya está en tu vocabulario y no hay duda del sentido
     * (ver [dev.cpsaul.noticias.learning.engine.PersonalGlossary]). null = hay que preguntar a la IA.
     */
    suspend fun glossaryEntry(targetLang: String, tapped: String, sentence: String): VocabularyKnowledgeEntity? =
        withContext(Dispatchers.IO) {
            val locale = dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.localeForLanguage(targetLang)
            val form = tapped.trim().lowercase(locale)
            if (form.isBlank()) return@withContext null
            val vocab = dao.getVocabulary(targetLang).filter {
                it.contextualMeaning.isNotBlank() &&
                    (it.surfaceForm.trim().lowercase(locale) == form || it.lemma.trim().lowercase(locale) == form)
            }
            if (vocab.isEmpty()) return@withContext null
            val entries = vocab.map { v ->
                dev.cpsaul.noticias.learning.engine.PersonalGlossary.Entry(
                    id = v.id,
                    lemma = v.lemma,
                    surfaceForm = v.surfaceForm,
                    declaredKnown = v.declaredKnown,
                    contexts = dao.getContextsForVocab(v.id).map { it.sentence }
                )
            }
            val hit = dev.cpsaul.noticias.learning.engine.PersonalGlossary.match(tapped, sentence, entries, locale)
            hit?.let { h -> vocab.firstOrNull { it.id == h.id } }
        }

    /** Palabras guardadas que aún estás aprendiendo, para subrayarlas en el artículo. */
    suspend fun wordsToMark(targetLang: String, nowMillis: Long = System.currentTimeMillis()): Set<String> =
        knownWordSets(targetLang, nowMillis).learning

    suspend fun articleWordStats(
        text: String,
        targetLang: String,
        nowMillis: Long = System.currentTimeMillis()
    ): ArticleWordStats = withContext(Dispatchers.IO) {
        val sets = knownWordSets(targetLang, nowMillis)
        val locale = dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.localeForLanguage(targetLang)
        ArticleWordCounter.compute(
            text = text,
            locale = locale,
            knownForms = sets.known,
            learningForms = sets.learning,
            knownVocabularySize = sets.knownCount
        ).copy(estimatedLevel = dev.cpsaul.noticias.learning.engine.ArticleLevelEstimator.estimate(text, locale))
    }

    /**
     * Ejercicios de dictado con frases de tus lecturas: primero las palabras que estás aprendiendo.
     * Los distractores salen de tu vocabulario y de la lista de frecuencia del idioma.
     */
    suspend fun buildDictationExercises(
        targetLang: String,
        count: Int = 10,
        seed: Long = System.currentTimeMillis()
    ): List<DictationExercise> = withContext(Dispatchers.IO) {
        val locale = dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer.localeForLanguage(targetLang)
        val random = kotlin.random.Random(seed)
        val vocab = dao.getVocabulary(targetLang)
        val pool = vocab.map { DistractorCandidate(it.surfaceForm, it.partOfSpeech) } +
            loadFrequencySet(targetLang).filter { it.length >= 3 }.map { DistractorCandidate(it) }
        // Primero las que tocan hoy y las que más fallas; las consolidadas, al final
        val cards = dao.getAllReviewCards(targetLang).associateBy { it.vocabId }
        val byId = vocab.associateBy { it.id }
        val ordered = dev.cpsaul.noticias.learning.engine.PracticePriority.order(
            vocab.map { entry ->
                val card = cards[entry.id]
                dev.cpsaul.noticias.learning.engine.PracticePriority.Item(
                    id = entry.id,
                    known = entry.state == VocabState.CONSOLIDATED.name || entry.declaredKnown,
                    started = card != null && card.reps > 0,
                    due = card != null && card.nextReviewMillis <= System.currentTimeMillis(),
                    lapses = card?.lapses ?: 0
                )
            },
            random
        ).mapNotNull { byId[it] }
        val exercises = mutableListOf<DictationExercise>()
        for (entry in ordered) {
            if (exercises.size >= count) break
            val sentence = contextSentenceFor(entry)
            if (sentence.length > MAX_DICTATION_SENTENCE_CHARS) continue
            DictationEngine.build(
                vocabId = entry.id,
                sentence = sentence,
                answer = entry.surfaceForm,
                translation = entry.contextualMeaning,
                answerPartOfSpeech = entry.partOfSpeech,
                candidates = pool,
                locale = locale,
                random = random
            )?.let { exercises += it }
        }
        exercises
    }

    /**
     * Resultado de un dictado. Cuenta para el objetivo y la racha. Si la palabra tiene tarjeta, un fallo
     * la devuelve al repaso de hoy y un acierto cuenta como «Bien» cuando ya le tocaba; si aún no le
     * tocaba, el acierto no cambia su calendario.
     */
    suspend fun recordPracticeResult(
        vocabId: String,
        correct: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        desiredRetention: Double = FsrsScheduler.DEFAULT_DESIRED_RETENTION,
        /** false: solo cuenta para el objetivo y la racha (gramática, escribir), sin tocar el calendario. */
        affectsSchedule: Boolean = true
    ): Unit = withContext(Dispatchers.IO) {
        val vocab = dao.getVocabularyById(vocabId) ?: return@withContext
        val card = dao.getReviewCard(vocabId)
        val rating = if (correct) FsrsRating.GOOD else FsrsRating.AGAIN
        val started = card != null && card.reps > 0
        val due = card != null && card.nextReviewMillis <= nowMillis
        when {
            // Reconocer de oído entre 4 opciones solo cuenta como repaso si la tarjeta ya empezó y le tocaba
            affectsSchedule && started && due -> submitReview(vocabId, rating, nowMillis, desiredRetention)
            else -> {
                // Un fallo fuera de fecha no hunde la memoria: solo adelanta la tarjeta al repaso de hoy
                if (affectsSchedule && started && !correct && card != null) {
                    dao.upsertReviewCard(card.copy(nextReviewMillis = nowMillis))
                }
                dao.insertReviewEvent(
                    ReviewEventEntity(
                        id = UUID.randomUUID().toString(),
                        vocabId = vocabId,
                        targetLang = vocab.targetLang,
                        rating = rating.value,
                        reviewedAtMillis = nowMillis,
                        elapsedDays = PRACTICE_EVENT_ELAPSED_DAYS
                    )
                )
                invalidateKnownCache()
            }
        }
        Unit
    }

    /**
     * Frases de tus lecturas para gramática en contexto: las de las palabras que guardaste,
     * ni muy cortas ni muy largas, sin repetir.
     */
    suspend fun grammarPracticeSentences(
        targetLang: String,
        count: Int = GRAMMAR_ROUND_SIZE,
        seed: Long = System.currentTimeMillis()
    ): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val random = kotlin.random.Random(seed)
        dao.getVocabulary(targetLang)
            .filter { it.isSaved }
            .shuffled(random)
            .mapNotNull { entry ->
                val sentence = contextSentenceFor(entry).trim()
                if (sentence.length in MIN_GRAMMAR_SENTENCE_CHARS..MAX_DICTATION_SENTENCE_CHARS) entry.id to sentence else null
            }
            .distinctBy { it.second }
            .take(count)
    }

    /**
     * Las palabras para escribir hoy: hasta [count] guardadas que aún estás aprendiendo. Son las mismas
     * todo el día (dependen de la fecha), primero las que más te cuestan.
     */
    suspend fun writingTargets(
        targetLang: String,
        count: Int = WRITING_WORDS,
        nowMillis: Long = System.currentTimeMillis(),
        zone: java.time.ZoneId = java.time.ZoneId.systemDefault()
    ): List<VocabularyKnowledgeEntity> = withContext(Dispatchers.IO) {
        val day = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate().toEpochDay()
        val cards = dao.getAllReviewCards(targetLang).associateBy { it.vocabId }
        val learning = dao.getVocabulary(targetLang)
            .filter { it.isSaved && !it.declaredKnown && it.state != VocabState.CONSOLIDATED.name }
        val hardest = learning.sortedByDescending { cards[it.id]?.lapses ?: 0 }.take(count * 3)
        hardest.shuffled(kotlin.random.Random(day)).take(count)
    }

    /**
     * «Deshacer» la última nota del repaso: vuelve a poner la tarjeta y el estado de la palabra como
     * estaban y borra el evento de esa nota (así tampoco cuenta para el objetivo ni la racha).
     */
    suspend fun undoReview(
        previousCard: ReviewCardEntity,
        previousVocabState: String,
        eventId: String,
        nowMillis: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        dao.upsertReviewCard(previousCard)
        dao.setVocabularyState(previousCard.vocabId, previousVocabState, nowMillis)
        dao.deleteReviewEvent(eventId)
        invalidateKnownCache()
    }

    suspend fun submitReview(
        vocabId: String,
        rating: FsrsRating,
        nowMillis: Long = System.currentTimeMillis(),
        desiredRetention: Double = FsrsScheduler.DEFAULT_DESIRED_RETENTION,
        /** Id del evento que se guarda; lo usa «Deshacer» para borrarlo. */
        eventId: String = UUID.randomUUID().toString()
    ): FsrsCardState = withContext(Dispatchers.IO) {
        val vocab = dao.getVocabularyById(vocabId)
        val existingCard = dao.getReviewCard(vocabId)
        val currentState = if (existingCard != null) FsrsScheduler.repairLegacy(
            FsrsCardState(
                stabilityDays = existingCard.stabilityDays,
                difficulty = existingCard.difficulty,
                reps = existingCard.reps,
                lapses = existingCard.lapses,
                consecutiveGoodWithoutLapse = existingCard.consecutiveGood,
                lastReviewMillis = existingCard.lastReviewMillis,
                nextReviewMillis = existingCard.nextReviewMillis,
                state = runCatching { VocabState.valueOf(vocab?.state ?: "LEARNING") }.getOrDefault(VocabState.LEARNING)
            ),
            existingCard.fsrsVersion
        ) else {
            FsrsCardState(state = VocabState.LEARNING)
        }

        val elapsedDays = if (currentState.lastReviewMillis > 0L) {
            ((nowMillis - currentState.lastReviewMillis).toDouble() / 86_400_000.0).coerceAtLeast(0.0)
        } else 0.0

        val updated = FsrsScheduler.review(currentState, rating, nowMillis, desiredRetention, fuzzSeed = vocabId.hashCode())
        val targetLang = vocab?.targetLang ?: existingCard?.targetLang ?: "de"

        dao.upsertReviewCard(
            ReviewCardEntity(
                vocabId = vocabId,
                targetLang = targetLang,
                stabilityDays = updated.stabilityDays,
                difficulty = updated.difficulty,
                reps = updated.reps,
                lapses = updated.lapses,
                consecutiveGood = updated.consecutiveGoodWithoutLapse,
                lastReviewMillis = updated.lastReviewMillis,
                nextReviewMillis = updated.nextReviewMillis,
                fsrsVersion = FsrsScheduler.VERSION
            )
        )
        dao.insertReviewEvent(
            ReviewEventEntity(
                id = eventId,
                vocabId = vocabId,
                targetLang = targetLang,
                rating = rating.value,
                reviewedAtMillis = nowMillis,
                elapsedDays = elapsedDays
            )
        )
        if (vocab != null) {
            dao.upsertVocabulary(vocab.copy(state = updated.state.name, updatedAt = nowMillis))
        }
        invalidateKnownCache()
        updated
    }

    /**
     * Registra exposición pasiva solo si el párrafo fue plausiblemente leído:
     * visible >= 50 %, tiempo compatible con 100–400 ppm, pantalla encendida y app en primer plano.
     */
    fun isPlausibleParagraphRead(
        sessionKey: String,
        wordCount: Int,
        dwellMillis: Long,
        visibleFraction: Float
    ): Boolean {
        if (visibleFraction < 0.5f || wordCount <= 0) return false
        if (!seenParagraphsInSession.add(sessionKey)) return false
        val minMillis = ((wordCount / 400.0) * 60_000.0).toLong().coerceAtLeast(600L)
        val maxMillis = ((wordCount / 100.0) * 60_000.0).toLong().coerceAtLeast(5_000L)
        return dwellMillis in minMillis..maxMillis
    }

    suspend fun recordReadingSession(session: ReadingSessionEntity) = withContext(Dispatchers.IO) {
        dao.upsertReadingSession(session)
    }

    suspend fun recordPlausibleParagraphExposure(
        articleId: String,
        paragraphIndex: Int,
        paragraphText: String,
        targetLang: String,
        dwellMillis: Long,
        visibleFraction: Float,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean = withContext(Dispatchers.IO) {
        val locale = java.util.Locale.forLanguageTag(targetLang.ifBlank { "de" })
        val tokens = UnicodeTextTokenizer.tokenizeWords(paragraphText, locale)
        val wordCount = tokens.size
        if (!isPlausibleParagraphRead("$articleId#$paragraphIndex", wordCount, dwellMillis, visibleFraction)) {
            return@withContext false
        }

        val tokenSet = tokens.map { it.text.lowercase(locale) }.toSet()
        if (tokenSet.isNotEmpty()) {
            val vocab = dao.getVocabulary(targetLang)
            vocab.forEach { entry ->
                val lemmaLower = entry.lemma.lowercase(locale)
                val surfaceLower = entry.surfaceForm.lowercase(locale)
                if (lemmaLower in tokenSet || surfaceLower in tokenSet) {
                    dao.incrementExposureCount(entry.id, nowMillis)
                }
            }
        }

        dao.upsertReadingSession(
            ReadingSessionEntity(
                id = UUID.randomUUID().toString(),
                articleId = articleId,
                targetLang = targetLang,
                activeMillis = dwellMillis,
                wordsRead = wordCount,
                startedAtMillis = (nowMillis - dwellMillis).coerceAtLeast(0L)
            )
        )
        true
    }

    suspend fun getProgressSummary(
        targetLang: String,
        nowMillis: Long = System.currentTimeMillis()
    ): LearningProgressSummary = withContext(Dispatchers.IO) {
        val vocab = dao.getVocabulary(targetLang)
        val cards = dao.getAllReviewCards(targetLang)
        val sessions = dao.getReadingSessions(targetLang)

        val learningCount = vocab.count { it.state == VocabState.LEARNING.name }
        val consolidatedCount = vocab.count { it.state == VocabState.CONSOLIDATED.name }
        val outlook = reviewOutlook(targetLang, nowMillis)
        val dueCount = outlook.availableNow

        // Solo tarjetas ya repasadas: las recién guardadas no tienen memoria que medir y hundirían la media
        val reviewedCards = cards.filter { it.reps > 0 && it.lastReviewMillis > 0L }
        val avgRetention = if (reviewedCards.isEmpty()) 0 else {
            val sum = reviewedCards.sumOf { card ->
                FsrsScheduler.derivedRetention(
                    FsrsCardState(
                        stabilityDays = card.stabilityDays,
                        difficulty = card.difficulty,
                        reps = card.reps,
                        lapses = card.lapses,
                        consecutiveGoodWithoutLapse = card.consecutiveGood,
                        lastReviewMillis = card.lastReviewMillis,
                        nextReviewMillis = card.nextReviewMillis
                    ),
                    nowMillis
                )
            }
            ((sum / reviewedCards.size) * 100.0).toInt().coerceIn(0, 100)
        }

        val totalActiveMs = sessions.sumOf { it.activeMillis }
        val totalAudioMs = sessions.sumOf { it.audioOnlyMillis }
        val totalReadHeardMs = sessions.sumOf { it.readAndHeardMillis }
        val totalWords = sessions.sumOf { it.wordsRead }
        val totalLookups = sessions.sumOf { it.lookupsCount }
        val lookupsPer100 = if (totalWords > 0) (totalLookups * 100.0) / totalWords else 0.0

        LearningProgressSummary(
            targetLang = targetLang,
            totalVocabulary = vocab.size,
            learningCount = learningCount,
            consolidatedCount = consolidatedCount,
            dueCardsCount = dueCount,
            averageDerivedRetentionPercent = avgRetention,
            totalActiveReadingMinutes = (totalActiveMs / 60_000L).toInt(),
            totalAudioOnlyMinutes = (totalAudioMs / 60_000L).toInt(),
            totalReadAndHeardMinutes = (totalReadHeardMs / 60_000L).toInt(),
            lookupsPer100Words = lookupsPer100,
            nextReviewMillis = outlook.nextReviewMillis
        )
    }

    private fun loadFrequencySet(lang: String): Set<String> = freqCache.getOrPut(lang.lowercase()) {
        runCatching {
            appContext?.assets?.open("freq/${lang.lowercase()}.txt")
                ?.bufferedReader()
                ?.readLines()
                ?.map { it.trim().lowercase() }
                ?.filter { it.isNotBlank() }
                ?.toSet()
                ?: emptySet()
        }.getOrDefault(emptySet())
    }

    suspend fun exportJson(targetLang: String? = null): String = withContext(Dispatchers.IO) {
        db?.exportJson(targetLang) ?: "[]"
    }

    suspend fun exportCsv(targetLang: String? = null): String = withContext(Dispatchers.IO) {
        db?.exportCsv(targetLang) ?: ""
    }

    suspend fun deleteLanguageData(targetLang: String) = withContext(Dispatchers.IO) {
        db?.deleteLanguageData(targetLang)
        invalidateKnownCache()
    }

    suspend fun deleteAllData() = withContext(Dispatchers.IO) {
        db?.deleteAllLearningData()
        invalidateKnownCache()
    }
}
