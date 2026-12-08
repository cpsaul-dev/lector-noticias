package dev.cpsaul.noticias.ai

import java.text.Normalizer
import java.util.Locale

/**
 * P0 de la verificación (Saúl, 8 de diciembre): la IA no inventa contenido de las noticias.
 * Sin IA, comprueba que lo que escribe la IA sale del texto de origen:
 * - cada cifra, porcentaje o fecha de la salida está en el origen (con los formatos normalizados:
 *   1.250 = 1,250 = 1 250; 3,5 = 3.5; «dos» = 2);
 * - cada nombre propio de la salida está en el origen (solo si salida y origen están en el mismo
 *   idioma y no es alemán, donde todos los sustantivos van en mayúscula: «Viena» no está en «Wien»);
 * - ninguna etiqueta política aparece en la salida si no estaba en el origen.
 *
 * Lo que no se puede comprobar con reglas (la redacción) se acepta, pero nunca con datos nuevos.
 */
object GroundingChecker {

    /** Lo que la salida trae y el origen no. Vacío = la salida está respaldada por el origen. */
    data class Report(
        val unsupportedNumbers: Set<String> = emptySet(),
        val unsupportedNames: Set<String> = emptySet(),
        val unsupportedLabels: Set<String> = emptySet()
    ) {
        val isGrounded: Boolean
            get() = unsupportedNumbers.isEmpty() && unsupportedNames.isEmpty() && unsupportedLabels.isEmpty()
    }

    /** Resultado de limpiar un texto por líneas: lo que queda y cuántas líneas se quitaron. */
    data class Cleaned(val text: String, val removedLines: Int, val keptLines: Int) {
        val anyRemoved: Boolean get() = removedLines > 0
    }

    private val numberRegex = Regex("""\d(?:[\d.,   ]*\d)?""")
    private val wordRegex = Regex("""[\p{L}][\p{L}\p{M}'’\-]*""")

    /** Números escritos con letra que una salida puede pasar a cifra («dos personas» → «2 personas»). */
    private val numberWords: Map<String, String> = buildMap {
        listOf(
            listOf("cero", "zero", "null"),
            listOf("uno", "una", "un", "one", "eins", "ein", "eine"),
            listOf("dos", "two", "zwei"),
            listOf("tres", "three", "drei"),
            listOf("cuatro", "four", "vier"),
            listOf("cinco", "five", "funf"),
            listOf("seis", "six", "sechs"),
            listOf("siete", "seven", "sieben"),
            listOf("ocho", "eight", "acht"),
            listOf("nueve", "nine", "neun"),
            listOf("diez", "ten", "zehn"),
            listOf("once", "eleven", "elf"),
            listOf("doce", "twelve", "zwolf")
        ).forEachIndexed { value, words -> words.forEach { put(it, value.toString()) } }
        put("cien", "100"); put("hundred", "100"); put("hundert", "100")
        put("mil", "1000"); put("thousand", "1000"); put("tausend", "1000")
        put("medio", "0.5"); put("mitad", "0.5"); put("half", "0.5"); put("halb", "0.5"); put("halbe", "0.5")
    }

    /**
     * Palabras con las que la IA podría etiquetar políticamente a un medio o a una persona.
     * Solo cuentan si el origen no las usa (P0.a: la orientación nunca la pone la IA).
     */
    private val politicalLabels = listOf(
        "izquierda", "derecha", "ultraderecha", "ultraizquierda", "extrema derecha", "extrema izquierda",
        "progresista", "conservador", "conservadora", "reaccionario", "reaccionaria", "populista",
        "left-wing", "right-wing", "far-right", "far-left", "left-leaning", "right-leaning", "centre-left", "center-left",
        "centre-right", "center-right", "progressive", "conservative", "partisan", "biased", "sesgado", "sesgada",
        "linksextrem", "rechtsextrem", "linksliberal", "rechtspopulistisch", "linksgerichtet", "rechtsgerichtet", "konservativ"
    )

    /** Palabras que empiezan en mayúscula sin ser nombres (artículos, rótulos…), en es, en, fr, it y pt. */
    private val capitalizedStopwords = setOf(
        "el", "la", "los", "las", "un", "una", "y", "o", "en", "de", "del", "al", "por", "para", "con", "sin", "según",
        "the", "a", "an", "and", "or", "in", "of", "on", "for", "with", "by", "to", "as", "at", "it", "its", "this", "that",
        "le", "les", "des", "il", "lo", "gli", "os", "as", "um", "uma", "cifras", "plazos", "figures", "deadlines"
    )

