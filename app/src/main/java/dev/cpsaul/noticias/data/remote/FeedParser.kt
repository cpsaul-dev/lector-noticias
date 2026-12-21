package dev.cpsaul.noticias.data.remote

import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.domain.engine.ReadabilityMarkdownExtractor
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.security.MessageDigest
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ParsedFeedItem(
    val id: String,
    val title: String,
    val url: String,
    val author: String?,
    val contentHtml: String,
    val imageUrl: String?,
    val publishedAt: Long,
    /** Secciones o temas que el feed declara (`<category>`, `dc:subject`, Atom `category term`). */
    val categories: List<String> = emptyList(),
    /** false si el feed no trae fecha y [publishedAt] es la hora de la descarga (1.30.0). */
    val dateKnown: Boolean = true,
    /** Última actualización que declara el feed (`modified`, `dc:modified`, Atom `updated`), si la hay. */
    val updatedAt: Long? = null
)

data class ParsedFeed(
    val title: String,
    val items: List<ParsedFeedItem>
)

/**
 * Parser determinista offline para RSS 2.0, Atom 1.0 y JSON Feed 1.1,
 * con soporte para namespaces XML (`content:encoded`, `dc:creator`, `media:content`)
 * y autodetección de enlaces `<link rel="alternate">` en páginas HTML.
 */
object FeedParser {

    fun isLikelyFeedContent(rawContent: String): Boolean {
        val sample = rawContent.trimStart().take(2_048).lowercase()
        if (sample.isBlank()) return false
        if (sample.startsWith("{")) {
            return sample.contains("\"items\"") && (sample.contains("jsonfeed.org") || sample.contains("\"title\""))
        }
        return sample.contains("<rss") ||
            sample.contains("<feed") ||
            sample.contains("<rdf:rdf") ||
            (sample.contains("<channel") && sample.contains("<item"))
    }

