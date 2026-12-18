package dev.cpsaul.noticias.learning.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "learning_profiles")
data class LearningProfileEntity(
    @PrimaryKey @ColumnInfo(name = "target_lang") val targetLang: String,
    @ColumnInfo(name = "explanation_lang") val explanationLang: String = "es",
    @ColumnInfo(name = "cefr_level") val cefrLevel: String = "B1",
    @ColumnInfo(name = "bimodal_mode") val bimodalMode: String = "OFF",
    @ColumnInfo(name = "preferred_voice_id") val preferredVoiceId: String? = null,
    @ColumnInfo(name = "desired_retention") val desiredRetention: Double = 0.90,
    @ColumnInfo(name = "estimated_cefr") val estimatedCefr: String = "B1",
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)

@Entity(
    tableName = "vocabulary_knowledge",
    indices = [
        Index(value = ["target_lang", "lemma", "sense_key"], name = "idx_vocab_lang_lemma_sense", unique = true),
        Index(value = ["target_lang", "state"], name = "idx_vocab_lang_state"),
        Index(value = ["is_saved"], name = "idx_vocab_saved")
    ]
)
data class VocabularyKnowledgeEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "target_lang") val targetLang: String,
    @ColumnInfo(name = "explanation_lang") val explanationLang: String,
    val lemma: String,
    @ColumnInfo(name = "surface_form") val surfaceForm: String,
    @ColumnInfo(name = "sense_key") val senseKey: String,
    @ColumnInfo(name = "contextual_meaning") val contextualMeaning: String,
    @ColumnInfo(name = "part_of_speech") val partOfSpeech: String,
    @ColumnInfo(name = "grammar_json") val grammarJson: String = "{}",
    @ColumnInfo(name = "example_sentence") val exampleSentence: String = "",
    @ColumnInfo(name = "source_article_id") val sourceArticleId: String? = null,
    val state: String = "ENCOUNTERED",
    @ColumnInfo(name = "declared_known") val declaredKnown: Boolean = false,
    @ColumnInfo(name = "is_saved") val isSaved: Boolean = false,
    @ColumnInfo(name = "exposure_count") val exposureCount: Int = 0,
    @ColumnInfo(name = "lookup_count") val lookupCount: Int = 0,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)

@Entity(
    tableName = "vocabulary_context",
    foreignKeys = [
        ForeignKey(
            entity = VocabularyKnowledgeEntity::class,
            parentColumns = ["id"],
            childColumns = ["vocab_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["vocab_id"], name = "idx_vocab_ctx_vocab_id")
    ]
)
data class VocabularyContextEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "vocab_id") val vocabId: String,
    @ColumnInfo(name = "article_id") val articleId: String,
    val sentence: String,
    @ColumnInfo(name = "created_at") val createdAt: Long
)

