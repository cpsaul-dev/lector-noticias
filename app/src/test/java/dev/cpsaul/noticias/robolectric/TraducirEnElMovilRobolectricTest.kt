package dev.cpsaul.noticias.robolectric

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dev.cpsaul.noticias.MainActivity
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ai.ArticleTranslator
import dev.cpsaul.noticias.ai.DeepLClient
import dev.cpsaul.noticias.ai.ExecutionTarget
import dev.cpsaul.noticias.ai.MlKitTranslator
import dev.cpsaul.noticias.ai.OnDeviceTranslators
import dev.cpsaul.noticias.ai.TranslationOffer
import dev.cpsaul.noticias.data.local.AppPreferences
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.ui.viewmodel.ArticleAiState
import dev.cpsaul.noticias.ui.viewmodel.NewsViewModel
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.File
import java.util.Locale

/**
 * La app entera traduciendo en el móvil (1.38.0), con un ML Kit y un DeepL falsos: sin conexión, con el
 * cupo agotado (456), cuando el cupo vuelve y cuando DeepL falla por otra cosa.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w411dp-h891dp-xxhdpi")
class TraducirEnElMovilRobolectricTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val title = "Die Regierung plant neue Regeln für das Klima"
    private val body = "Die Regierung hat am Montag neue Regeln für das Klima vorgestellt. Das ist ein wichtiger Schritt, " +
        "und die Länder sollen mit dem Bund zusammenarbeiten.\n\n" +
        "Der Minister sagte, dass die Kosten nicht steigen werden. Die Opposition ist mit dem Plan nicht zufrieden."

    private val fake = FakeOnDeviceTranslator("de", "es")
    private val server = MockWebServer()
    private var translateCode = 456
    private var usedCharacters = 500_000
    private val previousLocale = Locale.getDefault()

    // Sin runCatching: si AndroidX vuelve a cambiar el nombre del campo, que el test lo diga.
    private fun forgetFirstApplication() {
        ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance")
            .apply { isAccessible = true }.set(null, null)
    }

    @get:Rule(order = 0)
    val seed = object : ExternalResource() {
        override fun before() {
            Locale.setDefault(Locale.forLanguageTag("es"))
            listOf(NewsDatabase::class.java, dev.cpsaul.noticias.learning.data.LearningDatabase::class.java).forEach { type ->
                runCatching { type.getDeclaredField("instance").apply { isAccessible = true }.set(null, null) }
            }
            // AndroidX guarda la primera aplicación que ve: sin esto, los textos saldrían de la de otro test.
            forgetFirstApplication()
            val config = Configuration.Builder().setMinimumLoggingLevel(Log.DEBUG).setExecutor(SynchronousExecutor()).build()
            WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
            RobolectricDb.skipRecipeSeed()
            shadowOf(connectivity).setDefaultNetworkActive(false)
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when {
                    request.url.encodedPath.endsWith("usage") ->
                        MockResponse(body = """{"character_count": $usedCharacters, "character_limit": 500000}""")
                    else -> MockResponse(code = translateCode, body = "{}")
                }
            }
            server.start()
            DeepLClient.factory = { DeepLClient(baseUrlOverride = server.url("/")) }
            OnDeviceTranslators.factory = { fake }
            runBlocking {
                val dao = NewsDatabase.getInstance(context).newsDao()
                dao.upsertFeed(RobolectricDb.feed())
                dao.upsertArticles(listOf(RobolectricDb.article("de-1", title, body, publishedAt = System.currentTimeMillis())))
            }
        }

        override fun after() {
            forgetFirstApplication()
            Locale.setDefault(previousLocale)
            DeepLClient.factory = { DeepLClient() }
            OnDeviceTranslators.factory = { MlKitTranslator() }
            server.close()
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private val viewModel: NewsViewModel get() = ViewModelProvider(compose.activity)[NewsViewModel::class.java]
    private val article get() = viewModel.uiState.value.articles.first { it.id == "de-1" }
    private val ai: ArticleAiState get() = viewModel.uiState.value.articleAiStates["de-1"] ?: ArticleAiState()

    private fun text(id: Int) = context.getString(id)

    private fun waitFor(condition: () -> Boolean) = compose.waitUntil(5_000) {
        compose.waitForIdle()
        condition()
    }

    private val connectivity get() = context.getSystemService(ConnectivityManager::class.java)

    /** Robolectric no da internet a la red de serie: la app empieza sin conexión. */
    private fun waitOffline() = waitFor { viewModel.uiState.value.articles.isNotEmpty() && viewModel.uiState.value.isOffline }

    private fun goOnline() {
        waitOffline()
        val shadow = shadowOf(connectivity)
        shadow.setDefaultNetworkActive(true)
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val network = checkNotNull(connectivity.activeNetwork)
        compose.runOnUiThread { shadow.networkCallbacks.toList().forEach { it.onCapabilitiesChanged(network, caps) } }
        waitFor { !viewModel.uiState.value.isOffline }
    }

    private fun openArticle() {
        waitFor { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText(title).onFirst().performClick()
        waitFor { compose.onAllNodesWithText("Der Minister sagte", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun setKey() {
        compose.runOnUiThread { viewModel.setDeepLApiKey("clave:fx", consentAccepted = true) }
        waitFor { viewModel.uiState.value.deepLUsage != null }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val roots = compose.onAllNodes(isRoot())
        val last = roots[roots.fetchSemanticsNodes().size - 1]
        val bitmap = runCatching { last.captureToImage().asAndroidBitmap() }.getOrNull() ?: return
        val dir = File("build/capturas-interfaz").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun offlineTheButtonNamesGoogleAndTheTranslationSaysSo() {
        waitOffline()
        openArticle()
        compose.onNodeWithContentDescription(text(R.string.ai_sheet_title)).performClick()
        capture("traducir-google-menu")
        compose.onNodeWithText(text(R.string.translate_with_google)).performClick()
        waitFor { ai.translationComplete }

        assertEquals(ExecutionTarget.GOOGLE_ON_DEVICE, ai.translationOrigin)
        assertEquals("[es] $title", ai.translatedTitle)
        compose.onNodeWithText(text(R.string.google_translation_offline_note)).assertExists()
        compose.onNodeWithContentDescription(text(R.string.ai_origin_google_translate), substring = true).assertExists()
        capture("traducir-google-lector")
    }

    @Test
    fun offlineWithoutTheLanguageSaysWhichOneAndOffersNoDownload() {
        fake.languages.clear()
        waitOffline()
        compose.runOnUiThread { viewModel.translateArticle(article) }
        waitFor { ai.statusMessage != null }
        assertTrue(ai.statusMessage.orEmpty(), ai.statusMessage.orEmpty().contains("alemán y español"))
        assertNull(ai.translationOffer)
        assertFalse(ai.isLoading)
    }

    @Test
    fun usedUpQuotaOffersGoogleAndKeepsTheButton() {
        goOnline()
        setKey()
        openArticle()
        compose.runOnUiThread { viewModel.translateArticle(article) }
        waitFor { ai.translationOffer == TranslationOffer.UseGoogle }
        assertEquals(text(R.string.deepl_err_quota), ai.statusMessage)
        assertNull("No cambia de traductor sin que se toque el botón", ai.translatedBody)
        assertTrue(fake.translated.isEmpty())
        waitFor { viewModel.uiState.value.defaultTranslator == ArticleTranslator.GOOGLE_ON_DEVICE }
        assertTrue("Se recuerda al volver a abrir la app", AppPreferences(context).state.value.deepLQuotaExhausted)
        capture("traducir-google-cupo")

        compose.onNodeWithText(text(R.string.translate_with_google)).performClick()
        waitFor { ai.translationComplete }
        assertEquals(text(R.string.google_translation_quota_note), ai.statusMessage)

        // Se renueva el cupo: DeepL vuelve a ser el primero y el artículo ofrece repetir con él.
        usedCharacters = 0
        compose.runOnUiThread { viewModel.refreshDeepLUsage() }
        waitFor { viewModel.uiState.value.defaultTranslator == ArticleTranslator.DEEPL }
        compose.onNodeWithText(text(R.string.translate_with_deepl)).assertExists()
    }

    @Test
    fun missingLanguageOnlineOffersTheDownloadAndThenTranslates() {
        fake.languages -= "de"
        goOnline()
        compose.runOnUiThread { viewModel.translateArticle(article, ArticleTranslator.GOOGLE_ON_DEVICE) }
        waitFor { ai.translationOffer == TranslationOffer.Download(setOf("de")) }

        fake.failDownload = true
        compose.runOnUiThread { viewModel.acceptTranslationOffer(article) }
        waitFor { ai.statusMessage == text(R.string.google_err_download) && !ai.isLoading }

        fake.failDownload = false
        compose.runOnUiThread { viewModel.acceptTranslationOffer(article) }
        waitFor { ai.translationComplete }
        assertEquals(ExecutionTarget.GOOGLE_ON_DEVICE, ai.translationOrigin)
        assertFalse(ai.isLoading)
    }

    @Test
    fun otherDeepLErrorsDoNotOfferGoogle() {
        translateCode = 403
        goOnline()
        setKey()
        compose.runOnUiThread { viewModel.translateArticle(article) }
        waitFor { ai.statusMessage != null }
        assertEquals(text(R.string.deepl_err_bad_key), ai.statusMessage)
        assertNull(ai.translationOffer)
        assertEquals(ArticleTranslator.DEEPL, viewModel.uiState.value.defaultTranslator)
    }

    @Test
    fun stoppingLeavesTheOriginal() {
        fake.onTranslate = { kotlinx.coroutines.awaitCancellation() }
        goOnline()
        compose.runOnUiThread { viewModel.translateArticle(article, ArticleTranslator.GOOGLE_ON_DEVICE) }
        waitFor { ai.isTranslating }
        compose.runOnUiThread { viewModel.cancelActiveAiTask("de-1", "Detenido") }
        waitFor { !ai.isTranslating && !ai.isLoading }
        assertNull(ai.translatedBody)
    }
}
