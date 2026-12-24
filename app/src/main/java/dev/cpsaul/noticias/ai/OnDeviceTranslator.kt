package dev.cpsaul.noticias.ai

/**
 * Traducción dentro del móvil (1.38.0, propietario 2026-12-24): ML Kit Translation de Google. Solo entra
 * cuando DeepL no puede (sin conexión o con el cupo del mes agotado) y siempre con su nombre a la vista:
 * el botón dice «Traducir con Google» y la traducción lleva su atribución. No es un respaldo oculto.
 */
interface OnDeviceTranslator {
    /** Idiomas ya descargados (ISO 639-1), con el inglés, que viene con la librería. */
    suspend fun downloadedLanguages(): Set<String>

    /** Descarga [language]; con [allowMobileData] false espera a tener wifi. Lanza si falla. */
    suspend fun download(language: String, allowMobileData: Boolean)

    suspend fun delete(language: String)

    /** Traduce [texts] uno a uno, en el mismo orden. Lanza si falla. */
    suspend fun translate(texts: List<String>, source: String, target: String): List<String>
}

/** Idiomas que Pulse ofrece para traducir en el móvil. */
object OnDeviceLanguages {
    /** Viene incluido en ML Kit: es el idioma de paso entre los demás y no se descarga ni se borra. */
    const val BUILT_IN = "en"

    /** Descarga aproximada de cada idioma (metadatos de translate 17.0.3: de 36,1 a 36,2 MB). */
    const val DOWNLOAD_MB = 36

    /** Los idiomas que Pulse sabe reconocer en un artículo (`UnicodeTextTokenizer.detectLanguage`). */
    private val ARTICLE_LANGUAGES = listOf("de", "es", "fr", "en")

    /** Los que ofrece Ajustes: los de los artículos y el del móvil, que es al que se traduce. */
    fun offered(phoneLanguage: String): List<String> = (listOf(phoneLanguage) + ARTICLE_LANGUAGES).distinct()

    /** Los que faltan por descargar para traducir de [source] a [target]. */
    fun missing(source: String, target: String, downloaded: Set<String>): Set<String> =
        setOf(source, target) - downloaded - BUILT_IN
}

enum class LanguageModelState { NOT_DOWNLOADED, DOWNLOADING, READY, ERROR }

enum class OnDeviceError {
    /** No se reconoce el idioma del artículo: se dice, no se adivina. */
    UNKNOWN_LANGUAGE,
    MISSING_LANGUAGE,
    FAILED
}

sealed interface OnDeviceResult {
    data class Success(val texts: List<String>) : OnDeviceResult
    data class Failure(
        val error: OnDeviceError,
        val missing: Set<String> = emptySet(),
        val cause: Throwable? = null
    ) : OnDeviceResult
}

/** Quién traduce un artículo. */
enum class ArticleTranslator { DEEPL, GOOGLE_ON_DEVICE }

/** Lo que el lector ofrece con un botón junto a un aviso de la traducción. */
sealed interface TranslationOffer {
    /** DeepL no pudo (sin conexión o sin cupo): traducir en el móvil. */
    data object UseGoogle : TranslationOffer

    /** Faltan estos idiomas y hay red para descargarlos. */
    data class Download(val languages: Set<String>) : TranslationOffer
}

/** Reglas de cuándo entra la traducción del móvil. */
object TranslatorChoice {
    /** Parte del cupo por encima de la cual se da por agotado todavía (se renueva entero, a casi cero). */
    private const val RENEWED_FRACTION = 0.9

    fun default(isOffline: Boolean, quotaExhausted: Boolean): ArticleTranslator =
        if (isOffline || quotaExhausted) ArticleTranslator.GOOGLE_ON_DEVICE else ArticleTranslator.DEEPL

    /** Solo la falta de red y el cupo agotado ofrecen Google; los demás fallos de DeepL son errores. */
    fun offersGoogle(error: DeepLError): Boolean = error == DeepLError.QUOTA_EXCEEDED || error == DeepLError.NETWORK

    /**
     * ¿Se ha renovado el cupo? El plan gratis no dice cuándo se renueva. No vale con que quede algo: DeepL
     * también responde 456 cuando un artículo no cabe en lo poco que queda.
     */
    fun quotaRenewed(usage: DeepLUsage): Boolean = usage.fraction < RENEWED_FRACTION
}
