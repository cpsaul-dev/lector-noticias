package dev.cpsaul.noticias.domain.engine

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup

/** Receta leída de los datos estructurados (schema.org `Recipe`) de una página. */
data class Recipe(
    val name: String,
    val servings: String? = null,
    val totalMinutes: Int? = null,
    val ingredients: List<String> = emptyList(),
    /** Pasos en orden. Un paso que empieza por «## » es el título de una parte (p. ej. «Para la salsa»). */
    val steps: List<String> = emptyList(),
    val imageUrl: String? = null
) {
    val isUseful: Boolean get() = ingredients.isNotEmpty() && steps.isNotEmpty()
}

/** Textos de la ficha de receta, en el idioma de la app (strings.xml). */
data class RecipeLabels(
    val ingredients: String = "Ingredientes",
    val steps: String = "Preparación",
    /** Con un %s para las raciones, p. ej. «Para %s». */
    val servings: String = "Para %s",
    val minutes: String = "%d min",
    val hours: String = "%d h",
    val hoursMinutes: String = "%1\$d h %2\$d min",
    val fromArticle: String = "Del artículo"
)

/**
 * Saca la receta de los bloques JSON-LD de una página (lo que usan casi todas las webs de
 * recetas para Google) y la convierte en Markdown sencillo: datos, ingredientes y pasos.
 * Sin red y sin IA. Si la página no trae una receta completa, devuelve null.
 */
object RecipeExtractor {

    fun extract(html: String): Recipe? {
        if (!html.contains("ld+json", ignoreCase = true)) return null
        val doc = runCatching { Jsoup.parse(html) }.getOrNull() ?: return null
        return doc.select("script[type*=ld+json]")
            .asSequence()
            .mapNotNull { script -> parseJson(script.data().trim()) }
            .flatMap { recipeObjects(it) }
            .mapNotNull { toRecipe(it) }
            .firstOrNull { it.isUseful }
    }

    private val ingredientsHeading = Regex(
        """(?im)^(#{1,4}\s*|\*\*)?\s*(ingredientes|zutaten|ingredients)\b"""
    )

    /** Si un texto sin datos estructurados parece una receta (tiene su apartado de ingredientes). */
    fun looksLikeRecipe(markdown: String): Boolean = ingredientsHeading.containsMatchIn(markdown)

    fun toMarkdown(recipe: Recipe, labels: RecipeLabels = RecipeLabels()): String = buildString {
        val facts = listOfNotNull(
            recipe.servings?.let { labels.servings.format(it) },
            recipe.totalMinutes?.let { formatMinutes(it, labels) }
        )
        if (facts.isNotEmpty()) append("**").append(facts.joinToString(" · ")).append("**\n\n")
        append("## ").append(labels.ingredients).append("\n\n")
        recipe.ingredients.forEach { append("- ").append(it).append('\n') }
        append("\n## ").append(labels.steps).append("\n\n")
        // Los pasos van numerados de corrido; un título de parte corta la lista en dos bloques.
        var n = 0
        recipe.steps.forEach { step ->
            if (step.startsWith("## ")) {
                append("\n### ").append(step.removePrefix("## ")).append("\n\n")
            } else {
                n++
                append(n).append(". ").append(step).append('\n')
            }
        }
    }.trim()

    /**
     * Contenido final del artículo: la ficha de la receta arriba y, debajo, el texto del
     * artículo (que suele traer consejos e historia), separado por una línea.
     */
    fun withArticle(recipe: Recipe, articleMarkdown: String, labels: RecipeLabels = RecipeLabels()): String {
        val card = toMarkdown(recipe, labels)
        val rest = articleMarkdown.trim()
        return if (rest.length < 80) card else "$card\n\n---\n\n## ${labels.fromArticle}\n\n$rest"
    }

    fun formatMinutes(total: Int, labels: RecipeLabels = RecipeLabels()): String {
        val h = total / 60
        val m = total % 60
        return when {
            h == 0 -> labels.minutes.format(m)
            m == 0 -> labels.hours.format(h)
            else -> labels.hoursMinutes.format(h, m)
        }
    }

    /** Minutos de una duración ISO 8601 (`PT1H30M`, `P0DT45M`, `PT90M`). */
    fun parseIsoMinutes(raw: String?): Int? {
        val s = raw?.trim()?.uppercase() ?: return null
        val m = Regex("""^P(?:(\d+)D)?(?:T(?:(\d+(?:\.\d+)?)H)?(?:(\d+(?:\.\d+)?)M)?(?:(\d+(?:\.\d+)?)S)?)?$""")
            .find(s) ?: return null
        val (d, h, min, sec) = m.destructured
        val total = (d.toDoubleOrNull() ?: 0.0) * 1440 + (h.toDoubleOrNull() ?: 0.0) * 60 +
            (min.toDoubleOrNull() ?: 0.0) + (sec.toDoubleOrNull() ?: 0.0) / 60
        val rounded = Math.round(total).toInt()
        return rounded.takeIf { it > 0 }
    }

