package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.local.AiSourceMode
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.FeedEntity
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorialAndDiagnosticTest {

    @Test
    fun markdownExporter_generatesValidYamlFrontmatterAndBody() {
        val article = ArticleEntity(
            id = "a1",
            feedId = "f1",
            title = "Subida de tipos \"histórica\" en Viena",
            author = "Ana Pérez",
            contentMarkdown = "Primer párrafo del artículo.\n\nSegundo párrafo.",
            summary = "Resumen de prueba",
            summaryOrigin = "LOCAL_ONNX_GEMMA",
            url = "https://orf.at/news/1",
            publishedAt = 1_700_000_000_000L
        )
        val md = MarkdownExporter.exportArticle(article, "ORF.at")
        assertTrue(md.startsWith("---"))
        assertTrue(md.contains("source: \"ORF.at\""))
        assertTrue(md.contains("ai_origin: \"LOCAL_ONNX_GEMMA\""))
        assertTrue(md.contains("# Subida de tipos \"histórica\" en Viena"))
        assertTrue(md.contains("Primer párrafo del artículo."))
    }

    @Test
    fun clusterComparator_identifiesSharedAndUniqueTermsAcrossSources() {
        val a1 = ArticleEntity("1", "f1", title = "Viena amplía metro línea cinco", contentMarkdown = "Obras subterráneas y presupuesto municipal.", url = "https://orf.at/1", publishedAt = 1L)
        val a2 = ArticleEntity("2", "f2", title = "Viena amplía metro con presupuesto nuevo", contentMarkdown = "Estaciones nuevas en distrito central.", url = "https://derstandard.at/2", publishedAt = 2L)
        val cluster = StoryCluster("c1", a1.title, listOf(a1, a2))

        val comparison = ClusterComparator.compare(cluster, mapOf("f1" to "ORF", "f2" to "Der Standard"))
        assertEquals(2, comparison.sourceCount)
        assertTrue(comparison.sharedTerms.contains("viena"))
        assertTrue(comparison.sharedTerms.contains("metro"))
        assertTrue(comparison.uniqueBySource["ORF"]!!.contains("subterráneas"))
        assertTrue(comparison.uniqueBySource["Der Standard"]!!.contains("distrito"))
    }

    @Test
    fun verifiedCitationMatcher_returnsSupportingParagraphOrNullWhenUnmatched() {
        val body = """
            El Banco Central anunció ayer nuevas medidas de liquidez.

            La inflación subyacente descendió al 2,1 % en noviembre gracias a la energía.
        """.trimIndent()

        val hit = VerifiedCitationMatcher.findSupportingParagraph("¿Qué pasó con la inflación en noviembre?", body)
        assertNotNull(hit.supportingQuote)
        assertTrue(hit.supportingQuote!!.contains("2,1 %"))
        assertTrue(hit.confidenceScore >= 0.30)

        val miss = VerifiedCitationMatcher.findSupportingParagraph("Resultados de fútbol en Madrid", body)
        assertNull(miss.supportingQuote)
    }

    @Test
    fun diagnosticReportBuilder_outputsOnlyAllowlistedFieldsWithoutPii() {
        val feeds = listOf(
            FeedEntity("f1", "ORF", "https://rss.orf.at/news?token=secret123", "Austria", lastSyncedAt = 100L, consecutiveFailures = 2, backoffUntil = 9_999_999L),
            FeedEntity("f2", "El País", "https://elpais.com/rss", "España", lastSyncedAt = 100L)
        )
        val jsonStr = DiagnosticReportBuilder.buildAllowlistedReport(
            appVersion = "0.4.3",
            feeds = feeds,
            articleCount = 420,
            aiSourceMode = AiSourceMode.AIHUB,
            aiReady = true,
            cloudGranted = false,
            nowMs = 1_000L
        )
        assertFalse(jsonStr.contains("secret123"))
        val obj = JSONObject(jsonStr)
        assertEquals("0.4.3", obj.getString("app_version"))
        assertEquals(2, obj.getInt("feed_count"))
        assertEquals(420, obj.getInt("article_count"))
        assertEquals(1, obj.getJSONArray("feeds_with_errors").length())
        assertEquals("rss.orf.at", obj.getJSONArray("feeds_with_errors").getJSONObject(0).getString("host"))
    }
}
