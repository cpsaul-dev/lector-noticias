package dev.cpsaul.noticias.robolectric

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.cpsaul.noticias.backup.BackupManager
import dev.cpsaul.noticias.backup.BackupMerge
import dev.cpsaul.noticias.data.local.AppPreferences
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.data.local.ThemeMode
import dev.cpsaul.noticias.learning.data.LearningDatabase
import dev.cpsaul.noticias.learning.data.ReviewCardEntity
import dev.cpsaul.noticias.learning.data.ReviewEventEntity
import dev.cpsaul.noticias.learning.data.VocabularyKnowledgeEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 1.15.0: la copia de un móvil, aplicada en otro vacío, deja lo mismo (guardados, palabras,
 * tarjetas, repasos y ajustes), y una sincronización que quita un guardado lo quita aquí.
 */
@RunWith(RobolectricTestRunner::class)
class BackupRobolectricTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun fresh() {
        newDevice()
        RobolectricDb.skipRecipeSeed()
    }

    /** Bases de datos vacías, como en otro móvil. */
    private fun newDevice() {
        listOf(NewsDatabase::class.java, LearningDatabase::class.java).forEach { type ->
            runCatching {
                val field = type.getDeclaredField("instance").apply { isAccessible = true }
                (field.get(null) as? androidx.room.RoomDatabase)?.close()
                field.set(null, null)
            }
        }
        context.deleteDatabase(NewsDatabase.DATABASE_NAME)
        context.deleteDatabase(LearningDatabase.DATABASE_NAME)
        BackupManager.resetForTests()
    }

    private fun seedDeviceA() = runBlocking {
        val news = NewsDatabase.getInstance(context).newsDao()
        news.upsertFeed(RobolectricDb.feed())
        news.upsertArticles(listOf(RobolectricDb.article(id = "a1", title = "Guardado", body = "Texto guardado.")))
        news.setArticleBookmarked("a1", true)
        val learning = LearningDatabase.getInstance(context).learningDao()
        learning.upsertVocabulary(
            VocabularyKnowledgeEntity(
                id = "v-a", targetLang = "de", explanationLang = "es", lemma = "Haus", surfaceForm = "Haus",
                senseKey = "", contextualMeaning = "casa", partOfSpeech = "NOUN", isSaved = true, updatedAt = 5L
            )
        )
        learning.upsertReviewCard(
            ReviewCardEntity(
                vocabId = "v-a", targetLang = "de", stabilityDays = 2.0, difficulty = 5.0, reps = 1, lapses = 0,
                consecutiveGood = 1, lastReviewMillis = 10L, nextReviewMillis = 100L, fsrsVersion = "fsrs"
            )
        )
        learning.insertReviewEvent(ReviewEventEntity("e1", "v-a", "de", 3, 10L, 0.0))
        AppPreferences.get(context).setThemeMode(ThemeMode.DARK)
    }

    @Test
    fun backupFromOnePhoneRestoresOnAnother() = runBlocking {
        seedDeviceA()
        val fromA = BackupManager.snapshot(context)
        assertEquals(1, fromA.bookmarks.size)
        assertEquals(1, fromA.vocabulary.size)

        newDevice()
        AppPreferences.get(context).setThemeMode(ThemeMode.SYSTEM)
        val emptyB = BackupManager.snapshot(context)
        val merged = BackupMerge.merge(null, emptyB, fromA)
        BackupManager.apply(context, emptyB, merged)

        val onB = BackupManager.snapshot(context)
        assertEquals(listOf("a1"), onB.bookmarks.map { it.id })
        assertEquals(fromA.vocabulary, onB.vocabulary)
        assertEquals(fromA.cards, onB.cards)
        assertEquals(fromA.events, onB.events)
        assertEquals(ThemeMode.DARK, AppPreferences.get(context).state.value.themeMode)
        val article = NewsDatabase.getInstance(context).newsDao().getArticleById("a1")!!
        assertTrue(article.isBookmarked)
    }

    @Test
    fun syncRemovesWhatTheOtherPhoneRemoved() = runBlocking {
        seedDeviceA()
        val base = BackupManager.snapshot(context)
        // El otro móvil quitó el guardado y la palabra.
        val remote = base.copy(bookmarks = emptyList(), vocabulary = emptyList(), cards = emptyList(), events = emptyList())
        val merged = BackupMerge.merge(base, base, remote)
        BackupManager.apply(context, base, merged)

        val after = BackupManager.snapshot(context)
        assertTrue(after.bookmarks.isEmpty())
        assertTrue(after.vocabulary.isEmpty())
        // El artículo sigue (solo deja de estar guardado).
        assertFalse(NewsDatabase.getInstance(context).newsDao().getArticleById("a1")!!.isBookmarked)
    }

    @Test
    fun secretsNeverTravel() {
        AppPreferences.get(context).setDeepLApiKey("12345678-1234-1234-1234-123456789012:fx")
        val settings = AppPreferences.get(context).exportPortable()
        assertFalse(settings.values.any { it.contains(":fx") })
        assertFalse(settings.keys.any { it.contains("deepl") || it.contains("consent") })
    }
}
