package dev.cpsaul.noticias.domain.engine

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.text.Normalizer
import java.util.Locale

/**
 * Quita del artículo los menús y avisos de la web del medio que se cuelan al extraer el texto (1.13.2):
 * «Diesen Artikel anhören / Um diesen Artikel anhören zu können, benötigen Sie ein KURIER-Abo»,
 * «Merkliste / Hier können Sie interessante Artikel speichern…», botones de compartir, cajas de
 * boletín, etc. Se hace en dos sitios:
 * - en el HTML ([removeChrome]), por lo que el elemento es (diálogos, avisos, botones, compartir);
 * - en el Markdown ([clean]), por lo que el bloque dice, para los artículos ya guardados.
 */
object PageChromeFilter {

    /** Elementos que nunca son parte del texto del artículo. */
    private const val CHROME_SELECTOR =
        "dialog, [role=dialog], [role=tooltip], [role=alertdialog], [hidden], template, form, button, " +
            "[aria-modal=true]"

    /** Trozos de clase o id (separados por «-», «_» o mayúsculas) que marcan menús y avisos. */
    private val chromeClassParts = setOf(
        "tooltip", "popover", "popup", "modal", "dialog", "flyout", "overlay",
        "bookmark", "bookmarks", "merkliste", "watchlist", "share", "sharing", "social",
        "paywall", "newsletter", "subscribe", "abo", "audioplayer", "readspeaker", "vorlesen", "tts"
    )

    /** Quita del documento los elementos de interfaz (sin tocar los que llevan casi todo el texto). */
    fun removeChrome(doc: Document) {
        val bodyLength = doc.body()?.text()?.length ?: 0
        val candidates = doc.select(CHROME_SELECTOR).toList() + doc.select("[class], [id]").filter { looksLikeChrome(it) }
        candidates.forEach { el ->
            if (el.parent() == null) return@forEach // ya quitado con un antepasado
            // Un envoltorio con casi todo el texto (un <form> que envuelve la página, una clase rara en
            // el <article>) no es un menú: se deja.
            if (bodyLength > 0 && el.text().length * 100 > bodyLength * 40) return@forEach
            // 1.42.0: en páginas con muchas otras noticias, el artículo entero no llega al 40 %.
            if (holdsArticleText(el)) return@forEach
            el.remove()
        }
    }

    /** Varios párrafos largos: es el texto de la noticia aunque su clase diga «paywall» o «share». */
    private fun holdsArticleText(el: Element): Boolean =
        !el.hasAttr("hidden") && el.tagName() != "template" &&
            el.select("p").count { it.text().length >= 120 } >= 4

    private fun looksLikeChrome(el: Element): Boolean {
        val names = (el.classNames() + el.id()).filter { it.isNotBlank() }
        return names.any { name ->
            name.replace(Regex("""([a-z])([A-Z])"""), "$1-$2")
                .lowercase(Locale.ROOT)
                .split('-', '_', ' ')
                .any { it in chromeClassParts }
        }
    }

    /** Titulares cortos de menú: se quitan solo si el bloque entero es eso. */
    private val chromeHeadings = setOf(
        // alemán
        "diesen artikel anhoren", "artikel anhoren", "artikel vorlesen", "vorlesen", "anhoren",
        "merkliste", "zur merkliste", "artikel merken", "merken", "artikel teilen", "teilen",
        "drucken", "kommentare", "kommentieren", "newsletter", "anzeige", "werbung",
        "mehr zum thema", "lesen sie auch", "das konnte sie auch interessieren", "weitere artikel",
        // inglés y español, por si la web viene en esos idiomas
        "listen to this article", "share this article", "share", "bookmark", "comments", "advertisement",
        "read more", "related articles", "escucha este articulo", "escuchar este articulo", "compartir",
        "lista de favoritos", "comentarios", "publicidad", "te puede interesar", "lee tambien"
    )

    /** Frases de aviso de la web: se quita el bloque que empieza por (o es) una de ellas. */
    private val chromeSentences = listOf(
        Regex("""^um diesen artikel (anhoren|vorlesen|lesen) zu konnen\b"""),
        Regex("""^hier konnen sie interessante artikel speichern\b"""),
        Regex("""^(jetzt )?(abonnieren|anmelden|einloggen)( und weiterlesen)?\W*$"""),
        Regex("""^sie haben bereits ein .{0,30}abo\b"""),
        Regex("""^dieser artikel ist (nur )?fur .{0,30}abonnenten\b"""),
        Regex("""^(artikel|text) (zur merkliste hinzufugen|teilen)\W*$"""),
        Regex("""^para poder escuchar este articulo\b"""),
        Regex("""^aqui puedes guardar articulos\b"""),
        Regex("""^to listen to this article\b""")
    )

    /** Quita del Markdown los bloques (párrafos o líneas de lista) que son menús o avisos de la web. */
    fun clean(markdown: String): String {
        if (markdown.isBlank()) return markdown
        val paragraphs = markdown.split(Regex("""\n{2,}"""))
        val kept = paragraphs.mapNotNull { paragraph ->
            val lines = paragraph.lines().filterNot { isChromeLine(it) }
            lines.joinToString("\n").takeIf { it.isNotBlank() }
        }
        // Si todo parecía menú (algo raro), mejor dejar el texto como estaba.
        if (kept.isEmpty()) return markdown
        return kept.joinToString("\n\n")
    }

    fun isChromeLine(line: String): Boolean {
        val text = line.trim()
        if (text.isEmpty() || text.startsWith("![")) return false
        val plain = fold(text.trimStart('#', '-', '*', '>', ' ').trim().trimEnd(':', '.', '!', ' '))
        if (plain.isEmpty()) return false
        if (plain in chromeHeadings) return true
        // Los avisos son cortos: un párrafo largo que empiece igual se deja.
        return plain.length <= 220 && chromeSentences.any { it.containsMatchIn(plain) }
    }

    private fun fold(text: String): String =
        Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
            .replace("ß", "ss")
            .replace(Regex("""\s+"""), " ")
}
