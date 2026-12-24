package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.remote.ImageUrls
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup

/**
 * De qué web es cada medio y dónde está su icono (1.40.0). Sin Android y sin red, para poder probarlo.
 * El icono se pide a la web del propio medio, nunca a un servicio de terceros.
 */
object OutletSites {
    /** Parte de los artículos que debe compartir web para tomarla como la del medio. */
    private const val MAJORITY = 0.6

    /** Clave de una web: el host sin `www.` ni versión móvil. */
    fun hostKey(url: String): String? = url.toHttpUrlOrNull()?.host
        ?.removePrefix("www.")?.removePrefix("m.")?.removePrefix("amp.")?.takeIf { it.isNotBlank() }

    /**
     * Portada de la web de la mayoría de los artículos. Se mira ahí y no en el feed, que muchas veces
     * vive en otro sitio (`feeds.bbci.co.uk`, FeedBurner). Null si los artículos son de webs distintas
     * (un agregador como Hacker News) o no hay ninguno.
     */
    fun siteOfArticles(articleUrls: List<String>): String? {
        val parsed = articleUrls.mapNotNull { it.toHttpUrlOrNull() }
        if (parsed.isEmpty()) return null
        val top = parsed.groupBy { hostKey(it.toString()) }.maxBy { it.value.size }.value
        if (top.size < parsed.size * MAJORITY) return null
        val host = top.groupingBy { it.host }.eachCount().maxBy { it.value }.key
        return "https://$host/"
    }

    /** La web que declara el propio feed (`<channel><link>`, Atom `alternate`, JSON `home_page_url`). */
    fun siteOfFeed(body: String): String? {
        val text = body.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        val link = if (text.startsWith("{")) {
            Regex(""""home_page_url"\s*:\s*"([^"]+)"""").find(text)?.groupValues?.get(1)?.replace("\\/", "/")
        } else {
            val doc = Jsoup.parse(text, "", org.jsoup.parser.Parser.xmlParser())
            val root = doc.selectFirst("channel") ?: doc.selectFirst("feed")
            val links = root?.children().orEmpty().filter { it.tagName().equals("link", ignoreCase = true) }
            links.firstOrNull { it.text().isNotBlank() }?.text()
                ?: links.firstOrNull { it.attr("rel").ifBlank { "alternate" } == "alternate" }?.attr("href")
        }
        return link?.trim()?.toHttpUrlOrNull()?.let { "https://${it.host}/" }
    }

    /**
     * Direcciones donde buscar el icono, de mejor a peor: el de pantalla de inicio (grande y pensado
     * para recortarse), los `icon` grandes, las rutas habituales y por último los pequeños.
     */
    fun iconCandidates(html: String?, siteUrl: String): List<String> {
        val touch = mutableListOf<Pair<Int, String>>()
        val large = mutableListOf<Pair<Int, String>>()
        val small = mutableListOf<Pair<Int, String>>()
        if (!html.isNullOrBlank()) {
            Jsoup.parse(html, siteUrl).select("link[rel][href]").forEach { el ->
                val rel = el.attr("rel").lowercase().split(' ')
                // Android no dibuja SVG.
                if (el.attr("type").contains("svg") || el.attr("href").substringBefore('?').endsWith(".svg", true)) return@forEach
                val url = ImageUrls.normalize(el.attr("href"), siteUrl) ?: return@forEach
                val size = Regex("""(\d+)x\d+""", RegexOption.IGNORE_CASE).findAll(el.attr("sizes"))
                    .maxOfOrNull { it.groupValues[1].toIntOrNull() ?: 0 } ?: 0
                when {
                    rel.any { it.startsWith("apple-touch-icon") } -> touch += (if (size == 0) 180 else size) to url
                    "icon" !in rel -> Unit
                    size >= MIN_GOOD_SIDE -> large += size to url
                    else -> small += size to url
                }
            }
        }
        fun List<Pair<Int, String>>.best() = sortedByDescending { it.first }.map { it.second }
        val origin = siteUrl.trimEnd('/')
        return (touch.best().take(2) + large.best().take(2) + "$origin/apple-touch-icon.png" + small.best().take(2) + "$origin/favicon.ico")
            .distinct()
    }

    /** El manifiesto de app web: algunos medios (Der Standard) solo declaran ahí su icono. */
    fun manifestUrl(html: String?, siteUrl: String): String? = html?.let {
        ImageUrls.normalize(Jsoup.parse(it, siteUrl).selectFirst("link[rel=manifest]")?.attr("href"), siteUrl)
    }

    /** Iconos de un manifiesto, de mayor a menor, sin SVG ni los de una sola tinta. */
    fun manifestIcons(json: String, manifestUrl: String): List<String> = runCatching {
        val icons = org.json.JSONObject(json).optJSONArray("icons") ?: return emptyList()
        (0 until icons.length()).mapNotNull { icons.optJSONObject(it) }
            .filter { !it.optString("type").contains("svg") && it.optString("purpose") != "monochrome" }
            .sortedByDescending { it.optString("sizes").substringBefore('x').toIntOrNull() ?: 0 }
            .mapNotNull { ImageUrls.normalize(it.optString("src"), manifestUrl) }
            .filter { !it.substringBefore('?').endsWith(".svg", true) }
            .take(2)
    }.getOrDefault(emptyList())

    /** Un icono con este lado o más se ve nítido en la tarjeta; por debajo se sigue buscando uno mejor. */
    const val MIN_GOOD_SIDE = 64

    private val ARTICLES = setOf("el", "la", "los", "las", "der", "die", "das", "the", "le", "les")

    /** Letra de reserva: la primera del nombre, sin contar el artículo («El País» es P). */
    fun initial(name: String): String {
        val words = name.split(' ', '·', '-').filter { w -> w.any { it.isLetterOrDigit() } }
        val word = words.firstOrNull { it.lowercase() !in ARTICLES } ?: words.firstOrNull() ?: return ""
        return word.first { it.isLetterOrDigit() }.uppercase()
    }
}