    /** Cifras normalizadas de un texto, incluidas las escritas con letra. */
    fun numbersIn(text: String): Set<String> {
        val digits = numberRegex.findAll(text).mapNotNull { canonicalNumber(it.value) }.toSet()
        val words = wordRegex.findAll(fold(text)).mapNotNull { numberWords[it.value] }.toSet()
        return digits + words
    }

    /**
     * Forma canónica de una cifra: sin separadores de miles y con punto decimal.
     * «1.250», «1,250» y «1 250» → «1250»; «3,5» y «3.5» → «3.5»; «2026» → «2026».
     */
    fun canonicalNumber(raw: String): String? {
        val compact = raw.replace(' ', ' ').replace(' ', ' ').trim()
        if (compact.isEmpty()) return null
        // «1 250» (espacio de miles) solo si cada grupo tras el primero tiene 3 cifras
        val spaced = compact.split(' ').filter { it.isNotEmpty() }
        val joined = if (spaced.size > 1 && spaced.drop(1).all { it.length == 3 && it.all(Char::isDigit) } && spaced[0].length <= 3) {
            spaced.joinToString("")
        } else {
            spaced.first()
        }
        val lastDot = joined.lastIndexOf('.')
        val lastComma = joined.lastIndexOf(',')
        val normalized = when {
            lastDot >= 0 && lastComma >= 0 -> {
                val decimalSep = if (lastDot > lastComma) '.' else ','
                val thousandsSep = if (decimalSep == '.') ',' else '.'
                joined.replace(thousandsSep.toString(), "").replace(decimalSep, '.')
            }
            lastDot >= 0 || lastComma >= 0 -> {
                val sep = if (lastDot >= 0) '.' else ','
                val groups = joined.split(sep)
                if (groups.size > 1 && groups.drop(1).all { it.length == 3 } && groups[0].length in 1..3) {
                    groups.joinToString("")
                } else if (groups.size == 2) {
                    "${groups[0]}.${groups[1]}"
                } else {
                    groups.joinToString("")
                }
            }
            else -> joined
        }
        val trimmed = normalized.trimEnd('.').let { value ->
            if (value.contains('.')) value.trimEnd('0').trimEnd('.') else value
        }
        val intPart = trimmed.substringBefore('.').trimStart('0').ifEmpty { "0" }
        val result = if (trimmed.contains('.')) "$intPart.${trimmed.substringAfter('.')}" else intPart
        return result.takeIf { it.any(Char::isDigit) }
    }

    /**
     * Nombres propios de un texto: palabras en mayúscula que no abren frase, línea o viñeta.
     * Se guardan en minúsculas y sin tildes.
     */
    fun namesIn(text: String): Set<String> {
        val result = mutableSetOf<String>()
        text.lines().forEach { rawLine ->
            val line = rawLine.trim().trimStart('-', '*', '•', '·', ' ').trim()
            var sentenceStart = true
            for (match in wordRegex.findAll(line)) {
                val word = match.value.trim('\'', '’', '-')
                val before = line.substring(0, match.range.first).trimEnd()
                if (before.isEmpty() || before.endsWith('.') || before.endsWith(':') || before.endsWith('!') ||
                    before.endsWith('?') || before.endsWith('«') || before.endsWith('"') || before.endsWith('“') || before.endsWith('(')
                ) {
                    sentenceStart = true
                }
                val isCapitalized = word.firstOrNull()?.isUpperCase() == true
                if (isCapitalized && !sentenceStart && word.length >= 3) {
                    val key = fold(word)
                    if (key !in capitalizedStopwords) result += key
                }
                sentenceStart = false
            }
        }
        return result
    }

    /**
     * Comprueba [output] contra [sources]. Con [checkNames] = false (idiomas distintos o salida
     * en alemán) solo se miran cifras y etiquetas.
     */
    fun check(output: String, sources: List<String>, checkNames: Boolean = true): Report {
        val sourceText = sources.joinToString("\n")
        val sourceNumbers = numbersIn(sourceText)
        val sourceFolded = fold(sourceText)
        // De la salida solo cuentan las cifras escritas con números («un acuerdo» no es un dato);
        // del origen cuentan también las escritas con letra.
        val outputDigits = numberRegex.findAll(output).mapNotNull { canonicalNumber(it.value) }.toSet()
        val unsupportedNumbers = outputDigits.filterNot { number ->
            number in sourceNumbers || isEnumeration(number, output)
        }.toSet()
        val unsupportedNames = if (checkNames) {
            namesIn(output).filterNot { name -> sourceFolded.contains(stem(name)) }.toSet()
        } else {
            emptySet()
        }
        val outputFolded = fold(output)
        val unsupportedLabels = politicalLabels.filter { label ->
            containsWord(outputFolded, fold(label)) && !containsWord(sourceFolded, fold(label))
        }.toSet()
        return Report(unsupportedNumbers, unsupportedNames, unsupportedLabels)
    }

