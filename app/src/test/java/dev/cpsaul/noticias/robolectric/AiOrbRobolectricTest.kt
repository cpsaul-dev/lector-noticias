package dev.cpsaul.noticias.robolectric

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import dev.cpsaul.noticias.data.local.ThemeMode
import dev.cpsaul.noticias.ui.screens.FloatingAiActionHub
import dev.cpsaul.noticias.ui.theme.PulsoTheme
import dev.cpsaul.noticias.ui.viewmodel.ArticleAiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Orbo de IA del lector (2.8.0): quieto en reposo, gira mientras la IA trabaja y tocarlo entonces la para. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "es-w360dp-h800dp-xxhdpi")
class AiOrbRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private var working by mutableStateOf(false)
    private var expanded by mutableStateOf(false)
    private var theme by mutableStateOf(ThemeMode.LIGHT)
    private var toggles = 0
    private var stops = 0

    private fun show() {
        compose.setContent {
            PulsoTheme(themeMode = theme) {
                FloatingAiActionHub(
                    aiState = ArticleAiState(isLoading = working),
                    isWorking = working,
                    cancelledText = "Cancelado",
                    expanded = expanded,
                    onToggleExpanded = { toggles++ },
                    onDismiss = {},
                    onSummarize = {},
                    onQuickAction = {},
                    onAnalyzeContrast = {},
                    onCheckFactCheckers = {},
                    onStopAi = { stops++ }
                )
            }
        }
        compose.waitForIdle()
    }

    /** Con el reloj parado, el cambio de estado hay que avisarlo a mano. */
    private fun work(on: Boolean) = compose.runOnUiThread {
        working = on
        Snapshot.sendApplyNotifications()
    }

    private fun orb(label: String = MENU) = compose.onNodeWithContentDescription(label)

    private fun shot(label: String = MENU, name: String? = null): Bitmap {
        val bitmap = orb(label).captureToImage().asAndroidBitmap()
        if (name != null) {
            val file = File("build/capturas-interfaz/$name.png").apply { parentFile?.mkdirs() }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return bitmap
    }

    @Test
    fun enReposoAbreElMenu_yTrabajandoPara() {
        show()
        orb().performClick()
        assertEquals(1, toggles)
        assertEquals(0, stops)
        compose.mainClock.autoAdvance = false
        work(true)
        compose.mainClock.advanceTimeBy(100)
        orb(STOP).performClick()
        compose.mainClock.advanceTimeBy(100)
        assertEquals(1, stops)
        assertEquals(1, toggles)
    }

    @Test
    fun quietoEnReposo_yGiraMientrasTrabaja() {
        show()
        compose.mainClock.autoAdvance = false
        val rest = shot(name = "75-orbo-claro")
        compose.mainClock.advanceTimeBy(500)
        assertTrue("en reposo no se mueve", rest.sameAs(shot()))
        work(true)
        compose.mainClock.advanceTimeBy(200)
        val before = shot(STOP, "75-orbo-claro-trabajando")
        compose.mainClock.advanceTimeBy(500)
        assertFalse("trabajando, gira", before.sameAs(shot(STOP)))
        work(false)
        compose.mainClock.advanceTimeBy(200)
        assertTrue("al terminar, vuelve al reposo", rest.sameAs(shot()))
    }

    @Test
    fun conElMenuAbierto_llevaLaX_tambienEnOscuro() {
        theme = ThemeMode.DARK
        show()
        val closed = shot(name = "75-orbo-oscuro")
        expanded = true
        compose.waitForIdle()
        assertFalse(closed.sameAs(shot(name = "75-orbo-oscuro-menu")))
    }

    private companion object {
        const val MENU = "Asistente de lectura"
        const val STOP = "Detener"
    }
}
