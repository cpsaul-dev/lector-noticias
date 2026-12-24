package dev.cpsaul.noticias.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Traducción con la API de DeepL (1.13.0). Es la única excepción a «una sola fuente de IA»: solo
 * traduce, y con la clave que el usuario pega en Ajustes (nunca en el código). Las claves del plan
 * gratis acaban en «:fx» y van a `api-free.deepl.com`; las demás, a `api.deepl.com`.
 * Sin respaldo: si DeepL falla, se dice que fue DeepL y por qué.
 */
class DeepLClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    /** Solo para tests: sustituye la dirección de DeepL (MockWebServer). */
    private val baseUrlOverride: HttpUrl? = null
) {

    /** Traduce [texts] (cada uno por separado, en el mismo orden) al idioma [targetLanguage] (ISO 639-1). */
    suspend fun translate(apiKey: String, texts: List<String>, targetLanguage: String): DeepLResult<List<String>> {
        val key = apiKey.trim()
        if (key.isEmpty()) return DeepLResult.Failure(DeepLError.NO_KEY)
        if (texts.isEmpty()) return DeepLResult.Success(emptyList())
        val body = JSONObject()
            .put("text", JSONArray(texts))
            .put("target_lang", targetCode(targetLanguage))
            // Cada texto es una línea del artículo: sin cortes por salto de línea y con su puntuación.
            .put("split_sentences", "nonewlines")
            .put("preserve_formatting", true)
            .toString()
        val request = Request.Builder()
            .url(baseUrl(key).newBuilder().addPathSegments("v2/translate").build())
            .header("Authorization", "DeepL-Auth-Key $key")
            .post(body.toRequestBody(JSON))
            .build()
        return call(request) { json ->
            val items = json.optJSONArray("translations") ?: return@call null
            if (items.length() != texts.size) return@call null
            List(items.length()) { i -> items.optJSONObject(i)?.optString("text").orEmpty() }
        }
    }

    /**
     * 1.25.0: traduce [texts] en el menor número de peticiones posible ([DeepLBatch]: hasta 50 textos y
     * unos 60.000 caracteres por petición). Antes había una petición por cada bloque de 1.500 caracteres.
     */
    suspend fun translateAll(apiKey: String, texts: List<String>, targetLanguage: String): DeepLResult<List<String>> {
        if (texts.isEmpty()) return DeepLResult.Success(emptyList())
        val out = ArrayList<String>(texts.size)
        for (range in DeepLBatch.groups(texts)) {
            when (val res = translate(apiKey, texts.subList(range.first, range.last + 1), targetLanguage)) {
                is DeepLResult.Failure -> return res
                is DeepLResult.Success -> out += res.data
            }
        }
        return DeepLResult.Success(out)
    }

    /** Caracteres usados y límite del periodo (el mes) de la cuenta de DeepL. */
    suspend fun usage(apiKey: String): DeepLResult<DeepLUsage> {
        val key = apiKey.trim()
        if (key.isEmpty()) return DeepLResult.Failure(DeepLError.NO_KEY)
        val request = Request.Builder()
            .url(baseUrl(key).newBuilder().addPathSegments("v2/usage").build())
            .header("Authorization", "DeepL-Auth-Key $key")
            .get()
            .build()
        return call(request) { json ->
            if (!json.has("character_count")) return@call null
            DeepLUsage(
                characterCount = json.optLong("character_count"),
                characterLimit = json.optLong("character_limit")
            )
        }
    }

    private suspend fun <T> call(request: Request, parse: (JSONObject) -> T?): DeepLResult<T> =
        withContext(Dispatchers.IO) {
            try {
                httpClient.newCall(request).execute().use { response ->
                    val text = response.body.string()
                    if (!response.isSuccessful) return@use DeepLResult.Failure(errorFor(response.code), response.code)
                    val parsed = runCatching { parse(JSONObject(text)) }.getOrNull()
                    if (parsed == null) DeepLResult.Failure(DeepLError.BAD_RESPONSE, response.code) else DeepLResult.Success(parsed)
                }
            } catch (_: IOException) {
                DeepLResult.Failure(DeepLError.NETWORK)
            }
        }

    private fun baseUrl(key: String): HttpUrl = baseUrlOverride ?: (if (isFreeKey(key)) FREE_URL else PRO_URL).toHttpUrl()

    companion object {
        /** Los tests de la app entera ponen aquí un DeepL falso. */
        var factory: () -> DeepLClient = { DeepLClient() }

        const val FREE_URL = "https://api-free.deepl.com/"
        const val PRO_URL = "https://api.deepl.com/"

        /** Límite mensual del plan gratis, por si la API no lo diera. */
        const val FREE_MONTHLY_LIMIT = 500_000L

        /** A partir de esta parte del límite se avisa (80 %). */
        const val WARN_FRACTION = 0.8

        /** Página de la cuenta de DeepL donde se copia la clave. */
        const val KEYS_PAGE = "https://www.deepl.com/your-account/keys"

        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun isFreeKey(key: String): Boolean = key.trim().endsWith(":fx")

        /**
         * Código de idioma de destino de DeepL a partir del ISO 639-1 del móvil. DeepL pide variante
         * para inglés, portugués y chino; para lo demás basta el código en mayúsculas.
         */
        fun targetCode(language: String): String = when (val lang = language.lowercase().take(2)) {
            "en" -> "EN-GB"
            "pt" -> "PT-PT"
            "zh" -> "ZH-HANS"
            "nb", "no" -> "NB"
            else -> lang.uppercase()
        }

        fun errorFor(httpCode: Int): DeepLError = when (httpCode) {
            401, 403 -> DeepLError.BAD_KEY
            456 -> DeepLError.QUOTA_EXCEEDED
            429, 529 -> DeepLError.TOO_MANY_REQUESTS
            400, 413, 414 -> DeepLError.BAD_REQUEST
            else -> if (httpCode >= 500) DeepLError.SERVER else DeepLError.BAD_RESPONSE
        }

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .build()
    }
}

