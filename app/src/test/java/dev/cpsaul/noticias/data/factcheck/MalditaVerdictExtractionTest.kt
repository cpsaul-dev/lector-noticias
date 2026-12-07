package dev.cpsaul.noticias.data.factcheck

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MalditaVerdictExtractionTest {

    @Test
    fun extractVerdictFromHtml_readsOnlyClaimReview() {
        val malditaJsonLdHtml = """
            <!doctype html>
            <html lang="es">
            <head>
              <title>Bulo sobre tarifa eléctrica - Maldita.es</title>
              <script type="application/ld+json">
              {
                "@context": "https://schema.org",
                "@type": "ClaimReview",
                "url": "https://maldita.es/malditobulo/2026/tarifa-falsa/",
                "claimReviewed": "Suben un 300 % el recibo eléctrico por decreto",
                "author": { "@type": "Organization", "name": "Maldita.es" },
                "reviewRating": { "@type": "Rating", "alternateName": "Falso", "ratingValue": 1 }
              }
              </script>
            </head>
            <body><p>Artículo de verificación</p></body>
            </html>
        """.trimIndent()

        assertEquals("Falso", ClaimReviewJsonLdParser.extractVerdictFromHtml(malditaJsonLdHtml))

        val malditaMetaBadgeHtml = """
            <!doctype html>
            <html lang="es">
            <head>
              <meta property="article:tag" content="Engañoso" />
            </head>
            <body>
              <span class="claim-verdict">Engañoso</span>
              <p>Explicación sin JSON-LD</p>
            </body>
            </html>
        """.trimIndent()

        // Sin ClaimReview no hay veredicto: ni etiquetas ni clases CSS cuentan (1.6.0).
        assertNull(ClaimReviewJsonLdParser.extractVerdictFromHtml(malditaMetaBadgeHtml))

        val plainHtmlWithoutVerdict = """
            <!doctype html>
            <html lang="es">
            <body><article><h1>Reportaje explicativo</h1><p>Sin etiqueta de veredicto.</p></article></body>
            </html>
        """.trimIndent()

        assertNull(ClaimReviewJsonLdParser.extractVerdictFromHtml(plainHtmlWithoutVerdict))
    }

    @Test
    fun openFeedSyncClient_withoutClaimReviewSaysOnlyPublished() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val checkUrlWithBadge = server.url("/maldita/check-1").toString()
            val checkUrlPlain = server.url("/maldita/check-2").toString()
            val rssXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <title>Maldita.es</title>
                    <item>
                      <title>Afirmación engañosa sobre agua</title>
                      <link>$checkUrlWithBadge</link>
                    </item>
                    <item>
                      <title>Artículo sin veredicto explícito</title>
                      <link>$checkUrlPlain</link>
                    </item>
                  </channel>
                </rss>
            """.trimIndent()

            server.enqueue(MockResponse.Builder().code(200).body(rssXml).build())
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("""<html><body><div class="verdict">Bulo</div></body></html>""")
                    .build()
            )
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("""<html><body><p>Texto sin veredicto</p></body></html>""")
                    .build()
            )

            val client = OpenFactCheckFeedSyncClient(
                sources = listOf(
                    OpenFactCheckSource("Maldita.es", server.url("/feed/").toString(), "es")
                )
            )
            val claims = client.fetchRecentClaims(maxItemsPerFeed = 5)
            assertEquals(2, claims.size)
            assertEquals("Verificación publicada", claims[0].ratingLabel)
            assertEquals("Verificación publicada", claims[1].ratingLabel)
        } finally {
            server.close()
        }
    }
}
