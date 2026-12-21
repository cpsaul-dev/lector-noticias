package dev.cpsaul.noticias.robolectric

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.R
import androidx.compose.ui.test.assertCountEquals
import dev.cpsaul.noticias.ui.components.HEADER_BRAND_TAG
import dev.cpsaul.noticias.ui.components.HEADER_DATE_TAG
import dev.cpsaul.noticias.ui.components.HEADER_PROFILE_TAG
import dev.cpsaul.noticias.ui.components.ImageRecovery
import dev.cpsaul.noticias.ui.components.MainHeader
import dev.cpsaul.noticias.ui.components.MarkdownArticleBody
import dev.cpsaul.noticias.ui.screens.ComprehensionSectionCard
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Botones en una línea, mancheta de Portada y Artículos, y fotos que se recuperan. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xxhdpi")
class InterfacePolishRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    private fun text(id: Int): String = RobolectricDb.context().getString(id)

    @After
    fun tearDown() {
        ImageRecovery.resetForTests()
    }

    private fun layoutOf(label: String): TextLayoutResult {
        val node = compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.first()
    }

    @Test
    fun checkYourReadingButtonFitsOnOneLine() {
        // La tarjeta de las capturas de Saúl: título partido en dos líneas y la acción apretada a
        // la derecha. Ahora el título va arriba y el botón debajo, a todo el ancho; se prueba en
        // un móvil estrecho y con letra grande (130 %).
        compose.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, fontScale = 1.3f)
            ) {
                MaterialTheme {
                    Box(Modifier.width(300.dp)) {
                        ComprehensionSectionCard(questions = emptyList(), isLoading = false, onGenerate = {})
                    }
                }
            }
        }
        compose.waitForIdle()
        for (label in listOf(text(R.string.learning_comprehension_title), text(R.string.learning_comprehension_generate))) {
            val layout = layoutOf(label)
            assertEquals("«$label» debe ir en una línea", 1, layout.lineCount)
            assertFalse("«$label» no debe cortarse", layout.isLineEllipsized(0))
        }
        val title = compose.onNodeWithText(text(R.string.learning_comprehension_title), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val button = compose.onNodeWithTag("comprehension_generate").fetchSemanticsNode().boundsInRoot
        assertTrue("El botón va debajo del título", button.top >= title.bottom - 1f)
        assertTrue("El botón ocupa casi todo el ancho", button.width > title.width)
    }

    @Test
    fun headerShowsLogoAndNameWithTheDateBelow() {
        compose.setContent {
            MaterialTheme {
                MainHeader(
                    title = text(R.string.app_name),
                    onProfileClick = {},
                    applyStatusBarsPadding = false,
                    showBrand = true
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Pulse").assertExists()
        val brand = compose.onNodeWithTag(HEADER_BRAND_TAG).fetchSemanticsNode().boundsInRoot
        val date = compose.onNodeWithTag(HEADER_DATE_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("La fecha va debajo del logo y el nombre", date.top >= brand.bottom - 1f)
        // 1.32.0 (Saúl, opción B): los iconos van alineados con el texto de «Pulse», en su misma línea,
        // y la fecha empieza justo bajo la «P».
        val name = compose.onNodeWithText("Pulse", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val profile = compose.onNodeWithTag(HEADER_PROFILE_TAG).fetchSemanticsNode().boundsInRoot
        val nameCenter = (name.top + name.bottom) / 2f
        val profileCenter = (profile.top + profile.bottom) / 2f
        assertTrue(
            "Perfil va centrado con «Pulse» ($nameCenter vs $profileCenter)",
            kotlin.math.abs(nameCenter - profileCenter) <= 2f
        )
        assertTrue("La foto de perfil toca en 48 dp", profile.height >= 47f && profile.width >= 47f)
        assertTrue("La fecha va por debajo de los iconos", date.top >= profile.bottom - 1f)
        assertTrue("La fecha empieza bajo la «P» (${date.left} vs ${name.left})", kotlin.math.abs(date.left - name.left) <= 1.5f)
        compose.onAllNodesWithContentDescription(text(R.string.nav_profile)).assertCountEquals(1)
    }

    @Test
    fun missingPhotoIsDownloadedAgainAndShown() {
        val path = File(RobolectricDb.context().cacheDir, "perdida-${System.nanoTime()}.img").absolutePath
        var asked = 0
        ImageRecovery.recover = { p ->
            asked++
            // Lo que hace el repositorio: bajar la foto de la web a la misma ruta
            val bmp = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)
            File(p).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            true
        }
        compose.setContent {
            MaterialTheme {
                MarkdownArticleBody(markdown = "Texto de la noticia.", imageLocalPath = path, imageContentDescription = "Foto")
            }
        }
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithContentDescription("Foto").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(1, asked)
        assertTrue(File(path).exists())
    }
}