data class DeepLUsage(val characterCount: Long, val characterLimit: Long) {
    /** Límite efectivo: el de la API o, si no lo da, el del plan gratis. */
    val limit: Long get() = if (characterLimit > 0) characterLimit else DeepLClient.FREE_MONTHLY_LIMIT
    val fraction: Double get() = characterCount.toDouble() / limit
    val nearLimit: Boolean get() = fraction >= DeepLClient.WARN_FRACTION
}

enum class DeepLError {
    NO_KEY,
    NO_CONSENT,
    BAD_KEY,
    QUOTA_EXCEEDED,
    TOO_MANY_REQUESTS,
    BAD_REQUEST,
    SERVER,
    NETWORK,
    BAD_RESPONSE
}

sealed interface DeepLResult<out T> {
    data class Success<T>(val data: T) : DeepLResult<T>
    data class Failure(val error: DeepLError, val httpCode: Int = 0) : DeepLResult<Nothing>
}

/**
 * Reparto de textos en peticiones a DeepL. La API admite hasta 50 textos y 128 KiB de cuerpo por
 * petición; se deja margen en caracteres porque el JSON y los acentos ocupan más bytes.
 */
object DeepLBatch {
    const val MAX_TEXTS = 50
    const val MAX_CHARS = 60_000

    /** Rangos consecutivos de índices de [texts]; cada uno va en una petición. Nunca deja un rango vacío. */
    fun groups(texts: List<String>, maxTexts: Int = MAX_TEXTS, maxChars: Int = MAX_CHARS): List<IntRange> {
        val groups = mutableListOf<IntRange>()
        var start = 0
        var chars = 0
        for ((i, text) in texts.withIndex()) {
            val count = i - start
            if (count > 0 && (count >= maxTexts || chars + text.length > maxChars)) {
                groups += start until i
                start = i
                chars = 0
            }
            chars += text.length
        }
        if (start < texts.size) groups += start until texts.size
        return groups
    }
}

/**
 * Prepara un bloque Markdown para DeepL: cada línea con texto se manda sola, sin su marca de Markdown
 * delante (`#`, `-`, `1.`, `>`), y luego se recompone con las mismas marcas y los mismos saltos de línea.
 * Así se conservan los párrafos y las listas aunque DeepL no sepa Markdown.
 */
