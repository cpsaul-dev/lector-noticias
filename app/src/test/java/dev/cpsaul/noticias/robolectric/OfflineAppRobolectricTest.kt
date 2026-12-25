package dev.cpsaul.noticias.robolectric

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dev.cpsaul.noticias.MainActivity
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.ui.viewmodel.NewsViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

/** La app entera sin red (1.34.0): se abre con lo guardado, no intenta actualizar y vuelve sola. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class OfflineAppRobolectricTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val articleTitle = "Robolectric prueba el lector de The Voile"

    @get:Rule(order = 0)
    val seed = object : ExternalResource() {
        override fun before() {
            // Robolectric crea una app nueva por test: los singletons de Room no deben sobrevivir.
            resetSingleton(NewsDatabase::class.java)
            resetSingleton(dev.cpsaul.noticias.learning.data.LearningDatabase::class.java)
            val config = Configuration.Builder()
                .setMinimumLoggingLevel(Log.DEBUG)
                .setExecutor(SynchronousExecutor())
                .build()
            WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
            RobolectricDb.skipRecipeSeed()
            shadowOf(connectivity).setDefaultNetworkActive(false)
            runBlocking {
                val dao = NewsDatabase.getInstance(context).newsDao()
                dao.upsertFeed(RobolectricDb.feed())
                dao.upsertArticles(
                    listOf(
                        RobolectricDb.article(
                            id = "smoke-1",
                            title = articleTitle,
                            body = "Este artículo existe solo para el test de arranque. Comprueba que el lector se abre sin fallos.\n\nSegundo párrafo.",
                            publishedAt = System.currentTimeMillis()
                        )
                    )
                )
            }
        }
    }

    private fun resetSingleton(type: Class<*>) {
        runCatching {
            type.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun text(id: Int) = context.getString(id)

    private val connectivity: ConnectivityManager
        get() = context.getSystemService(ConnectivityManager::class.java)

    private val viewModel: NewsViewModel
        get() = ViewModelProvider(compose.activity)[NewsViewModel::class.java]

    @Test
    fun offlineAppShowsSavedNewsAndDoesNotSync() {
        compose.waitUntil(5_000) { viewModel.uiState.value.isOffline }
        compose.onAllNodesWithText(text(R.string.offline_notice)).onFirst().assertExists()
        compose.waitUntil(5_000) { compose.onAllNodesWithText(articleTitle).fetchSemanticsNodes().isNotEmpty() }

        compose.runOnUiThread { viewModel.syncNow() }

        assertFalse(viewModel.uiState.value.isSyncing)
        assertEquals(text(R.string.offline_sync_later), viewModel.uiState.value.snackbarMessage)
    }

    @Test
    fun theNoticeGoesAwayWhenTheNetworkIsBack() {
        compose.waitUntil(5_000) { viewModel.uiState.value.isOffline }
        val shadow = shadowOf(connectivity)
        shadow.setDefaultNetworkActive(true)
        val network = checkNotNull(connectivity.activeNetwork)
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        assertFalse("La app no escucha la red", shadow.networkCallbacks.isEmpty())
        compose.runOnUiThread {
            shadow.networkCallbacks.toList().forEach { it.onCapabilitiesChanged(network, caps) }
        }
        // El flujo de red llega por el hilo principal: hay que dejarlo correr entre comprobaciones.
        compose.waitUntil(5_000) {
            compose.waitForIdle()
            !viewModel.uiState.value.isOffline
        }
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodesWithText(text(R.string.offline_notice)).fetchSemanticsNodes().size)
    }
}
