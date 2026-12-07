package dev.cpsaul.noticias.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * Direcciones de fotos: las del feed y, si el feed no trae ninguna, la de portada de la página
 * (`og:image`, `twitter:image`). Así una noticia que tiene foto en la web la tiene también en Pulse.
 */
internal object ImageUrls {

    /** Deja la dirección lista para bajarla: absoluta y http(s). `//cdn…` pasa a https; las relativas se resuelven con [base]. */
    fun normalize(raw: String?, base: String? = null): String? {
        val url = raw?.trim()?.replace("&amp;", "&").orEmpty()
        if (url.isBlank() || url.startsWith("data:", ignoreCase = true)) return null
        if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) return url
        if (url.startsWith("//")) return "https:$url"
        val baseUrl = base?.toHttpUrlOrNull() ?: return null
        return baseUrl.resolve(url)?.toString()
    }

    /** Primera foto de un trozo de HTML; mira también `data-src` y `srcset` (las webs que cargan la foto al hacer scroll). */
    fun firstImageInHtml(html: String, base: String? = null): String? {
        if (html.isBlank()) return null
        val doc = Jsoup.parseBodyFragment(html)
        for (img in doc.select("img")) {
            imageFromImg(img, base)?.let { return it }
        }
        return null
    }

    /** Foto de portada de una página de noticia: `og:image`, `twitter:image`, `link rel=image_src` o JSON-LD `image`. */
    fun pageImage(html: String, pageUrl: String?): String? {
        if (html.isBlank()) return null
        val doc = Jsoup.parse(html, pageUrl.orEmpty())
        val metaSelectors = listOf(
            "meta[property=og:image:secure_url]",
            "meta[property=og:image]",
            "meta[name=og:image]",
            "meta[name=twitter:image]",
            "meta[property=twitter:image]",
            "meta[name=twitter:image:src]"
        )
        for (selector in metaSelectors) {
            normalize(doc.selectFirst(selector)?.attr("content"), pageUrl)?.let { return it }
        }
        normalize(doc.selectFirst("link[rel=image_src]")?.attr("href"), pageUrl)?.let { return it }
        return null
    }

    private fun imageFromImg(img: Element, base: String?): String? {
        if (looksLikePixel(img)) return null
        val candidates = listOf("src", "data-src", "data-lazy-src", "data-original")
        for (attr in candidates) {
            normalize(img.attr(attr), base)?.let { return it }
        }
        val srcset = img.attr("srcset").ifBlank { img.attr("data-srcset") }
        if (srcset.isNotBlank()) {
            // La última del srcset suele ser la más grande
            val best = srcset.split(',').map { it.trim().substringBefore(' ') }.lastOrNull { it.isNotBlank() }
            normalize(best, base)?.let { return it }
        }
        return null
    }

    /** Píxeles de seguimiento (1×1) que algunos feeds meten como primera imagen. */
    private fun looksLikePixel(img: Element): Boolean {
        val w = img.attr("width").toIntOrNull()
        val h = img.attr("height").toIntOrNull()
        return (w != null && w <= 2) || (h != null && h <= 2)
    }
}
