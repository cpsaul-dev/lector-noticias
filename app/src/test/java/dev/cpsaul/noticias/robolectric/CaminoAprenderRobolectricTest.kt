package dev.cpsaul.noticias.robolectric

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dev.cpsaul.noticias.MainActivity
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.learning.data.LearningDatabase
import dev.cpsaul.noticias.learning.data.ReviewCardEntity
import dev.cpsaul.noticias.learning.data.VocabularyKnowledgeEntity
import dev.cpsaul.noticias.learning.engine.FsrsScheduler
import dev.cpsaul.noticias.learning.model.VocabState
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** El camino de Aprender (1.36.0) en la app entera: «Empezar», la tarjeta, el paso siguiente y volver. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "es-w411dp-h891dp-xxhdpi")
class CaminoAprenderRobolectricTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @get:Rule(order = 0)
    val seed = object : ExternalResource() {
        override fun before() {
            listOf(NewsDatabase::class.java, LearningDatabase::class.java).forEach { type ->
                runCatching { type.getDeclaredField("instance").apply { isAccessible = true }.set(null, null) }
            }
            val config = Configuration.Builder().setMinimumLoggingLevel(Log.DEBUG).setExecutor(SynchronousExecutor()).build()
            WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
            RobolectricDb.skipRecipeSeed()
            context.getSharedPreferences("pulso_app_prefs", Context.MODE_PRIVATE).edit().putBoolean("learn_enabled", true).commit()
            val now = System.currentTimeMillis()
            runBlocking {
                // Una fuente y un artículo: así la app no sincroniza por red
                val news = NewsDatabase.getInstance(context).newsDao()
                news.upsertFeed(RobolectricDb.feed())
                news.upsertArticles(listOf(RobolectricDb.article(id = "camino-1", title = "Prueba", body = "Texto.", publishedAt = now)))
                val dao = LearningDatabase.getInstance(context).learningDao()
                dao.upsertVocabulary(
                    VocabularyKnowledgeEntity(
                        id = "Staat",
                        targetLang = "de",
                        explanationLang = "es",
                        lemma = "Staat",
                        surfaceForm = "Staat",
                        senseKey = "Staat",
                        contextualMeaning = "estado",
                        partOfSpeech = "NOUN",
                        isSaved = true,
                        state = VocabState.LEARNING.name,
                        updatedAt = now
                    )
                )
                dao.upsertReviewCard(
                    ReviewCardEntity(
                        vocabId = "Staat",
                        targetLang = "de",
                        stabilityDays = 2.0,
                        difficulty = 5.0,
                        reps = 1,
                        lapses = 0,
                        consecutiveGood = 1,
                        lastReviewMillis = now - 5 * DAY,
                        nextReviewMillis = now - DAY,
                        fsrsVersion = FsrsScheduler.VERSION
                    )
                )
            }
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun waitForText(text: String) {
        compose.waitUntil(WAIT_MS) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun answerCard() {
        waitForText("Ver respuesta")
        compose.onNodeWithText("Ver respuesta").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Bien").performClick()
    }

    @Test
    fun empezar_encadenaElPasoSiguiente_yDeshacerVuelveALaTarjeta() {
        compose.waitForIdle()
        compose.onAllNodesWithContentDescription("Aprender").onFirst().performClick()
        waitForText("Empezar")
        compose.onNodeWithText("1 tarjeta · 1 min").assertExists()
        compose.onNodeWithTag("learn_start").performClick()

        answerCard()
        waitForText("Recordar, hecho. Ahora toca")

        // Un toque impulsivo en la última tarjeta se puede deshacer desde el paso siguiente
        compose.onNodeWithText("Deshacer").performClick()
        answerCard()
        waitForText("Recordar, hecho. Ahora toca")

        compose.onNodeWithText("Dejarlo por hoy").performClick()
        waitForText("Seguir · ")
        compose.onNodeWithText("Hecho").assertExists()
    }

    private companion object {
        const val DAY = 86_400_000L
        const val WAIT_MS = 10_000L
    }
}
