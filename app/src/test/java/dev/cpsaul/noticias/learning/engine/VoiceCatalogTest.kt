package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/** 2.12.0: el catálogo de voces de Sapere cuadra con lo que lleva la app. */
class VoiceCatalogTest {
    private val assets = File("src/main/assets/voices")
    private val voices = VOICE_MODELS.flatMap { it.voices }

    @Test
    fun cadaVozTieneSuMuestraYNoSobraNinguna() {
        assertEquals(voices.map { "${it.id}.ogg" }.toSet(), assets.list()!!.filter { it.endsWith(".ogg") }.toSet())
    }

    @Test
    fun lasVocesIncluidasSonLasDelCatalogo() {
        val included = voices.map { it.file }.filter { it.isIncluded }
        assertEquals(setOf("julia", "teresa", "nuria", "carmen"), included.map { it.name.substringBefore('.') }.toSet())
        for (file in included) {
            val bytes = File(assets, file.name).readBytes()
            assertEquals(file.name, file.size, bytes.size.toLong())
            assertEquals(file.name, file.checksum, MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) })
        }
    }

    @Test
    fun nadaDePiperYSoloVersionesFijas() {
        assertFalse(voices.any { it.id.startsWith("piper") })
        assertTrue(VOICE_MODELS.all { Regex("/resolve/[0-9a-f]{40}/").containsMatchIn(it.address) })
        assertEquals(voices.size, voices.map { it.id }.toSet().size)
        assertEquals(VOICE_LANGUAGES.toSet(), VOICE_MODELS.map { it.language }.toSet())
    }

    @Test
    fun elIdiomaNoDependeDelPais() {
        assertEquals("de", voiceLanguage("de-AT"))
        assertEquals("es", voiceLanguage("es"))
    }
}