    fun discoverFeedLinksFromHtml(html: String, baseUrl: String): List<String> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parse(html, baseUrl)
        val mimeTypes = setOf(
            "application/rss+xml",
            "application/atom+xml",
            "application/feed+json",
            "application/rdf+xml",
            "text/xml"
        )
        return doc.select("link[rel~=alternate][href]")
            .filter { el ->
                val type = el.attr("type").lowercase().substringBefore(";").trim()
                type in mimeTypes
            }
            .mapNotNull { el ->
                el.absUrl("href").trim().takeIf { it.startsWith("http://") || it.startsWith("https://") }
            }
            .distinct()
    }

    fun parse(rawContent: String, fallbackFeedTitle: String = "Feed"): ParsedFeed {
        val trimmed = rawContent.trim()
        if (trimmed.startsWith("{")) {
            return parseJsonFeed(trimmed, fallbackFeedTitle)
        }
        return parseXmlFeed(trimmed, fallbackFeedTitle)
    }

    fun toArticleEntities(
        feedId: String,
        items: List<ParsedFeedItem>
    ): List<ArticleEntity> = items.map { item ->
        val markdown = ReadabilityMarkdownExtractor.htmlToMarkdown(item.contentHtml)
            .ifBlank { item.title }
        ArticleEntity(
            id = item.id,
            feedId = feedId,
            title = item.title,
            author = item.author,
            contentMarkdown = markdown,
            url = item.url,
            publishedAt = item.publishedAt
        )
    }

    private fun parseJsonFeed(jsonText: String, fallbackTitle: String): ParsedFeed {
        val root = JSONObject(jsonText)
        val feedTitle = root.optString("title").ifBlank { fallbackTitle }
        val arr = root.optJSONArray("items") ?: return ParsedFeed(feedTitle, emptyList())
        val items = mutableListOf<ParsedFeedItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val url = obj.optString("url").ifBlank { obj.optString("external_url") }
            val title = obj.optString("title").ifBlank { obj.optString("summary").take(120) }
            if (title.isBlank() && url.isBlank()) continue
            val rawId = obj.optString("id").ifBlank { url.ifBlank { title } }
            val html = obj.optString("content_html")
                .ifBlank { obj.optString("content_text") }
                .ifBlank { obj.optString("summary") }
            val author = obj.optJSONArray("authors")?.optJSONObject(0)?.optString("name")
                ?.takeIf { it.isNotBlank() }
                ?: obj.optJSONObject("author")?.optString("name")?.takeIf { it.isNotBlank() }
            val image = ImageUrls.normalize(obj.optString("image").ifBlank { obj.optString("banner_image") }, url)
                ?: ImageUrls.firstImageInHtml(obj.optString("content_html"), url)
            val rawPublished = obj.optString("date_published").ifBlank { obj.optString("date_modified") }
            val published = parseDateMillis(rawPublished)
            items += ParsedFeedItem(
                id = stableId(rawId),
                title = title.ifBlank { url },
                url = url,
                author = author,
                contentHtml = html,
                imageUrl = image,
                publishedAt = published,
                dateKnown = parseDateOrNull(rawPublished) != null,
                updatedAt = parseDateOrNull(obj.optString("date_modified"))
            )
        }
        return ParsedFeed(feedTitle, items)
    }

    private fun parseXmlFeed(xml: String, fallbackTitle: String): ParsedFeed {
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val isAtom = doc.selectFirst("feed") != null && doc.select("entry").isNotEmpty()
        return if (isAtom) {
            parseAtom(doc, fallbackTitle)
        } else {
            parseRss(doc, fallbackTitle)
        }
    }

    private fun parseRss(doc: Document, fallbackTitle: String): ParsedFeed {
        val channel = doc.selectFirst("channel")
        val feedTitle = channel?.let { childText(it, "title") }.orEmpty().ifBlank { fallbackTitle }
        val items = doc.select("item").mapNotNull { el ->
            val title = childText(el, "title")
            val link = childText(el, "link")
            val guid = childText(el, "guid")
            if (title.isBlank() && link.isBlank()) return@mapNotNull null

            val contentEncoded = childText(el, "content:encoded", "encoded")
            val description = childText(el, "description")
            val contentHtml = if (contentEncoded.length >= description.length) contentEncoded else description
            val author = childText(el, "dc:creator", "creator", "author").takeIf { it.isNotBlank() }
            val pubDate = childText(el, "pubdate", "dc:date", "date")
            val modified = childText(el, "dc:modified", "modified", "atom:updated", "updated")
            val imageUrl = extractMediaImageUrl(el, link) ?: extractFirstImageFromHtml(contentHtml, link)

            ParsedFeedItem(
                id = stableId(guid.ifBlank { link.ifBlank { title } }),
                title = Jsoup.parse(title).text().ifBlank { link },
                url = link,
                author = author,
                contentHtml = contentHtml,
                imageUrl = imageUrl,
                publishedAt = parseDateMillis(pubDate),
                categories = childTexts(el, "category", "dc:subject", "subject"),
                dateKnown = parseDateOrNull(pubDate) != null,
                updatedAt = parseDateOrNull(modified)
            )
        }
        return ParsedFeed(feedTitle, items)
    }

    private fun parseAtom(doc: Document, fallbackTitle: String): ParsedFeed {
        val feedEl = doc.selectFirst("feed")
        val feedTitle = feedEl?.let { childText(it, "title") }.orEmpty().ifBlank { fallbackTitle }
        val items = doc.select("entry").mapNotNull { el ->
            val title = childText(el, "title")
            val link = el.children()
                .firstOrNull { it.tagName().equals("link", ignoreCase = true) && it.attr("rel").equals("alternate", ignoreCase = true) }
                ?.attr("href")
                ?.takeIf { it.isNotBlank() }
                ?: el.children().firstOrNull { it.tagName().equals("link", ignoreCase = true) }?.attr("href").orEmpty()
            val rawId = childText(el, "id")
            if (title.isBlank() && link.isBlank()) return@mapNotNull null

            val contentHtml = childText(el, "content").ifBlank { childText(el, "summary") }
            val author = el.children()
                .firstOrNull { it.tagName().equals("author", ignoreCase = true) }
                ?.let { childText(it, "name") }
                ?.takeIf { it.isNotBlank() }
            val published = childText(el, "published", "updated")
            val updated = childText(el, "updated")
            val imageUrl = extractMediaImageUrl(el, link) ?: extractFirstImageFromHtml(contentHtml, link)

            ParsedFeedItem(
                id = stableId(rawId.ifBlank { link.ifBlank { title } }),
                title = Jsoup.parse(title).text().ifBlank { link },
                url = link,
                author = author,
                contentHtml = contentHtml,
                imageUrl = imageUrl,
                publishedAt = parseDateMillis(published),
                dateKnown = parseDateOrNull(published) != null,
                updatedAt = parseDateOrNull(updated),
                categories = el.children()
                    .filter { it.tagName().equals("category", ignoreCase = true) }
                    .mapNotNull { c -> c.attr("term").ifBlank { c.text() }.trim().takeIf { it.isNotBlank() } }
            )
        }
        return ParsedFeed(feedTitle, items)
    }

    private fun childTexts(parent: Element, vararg tagNames: String): List<String> {
        val wanted = tagNames.map { it.lowercase() }.toSet()
        return parent.children()
            .filter { it.tagName().lowercase() in wanted }
            .mapNotNull { it.text().trim().takeIf { t -> t.isNotBlank() } }
    }

    private fun childText(parent: Element, vararg tagNames: String): String {
        val wanted = tagNames.map { it.lowercase() }.toSet()
        for (child in parent.children()) {
            if (child.tagName().lowercase() in wanted) {
                val txt = child.text().trim()
                if (txt.isNotBlank()) return txt
            }
        }
        return ""
    }

    /**
     * Foto del feed: media:content / media:thumbnail (también dentro de media:group), enclosure de imagen
     * y, en Atom, link rel="enclosure". Acepta direcciones `//cdn…` y relativas a la noticia.
     */
    private fun extractMediaImageUrl(item: Element, base: String? = null): String? {
        for (child in item.getAllElements()) {
            if (child === item) continue
            val tag = child.tagName().lowercase()
            if (tag == "media:content" || tag == "media:thumbnail") {
                val medium = child.attr("medium").lowercase()
                val type = child.attr("type").lowercase()
                if (medium.isNotBlank() && medium != "image") continue
                if (type.isNotBlank() && !type.startsWith("image/")) continue
                ImageUrls.normalize(child.attr("url"), base)?.let { return it }
            }
            if (tag == "enclosure" || (tag == "link" && child.attr("rel").equals("enclosure", ignoreCase = true))) {
                val type = child.attr("type").lowercase()
                val url = child.attr("url").ifBlank { child.attr("href") }.trim()
                val looksImage = type.startsWith("image/") ||
                    IMAGE_EXTENSIONS.any { url.substringBefore('?').endsWith(it, ignoreCase = true) }
                if (looksImage) ImageUrls.normalize(url, base)?.let { return it }
            }
        }
        return null
    }

    private fun extractFirstImageFromHtml(html: String, base: String? = null): String? =
        ImageUrls.firstImageInHtml(html, base)

    private val IMAGE_EXTENSIONS = listOf(".jpg", ".jpeg", ".png", ".webp", ".gif", ".avif")

    internal fun parseDateMillis(raw: String): Long = parseDateOrNull(raw) ?: System.currentTimeMillis()

    /** La fecha del feed, o null si no trae o no se entiende. */
    internal fun parseDateOrNull(raw: String): Long? {
        if (raw.isBlank()) return null
        val cleaned = raw.trim()
        runCatching { return Instant.parse(cleaned).toEpochMilli() }
        runCatching { return ZonedDateTime.parse(cleaned, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
        runCatching { return ZonedDateTime.parse(cleaned, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant().toEpochMilli() }
        val fallbackPatterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss z",
            "EEE, d MMM yyyy HH:mm:ss z",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd HH:mm:ss"
        )
        for (pattern in fallbackPatterns) {
            runCatching {
                val fmt = DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH)
                return ZonedDateTime.parse(cleaned, fmt).toInstant().toEpochMilli()
            }
        }
        return null
    }

    internal fun stableId(seed: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
        return "art-" + digest.joinToString("") { "%02x".format(it) }.take(20)
    }
}
