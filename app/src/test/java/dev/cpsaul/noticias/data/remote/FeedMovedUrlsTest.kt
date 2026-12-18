package dev.cpsaul.noticias.data.remote

import org.junit.Assert.assertTrue
import org.junit.Test

/** Un feed que cambió de dirección ya no se ofrece con la vieja y la nueva está en el catálogo (1.21.1). */
class FeedMovedUrlsTest {
    @Test
    fun movedFeedsPointToTheCatalogue() {
        val catalogue = FeedCatalog.curatedSources.map { FeedPacks.normalize(it.url) }.toSet()
        FeedCatalog.movedUrls.forEach { (old, new) ->
            assertTrue("La dirección vieja sigue en el catálogo: $old", FeedPacks.normalize(old) !in catalogue)
            assertTrue("La nueva no está en el catálogo: $new", FeedPacks.normalize(new) in catalogue)
        }
    }
}
