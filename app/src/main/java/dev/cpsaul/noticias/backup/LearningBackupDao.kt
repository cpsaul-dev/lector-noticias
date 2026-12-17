package dev.cpsaul.noticias.backup

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import dev.cpsaul.noticias.learning.data.LearningProfileEntity
import dev.cpsaul.noticias.learning.data.ReadingSessionEntity
import dev.cpsaul.noticias.learning.data.ReviewCardEntity
import dev.cpsaul.noticias.learning.data.ReviewEventEntity
import dev.cpsaul.noticias.learning.data.VocabularyContextEntity
import dev.cpsaul.noticias.learning.data.VocabularyKnowledgeEntity

/** Lectura y escritura de todo Aprender, en todos los idiomas, para la copia de seguridad (1.15.0). */
@Dao
interface LearningBackupDao {
    @Query("SELECT * FROM learning_profiles")
    suspend fun profiles(): List<LearningProfileEntity>

    @Query("SELECT * FROM vocabulary_knowledge")
    suspend fun vocabulary(): List<VocabularyKnowledgeEntity>

    @Query("SELECT * FROM review_cards")
    suspend fun cards(): List<ReviewCardEntity>

    @Query("SELECT * FROM review_events")
    suspend fun events(): List<ReviewEventEntity>

    @Query("SELECT * FROM vocabulary_context")
    suspend fun contexts(): List<VocabularyContextEntity>

    @Query("SELECT * FROM reading_sessions")
    suspend fun sessions(): List<ReadingSessionEntity>

    @Upsert
    suspend fun upsertProfiles(items: List<LearningProfileEntity>)

    @Upsert
    suspend fun upsertVocabulary(items: List<VocabularyKnowledgeEntity>)

    @Query("DELETE FROM vocabulary_knowledge WHERE id IN (:ids)")
    suspend fun deleteVocabulary(ids: List<String>)

    @Upsert
    suspend fun upsertCards(items: List<ReviewCardEntity>)

    @Query("DELETE FROM review_cards WHERE vocab_id IN (:vocabIds)")
    suspend fun deleteCards(vocabIds: List<String>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEvents(items: List<ReviewEventEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertContexts(items: List<VocabularyContextEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSessions(items: List<ReadingSessionEntity>)
}
