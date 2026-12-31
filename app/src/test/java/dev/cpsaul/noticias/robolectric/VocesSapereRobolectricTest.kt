package dev.cpsaul.noticias.robolectric

import android.graphics.Bitmap
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.learning.audio.NaturalVoiceState
import dev.cpsaul.noticias.learning.audio.NaturalVoiceStatus
import dev.cpsaul.noticias.learning.audio.SapereVoices
import dev.cpsaul.noticias.learning.audio.SapereVoicesState
import dev.cpsaul.noticias.learning.engine.Voice
import dev.cpsaul.noticias.learning.engine.VoiceFile
import dev.cpsaul.noticias.learning.engine.VoiceModel
import dev.cpsaul.noticias.ui.screens.USUAL_VOICE_TAG
import dev.cpsaul.noticias.ui.screens.VoiceActions
import dev.cpsaul.noticias.ui.screens.VoicePickerContent
import dev.cpsaul.noticias.ui.screens.voiceRowTag
import dev.cpsaul.noticias.ui.theme.PulsoTheme
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.security.MessageDigest

/** 2.12.0: bajar, elegir y borrar las voces de Sapere. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VocesSapereRobolectricTest {

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val modelBytes = ByteArray(300_000) { (it % 251).toByte() }
    private val ownBytes = ByteArray(5_000) { (it % 13).toByte() }
    private var saved = emptyMap<String, String>()

    private fun sum(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun model(server: MockWebServer) = VoiceModel(
        "prueba", "es", server.url("/").toString(),
        listOf(VoiceFile("model.safetensors", modelBytes.size.toLong(), sum(modelBytes))),
        listOf(
            Voice("ana", "Ana", 1f, VoiceFile("voices/ana.safetensors", ownBytes.size.toLong(), sum(ownBytes), isIncluded = true)),
            Voice("eva", "Eva", 1f, VoiceFile("voices/eva.safetensors", ownBytes.size.toLong(), sum(ownBytes)))
        )
    )

    private fun voices(model: VoiceModel) =
        SapereVoices(folder.root, { saved }, { saved = it }, listOf(model)) { ownBytes.inputStream() }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!condition()) {
            assertTrue(what, System.currentTimeMillis() < end)
            Thread.sleep(10)
        }
    }

    private fun ok(bytes: ByteArray, code: Int = 200) = MockResponse.Builder().code(code).body(Buffer().write(bytes)).build()

    @Test
    fun seBajaSeEligeYElModeloSeCompartePorTodasSusVoces() {
        MockWebServer().use { server ->
            server.start()
            val model = model(server)
            val (ana, eva) = model.voices
            val voices = voices(model)
            assertNull(voices.voiceFor("es-ES"))
            assertEquals(modelBytes.size.toLong(), voices.missingBytes(ana))

            server.enqueue(ok(modelBytes))
            voices.install(ana)
            waitFor("ana") { ana.id in voices.state.value.installed && saved["es"] == "ana" }
            assertEquals("ana", voices.voiceFor("es-ES")?.second?.id)
            assertEquals(ownBytes.size.toLong(), voices.missingBytes(eva))

            server.enqueue(ok(ownBytes))
            voices.install(eva)
            waitFor("eva") { saved["es"] == "eva" }
            assertEquals(2, server.requestCount)

            // Otra vez la app: sigue todo como estaba.
            assertEquals("eva", voices(model).voiceFor("es")?.second?.id)

            voices.delete(eva)
            assertEquals("ana", voices.voiceFor("es")?.second?.id)
            waitFor("borrada") { !File(folder.root, "prueba/eva.safetensors").exists() }
            assertTrue(File(folder.root, "prueba/model.safetensors").exists())
            voices.delete(ana)
            waitFor("todo borrado") { !File(folder.root, "prueba").exists() }
            assertNull(voices.voiceFor("es"))
        }
    }

    @Test
    fun siSeCortoSigueYSiEstaDanadaNoSeUsa() {
        MockWebServer().use { server ->
            server.start()
            val model = model(server)
            val ana = model.voices.first()
            File(folder.root, "prueba").mkdirs()
            val part = File(folder.root, "prueba/model.safetensors.part")
            part.writeBytes(modelBytes.copyOf(100_000))
            val voices = voices(model)

            server.enqueue(ok(ByteArray(200_000), code = 206))
            voices.install(ana)
            waitFor("dañada") { ana.id in voices.state.value.failed }
            assertEquals("bytes=100000-", server.takeRequest().headers["Range"])
            assertFalse(part.exists())
            assertNull(voices.voiceFor("es"))

            part.writeBytes(modelBytes.copyOf(100_000))
            server.enqueue(ok(modelBytes.copyOfRange(100_000, modelBytes.size), code = 206))
            voices.install(ana)
            waitFor("ana") { voices.voiceFor("es") != null }
        }
    }

    @Test
    @Config(qualifiers = "es-w411dp-h891dp-420dpi")
    fun elSelectorEnsenaLasVocesYDejaElegir() {
        var state by mutableStateOf(SapereVoicesState(installed = setOf("pokka-es-julia"), progress = mapOf("pocket-es-carmen" to 40)))
        val installed = mutableListOf<String>()
        val played = mutableListOf<String>()
        compose.setContent {
            PulsoTheme {
                Surface {
                    VoicePickerContent(
                        state = state,
                        natural = NaturalVoiceState(status = NaturalVoiceStatus.Ready),
                        playing = null,
                        missingBytes = { 132_000_000 },
                        actions = VoiceActions(
                            onChoose = { language, voice ->
                                state = state.copy(chosen = if (voice == null) emptyMap() else mapOf(language to voice.id))
                            },
                            onPlay = { played += it.id },
                            onStop = {},
                            onInstall = { installed += it.id },
                            onRemove = {},
                            onOtherStyle = {}
                        )
                    )
                }
            }
        }
        val spanish = java.util.Locale.forLanguageTag("es").getDisplayLanguage(RobolectricDb.context().resources.configuration.locales[0])
            .replaceFirstChar { it.titlecase() }
        compose.onNodeWithText(spanish).performClick()
        compose.onNodeWithTag(USUAL_VOICE_TAG).assertIsSelected()
        compose.onNodeWithTag(voiceRowTag("pokka-es-julia")).performClick().assertIsSelected()
        compose.onNodeWithTag(voiceRowTag("pokka-es-teresa")).performClick()
        assertEquals(listOf("pokka-es-teresa"), played)
        assertEquals("pokka-es-julia", state.chosen["es"])
        compose.onNodeWithContentDescription(RobolectricDb.context().getString(R.string.voices_download, "Lola")).performScrollTo().performClick()
        assertEquals(listOf("pocket-es-lola"), installed)
        compose.onNodeWithTag(USUAL_VOICE_TAG).performScrollTo()
        val out = File("build/capturas-interfaz/voces-selector.png").apply { parentFile?.mkdirs() }
        out.outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
