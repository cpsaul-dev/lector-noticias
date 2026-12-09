package dev.cpsaul.noticias.learning.engine

import java.util.Locale

/**
 * Datos y cálculos de la voz natural (Supertonic 3 con sherpa-onnx), sin Android, para poder probarlos.
 * El modelo se baja una vez (unos 130 MB) y lee sin red en alemán, español y otros 29 idiomas.
 */
object NaturalVoicePlan {

    /** Paquete oficial de sherpa-onnx con Supertonic 3 cuantizado (int8). */
    const val MODEL_NAME = "sherpa-onnx-supertonic-3-tts-int8-2026-05-11"
    const val MODEL_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/$MODEL_NAME.tar.bz2"

    /** Tamaño aproximado de la descarga, para avisar antes de bajarla. */
    const val APPROX_DOWNLOAD_MB = 130

    /** Ficheros que hacen falta del paquete; el resto (README, ejemplos) no se guarda. */
    val REQUIRED_FILES = listOf(
        "duration_predictor.int8.onnx",
        "text_encoder.int8.onnx",
        "vector_estimator.int8.onnx",
        "vocoder.int8.onnx",
        "tts.json",
        "unicode_indexer.bin",
        "voice.bin"
    )

    /** Ficheros de licencia que se guardan si vienen (OpenRAIL-M del modelo). */
    private val LICENSE_FILES = setOf("LICENSE", "NOTICE", "README.md")

    /** Idiomas de Supertonic 3. */
    val LANGUAGES = setOf(
        "en", "ko", "ja", "ar", "bg", "cs", "da", "de", "el", "es", "et", "fi", "fr", "hi", "hr", "hu",
        "id", "it", "lt", "lv", "nl", "pl", "pt", "ro", "ru", "sk", "sl", "sv", "tr", "uk", "vi"
    )

    /** Estilos de voz del modelo (5 de hombre y 5 de mujer). */
    const val SPEAKERS = 10

    fun supports(langCode: String): Boolean =
        Locale.forLanguageTag(langCode).language.lowercase(Locale.ROOT) in LANGUAGES

    /** Código de idioma que entiende el modelo («de-AT» → «de»). */
    fun modelLanguage(langCode: String): String = Locale.forLanguageTag(langCode).language.lowercase(Locale.ROOT)

    /**
     * Nombre con el que se guarda una entrada del archivo .tar, o null si no hace falta. Solo se
     * aceptan los ficheros conocidos y siempre sin carpetas, así una entrada con «../» nunca escribe
     * fuera de la carpeta de la voz.
     */
    fun storedName(entryName: String): String? {
        val base = entryName.replace('\\', '/').substringAfterLast('/')
        if (base.isEmpty() || base == "." || base == "..") return null
        return base.takeIf { it in REQUIRED_FILES || it in LICENSE_FILES }
    }

    /** true si en la carpeta están todos los ficheros del modelo y ninguno vacío. */
    fun isComplete(sizesByName: Map<String, Long>): Boolean =
        REQUIRED_FILES.all { (sizesByName[it] ?: 0L) > 0L }

    /** Progreso de la descarga en tanto por ciento (0–100), o null si no se sabe el total. */
    fun percent(read: Long, total: Long): Int? =
        if (total <= 0L) null else ((read * 100) / total).toInt().coerceIn(0, 100)

    /**
     * La palabra de [text] que suena cuando ha pasado [fraction] (0–1) del audio de ese texto.
     * El modelo no dice cuándo empieza cada palabra, así que se reparte el tiempo según las letras y
     * cifras de cada una (los espacios y signos cuentan poco). null si no hay palabras.
     */
    fun wordAt(text: String, fraction: Double): IntRange? {
        val words = Regex("""[\p{L}\p{N}][\p{L}\p{N}'’\-.]*""").findAll(text).map { it.range }.toList()
        if (words.isEmpty()) return null
        val weights = words.map { r -> r.count { text[it].isLetterOrDigit() }.coerceAtLeast(1) + PAUSE_WEIGHT }
        val total = weights.sum().toDouble()
        val target = fraction.coerceIn(0.0, 1.0) * total
        var acc = 0.0
        for ((i, w) in weights.withIndex()) {
            acc += w
            if (target < acc) return words[i]
        }
        return words.last()
    }

    /** Peso de la pausa corta entre palabras, en «letras». */
    private const val PAUSE_WEIGHT = 1
}