object DeepLMarkdown {
    private val PREFIX = Regex("""^(\s*(?:#{1,6}\s+|[-*+]\s+|\d{1,3}[.)]\s+|>\s?)*)(.*)$""")

    data class Line(val prefix: String, val text: String)

    fun lines(block: String): List<Line> = block.split("\n").map { raw ->
        val match = PREFIX.matchEntire(raw)
        if (match == null) Line("", raw) else Line(match.groupValues[1], match.groupValues[2])
    }

    /** Los textos que hay que mandar a DeepL (las líneas sin texto no se mandan). */
    fun textsToTranslate(lines: List<Line>): List<String> = lines.map { it.text }.filter { it.isNotBlank() }

    /**
     * 1.25.0: traduce varios bloques Markdown con una sola llamada a [translateTexts] (todas sus líneas
     * juntas) y devuelve cada bloque recompuesto, en el mismo orden.
     */
    suspend fun translateBlocks(
        blocks: List<String>,
        translateTexts: suspend (List<String>) -> DeepLResult<List<String>>
    ): DeepLResult<List<String>> {
        val lines = blocks.map { lines(it) }
        val texts = lines.map { textsToTranslate(it) }
        val all = texts.flatten()
        if (all.isEmpty()) return DeepLResult.Success(blocks)
        val translated = when (val res = translateTexts(all)) {
            is DeepLResult.Failure -> return res
            is DeepLResult.Success -> res.data
        }
        if (translated.size != all.size) return DeepLResult.Failure(DeepLError.BAD_RESPONSE)
        var next = 0
        return DeepLResult.Success(
            lines.mapIndexed { i, blockLines ->
                val count = texts[i].size
                rebuild(blockLines, translated.subList(next, next + count)).also { next += count }
            }
        )
    }

    /** Recompone el bloque con las traducciones en el orden de [textsToTranslate]. */
    fun rebuild(lines: List<Line>, translations: List<String>): String {
        var next = 0
        return lines.joinToString("\n") { line ->
            if (line.text.isBlank()) {
                line.prefix + line.text
            } else {
                line.prefix + (translations.getOrNull(next++)?.trim()?.ifBlank { null } ?: line.text)
            }
        }
    }
}

/**
 * Traduce el cuerpo de un artículo con DeepL y devuelve el texto entero ya traducido.
 *
 * 1.13.1: la salida de DeepL se enseña tal cual. Antes pasaba por `GroundingChecker.translationProblems`,
 * la comprobación pensada para la IA generativa, que tomaba los exónimos de DeepL («Mecklemburgo-Pomerania
 * Occidental» por «Mecklenburg-Vorpommern») como nombres inventados y dejaba esos párrafos en alemán:
 * el artículo salía traducido a medias. DeepL no inventa texto, así que esa comprobación no aplica.
 */
object DeepLArticleTranslator {
    /**
     * 1.25.0: todos los bloques traducibles van juntos en una sola llamada a [translateMany] (que reparte
     * en peticiones de hasta 50 textos), en vez de una petición por bloque.
     */
    suspend fun translate(
        blocks: List<ArticleTranslationBlocks.Block>,
        translateMany: suspend (List<String>) -> DeepLResult<List<String>>
    ): DeepLResult<String> {
        val indices = blocks.indices.filter { blocks[it].translatable }
        if (indices.isEmpty()) return DeepLResult.Success(ArticleTranslationBlocks.join(blocks, emptyMap()))
        return when (val res = translateMany(indices.map { blocks[it].text })) {
            is DeepLResult.Failure -> res
            is DeepLResult.Success -> DeepLResult.Success(join(blocks, indices, res.data))
        }
    }

    /** El artículo entero con cada bloque traducido en su sitio (el original si DeepL lo dejó vacío). */
    fun join(blocks: List<ArticleTranslationBlocks.Block>, indices: List<Int>, translations: List<String>): String {
        val translated = indices.zip(translations).associate { (index, text) ->
            index to text.trim().ifBlank { blocks[index].text }
        }
        return ArticleTranslationBlocks.join(blocks, translated)
    }
}