    /**
     * Quita las líneas de [output] que traen cifras, nombres o etiquetas que no están en [sources].
     * Los rótulos (líneas que acaban en «:») se quitan si se quedan sin viñetas debajo.
     */
    fun cleanLines(output: String, sources: List<String>, checkNames: Boolean = true): Cleaned {
        val lines = output.lines()
        val keep = BooleanArray(lines.size) { true }
        var removed = 0
        var content = 0
        lines.forEachIndexed { index, line ->
            if (line.isBlank() || isHeading(line)) return@forEachIndexed
            content++
            if (!check(line, sources, checkNames).isGrounded) {
                keep[index] = false
                removed++
            }
        }
        // Un rótulo sin viñetas debajo sobra
        lines.forEachIndexed { index, line ->
            if (!isHeading(line)) return@forEachIndexed
            val next = (index + 1 until lines.size).firstOrNull { lines[it].isNotBlank() && keep[it] }
            if (next == null || isHeading(lines[next])) keep[index] = false
        }
        val text = lines.filterIndexed { index, _ -> keep[index] }.joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n").trim()
        return Cleaned(text = text, removedLines = removed, keptLines = content - removed)
    }

    /**
     * Una traducción no puede añadir ni quitar cifras: las del original y las de la traducción
     * tienen que ser las mismas.
     */
    fun sameNumbers(original: String, translation: String): Boolean {
        val a = numberRegex.findAll(original).mapNotNull { canonicalNumber(it.value) }.toSet()
        val b = numberRegex.findAll(translation).mapNotNull { canonicalNumber(it.value) }.toSet()
        // La traducción puede pasar «dos» a «2» o al revés: las cifras con letra del otro lado cuentan.
        val aAll = numbersIn(original)
        val bAll = numbersIn(translation)
        return a.all { it in bAll } && b.all { it in aAll }
    }

    /** true si la salida y el origen se pueden comparar por nombres propios. */
    fun namesComparable(outputLanguage: String, sourceLanguage: String): Boolean {
        val out = outputLanguage.lowercase(Locale.ROOT).take(2)
        val src = sourceLanguage.lowercase(Locale.ROOT).take(2)
        return out != "de" && (sourceLanguage == "unknown" || src == out)
    }

    /** Números de viñeta o de lista («1.», «2)») que la IA pone para ordenar: no son datos. */
    private fun isEnumeration(number: String, output: String): Boolean =
        number.length == 1 && Regex("""(?m)^\s*$number[.)]\s""").containsMatchIn(output)

    private fun isHeading(line: String): Boolean {
        val t = line.trim()
        return t.endsWith(":") && !t.startsWith("-") && !t.startsWith("•") && t.length <= 40
    }

    /** Raíz simple para aceptar flexiones («Österreichs» → «österreich», «Madrileños» no se toca). */
    private fun stem(name: String): String =
        if (name.length > 5 && (name.endsWith("s") || name.endsWith("n"))) name.dropLast(1) else name

    private fun containsWord(haystack: String, word: String): Boolean =
        Regex("""(?<![\p{L}])${Regex.escape(word)}(?![\p{L}])""").containsMatchIn(haystack)

    /** Minúsculas y sin tildes ni diéresis (ü → u), para comparar. */
    fun fold(text: String): String =
        Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "")
            .replace("ß", "ss")
}

/**
 * Texto de la IA ya comprobado contra su origen. [text] es null si no se puede enseñar
 * (se perdió más de un tercio de las líneas o no quedó ninguna); [removedLines] dice cuántas
 * líneas se quitaron por traer datos que no estaban en el origen.
 */
data class GroundedText(val text: String?, val removedLines: Int) {
    val rejected: Boolean get() = text == null

    companion object {
        fun fromLines(output: String, sources: List<String>, outputLanguage: String, sourceLanguage: String): GroundedText {
            val cleaned = GroundingChecker.cleanLines(
                output = output,
                sources = sources,
                checkNames = GroundingChecker.namesComparable(outputLanguage, sourceLanguage)
            )
            val total = cleaned.keptLines + cleaned.removedLines
            val tooMuchLost = cleaned.keptLines == 0 || cleaned.removedLines * 3 > total
            return GroundedText(
                text = cleaned.text.takeUnless { tooMuchLost || it.isBlank() },
                removedLines = cleaned.removedLines
            )
        }
    }
}
