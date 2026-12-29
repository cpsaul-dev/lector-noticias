package dev.cpsaul.noticias.robolectric

import android.app.Notification
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.MainActivity
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ai.AiHubIssue
import dev.cpsaul.noticias.ai.ChatGptOAuthSession
import dev.cpsaul.noticias.ai.ChatGptSignInStep
import dev.cpsaul.noticias.auth.ChatGptReturnActivity
import dev.cpsaul.noticias.auth.ChatGptSignInService
import dev.cpsaul.noticias.auth.chatGptBrowserPage
import dev.cpsaul.noticias.data.local.AiSourceMode
import dev.cpsaul.noticias.data.local.AppSettingsState
import dev.cpsaul.noticias.data.local.ThemeMode
import dev.cpsaul.noticias.ui.screens.SettingsScreen
import dev.cpsaul.noticias.ui.theme.PulsoTheme
import dev.cpsaul.noticias.ui.viewmodel.NewsUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 2.7.1: Ajustes › IA enseña solo la fuente elegida y dice qué le falta; volver del navegador; el servicio de espera. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w411dp-h891dp-xxhdpi")
class AjustesIaRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private var state by mutableStateOf(NewsUiState())

    private fun text(id: Int, vararg args: Any) = RobolectricDb.context().getString(id, *args)

    private val session = ChatGptOAuthSession(
        email = "lector@example.org", subject = "s", issuedClientId = "c", extAgentHostId = "h", idToken = null,
        accessToken = "t", refreshToken = "r", expiresAtMillis = Long.MAX_VALUE, scopes = emptySet()
    )

    private fun chatGpt() = NewsUiState(
        settings = AppSettingsState(aiSourceMode = AiSourceMode.CHATGPT_OAUTH, chatGptConsentAccepted = true),
        aiHubIssue = AiHubIssue.NOT_PAIRED,
        aiHubInstalled = true
    )

    private fun show(initial: NewsUiState) {
        state = initial
        compose.setContent {
            PulsoTheme(themeMode = ThemeMode.DARK) {
                SettingsScreen(
                    uiState = state,
                    onBack = {},
                    onOpenAbout = {},
                    onStartChatGptSignIn = { calls += "entrar" },
                    onCancelChatGptSignIn = { calls += "cancelar" },
                    onRefreshChatGptModels = { calls += "modelos" },
                    onSignOutChatGpt = { calls += "salir" },
                    onSelectAiSource = { calls += it.name },
                    onUpdateFactCheckConfig = {},
                    onSelectTheme = {},
                    onSetSaveErrorReports = {},
                    onClearErrorReports = {},
                    onClearCaches = {},
                    onSyncNow = {}
                )
            }
        }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/capturas-interfaz").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun chatGpt_saysWhatIsMissingAndHidesAiHub() {
        show(chatGpt())
        compose.onNodeWithText(text(R.string.settings_ai_status_sign_in)).assertExists()
        compose.onNodeWithText(text(R.string.settings_aihub_connect)).assertDoesNotExist()
        capture("ajustes-ia-1-sin-sesion")
        compose.onNodeWithText(text(R.string.settings_chatgpt_connect)).performClick()
        assertEquals(listOf("entrar"), calls)
    }

    @Test
    fun waitingForTheBrowser_canBeCancelledFromTheSpinner() {
        // La rueda no para de girar: el reloj se lleva a mano.
        compose.mainClock.autoAdvance = false
        show(chatGpt().copy(isAuthInProgress = true))
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText(text(R.string.settings_chatgpt_waiting)).assertExists()
        compose.onNodeWithContentDescription(text(R.string.action_cancel)).performClick()
        assertEquals(listOf("cancelar"), calls)
    }

    @Test
    fun chatGptConnected_neverInventsModels() {
        show(chatGpt().copy(chatGptSession = session))
        compose.onNodeWithText("lector@example.org").assertExists()
        compose.onNodeWithText(text(R.string.settings_chatgpt_models_unknown)).assertExists()
        compose.onNodeWithText(text(R.string.settings_chatgpt_models_load)).performClick()
        assertEquals(listOf("modelos"), calls)

        state = chatGpt().copy(chatGptSession = session, chatGptModels = listOf("gpt-6.1-sol", "gpt-6-luna"))
        compose.onNodeWithText("gpt-6-luna").assertExists()
        compose.onNodeWithText(text(R.string.settings_ai_status_ready, "ChatGPT")).assertExists()
        capture("ajustes-ia-2-con-sesion")
    }

    @Test
    fun aiHub_showsOnlyItsRowWithTheRightButton() {
        val hub = NewsUiState(aiHubIssue = AiHubIssue.NOT_PAIRED, aiHubInstalled = true)
        show(hub)
        compose.onNodeWithText(text(R.string.settings_aihub_not_paired)).assertExists()
        compose.onNodeWithText(text(R.string.settings_aihub_connect)).assertExists()
        compose.onNodeWithText(text(R.string.settings_chatgpt_connect)).assertDoesNotExist()
        capture("ajustes-ia-3-aihub")
        // Los permisos nuevos se aprueban dentro de AiHub, no volviendo a conectar.
        state = hub.copy(aiHubIssue = AiHubIssue.RULES_EXPANDED)
        compose.onNodeWithText(text(R.string.settings_aihub_open)).assertExists()
        compose.onNodeWithText(text(R.string.settings_aihub_connect)).assertDoesNotExist()
    }

    @Test
    fun theRestOfSettings_inPages() {
        show(chatGpt())
        listOf(
            R.string.natural_voice_title, R.string.settings_language, R.string.settings_error_reports,
            R.string.settings_cache_title, R.string.about_subtitle
        ).forEachIndexed { index, id ->
            compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text(id)))
            capture("ajustes-resto-${index + 1}")
        }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text(R.string.settings_ai_cloud_chatgpt)))
    }

    @Test
    fun theBrowserPage_saysWhatAiDoesAndItsButtonOpensTheApp() {
        val app = RobolectricDb.context()
        val dir = File("build/capturas-interfaz").apply { mkdirs() }
        val pages = ChatGptSignInStep.entries.associateWith { chatGptBrowserPage(app, it) }
        pages.forEach { (step, html) -> File(dir, "vuelta-chatgpt-$step.html").writeText(html) }
        val done = pages.getValue(ChatGptSignInStep.DONE)
        assertTrue(done.contains(text(R.string.chatgpt_page_done_title)) && done.contains(text(R.string.chatgpt_page_ask)))
        // Solo se anuncia lo que hace la IA si de verdad se ha entrado.
        assertFalse(pages.getValue(ChatGptSignInStep.FAILED).contains("<li>"))
        // Sin saltos solos: el navegador los para y la página se quedaba cargando.
        assertFalse(done.contains("http-equiv") || done.contains("<script"))

        val link = Regex("href=\"([^\"]+)\"").find(done)!!.groupValues[1]
        val intent = Intent.parseUri(link, Intent.URI_INTENT_SCHEME)
        val target = app.packageManager.queryIntentActivities(intent, 0).single().activityInfo.name
        assertEquals(ChatGptReturnActivity::class.java.name, target)
    }

    @Test
    fun comingBackFromTheBrowser_reusesTheOpenApp() {
        val link = Intent(Intent.ACTION_VIEW, Uri.parse("pulse://oauth-done"))
        val target = RobolectricDb.context().packageManager.queryIntentActivities(link, 0).single().activityInfo.name
        assertEquals(ChatGptReturnActivity::class.java.name, target)

        val activity = Robolectric.buildActivity(ChatGptReturnActivity::class.java, link).create().get()
        val next = shadowOf(activity).nextStartedActivity
        assertEquals(MainActivity::class.java.name, next.component!!.className)
        assertNotEquals(0, next.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP)
        assertNotEquals(0, next.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun theWaitingService_startsInForegroundAndStopsWithTheAttempt() {
        val app = RobolectricDb.context()
        ChatGptSignInService.start(app)
        assertEquals(ChatGptSignInService::class.java.name, shadowOf(app as android.app.Application).nextStartedService.component!!.className)
        val service = Robolectric.buildService(ChatGptSignInService::class.java).create().startCommand(0, 1).get()
        val notification: Notification? = shadowOf(service).lastForegroundNotification
        assertEquals(text(R.string.chatgpt_signin_notification), notification!!.extras.getString(Notification.EXTRA_TITLE))
        ChatGptSignInService.stop()
        assertTrue(shadowOf(service).isStoppedBySelf)

        // Si el intento acabó antes de que el servicio arrancase, se para solo.
        val late = Robolectric.buildService(ChatGptSignInService::class.java).create().startCommand(0, 1).get()
        assertTrue(shadowOf(late).isStoppedBySelf)
    }
}
