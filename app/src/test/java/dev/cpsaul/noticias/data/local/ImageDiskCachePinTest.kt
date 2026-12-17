package dev.cpsaul.noticias.data.local

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Sin conexión (1.21.0): las fotos de los artículos guardados no salen de la caché. */
class ImageDiskCachePinTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun pinnedPhotosSurviveEvictionAndClear() {
        val cache = ImageDiskCache(tmp.newFolder("img"), maxSizeBytes = 150)
        val saved = cache.put("https://a.at/guardada.jpg", ByteArray(100))
        cache.pinnedPaths = setOf(saved)
        Thread.sleep(5)
        val other = cache.put("https://a.at/otra.jpg", ByteArray(100))
        // Se pasó del tope: sale la otra (más nueva), nunca la guardada.
        assertTrue(java.io.File(saved).exists())
        val third = cache.put("https://a.at/tercera.jpg", ByteArray(10))
        cache.clear()
        assertTrue(java.io.File(saved).exists())
        assertFalse(java.io.File(other).exists())
        assertFalse(java.io.File(third).exists())
    }
}