    private fun parseJson(text: String): Any? {
        if (text.isEmpty()) return null
        // Algunas webs dejan comentarios HTML o CDATA alrededor del JSON.
        val clean = text.removePrefix("<!--").removeSuffix("-->")
            .removePrefix("//<![CDATA[").removeSuffix("//]]>").trim()
        return runCatching {
            if (clean.startsWith("[")) JSONArray(clean) else JSONObject(clean)
        }.getOrNull()
    }

    /** Todos los objetos con `@type` Recipe, también dentro de `@graph`, listas y `mainEntity`. */
    private fun recipeObjects(node: Any?, depth: Int = 0): Sequence<JSONObject> = sequence {
        if (depth > 6) return@sequence
        when (node) {
            is JSONArray -> for (i in 0 until node.length()) yieldAll(recipeObjects(node.opt(i), depth + 1))
            is JSONObject -> {
                if (isType(node, "Recipe")) yield(node)
                listOf("@graph", "mainEntity", "itemListElement", "item").forEach { key ->
                    node.opt(key)?.let { yieldAll(recipeObjects(it, depth + 1)) }
                }
            }
        }
    }

    private fun isType(obj: JSONObject, type: String): Boolean = when (val t = obj.opt("@type")) {
        is String -> t.equals(type, ignoreCase = true)
        is JSONArray -> (0 until t.length()).any { t.optString(it).equals(type, ignoreCase = true) }
        else -> false
    }

    private fun toRecipe(obj: JSONObject): Recipe? {
        val name = clean(obj.optString("name")).ifBlank { return null }
        val ingredients = strings(obj.opt("recipeIngredient") ?: obj.opt("ingredients"))
            .map(::clean).filter { it.isNotBlank() }.distinct()
        val steps = steps(obj.opt("recipeInstructions"))
        val minutes = parseIsoMinutes(obj.optString("totalTime").ifBlank { null })
            ?: listOfNotNull(
                parseIsoMinutes(obj.optString("prepTime").ifBlank { null }),
                parseIsoMinutes(obj.optString("cookTime").ifBlank { null })
            ).takeIf { it.isNotEmpty() }?.sum()
        return Recipe(
            name = name,
            servings = servings(obj.opt("recipeYield")),
            totalMinutes = minutes,
            ingredients = ingredients,
            steps = steps,
            imageUrl = image(obj.opt("image"))
        )
    }

    private fun strings(node: Any?): List<String> = when (node) {
        is String -> listOf(node)
        is JSONArray -> (0 until node.length()).flatMap { strings(node.opt(it)) }
        is JSONObject -> listOf(node.optString("text").ifBlank { node.optString("name") })
        else -> emptyList()
    }

    private fun steps(node: Any?): List<String> {
        val out = mutableListOf<String>()
        fun walk(n: Any?) {
            when (n) {
                is String -> {
                    // Instrucciones en un solo texto: una por línea (o el texto entero).
                    val text = Jsoup.parse(n).wholeText()
                    text.split('\n').map(::clean).filter { it.isNotBlank() }.forEach { out += it }
                }
                is JSONArray -> for (i in 0 until n.length()) walk(n.opt(i))
                is JSONObject -> when {
                    isType(n, "HowToSection") -> {
                        clean(n.optString("name")).takeIf { it.isNotBlank() }?.let { out += "## $it" }
                        walk(n.opt("itemListElement"))
                    }
                    else -> clean(n.optString("text").ifBlank { n.optString("name") })
                        .takeIf { it.isNotBlank() }?.let { out += it }
                }
            }
        }
        walk(node)
        // Quita títulos de parte que se quedan sin pasos y pasos repetidos seguidos.
        return out.filterIndexed { i, s ->
            !(s.startsWith("## ") && (i == out.lastIndex || out[i + 1].startsWith("## "))) &&
                (i == 0 || out[i - 1] != s)
        }
    }

    private fun servings(node: Any?): String? {
        val values = strings(node).map(::clean).filter { it.isNotBlank() }
        // Muchas webs ponen ["4", "4 raciones"]: mejor la versión con texto.
        return values.firstOrNull { v -> v.any { it.isLetter() } } ?: values.firstOrNull()
    }

    private fun image(node: Any?): String? = when (node) {
        is String -> node.takeIf { it.startsWith("http") }
        is JSONArray -> (0 until node.length()).firstNotNullOfOrNull { image(node.opt(it)) }
        is JSONObject -> node.optString("url").takeIf { it.startsWith("http") }
        else -> null
    }

    private val spaces = Regex("""\s+""")

    /** Texto plano en una línea: sin etiquetas HTML ni entidades, y sin `#` ni `- ` al principio. */
    private fun clean(raw: String): String {
        val text = if (raw.contains('<') || raw.contains('&')) Jsoup.parse(raw).text() else raw
        return text.replace(spaces, " ").trim().trimStart('#', '-', '•', '*', ' ')
    }
}

/** Qué fuentes son de recetas: su ficha se busca y no entran en la Edición de noticias. */
object RecipeFeeds {
    const val CATEGORY = "Recetas"

    fun isRecipeFeed(category: String, url: String, recipeUrls: Set<String>): Boolean =
        category.trim().equals(CATEGORY, ignoreCase = true) || url in recipeUrls
}
