package dev.cpsaul.noticias.robolectric

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ai.LanguageModelState
import dev.cpsaul.noticias.data.local.ThemeMode
import dev.cpsaul.noticias.ui.screens.OnDeviceTranslationRow
import dev.cpsaul.noticias.ui.theme.PulsoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 1.38.0: descargar y borrar idiomas desde Ajustes, con su estado, y el aviso legal de Google. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w411dp-h891dp-xxhdpi")
class OnDeviceTranslationSettingsRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private val downloads = mutableListOf<Pair<String, Boolean>>()
    private val deleted = mutableListOf<String>()

    private fun text(id: Int, vararg args: Any) = RobolectricDb.context().getString(id, *args)

    private fun show(metered: Boolean) {
        compose.setContent {
            PulsoTheme(themeMode = ThemeMode.LIGHT) {
                Column {
                    OnDeviceTranslationRow(
                        languages = mapOf(
                            "es" to LanguageModelState.READY,
                            "de" to LanguageModelState.NOT_DOWNLOADED,
                            "fr" to LanguageModelState.DOWNLOADING,
                            "en" to LanguageModelState.READY
                        ),
                        onRefresh = {},
                        onDownload = { language, mobile -> downloads += language to mobile },
                        onDelete = { deleted += it },
                        isMetered = { metered }
                    )
                }
            }
        }
        compose.onNodeWithText(text(R.string.settings_google_title)).performClick()
    }

    private fun action(id: Int, language: String) = compose.onNodeWithContentDescription("${text(id)}: $language")

    @Test
    fun downloadsOnWifiAndDeletes() {
        show(metered = false)
        compose.waitForIdle()
        runCatching { compose.onNode(isDialog()).captureToImage().asAndroidBitmap() }.getOrNull()?.let { bitmap ->
            val dir = File("build/capturas-interfaz").apply { mkdirs() }
            File(dir, "traducir-google-ajustes.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        action(R.string.settings_google_download, "Alemán").performClick()
        action(R.string.settings_google_delete, "Español").performClick()
        assertEquals(listOf("de" to false), downloads)
        assertEquals(listOf("es"), deleted)
        // Lo que se descarga y el inglés, que viene incluido, no tienen botón.
        action(R.string.settings_google_delete, "Inglés").assertDoesNotExist()
        action(R.string.settings_google_download, "Francés").assertDoesNotExist()
        compose.onNodeWithText(text(R.string.google_translate_disclaimer)).performScrollTo().assertExists()
    }

    @Test
    fun asksBeforeUsingMobileData() {
        show(metered = true)
        action(R.string.settings_google_download, "Alemán").performClick()
        assertTrue(downloads.isEmpty())
        compose.onNodeWithText(text(R.string.settings_google_mobile_data_title)).assertExists()
        compose.onNodeWithText(text(R.string.settings_google_mobile_data_body, "Alemán", 36)).assertExists()
        // El botón del aviso lleva solo su texto; los de la lista, además, el idioma.
        compose.onNode(
            androidx.compose.ui.test.hasText(text(R.string.settings_google_download)) and
                androidx.compose.ui.test.hasContentDescription("Alemán", substring = true).not()
        ).performClick()
        assertEquals(listOf("de" to true), downloads)
    }
}
