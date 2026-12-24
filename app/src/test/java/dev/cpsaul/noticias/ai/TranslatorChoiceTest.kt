package dev.cpsaul.noticias.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.38.0: DeepL va primero; Google solo entra sin conexión o sin cupo, y nunca por otro fallo. */
class TranslatorChoiceTest {

    @Test
    fun deepLTranslatesUnlessOfflineOrOutOfQuota() {
        assertEquals(ArticleTranslator.DEEPL, TranslatorChoice.default(isOffline = false, quotaExhausted = false))
        assertEquals(ArticleTranslator.GOOGLE_ON_DEVICE, TranslatorChoice.default(isOffline = true, quotaExhausted = false))
        assertEquals(ArticleTranslator.GOOGLE_ON_DEVICE, TranslatorChoice.default(isOffline = false, quotaExhausted = true))
    }

    @Test
    fun onlyQuotaAndNetworkErrorsOfferGoogle() {
        val offered = DeepLError.entries.filter { TranslatorChoice.offersGoogle(it) }
        assertEquals(listOf(DeepLError.QUOTA_EXCEEDED, DeepLError.NETWORK), offered)
        assertEquals(DeepLError.QUOTA_EXCEEDED, DeepLClient.errorFor(456))
    }

    @Test
    fun aLittleQuotaLeftIsNotARenewal() {
        assertFalse(TranslatorChoice.quotaRenewed(DeepLUsage(500_000, 500_000)))
        // DeepL da 456 si el artículo no cabe, aunque queden 2.000 caracteres.
        assertFalse(TranslatorChoice.quotaRenewed(DeepLUsage(498_000, 500_000)))
        assertTrue(TranslatorChoice.quotaRenewed(DeepLUsage(0, 500_000)))
    }

    @Test
    fun missingLanguagesLeaveOutEnglishAndWhatIsDownloaded() {
        assertEquals(setOf("de", "es"), OnDeviceLanguages.missing("de", "es", setOf("en")))
        assertEquals(setOf("de"), OnDeviceLanguages.missing("de", "es", setOf("es")))
        assertEquals(emptySet<String>(), OnDeviceLanguages.missing("en", "es", setOf("es")))
    }

    @Test
    fun settingsOffersThePhoneLanguageFirstAndOnce() {
        assertEquals(listOf("es", "de", "fr", "en"), OnDeviceLanguages.offered("es"))
        assertEquals(listOf("it", "de", "es", "fr", "en"), OnDeviceLanguages.offered("it"))
    }
}
