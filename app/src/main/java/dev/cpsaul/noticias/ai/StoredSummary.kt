package dev.cpsaul.noticias.ai

import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.learning.engine.UnicodeTextTokenizer

/**
 * El resumen guardado en Room y el idioma en que se escribió. El idioma va en `summary_origin`
 * («CHATGPT_OAUTH|es»), sin migración. Si el idioma del móvil cambia, el resumen guardado deja de
 * valer y se vuelve a pedir (propietario, 2026-12-05).
 */
object StoredSummary {
    private const val SEPARATOR = '|'

    fun encodeOrigin(target: ExecutionTarget, languageCode: String): String =
        "${target.name}$SEPARATOR${languageCode.lowercase().take(2)}"

    fun originTarget(raw: String?): ExecutionTarget? =
        raw?.substringBefore(SEPARATOR)?.let { name -> runCatching { ExecutionTarget.valueOf(name) }.getOrNull() }

    /** Idioma guardado con el resumen; null en los resúmenes de versiones anteriores. */
    fun language(raw: String?): String? =
        raw?.takeIf { SEPARATOR in it }?.substringAfter(SEPARATOR)?.takeIf { it.isNotBlank() }

    /**
     * true si hay resumen guardado y está en [languageCode]. Los antiguos, sin idioma guardado,
     * se juzgan por el texto: si se detecta otro idioma, no valen.
     */
    fun isCurrent(article: ArticleEntity, languageCode: String): Boolean {
        val summary = article.summary?.takeIf { it.isNotBlank() } ?: return false
        val wanted = languageCode.lowercase().take(2)
        language(article.summaryOrigin)?.let { return it == wanted }
        val detected = UnicodeTextTokenizer.detectLanguage(summary)
        return detected == "unknown" || detected == wanted
    }

    /** true si hay un resumen guardado, pero en otro idioma: hay que pedirlo de nuevo. */
    fun isStale(article: ArticleEntity, languageCode: String): Boolean =
        !article.summary.isNullOrBlank() && !isCurrent(article, languageCode)
}
