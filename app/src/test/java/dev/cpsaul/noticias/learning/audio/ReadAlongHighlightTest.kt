package dev.cpsaul.noticias.learning.audio

import dev.cpsaul.noticias.learning.engine.ReadAlong
import dev.cpsaul.noticias.learning.model.BimodalMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ReadAlongHighlightTest {

    @Test
    fun locatesSpokenSentenceAndWordInsideParagraph() {
        val paragraph = "Die Regierung handelt. Der Minister sprach am Montag."
        val sentence = "Der Minister sprach am Montag."
        // onRangeStart da posiciones dentro de la frase: "Minister" = 4..12
        val h = ReadAlong.locate(paragraph, sentence, 4, 12)!!
        assertEquals("Der Minister sprach am Montag.", paragraph.substring(h.sentence.first, h.sentence.last + 1))
        assertEquals("Minister", paragraph.substring(h.word!!.first, h.word!!.last + 1))
    }

    @Test
    fun withoutWordRangeOnlySentenceIsHighlighted() {
        val h = ReadAlong.locate("Hola. Adiós.", "Adiós.", -1, -1)!!
        assertNull(h.word)
        assertEquals(6, h.sentence.first)
    }

    @Test
    fun sentenceFromAnotherParagraphIsNotHighlighted() {
        assertNull(ReadAlong.locate("Otro texto distinto.", "Der Minister sprach.", 0, 3))
        assertNull(ReadAlong.locate("Algo.", "   ", 0, 1))
    }

    @Test
    fun outOfRangeWordIsIgnored() {
        val h = ReadAlong.locate("Hola mundo.", "Hola mundo.", 5, 40)!!
        assertNull(h.word)
    }

    @Test
    fun originalSentencesMatchWhatTheReaderShows() {
        val md = "## Titular grande\n\n![foto](x.jpg)\n\nPrimera frase. Segunda frase.\n\n- Punto de lista"
        val sentences = LearningAudioController.originalSentences(md, "T", Locale("es"))
        assertEquals(listOf("s_0_0", "s_1_0", "s_1_1", "s_2_0"), sentences.map { it.id })
        // Sin "##": la voz no lee almohadillas y la frase se encuentra en el texto visible.
        assertEquals("Titular grande", sentences[0].text)
        val shown = ReadAlong.displayForm("## Titular grande").first
        assertTrue(ReadAlong.locate(shown, sentences[0].text, 0, 7) != null)
        assertEquals("• Punto de lista", sentences[3].text)
    }

    @Test
    fun onlyL2UtterancesAreWordHighlighted() {
        val item = BilingualPlaylistItem("s_0_0", l2Text = "Guten Morgen.", l1Text = "Buenos días.")
        assertEquals("Guten Morgen." to "de", LearningAudioController.utteranceFor(BimodalMode.M2_CAPTIONED, item, 0, "es", "de"))
        assertEquals("Buenos días." to "es", LearningAudioController.utteranceFor(BimodalMode.M3_REVERSED, item, 0, "es", "de"))
        assertEquals("Guten Morgen." to "de", LearningAudioController.utteranceFor(BimodalMode.M5_ALTERNATING, item, 0, "es", "de"))
        assertEquals("Buenos días." to "es", LearningAudioController.utteranceFor(BimodalMode.M5_ALTERNATING, item, 1, "es", "de"))
        val noL1 = item.copy(l1Text = null)
        assertFalse(LearningAudioController.utteranceFor(BimodalMode.M3_REVERSED, noL1, 0, "es", "de").second == "es")
    }

    @Test
    fun inlineMarkdownIsNotShownNorSpoken() {
        val md = "El **Gobierno** aprobó la [ley](https://example.com/ley) con *prisas*. Ver `art. 5`."
        val sentences = LearningAudioController.originalSentences(md, "T", Locale("es"))
        assertEquals("El Gobierno aprobó la ley con prisas.", sentences[0].text)
        val shown = ReadAlong.displayForm(md).first
        assertTrue(ReadAlong.locate(shown, sentences[0].text, 3, 11) != null)
    }

    @Test
    fun plainTextIsLeftAlone() {
        assertEquals("5 * 3 = 15 y snake_case_name", ReadAlong.stripInlineMarkdown("5 * 3 = 15 y snake_case_name"))
        assertEquals("• Punto uno", ReadAlong.displayForm("- Punto **uno**").first)
    }

    @Test
    fun paragraphIndexComesFromSentenceId() {
        assertEquals(3, ReadAlong.paragraphIndexOf("s_3_1"))
        assertEquals(0, ReadAlong.paragraphIndexOf("s_0_0"))
        assertNull(ReadAlong.paragraphIndexOf("v_2"))
        assertNull(ReadAlong.paragraphIndexOf(null))
    }
}
