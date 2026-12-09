package dev.cpsaul.noticias.learning.audio

import dev.cpsaul.noticias.ui.screens.formatSpeechRate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class SpeechVoicesTest {

    private fun voice(
        name: String,
        lang: String,
        country: String,
        quality: Int = 300,
        network: Boolean = false,
        notInstalled: Boolean = false
    ) = VoiceCandidate(name, lang, country, quality, network, notInstalled)

    private val installed = listOf(
        voice("es-es-local", "es", "ES"),
        voice("de-at-local", "de", "AT", quality = 400),
        voice("de-de-local", "de", "DE", quality = 300),
        voice("de-de-network", "de", "DE", quality = 500, network = true),
        voice("fr-fr-missing", "fr", "FR", notInstalled = true)
    )

    @Test
    fun higherQualityBeatsPreferredCountry() {
        // de-at es de calidad alta (400) y la de Alemania solo normal (300): gana la mejor voz.
        val chosen = SpeechVoices.chooseVoice(installed, "de", preferredCountry = "DE")
        assertEquals("de-at-local", chosen?.name)
    }

    @Test
    fun withSameQualityThePreferredCountryWins() {
        val same = listOf(
            voice("de-de-x-nfh-local", "de", "DE", quality = 400),
            voice("de-at-x-aaa-local", "de", "AT", quality = 400),
            voice("de-AT-language", "de", "AT", quality = 400)
        )
        assertEquals("de-at-x-aaa-local", SpeechVoices.chooseVoice(same, "de", preferredCountry = "AT")?.name)
        assertEquals("de-de-x-nfh-local", SpeechVoices.chooseVoice(same, "de", preferredCountry = "DE")?.name)
    }

    @Test
    fun offlineVoiceBeatsBetterNetworkVoice() {
        val list = listOf(
            voice("es-es-network", "es", "ES", quality = 500, network = true),
            voice("es-es-local", "es", "ES", quality = 300)
        )
        assertEquals("es-es-local", SpeechVoices.chooseVoice(list, "es", "ES")?.name)
    }

    @Test
    fun googleEngineReplacesOnlyWeakDefaultEngines() {
        val installedEngines = listOf("com.google.android.tts", "com.hihonor.tts")
        assertEquals(SpeechVoices.GOOGLE_TTS, SpeechVoices.preferredEngine(installedEngines, "com.hihonor.tts"))
        assertEquals(SpeechVoices.GOOGLE_TTS, SpeechVoices.preferredEngine(installedEngines, null))
        assertNull(SpeechVoices.preferredEngine(installedEngines, "com.google.android.tts"))
        assertNull(SpeechVoices.preferredEngine(listOf("com.google.android.tts", "com.samsung.SMT"), "com.samsung.SMT"))
        assertNull(SpeechVoices.preferredEngine(listOf("com.hihonor.tts"), "com.hihonor.tts"))
    }

    @Test
    fun withoutPreferredCountryTheBestQualityOfflineVoiceWins() {
        assertEquals("de-at-local", SpeechVoices.chooseVoice(installed, "de", preferredCountry = null)?.name)
    }

    @Test
    fun missingOrNotInstalledLanguageHasNoVoice() {
        assertNull(SpeechVoices.chooseVoice(installed, "fr"))
        assertNull(SpeechVoices.chooseVoice(installed, "it"))
        assertNull(SpeechVoices.chooseVoice(installed, ""))
    }

    @Test
    fun defaultCountryUsesDeviceCountryOnlyForSameLanguage() {
        assertEquals("MX", SpeechVoices.defaultCountryFor("es", Locale("es", "MX")))
        assertEquals("AT", SpeechVoices.defaultCountryFor("de", Locale("es", "MX")))
        assertNull(SpeechVoices.defaultCountryFor("ja", Locale("es", "ES")))
    }

    @Test
    fun speechLanguageComesFromTheArticleTextThenFallback() {
        val german = "Die Regierung hat am Montag die neuen Regeln für den Verkehr in der Stadt vorgestellt und ist zufrieden."
        assertEquals("de", SpeechVoices.resolveSpeechLanguage(german, null, "es"))
        assertEquals("en", SpeechVoices.resolveSpeechLanguage(german, "en", "es"))
        assertEquals("es", SpeechVoices.resolveSpeechLanguage("12 34", null, "es"))
    }

    @Test
    fun speedButtonCyclesThroughRates() {
        assertEquals(1.25f, LearningAudioController.nextSpeechRate(1.0f), 0.001f)
        assertEquals(1.5f, LearningAudioController.nextSpeechRate(1.25f), 0.001f)
        assertEquals(0.7f, LearningAudioController.nextSpeechRate(1.5f), 0.001f)
        assertEquals(0.8f, LearningAudioController.nextSpeechRate(0.7f), 0.001f)
        assertEquals(1.0f, LearningAudioController.nextSpeechRate(1.1f), 0.001f)
        assertEquals("1×", formatSpeechRate(1.0f))
        assertEquals("1.25×", formatSpeechRate(1.25f))
        assertEquals("0.8×", formatSpeechRate(0.8f))
    }

    @Test
    fun accentCode_saysIfTheVoiceIsAustrianOrGerman() {
        assertEquals("AT", SpeechVoices.accentCode("de", "at"))
        assertEquals("DE", SpeechVoices.accentCode("de-DE", "DE"))
        assertNull(SpeechVoices.accentCode("de", ""))
        assertNull(SpeechVoices.accentCode("de", null))
        assertNull(SpeechVoices.accentCode("ja", "JP"))
        assertEquals(true, SpeechVoices.accentDescription("de", "AT", Locale("es")).contains("Austria"))
    }
}