@Entity(
    tableName = "review_cards",
    foreignKeys = [
        ForeignKey(
            entity = VocabularyKnowledgeEntity::class,
            parentColumns = ["id"],
            childColumns = ["vocab_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["target_lang", "next_review_millis"], name = "idx_review_due")
    ]
)
data class ReviewCardEntity(
    @PrimaryKey @ColumnInfo(name = "vocab_id") val vocabId: String,
    @ColumnInfo(name = "target_lang") val targetLang: String,
    @ColumnInfo(name = "stability_days") val stabilityDays: Double,
    val difficulty: Double,
    val reps: Int,
    val lapses: Int,
    @ColumnInfo(name = "consecutive_good") val consecutiveGood: Int,
    @ColumnInfo(name = "last_review_millis") val lastReviewMillis: Long,
    @ColumnInfo(name = "next_review_millis") val nextReviewMillis: Long,
    @ColumnInfo(name = "fsrs_version") val fsrsVersion: String
)

@Entity(
    tableName = "review_events",
    foreignKeys = [
        ForeignKey(
            entity = VocabularyKnowledgeEntity::class,
            parentColumns = ["id"],
            childColumns = ["vocab_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["vocab_id"], name = "idx_review_event_vocab")]
)
data class ReviewEventEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "vocab_id") val vocabId: String,
    @ColumnInfo(name = "target_lang") val targetLang: String,
    val rating: Int,
    @ColumnInfo(name = "reviewed_at_millis") val reviewedAtMillis: Long,
    @ColumnInfo(name = "elapsed_days") val elapsedDays: Double
)

@Entity(
    tableName = "reading_sessions",
    indices = [Index(value = ["target_lang", "started_at_millis"], name = "idx_session_lang")]
)
data class ReadingSessionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "article_id") val articleId: String,
    @ColumnInfo(name = "target_lang") val targetLang: String,
    @ColumnInfo(name = "active_millis") val activeMillis: Long,
    @ColumnInfo(name = "audio_only_millis") val audioOnlyMillis: Long = 0L,
    @ColumnInfo(name = "read_and_heard_millis") val readAndHeardMillis: Long = 0L,
    @ColumnInfo(name = "lookups_count") val lookupsCount: Int = 0,
    @ColumnInfo(name = "words_read") val wordsRead: Int = 0,
    @ColumnInfo(name = "started_at_millis") val startedAtMillis: Long
)

/** Una palabra y un artículo donde la buscaste. */
data class VocabArticlePair(
    @ColumnInfo(name = "vocab_id") val vocabId: String,
    @ColumnInfo(name = "article_id") val articleId: String
)

@Dao
interface LearningDao {
    @Query("SELECT * FROM learning_profiles WHERE target_lang = :targetLang LIMIT 1")
    suspend fun getProfile(targetLang: String): LearningProfileEntity?

    @Query("SELECT * FROM learning_profiles ORDER BY target_lang ASC")
    fun observeProfiles(): Flow<List<LearningProfileEntity>>

    @Upsert
    suspend fun upsertProfile(profile: LearningProfileEntity)

    @Query("SELECT * FROM vocabulary_knowledge WHERE target_lang = :targetLang ORDER BY updated_at DESC")
    fun observeVocabulary(targetLang: String): Flow<List<VocabularyKnowledgeEntity>>

    @Query("SELECT * FROM vocabulary_knowledge WHERE target_lang = :targetLang ORDER BY updated_at DESC")
    suspend fun getVocabulary(targetLang: String): List<VocabularyKnowledgeEntity>

    @Query("SELECT * FROM vocabulary_knowledge WHERE target_lang = :targetLang AND lemma = :lemma AND sense_key = :senseKey LIMIT 1")
    suspend fun findVocabulary(targetLang: String, lemma: String, senseKey: String): VocabularyKnowledgeEntity?

    @Query("SELECT * FROM vocabulary_knowledge WHERE id = :id LIMIT 1")
    suspend fun getVocabularyById(id: String): VocabularyKnowledgeEntity?

    @Upsert
    suspend fun upsertVocabulary(entry: VocabularyKnowledgeEntity)

    @Query("UPDATE vocabulary_knowledge SET is_saved = :saved, updated_at = :now WHERE id = :id")
    suspend fun setVocabularySaved(id: String, saved: Boolean, now: Long)

    @Query("UPDATE vocabulary_knowledge SET declared_known = :known, state = :state, updated_at = :now WHERE id = :id")
    suspend fun setDeclaredKnown(id: String, known: Boolean, state: String, now: Long)

    @Query("UPDATE vocabulary_knowledge SET exposure_count = exposure_count + 1, updated_at = :now WHERE id = :id")
    suspend fun incrementExposureCount(id: String, now: Long)

    @Query("DELETE FROM vocabulary_knowledge WHERE id = :id")
    suspend fun deleteVocabularyById(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContext(ctx: VocabularyContextEntity)

    @Query("SELECT * FROM vocabulary_context WHERE vocab_id = :vocabId ORDER BY created_at DESC LIMIT 5")
    suspend fun getContextsForVocab(vocabId: String): List<VocabularyContextEntity>

    /** Palabras que buscaste en un artículo (las que tienen una frase guardada de él). */
    @Query("SELECT DISTINCT vocab_id FROM vocabulary_context WHERE article_id = :articleId")
    suspend fun getVocabIdsForArticle(articleId: String): List<String>

    /** De qué artículos sale cada palabra (mazos por tema, 1.24.0). */
    @Query("SELECT DISTINCT vocab_id, article_id FROM vocabulary_context")
    suspend fun getVocabArticlePairs(): List<VocabArticlePair>

    /** Tarjetas que tocan ahora, sin las palabras marcadas «Ya la conozco». */
    @Query(
        "SELECT * FROM review_cards WHERE target_lang = :targetLang AND next_review_millis <= :nowMillis " +
            "AND vocab_id NOT IN (SELECT id FROM vocabulary_knowledge WHERE declared_known = 1) " +
            "ORDER BY next_review_millis ASC LIMIT :limit"
    )
    suspend fun getDueReviewCards(targetLang: String, nowMillis: Long, limit: Int = 5): List<ReviewCardEntity>

    @Query("SELECT * FROM review_cards WHERE vocab_id = :vocabId LIMIT 1")
    suspend fun getReviewCard(vocabId: String): ReviewCardEntity?

    @Query("SELECT * FROM review_cards WHERE target_lang = :targetLang")
    suspend fun getAllReviewCards(targetLang: String): List<ReviewCardEntity>

    @Upsert
    suspend fun upsertReviewCard(card: ReviewCardEntity)

    @Query("DELETE FROM review_cards WHERE vocab_id = :vocabId")
    suspend fun deleteReviewCard(vocabId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReviewEvent(event: ReviewEventEntity)

    @Query("DELETE FROM review_events WHERE id = :id")
    suspend fun deleteReviewEvent(id: String)

    @Query("UPDATE vocabulary_knowledge SET state = :state, updated_at = :now WHERE id = :id")
    suspend fun setVocabularyState(id: String, state: String, now: Long)

    @Query("SELECT reviewed_at_millis FROM review_events WHERE target_lang = :targetLang AND reviewed_at_millis >= :sinceMillis")
    suspend fun getReviewTimestampsSince(targetLang: String, sinceMillis: Long): List<Long>

    /**
     * Palabras con tarjeta cuyo primer repaso fue después de [sinceMillis]: las nuevas que ya empezaste hoy.
     * Los eventos de práctica (dictado, gramática, escribir) llevan `elapsed_days` < 0 y no cuentan.
     */
    @Query(
        "SELECT COUNT(*) FROM (SELECT e.vocab_id FROM review_events e " +
            "INNER JOIN review_cards c ON c.vocab_id = e.vocab_id " +
            "WHERE e.target_lang = :targetLang AND e.elapsed_days >= 0 " +
            "GROUP BY e.vocab_id HAVING MIN(e.reviewed_at_millis) >= :sinceMillis)"
    )
    suspend fun countVocabFirstReviewedSince(targetLang: String, sinceMillis: Long): Int

    /** Cuándo vuelve la próxima tarjeta que aún no toca. */
    @Query(
        "SELECT MIN(next_review_millis) FROM review_cards WHERE target_lang = :targetLang AND next_review_millis > :nowMillis " +
            "AND vocab_id NOT IN (SELECT id FROM vocabulary_knowledge WHERE declared_known = 1)"
    )
    suspend fun getNextReviewAfter(targetLang: String, nowMillis: Long): Long?

    @Upsert
    suspend fun upsertReadingSession(session: ReadingSessionEntity)

    @Query("SELECT * FROM reading_sessions WHERE target_lang = :targetLang ORDER BY started_at_millis DESC")
    suspend fun getReadingSessions(targetLang: String): List<ReadingSessionEntity>

    @Query("DELETE FROM learning_profiles WHERE target_lang = :targetLang")
    suspend fun deleteProfileData(targetLang: String)

    @Query("DELETE FROM vocabulary_knowledge WHERE target_lang = :targetLang")
    suspend fun deleteVocabularyByLang(targetLang: String)

    @Query("DELETE FROM reading_sessions WHERE target_lang = :targetLang")
    suspend fun deleteSessionsByLang(targetLang: String)

    @Query("DELETE FROM learning_profiles")
    suspend fun clearAllProfiles()

    @Query("DELETE FROM vocabulary_knowledge")
    suspend fun clearAllVocabulary()

    @Query("DELETE FROM reading_sessions")
    suspend fun clearAllSessions()
}

/**
 * Base de datos dedicada al historial personal de aprendizaje (`learning.db`),
 * aislada de `pulso_news.db` para que la limpieza de caché nunca borre progreso ni vocabulario (§17 / ADR-02).
 */
@Database(
    entities = [
        LearningProfileEntity::class,
        VocabularyKnowledgeEntity::class,
        VocabularyContextEntity::class,
        ReviewCardEntity::class,
        ReviewEventEntity::class,
        ReadingSessionEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class LearningDatabase : RoomDatabase() {
    abstract fun learningDao(): LearningDao

    /** 1.15.0: copia de seguridad y sincronización de todo Aprender. */
    abstract fun backupDao(): dev.cpsaul.noticias.backup.LearningBackupDao

    suspend fun exportJson(targetLang: String? = null): String {
        val dao = learningDao()
        val vocab = if (targetLang != null) dao.getVocabulary(targetLang) else {
            listOf("de", "en", "es", "fr").flatMap { dao.getVocabulary(it) }
        }
        val arr = JSONArray()
        for (v in vocab) {
            arr.put(
                JSONObject()
                    .put("id", v.id)
                    .put("targetLang", v.targetLang)
                    .put("explanationLang", v.explanationLang)
                    .put("lemma", v.lemma)
                    .put("surfaceForm", v.surfaceForm)
                    .put("contextualMeaning", v.contextualMeaning)
                    .put("partOfSpeech", v.partOfSpeech)
                    .put("exampleSentence", v.exampleSentence)
                    .put("state", v.state)
                    .put("declaredKnown", v.declaredKnown)
                    .put("isSaved", v.isSaved)
                    .put("exposureCount", v.exposureCount)
                    .put("lookupCount", v.lookupCount)
            )
        }
        return JSONObject().put("exportedAt", System.currentTimeMillis()).put("vocabulary", arr).toString(2)
    }

    suspend fun exportCsv(targetLang: String? = null): String {
        val dao = learningDao()
        val vocab = if (targetLang != null) dao.getVocabulary(targetLang) else {
            listOf("de", "en", "es", "fr").flatMap { dao.getVocabulary(it) }
        }
        val sb = StringBuilder("lang,lemma,surface,meaning,pos,state,saved,lookups,exposures\n")
        for (v in vocab) {
            val cols = listOf(
                v.targetLang,
                v.lemma,
                v.surfaceForm,
                v.contextualMeaning,
                v.partOfSpeech,
                v.state,
                v.isSaved.toString(),
                v.lookupCount.toString(),
                v.exposureCount.toString()
            ).joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" }
            sb.append(cols).append('\n')
        }
        return sb.toString()
    }

    suspend fun deleteLanguageData(targetLang: String) {
        val dao = learningDao()
        dao.deleteVocabularyByLang(targetLang)
        dao.deleteSessionsByLang(targetLang)
        dao.deleteProfileData(targetLang)
    }

    suspend fun deleteAllLearningData() {
        val dao = learningDao()
        dao.clearAllVocabulary()
        dao.clearAllSessions()
        dao.clearAllProfiles()
    }

    companion object {
        const val DATABASE_NAME = "learning.db"

        @Volatile
        private var instance: LearningDatabase? = null

        fun getInstance(context: Context): LearningDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    LearningDatabase::class.java,
                    DATABASE_NAME
                ).build().also { instance = it }
            }
        }
    }
}
