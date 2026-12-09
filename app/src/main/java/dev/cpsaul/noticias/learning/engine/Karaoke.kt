package dev.cpsaul.noticias.learning.engine

import java.util.Locale

/** Modos de karaoke de la lectura en voz alta en el modo aprender (fase 1: sin micrófono ni IA). */
enum class KaraokeMode {
    /** Lectura normal, frase tras frase. */
    OFF,

    /** La frase que suena se repite sin parar; tocar otra frase la pone en bucle. */
    LOOP,

    /** Escucha y repite: tras cada frase, un silencio para leerla en voz alta, y sigue sola. */
    LISTEN_REPEAT,

    /** La voz suena a volumen cero: el resaltado avanza a su ritmo y tú lees en voz alta. */
    SILENT_NARRATOR,

    /** Huecos al escuchar: una palabra por frase se oculta y se elige entre tres sin parar el audio. */
    CLOZE
}

/** Tiempos y búsquedas del karaoke, sin Android, para poder probarlos. */
object KaraokeTiming {
    const val MIN_REPEAT_PAUSE_MS = 4_000L
    const val MAX_REPEAT_PAUSE_MS = 12_000L
    private const val MS_PER_WORD_AT_1X = 420L

    /** Repetir una frase de prensa cuesta más que oírla: el silencio es un 30 % más largo que la frase. */
    const val REPEAT_PAUSE_FACTOR = 1.3

    /** Respiro entre frases en la lectura normal, para procesar la que acaba de sonar. */
    const val SENTENCE_PAUSE_MS = SpeechText.SENTENCE_PAUSE_MS

    /**
     * Silencio de «Escucha y repite»: lo que tardó la voz en decir la frase (o una estimación por
     * palabras y velocidad) por [REPEAT_PAUSE_FACTOR], y nunca menos de 4 s ni más de 12 s.
     */
    fun repeatPauseMillis(spokenMillis: Long?, sentence: String, rate: Float): Long {
        val estimate = spokenMillis?.takeIf { it > 0 } ?: run {
            val words = sentence.trim().split(Regex("\\s+")).count { it.isNotBlank() }
            (words * MS_PER_WORD_AT_1X / rate.coerceAtLeast(0.1f)).toLong()
        }
        return (estimate * REPEAT_PAUSE_FACTOR).toLong().coerceIn(MIN_REPEAT_PAUSE_MS, MAX_REPEAT_PAUSE_MS)
    }

    /**
     * Posición en la lista de reproducción de la frase que se tocó. Compara sin espacios de más;
     * si no coincide exacta, la que contiene a la otra. null si no está.
     */
    fun indexOfSentence(playlist: List<String>, tapped: String): Int? {
        val target = normalize(tapped)
        if (target.isEmpty()) return null
        val normalized = playlist.map(::normalize)
        normalized.indexOfFirst { it == target }.takeIf { it >= 0 }?.let { return it }
        return normalized.indexOfFirst { it.isNotEmpty() && (it.contains(target) || target.contains(it)) }
            .takeIf { it >= 0 }
    }

    private fun normalize(s: String): String = s.trim().replace(Regex("\\s+"), " ")
}

/**
 * Huecos al escuchar: qué palabra se oculta en cada frase y entre qué opciones se elige.
 * Las opciones salen del propio artículo, nunca de la IA.
 */
object KaraokeCloze {
    private const val MIN_FALLBACK_LENGTH = 6
    const val OPTIONS = 3

    /**
     * La palabra que se oculta en [sentence] (posiciones dentro de ella): primero una de las que
     * estás aprendiendo ([markedForms], en minúscula); si no hay, la más larga de al menos 6 letras.
     * null si la frase no tiene ninguna adecuada.
     */
    fun target(sentence: String, markedForms: Set<String>, locale: Locale): IntRange? {
        val words = UnicodeTextTokenizer.tokenizeWords(sentence, locale).filter { span -> span.text.any { it.isLetter() } }
        if (words.size < 3) return null
        val marked = words.firstOrNull { it.text.lowercase(locale) in markedForms }
        val chosen = marked ?: words.drop(1)
            .filter { it.text.length >= MIN_FALLBACK_LENGTH }
            .maxByOrNull { it.text.length }
            ?: return null
        return chosen.start until chosen.end
    }

    /**
     * Palabras ocultas de un párrafo: una por frase, en posiciones del párrafo. Las frases cuya
     * [key] esté en [revealed] (ya respondidas o ya pasadas) quedan enteras.
     */
    fun hiddenSpans(
        paragraph: String,
        markedForms: Set<String>,
        locale: Locale,
        revealed: Set<String> = emptySet()
    ): List<IntRange> =
        UnicodeTextTokenizer.splitSentences(paragraph, locale)
            .filter { key(it.text) !in revealed }
            .mapNotNull { s -> target(s.text, markedForms, locale)?.let { r -> (s.start + r.first)..(s.start + r.last) } }

    /** Clave de una frase para recordar si ya se respondió: sin espacios de más. */
    fun key(sentence: String): String = sentence.trim().replace(Regex("\\s+"), " ")

    /**
     * Tres opciones para [answer]: ella y dos palabras distintas del artículo que suenan parecido o tienen largo parecido,
     * en un orden fijo para la misma frase (no cambian al recomponer la pantalla).
     */
    fun options(answer: String, articleText: String, locale: Locale): List<String> {
        val lowerAnswer = answer.lowercase(locale)
        val seen = mutableSetOf(lowerAnswer)
        val pool = UnicodeTextTokenizer.tokenizeWords(articleText, locale)
            .map { it.text }
            .filter { w -> w.all { it.isLetter() || it == '-' } && w.length >= 3 }
            .filter { seen.add(it.lowercase(locale)) }
        val sameCase = pool.filter { it.first().isUpperCase() == answer.first().isUpperCase() }
        // En alemán, primero las que suenan más parecido; después, largo parecido
        val german = locale.language == "de"
        val byCloseness = (sameCase.ifEmpty { pool })
            .sortedWith(
                compareBy<String> { if (german && PhoneticKey.soundsAlike(it, answer)) 0 else 1 }
                    .thenBy { kotlin.math.abs(it.length - answer.length) }
                    .thenBy { it.lowercase(locale) }
            )
        val distractors = byCloseness.take(OPTIONS - 1)
        val all = (distractors + answer)
        // Orden estable pero no siempre con la respuesta al final.
        val shift = Math.floorMod(answer.hashCode(), all.size)
        return all.indices.map { all[(it + shift) % all.size] }
    }
}
