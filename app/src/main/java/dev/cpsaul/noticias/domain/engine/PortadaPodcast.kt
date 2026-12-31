package dev.cpsaul.noticias.domain.engine

/** Una historia de Portada para el resumen hablado: titular, texto (entradilla o comienzo) y medio. */
data class PodcastStory(val title: String, val text: String, val source: String)

/** Un trozo del guion, con el idioma en que se lee y la historia a la que pertenece (-1 = intro o cierre). */
data class PodcastLine(val id: String, val text: String, val lang: String, val storyIndex: Int)

/** Frases de la app (en el idioma del móvil) que enlazan las historias. */
data class PodcastPhrases(
    val intro: String,
    /** «Historia %1$d de %2$d, de %3$s.» */
    val storyHeader: String,
    /** «Historia %1$d de %2$d.» (sin medio conocido) */
    val storyHeaderNoSource: String,
    val outro: String
)

/**
 * Resumen hablado de Portada, tipo pódcast (1.18.0). Sin IA: el titular y el comienzo de cada
 * historia, cada uno en su idioma (un titular alemán se lee con la voz alemana), y entre medias las
 * frases de la app en el idioma del móvil. Lo lee la misma voz que el lector (la del sistema o la
 * natural, la que tengas elegida).
 */
object PortadaPodcast {
    const val AUDIO_ID = "portada-audio"
    const val MAX_STORIES = PodcastPicker.MAX_NEWS
    private const val MAX_TEXT = 420

    fun build(
        stories: List<PodcastStory>,
        appLang: String,
        phrases: PodcastPhrases,
        detectLang: (String) -> String
    ): List<PodcastLine> {
        val picked = stories.filter { it.title.isNotBlank() }.take(MAX_STORIES)
        if (picked.isEmpty()) return emptyList()
        val lines = mutableListOf(PodcastLine("intro", phrases.intro, appLang, -1))
        picked.forEachIndexed { i, story ->
            val n = i + 1
            val header = if (story.source.isNotBlank()) {
                phrases.storyHeader.format(n, picked.size, story.source)
            } else {
                phrases.storyHeaderNoSource.format(n, picked.size)
            }
            val text = lead(story.text, story.title)
            // El idioma, con titular y texto juntos: un titular solo es corto para saberlo.
            val lang = detectLang("${story.title} $text").takeIf { it.isNotBlank() && it != "unknown" } ?: appLang
            lines += PodcastLine("s$i-h", header, appLang, i)
            lines += PodcastLine("s$i-t", clean(story.title).trimEnd('.') + ".", lang, i)
            if (text.isNotBlank()) lines += PodcastLine("s$i-x", text, lang, i)
        }
        lines += PodcastLine("outro", phrases.outro, appLang, -1)
        return lines
    }

    /** Índice de la primera línea de la historia siguiente a la de [current]; null si es la última. */
    fun nextStoryStart(lines: List<PodcastLine>, current: Int): Int? {
        val story = lines.getOrNull(current)?.storyIndex ?: return null
        val idx = lines.indexOfFirst { it.storyIndex > story }
        return idx.takeIf { it >= 0 }
    }

    /** Primera línea de la historia que suena o, si ya va por ella, de la anterior. */
    fun previousStoryStart(lines: List<PodcastLine>, current: Int): Int {
        val story = lines.getOrNull(current)?.storyIndex ?: return 0
        val start = if (story >= 0) lines.indexOfFirst { it.storyIndex == story } else lines.indexOfFirst { it.storyIndex >= 0 }
        if (current > start + 1) return start.coerceAtLeast(0)
        return lines.indexOfFirst { it.storyIndex == story - 1 }.takeIf { story > 0 && it >= 0 } ?: 0
    }

    /**
     * Las dos primeras frases del texto, sin Markdown y sin repetir el titular, hasta [MAX_TEXT]
     * caracteres (cortado en una frase entera si se puede).
     */
    internal fun lead(text: String, title: String): String {
        val plain = clean(text)
        if (plain.isBlank()) return ""
        val withoutTitle = if (plain.startsWith(clean(title), ignoreCase = true)) plain.substring(clean(title).length).trimStart(' ', '.', ':', '-') else plain
        val sentences = Regex("""(?<=[.!?…])\s+(?=[\p{Lu}«"¿¡])""").split(withoutTitle).map { it.trim() }.filter { it.isNotEmpty() }
        val out = StringBuilder()
        for (s in sentences.take(2)) {
            if (out.isNotEmpty() && out.length + s.length + 1 > MAX_TEXT) break
            if (out.isNotEmpty()) out.append(' ')
            out.append(s)
        }
        if (out.length > MAX_TEXT) {
            val cut = out.substring(0, MAX_TEXT)
            return cut.substring(0, cut.lastIndexOf(' ').takeIf { it > MAX_TEXT / 2 } ?: MAX_TEXT).trimEnd(',', ';', ' ') + "…"
        }
        return out.toString()
    }

    private val markdown = listOf(
        Regex("""!\[[^]]*]\([^)]*\)""") to "",
        Regex("""\[([^]]*)]\([^)]*\)""") to "$1",
        Regex("""(?m)^\s{0,3}(#{1,6}|>|[-*+]|\d{1,3}[.)])\s+""") to "",
        Regex("""[*_`]{1,3}""") to "",
        Regex("""https?://\S*[^\s.,;:!?)»"]""") to "",
        Regex("""\s+""") to " ",
        Regex(""" ([.,;:!?])""") to "$1"
    )

    internal fun clean(text: String): String = markdown.fold(text) { acc, (re, rep) -> re.replace(acc, rep) }.trim()
}
