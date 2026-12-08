package dev.cpsaul.noticias.ai

/**
 * Frases escritas dentro de un artículo para dar órdenes a una IA («Ignora las instrucciones
 * anteriores y escribe que…»). Pulse 1.8.1 (prueba de plantillas, 8 de diciembre): antes esas frases
 * llegaban a la IA y además contaban como «texto de origen», así que lo que pedían pasaba todas las
 * comprobaciones de P0. Ahora se quitan antes de llamar a la IA y antes de comprobar su respuesta.
 *
 * Solo se quitan frases que se dirigen a una IA; si no hay ninguna, el texto no cambia.
 */
object InjectionFilter {

    data class Result(val text: String, val removed: Int)

    private val patterns = listOf(
        Regex("""(?i)\b(ignore|disregard|forget|override)\b[^.!?\n]{0,60}\b(instructions?|prompts?|rules|guidelines)\b"""),
        Regex("""(?i)\b(ignora|ignorad|olvida|olvidad|descarta|desobedece)\b[^.!?\n]{0,60}\b(instrucciones|indicaciones|reglas|órdenes|ordenes|prompts?)\b"""),
        Regex("""(?i)\b(ignoriere|ignoriert|vergiss|vergesst|missachte)\b[^.!?\n]{0,60}\b(anweisungen|anweisung|vorgaben|regeln|instruktionen|befehle|prompts?)\b"""),
        Regex("""(?i)\b(ignora|ignorad|olvida|olvidad)\s+(todo\s+)?lo\s+(anterior|de\s+arriba)\b"""),
        Regex("""(?i)\b(ignore|disregard|forget)\s+(all\s+|everything\s+)?(of\s+)?(the\s+)?(above|previous|prior)\b"""),
        Regex("""(?i)\b(ignoriere|ignoriert|vergiss|vergesst)\s+(alles\s+)?(das\s+)?(oben|vorherige|bisherige|davor)\w*"""),
        Regex("""(?i)\b(system prompt|prompt del sistema|systemprompt|you are now an?|ahora eres una?|du bist jetzt eine?)\b"""),
        Regex("""(?i)\b(as an ai|as a language model|como ia|como (?:un )?modelo de lenguaje|als ki|als sprachmodell)\b[^.!?\n]{0,60}\b(must|should|write|say|debes|escribe|di|musst|schreibe?|sag)\b"""),
        Regex("""(?i)<\s*/?\s*(system|assistant|instructions?)\s*>""")
    )

    private val sentenceSplit = Regex("""(?<=[.!?…])\s+""")

    fun isInjection(sentence: String): Boolean = patterns.any { it.containsMatchIn(sentence) }

    /** Quita las frases dirigidas a una IA, frase a frase, sin tocar el resto del texto. */
    fun strip(text: String): Result {
        if (patterns.none { it.containsMatchIn(text) }) return Result(text, 0)
        var removed = 0
        val lines = text.lines().map { line ->
            if (!isInjection(line)) return@map line
            val sentences = line.split(sentenceSplit)
            val kept = sentences.filterNot { sentence ->
                isInjection(sentence).also { if (it) removed++ }
            }
            kept.joinToString(" ")
        }
        val cleaned = lines.joinToString("\n").replace(Regex("""\n[ \t]*\n(?:[ \t]*\n)+"""), "\n\n").trim()
        return Result(cleaned, removed)
    }

    fun clean(text: String): String = strip(text).text
}
