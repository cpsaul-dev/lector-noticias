package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalVoicePlanTest {

    @Test
    fun germanAndSpanishAreSupportedWithRegion() {
        assertTrue(NaturalVoicePlan.supports("de"))
        assertTrue(NaturalVoicePlan.supports("de-AT"))
        assertTrue(NaturalVoicePlan.supports("es-ES"))
        assertFalse(NaturalVoicePlan.supports("zh"))
        assertFalse(NaturalVoicePlan.supports(""))
        assertEquals("de", NaturalVoicePlan.modelLanguage("de-AT"))
    }

    @Test
    fun onlyKnownFilesAreExtractedAndNeverOutsideTheFolder() {
        val m = NaturalVoicePlan.MODEL_NAME
        assertEquals("voice.bin", NaturalVoicePlan.storedName("$m/voice.bin"))
        assertEquals("vocoder.int8.onnx", NaturalVoicePlan.storedName("./$m/vocoder.int8.onnx"))
        assertEquals("LICENSE", NaturalVoicePlan.storedName("$m/LICENSE"))
        assertEquals("voice.bin", NaturalVoicePlan.storedName("../../etc/voice.bin"))
        assertNull(NaturalVoicePlan.storedName("$m/test_wavs/0.wav"))
        assertNull(NaturalVoicePlan.storedName("$m/"))
        assertNull(NaturalVoicePlan.storedName(".."))
    }

    @Test
    fun modelIsCompleteOnlyWithEveryFileNonEmpty() {
        val all = NaturalVoicePlan.REQUIRED_FILES.associateWith { 10L }
        assertTrue(NaturalVoicePlan.isComplete(all))
        assertFalse(NaturalVoicePlan.isComplete(all - "voice.bin"))
        assertFalse(NaturalVoicePlan.isComplete(all + ("tts.json" to 0L)))
    }

    @Test
    fun percentIsBoundedAndUnknownWithoutTotal() {
        assertEquals(50, NaturalVoicePlan.percent(50, 100))
        assertEquals(100, NaturalVoicePlan.percent(150, 100))
        assertNull(NaturalVoicePlan.percent(10, -1))
    }

    @Test
    fun spokenWordFollowsTheAudioByLetters() {
        val text = "Die Regierung tagt heute."
        fun word(f: Double) = NaturalVoicePlan.wordAt(text, f)?.let { text.substring(it.first, it.last + 1) }
        assertEquals("Die", word(0.0))
        assertEquals("Regierung", word(0.3))
        assertEquals("heute.", word(0.99))
        assertEquals("heute.", word(1.5))
        assertNull(NaturalVoicePlan.wordAt("  ,  ", 0.5))
    }
}
