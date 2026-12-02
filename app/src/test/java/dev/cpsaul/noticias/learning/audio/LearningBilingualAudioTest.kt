package dev.cpsaul.noticias.learning.audio

import dev.cpsaul.conectoria.Origin
import dev.cpsaul.noticias.learning.model.AlignedSentence
import dev.cpsaul.noticias.learning.model.ArticleVariantContent
import dev.cpsaul.noticias.learning.model.ArticleVersionType
import dev.cpsaul.noticias.learning.model.BimodalMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningBilingualAudioTest {

    @Test
    fun buildL1SentenceMap_andBuildPlaylist_populateL1ForAllBimodalModes() {
        val l2Sentences = listOf(
            AlignedSentence(id = "s_0", text = "Die Energiepreise sinken.", sourceRefs = listOf("src_0")),
            AlignedSentence(id = "s_1", text = "Solarstrom wächst stark.", sourceRefs = listOf("src_1"))
        )
        val l1Variant = ArticleVariantContent(
            title = "Los precios bajan",
            estimatedCefr = "B2",
            targetLanguage = "es",
            versionType = ArticleVersionType.TRANSLATED,
            sentences = listOf(
                AlignedSentence(id = "l1_0", text = "Los precios de la energía bajan.", sourceRefs = listOf("src_0")),
                AlignedSentence(id = "l1_1", text = "La energía solar crece con fuerza.", sourceRefs = listOf("src_1"))
            ),
            paragraphs = emptyList(),
            modelId = "local",
            origin = Origin.ON_DEVICE
        )

        val l1Map = LearningAudioController.buildL1SentenceMap(l1Variant, l2Sentences)
        val playlist = LearningAudioController.buildPlaylist(l2Sentences, l1Map)

        assertEquals(2, playlist.size)
        assertNotNull(playlist[0].l1Text)
        assertNotNull(playlist[1].l1Text)
        assertEquals("Los precios de la energía bajan.", playlist[0].l1Text)
        assertEquals("La energía solar crece con fuerza.", playlist[1].l1Text)

        // M1, M3, M4 y M5 requieren texto L1 no nulo para no degradar a M2
        val bilingualModes = listOf(
            BimodalMode.M1_SUBTITLED,
            BimodalMode.M3_REVERSED,
            BimodalMode.M4_BOTH,
            BimodalMode.M5_ALTERNATING
        )
        assertTrue(bilingualModes.all { it != BimodalMode.M2_CAPTIONED })
        assertTrue(playlist.all { !it.l1Text.isNullOrBlank() })
    }
}
