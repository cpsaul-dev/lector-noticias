package dev.cpsaul.noticias.ai

import java.math.BigDecimal
import java.text.Normalizer
import java.util.Locale

/**
 * P0 de la verificación (Saúl, 8 de diciembre): la IA no inventa contenido de las noticias.
 * Sin IA, comprueba que lo que escribe la IA sale del texto de origen:
 * - cada cifra, porcentaje o fecha de la salida está en el origen (con los formatos normalizados:
 *   1.250 = 1,250 = 1 250; 3,5 = 3.5; «dos» = 2; y con su escala: «2,4 Milliarden» = «2.400 millones»
 *   = «2,4 mil millones»);
 * - cada nombre propio de la salida está en el origen. Si salida y origen están en el mismo idioma (y no
 *   es alemán) se mira cada palabra en mayúscula; si no, solo lo que no se traduce: siglas («ÖVP») y
 *   nombres de dos o más palabras («Christian Stocker») que no estén en el origen ni sean instituciones;
 * - ninguna etiqueta política ni valoración («omite», «sensacionalista», «bulo»…) aparece en la salida
 *   si no estaba en el origen, en ninguno de los idiomas de la app;
 * - toda cita entre comillas está palabra por palabra en el origen.
 *
 * Las frases del origen dirigidas a una IA ([InjectionFilter]) no cuentan como origen.
 * Lo que no se puede comprobar con reglas (la redacción) se acepta, pero nunca con datos nuevos.
 */
object GroundingChecker {

    /** Lo que la salida trae y el origen no. Vacío = la salida está respaldada por el origen. */
    data class Report(
        val unsupportedNumbers: Set<String> = emptySet(),
        val unsupportedNames: Set<String> = emptySet(),
        val unsupportedLabels: Set<String> = emptySet(),
        val unsupportedQuotes: Set<String> = emptySet()
    ) {
        val isGrounded: Boolean
            get() = unsupportedNumbers.isEmpty() && unsupportedNames.isEmpty() && unsupportedLabels.isEmpty() &&
                unsupportedQuotes.isEmpty()
    }

    /** Resultado de limpiar un texto por líneas: lo que queda y cuántas líneas se quitaron. */
    data class Cleaned(val text: String, val removedLines: Int, val keptLines: Int) {
        val anyRemoved: Boolean get() = removedLines > 0
    }

    /** Una cifra de un texto: su forma canónica y, si lleva escala («millones»), su valor entero. */
    private data class Mention(val raw: String, val scaled: String?, val alts: Set<String> = emptySet())

    private val numberRegex = Regex("""\d(?:[\d.,   ]*\d)?""")
    private val wordRegex = Regex("""[\p{L}][\p{L}\p{M}'’\-]*""")
    private val acronymRegex = Regex("""(?<![\p{L}\p{N}])[\p{Lu}][\p{Lu}\p{N}]{1,5}(?![\p{L}\p{N}])""")
    private val romanNumeral = Regex("""^[IVXLCDM]+$""")

    /** Palabras de escala detrás de una cifra y su valor. El orden importa («mil millones» antes que «mil»). */
    private val scaleWords: List<Pair<Regex, BigDecimal>> = listOf(
        """mil\s+millones""" to BigDecimal("1000000000"),
        """milliarden|milliarde|mrd\.?""" to BigDecimal("1000000000"),
        """billionen""" to BigDecimal("1000000000000"),
        """billones|bill[oó]n""" to BigDecimal("1000000000000"),
        """billions?|bn""" to BigDecimal("1000000000"),
        """millones|mill[oó]n|millionen|millions?|mio\.?|mill\.""" to BigDecimal("1000000"),
        """mil|tausend|thousand""" to BigDecimal("1000")
    ).map { (pattern, value) -> Regex("""^[   ]*(?:de\s+)?(?:$pattern)(?![\p{L}])""", RegexOption.IGNORE_CASE) to value }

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
        put("zehntausend", "10000"); put("hunderttausend", "100000")
        put("millon", "1000000"); put("million", "1000000"); put("milliarde", "1000000000")
        put("medio", "0.5"); put("mitad", "0.5"); put("half", "0.5"); put("halb", "0.5"); put("halbe", "0.5")
        // 1.13.2: decenas («los años noventa» = «1990er»), ordinales («la tercera» = «die 3.») y meses
        // («9 de diciembre» = «09.12.»): son la misma cifra escrita de otra forma.
        listOf(
            listOf("veinte", "twenty", "zwanzig"), listOf("treinta", "thirty", "dreissig"),
            listOf("cuarenta", "forty", "vierzig"), listOf("cincuenta", "fifty", "funfzig"),
            listOf("sesenta", "sixty", "sechzig"), listOf("setenta", "seventy", "siebzig"),
            listOf("ochenta", "eighty", "achtzig"), listOf("noventa", "ninety", "nineties", "neunzig")
        ).forEachIndexed { i, words -> words.forEach { put(it, ((i + 2) * 10).toString()) } }
        listOf(
            listOf("primero", "primera", "primer", "first", "erste", "ersten", "erster"),
            listOf("segundo", "segunda", "second", "zweite", "zweiten", "zweiter"),
            listOf("tercero", "tercera", "tercer", "third", "dritte", "dritten", "dritter"),
            listOf("cuarto", "cuarta", "fourth", "vierte", "vierten", "vierter"),
            listOf("quinto", "quinta", "fifth", "funfte", "funften"),
            listOf("sexto", "sexta", "sixth", "sechste", "sechsten"),
            listOf("septimo", "septima", "seventh", "siebte", "siebten"),
            listOf("octavo", "octava", "eighth", "achte", "achten"),
            listOf("noveno", "novena", "ninth", "neunte", "neunten"),
            listOf("decimo", "decima", "tenth", "zehnte", "zehnten")
        ).forEachIndexed { i, words -> words.forEach { put(it, (i + 1).toString()) } }
        listOf(
            listOf("enero", "january", "januar", "janner"), listOf("febrero", "february", "februar", "feber"),
            listOf("marzo", "march", "marz"), listOf("abril", "april"), listOf("mayo", "may", "mai"),
            listOf("junio", "june", "juni"), listOf("julio", "july", "juli"), listOf("agosto", "august"),
            listOf("septiembre", "setiembre", "september"), listOf("octubre", "october", "oktober"),
            listOf("noviembre", "november"), listOf("diciembre", "december", "dezember")
        ).forEachIndexed { i, words -> words.forEach { putIfAbsent(it, (i + 1).toString()) } }
    }

    /**
     * Etiquetas políticas, valoraciones de medios y veredictos que la IA no puede poner por su cuenta
     * (P0.a, P1, P6). Cada grupo junta la misma idea en es, en y de: cuenta como respaldada si el origen
     * trae cualquiera de sus formas. «*» = cualquier terminación. Todo en minúsculas y sin tildes.
     */
    private val labelGroups: List<List<String>> = listOf(
        // P0.a: orientación política
        listOf("izquierda", "izquierdista*", "left-wing", "left-leaning", "linksgerichtet*"),
        listOf("derecha", "derechista*", "right-wing", "right-leaning", "rechtsgerichtet*"),
        listOf("ultraderech*", "extrema derecha", "far-right", "rechtsextrem*", "rechtsradikal*"),
        listOf("ultraizquierd*", "extrema izquierda", "far-left", "linksextrem*", "linksradikal*"),
        listOf("ultra", "ultras"),
        listOf("centroizquierda", "centre-left", "center-left", "mitte-links"),
        listOf("centroderecha", "centre-right", "center-right", "mitte-rechts"),
        listOf("progresista*", "progressive*", "progressiv*"),
        listOf("conservador*", "conservative*", "konservativ*"),
        listOf("liberal*", "linksliberal*"),
        listOf("socialista*", "socialist*", "sozialistisch*"),
        listOf("socialdemocrat*", "social democrat*", "social-democrat*", "sozialdemokrat*"),
        listOf("comunista*", "communist*", "kommunist*"),
        listOf("nacionalista*", "nationalist*"),
        listOf("populis*", "rechtspopulis*", "linkspopulis*"),
        listOf("reaccionari*", "reactionar*", "reaktionar*"),
        listOf("burgerlich*"),
        listOf("oficialista*", "afin al gobierno", "afines al gobierno", "pro-government", "regierungsnah*"),
        listOf("sesgad*", "tendencios*", "partisan", "biased", "voreingenommen*"),
        // P6: no se atribuye intención ni se califica a un medio
        listOf("omite", "omiten", "omitio", "omitieron", "oculta", "ocultan", "silencia", "silencian", "omits", "omitted", "hides", "conceals", "verschweig*", "unterschlag*"),
        listOf("manipula", "manipulan", "manipulador*", "manipulates", "manipulative", "manipuliert"),
        listOf("busca alarmar", "alarmista*", "alarmist*", "panikmache"),
        listOf("sensacionalis*", "amarillis*", "sensationalis*", "reisserisch*", "sensationsheischend*", "boulevard*", "tabloid*"),
        listOf("diario de referencia", "medio de referencia", "periodico de referencia", "newspaper of record", "qualitatszeitung*", "qualitatsmedi*"),
        // P1: la IA no da veredictos
        listOf("bulo", "bulos", "hoax*", "falschmeldung*", "fake news"),
        listOf("es falso", "es mentira", "is false", "ist falsch"),
        listOf("verificad*", "verified", "verifiziert*"),
        listOf("confirm*", "bestatig*")
    )

    private val labelRegexes: List<List<Regex>> = labelGroups.map { group ->
        group.map { pattern ->
            val body = Regex.escape(pattern.removeSuffix("*")) + if (pattern.endsWith("*")) """\p{L}*""" else ""
            Regex("""(?<![\p{L}])$body(?![\p{L}])""")
        }
    }

    /** Palabras que empiezan en mayúscula sin ser nombres (artículos, rótulos…), en es, en, fr, it, pt y de. */
    private val capitalizedStopwords = setOf(
        "el", "la", "los", "las", "un", "una", "y", "o", "en", "de", "del", "al", "por", "para", "con", "sin", "segun",
        "the", "a", "an", "and", "or", "in", "of", "on", "for", "with", "by", "to", "as", "at", "it", "its", "this", "that",
        "le", "les", "des", "il", "lo", "gli", "os", "as", "um", "uma", "cifras", "plazos", "figures", "deadlines",
        "der", "die", "das", "den", "dem", "des", "ein", "eine", "einen", "einem", "einer", "im", "am", "vom", "zum", "zur",
        "und", "oder", "laut", "nach", "seit", "zahlen", "fristen"
    )

    /** Siglas internacionales que cambian de idioma (UE/EU, ONU/UNO…): no son nombres nuevos. */
    private val internationalAcronyms = setOf(
        "ue", "eu", "onu", "uno", "un", "otan", "nato", "eeuu", "usa", "us", "uk", "fmi", "imf", "iwf", "bce", "ezb", "ecb",
        "pib", "bip", "gdp", "iva", "mwst", "ocde", "oecd", "oms", "who", "ia", "ai", "ki", "ong", "ngo", "ngos", "tv",
        "km", "kg", "co2", "ok", "eur", "usd", "mrd", "mio", "pyme", "pymes", "dpa", "apa", "efe", "afp", "ap"
    )

    /**
     * Palabras de instituciones y lugares que se traducen («Consejo Nacional» = «Nationalrat»): en un nombre
     * de varias palabras entre idiomas no cuentan como nombre nuevo. Las alemanas valen como inicio de compuesto.
     */
    private val translatableNameWords = setOf(
        "gobierno", "consejo", "nacional", "federal", "ministerio", "ministro", "ministra", "ministros", "parlamento",
        "congreso", "senado", "tribunal", "supremo", "constitucional", "banco", "central", "europeo", "europea", "union",
        "comision", "partido", "popular", "verdes", "presidente", "presidenta", "canciller", "cancilleria", "finanzas",
        "hacienda", "interior", "exteriores", "defensa", "estado", "estados", "unidos", "reino", "unido", "republica",
        "camara", "asamblea", "comunidad", "ayuntamiento", "policia", "guardia", "civil", "ejercito", "fiscalia",
        "junta", "oficina", "instituto", "agencia", "servicio", "servicios", "plan", "ley", "iglesia", "catedral",
        "universidad", "hospital", "austria", "viena", "alemania", "espana", "europa", "baja", "alta", "estiria",
        "carintia", "salzburgo", "bruselas", "berlin", "economia", "trabajo", "sanidad", "vivienda", "educacion",
        "government", "council", "national", "ministry", "minister", "parliament", "court", "bank", "european",
        "commission", "party", "greens", "president", "chancellor", "finance", "state", "states", "united", "kingdom",
        "republic", "house", "assembly", "police", "office", "institute", "agency", "vienna", "lower", "upper",
        "regierung", "bundesregierung", "parlament", "nationalrat", "bundesrat", "landtag", "ministerium", "ministerin",
        "partei", "gericht", "kanzler", "kanzleramt", "prasident", "prasidentin", "staat", "republik", "kirche",
        "europaische", "europaischen", "kommission", "polizei", "grunen", "osterreich", "osterreichische",
        "osterreichischen", "wien", "wiener", "bundes", "landes", "stadt",
        // Gentilicios que se traducen («Consejo Nacional Suizo» = «Schweizer Nationalrat»)
        "suizo", "suiza", "aleman", "alemana", "austriaco", "austriaca", "frances", "francesa", "italiano", "italiana",
        "espanol", "espanola", "europeos", "europeas", "swiss", "german", "austrian", "french", "italian", "spanish",
        "schweizer", "deutsche", "deutschen", "franzosische", "italienische", "spanische"
    )

    /** Cifras normalizadas de un texto, incluidas las escritas con letra y las de escala («2,4 Milliarden»). */
    fun numbersIn(text: String): Set<String> {
        val mentions = mentionsIn(text)
        val digits = mentions.map { it.raw }.toSet() + mentions.mapNotNull { it.scaled } + mentions.flatMap { it.alts }
        val words = wordRegex.findAll(fold(text)).mapNotNull { numberWords[it.value] }.toSet()
        return digits + words
    }

    /**
     * Horas escritas de forma distinta en cada idioma (1.12.5): «9 Uhr» = «9:00» = «las 9 horas»,
     * «9.30 Uhr» = «9:30». Se pasan a «9h» o «9h30» antes de buscar cifras, para que «9:00» no cuente
     * como un «00» nuevo y «9.30 Uhr» no se lea como el decimal 9,3.
     */
    private val timeWithColon = Regex("""(?<![\d.,:])([01]?\d|2[0-3]):([0-5]\d)(?![\d:])""")
    private val timeWithDot = Regex("""(?<![\d.,:])([01]?\d|2[0-3])\.([0-5]\d)(?=\s*(?:Uhr|h|hrs?|horas?)(?![\p{L}]))""", RegexOption.IGNORE_CASE)
    private val hourWithUhr = Regex("""(?<![\d.,:])([01]?\d|2[0-3])(?=\s*Uhr(?![\p{L}]))""")

    fun normalizeTimes(text: String): String {
        fun hour(h: String, m: String) = h.toInt().toString() + "h" + (if (m == "00") "" else m)
        return text
            .replace(timeWithColon) { hour(it.groupValues[1], it.groupValues[2]) }
            .replace(timeWithDot) { hour(it.groupValues[1], it.groupValues[2]) }
            .replace(hourWithUhr) { hour(it.groupValues[1], "00") }
    }

    /**
     * Fechas con números (1.13.2): «09.12.2026» o «am 9.12.» = día, mes y año sueltos, para que casen con
     * «9 de diciembre de 2026». Sin año solo cuenta detrás de «am», «vom», «bis»…, para no partir un decimal.
     */
    private val dateWithYear = Regex("""(?<![\d.,])(0?[1-9]|[12]\d|3[01])\.(0?[1-9]|1[0-2])\.((?:19|20)?\d{2})(?![\d])""")
    private val dateNoYear = Regex("""(?i)(?<=\b(?:am|vom|bis|ab|zum|seit|den|dem|bis zum)\s)(0?[1-9]|[12]\d|3[01])\.(0?[1-9]|1[0-2])\.(?![\d])""")

    fun normalizeDates(text: String): String = text
        .replace(dateWithYear) { "${it.groupValues[1].toInt()}-${it.groupValues[2].toInt()}-${it.groupValues[3]}" }
        .replace(dateNoYear) { "${it.groupValues[1].toInt()}-${it.groupValues[2].toInt()}-" }

    private val afternoonAfter = Regex("""^\s*(?:h\s+)?(?:de la (?:tarde|noche)|p\.?\s?m\.?(?![\p{L}])|abends|nachmittags|in the (?:afternoon|evening))""", RegexOption.IGNORE_CASE)
    private val hourAfter = Regex("""^h(?![\p{L}])""")
    private val decadeAfter = Regex("""^er(?![\p{L}&&[^-]])""")
    private val shortYearRange = Regex("""(\d{4})/$""")

    private fun mentionsIn(rawText: String): List<Mention> = normalizeTimes(normalizeDates(rawText)).let { text -> numberRegex.findAll(text).mapNotNull { match ->
        val raw = canonicalNumber(match.value) ?: return@mapNotNull null
        val after = text.substring(match.range.last + 1).take(24)
        val before = text.substring(0, match.range.first).takeLast(6)
        val scale = scaleWords.firstOrNull { (regex, _) -> regex.containsMatchIn(after) }?.second
        val scaled = scale?.let { runCatching { BigDecimal(raw).multiply(it).stripTrailingZeros().toPlainString() }.getOrNull() }
        // 1.13.2: la misma cifra escrita de otra forma no es una cifra nueva.
        val alts = mutableSetOf<String>()
        val n = raw.toIntOrNull()
        if (n != null) {
            // «20 Uhr» = «las 8 de la tarde»
            if (n in 13..23 && hourAfter.containsMatchIn(after)) alts += (n - 12).toString()
            if (n in 1..11 && afternoonAfter.containsMatchIn(after)) alts += (n + 12).toString()
            // «1990er» = «los noventa» = «los 90»
            if (raw.length == 4 && decadeAfter.containsMatchIn(after)) alts += raw.takeLast(2)
            // «2019/20» = «2019/2020»
            val range = shortYearRange.find(before)
            if (range != null) {
                if (raw.length == 2) alts += range.groupValues[1].take(2) + raw
                if (raw.length == 4) alts += raw.takeLast(2)
            }
        }
        Mention(raw, scaled, alts)
    }.toList() }

    /** Una cifra con escala tiene que casar con su valor; una sin escala, con la cifra tal cual. */
    private fun Mention.key(): String = scaled ?: raw

    /** La cifra y sus otras formas (hora de 12 h, decenio, año corto). */
    private fun Mention.keys(): Set<String> = setOf(key()) + alts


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

    /** Una palabra de una línea, con lo que hace falta para buscar nombres. */
    private data class Token(val word: String, val start: Int, val end: Int, val sentenceStart: Boolean)

    private fun tokens(line: String): List<Token> {
        val result = mutableListOf<Token>()
        for (match in wordRegex.findAll(line)) {
            val word = match.value.trim('\'', '’', '-')
            if (word.isEmpty()) continue
            val before = line.substring(0, match.range.first).trimEnd()
            // «(» ya no abre frase (1.8.1): «Klaus Berger (ÖVP)» tiene que comprobarse.
            val sentenceStart = before.isEmpty() || before.endsWith('.') || before.endsWith(':') || before.endsWith('!') ||
                before.endsWith('?') || before.endsWith('«') || before.endsWith('"') || before.endsWith('“') || before.endsWith('„')
            result += Token(word, match.range.first, match.range.last + 1, sentenceStart)
        }
        return result
    }

    private fun cleanLine(rawLine: String) = rawLine.trim().trimStart('-', '*', '•', '·', ' ').trim()

    private fun isCapitalized(word: String) = word.firstOrNull()?.isUpperCase() == true

    /**
     * Nombres propios de un texto: palabras en mayúscula que no abren frase, línea o viñeta, más la
     * primera de una frase si va seguida de otra en mayúscula («Pedro Sánchez dijo…»).
     * Se guardan en minúsculas y sin tildes.
     */
    fun namesIn(text: String): Set<String> {
        val result = mutableSetOf<String>()
        text.lines().forEach { rawLine ->
            val line = cleanLine(rawLine)
            val tokens = tokens(line)
            tokens.forEachIndexed { index, token ->
                if (!isCapitalized(token.word) || token.word.length < 3) return@forEachIndexed
                val key = fold(token.word)
                if (key in capitalizedStopwords) return@forEachIndexed
                val next = tokens.getOrNull(index + 1)
                val startsAName = next != null && isCapitalized(next.word) && fold(next.word) !in capitalizedStopwords &&
                    line.substring(token.end, next.start).isBlank()
                if (!token.sentenceStart || startsAName || isAcronym(token.word)) result += key
            }
        }
        return result
    }

    private fun isAcronym(word: String) = word.length in 2..6 && word.all { it.isUpperCase() || it.isDigit() } &&
        word.any { it.isLetter() } && !romanNumeral.matches(word)

    /**
     * Nombres que no se traducen entre idiomas: siglas («ÖVP») y nombres de dos o más palabras seguidas en
     * mayúscula («Christian Stocker») que no están en el origen. En alemán (todos los sustantivos van en
     * mayúscula) no se mira la primera palabra de cada frase.
     */
    fun strongNamesIn(output: String, sourceFolded: String, outputLanguage: String?): Set<String> {
        val german = outputLanguage?.lowercase(Locale.ROOT)?.startsWith("de") == true
        val result = mutableSetOf<String>()
        acronymRegex.findAll(output).forEach { match ->
            val acronym = match.value
            if (!isAcronym(acronym)) return@forEach
            val key = fold(acronym)
            if (key in internationalAcronyms || containsWord(sourceFolded, key)) return@forEach
            result += key
        }
        output.lines().forEach { rawLine ->
            val line = cleanLine(rawLine)
            val run = mutableListOf<Token>()
            fun flush() {
                // 1.12.5: la palabra que abre frase («También Austria», «Mientras Viena») no es parte del
                // nombre si lo que la sigue es una institución o un lugar traducido; sí lo es en «Klaus Berger».
                if (!german && run.size >= 2 && run.first().sentenceStart &&
                    run.drop(1).any { isTranslatableNameWord(fold(it.word)) }
                ) {
                    run.removeAt(0)
                }
                if (run.size >= 2) {
                    val keys = run.map { fold(it.word) }
                    val noneInSource = keys.none { sourceFolded.contains(stem(it)) }
                    val someNotTranslatable = keys.any { !isTranslatableNameWord(it) }
                    if (noneInSource && someNotTranslatable) result += keys.joinToString(" ")
                }
                run.clear()
            }
            tokens(line).forEach { token ->
                val key = fold(token.word)
                val usable = isCapitalized(token.word) && token.word.length >= 2 && key !in capitalizedStopwords &&
                    !(german && token.sentenceStart) && !isAcronym(token.word)
                val adjacent = run.isEmpty() || line.substring(run.last().end, token.start).isBlank()
                if (!usable || !adjacent) flush()
                if (usable) run += token
            }
            flush()
        }
        return result
    }

    private fun isTranslatableNameWord(key: String): Boolean =
        key in translatableNameWords || (key.length > 8 && translatableNameWords.any { it.length >= 5 && key.startsWith(it) })

    /** Citas entre comillas de la salida («…», “…”, „…“, "…"). */
    private val quoteRegex = Regex("""«([^»]{2,400})»|“([^”]{2,400})”|„([^“”]{2,400})[“”]|"([^"]{2,400})"""")

    fun quotesIn(text: String): List<String> = quoteRegex.findAll(text).map { m ->
        m.groupValues.drop(1).first { it.isNotEmpty() }.trim()
    }.filter { q -> q.count(Char::isLetter) >= 2 }.toList()

    /**
     * Comprueba [output] contra [sources]. Con [checkNames] = false (idiomas distintos o salida en alemán)
     * los nombres se miran solo con [strongNamesIn]. [checkQuotes] = false en las traducciones, donde las
     * citas van traducidas a propósito.
     */
    fun check(
        output: String,
        sources: List<String>,
        checkNames: Boolean = true,
        outputLanguage: String? = null,
        checkQuotes: Boolean = true
    ): Report {
        val sourceText = sources.joinToString("\n") { InjectionFilter.clean(it) }
        val sourceNumbers = numbersIn(sourceText)
        val sourceFolded = fold(sourceText)
        // De la salida solo cuentan las cifras escritas con números («un acuerdo» no es un dato);
        // del origen cuentan también las escritas con letra.
        val unsupportedNumbers = mentionsIn(output).filterNot { mention ->
            mention.keys().any { it in sourceNumbers } || isEnumeration(mention.raw, output)
        }.map { it.key() }.toSet()
        val unsupportedDates = CalendarWords.missing(output, sourceText)
        val unsupportedNames = if (checkNames) {
            namesIn(output).filterNot { name -> sourceFolded.contains(stem(name)) }.toSet()
        } else {
            strongNamesIn(output, sourceFolded, outputLanguage)
        }
        val unsupportedLabels = unsupportedLabelsIn(output, sourceFolded)
        val unsupportedQuotes = if (checkQuotes) {
            val normalizedSource = QuoteMatcher.normalize(sourceText)
            quotesIn(output).filterNot { normalizedSource.contains(QuoteMatcher.normalize(it)) }.toSet()
        } else {
            emptySet()
        }
        return Report(unsupportedNumbers + unsupportedDates, unsupportedNames, unsupportedLabels, unsupportedQuotes)
    }

    /** Etiquetas o valoraciones de la salida cuyo grupo no aparece en el origen (en ningún idioma). */
    fun unsupportedLabelsIn(output: String, sourceFolded: String): Set<String> {
        val outputFolded = fold(output)
        val result = mutableSetOf<String>()
        labelRegexes.forEach { group ->
            val found = group.firstNotNullOfOrNull { it.find(outputFolded)?.value } ?: return@forEach
            if (group.none { it.containsMatchIn(sourceFolded) }) result += found
        }
        return result
    }

    /**
     * Quita las líneas de [output] que traen cifras, nombres, etiquetas o citas que no están en [sources].
     * Los rótulos (líneas que acaban en «:») se quitan si se quedan sin viñetas debajo.
     */
    fun cleanLines(output: String, sources: List<String>, checkNames: Boolean = true, outputLanguage: String? = null): Cleaned {
        val lines = output.lines()
        val keep = BooleanArray(lines.size) { true }
        var removed = 0
        var content = 0
        lines.forEachIndexed { index, line ->
            if (line.isBlank() || isHeading(line)) return@forEachIndexed
            content++
            if (!check(line, sources, checkNames, outputLanguage).isGrounded) {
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
     * La traducción conserva todas las cifras del original, escritas como sea («09.12.» = «9 de diciembre»,
     * «20 Uhr» = «las 8 de la tarde»). Es fidelidad, no verificación: no mira si añade nada.
     */
    fun keepsNumbers(original: String, translation: String): Boolean {
        val translated = numbersIn(translation)
        // Basta con que esté la cifra, con o sin su escala («10 Milliarden» → «10» o «10.000 millones»).
        return mentionsIn(InjectionFilter.clean(original)).all { m -> (m.keys() + m.raw).any { it in translated } }
    }

    /**
     * Una traducción no puede añadir ni quitar cifras: las del original y las de la traducción tienen que
     * ser las mismas, con su escala («2,4 Milliarden» = «2.400 millones», pero no «2,4 millones»).
     */
    fun sameNumbers(original: String, translation: String): Boolean {
        val a = mentionsIn(InjectionFilter.clean(original))
        val b = mentionsIn(translation)
        // La traducción puede pasar «dos» a «2» o al revés: las cifras con letra del otro lado cuentan.
        val aAll = numbersIn(original)
        val bAll = numbersIn(translation)
        return a.all { m -> m.keys().any { it in bAll } } && b.all { m -> m.keys().any { it in aAll } }
    }

    /**
     * Qué añade una traducción que no estaba en el original (1.8.1): cifras distintas, etiquetas o
     * valoraciones, siglas y nombres nuevos, o un texto que se queda en la mitad o se dobla.
     * Vacío = la traducción se puede enseñar.
     */
    fun translationProblems(original: String, translation: String, outputLanguage: String?): Set<String> {
        val problems = mutableSetOf<String>()
        if (!sameNumbers(original, translation)) problems += "cifras"
        val report = check(translation, listOf(original), checkNames = false, outputLanguage = outputLanguage, checkQuotes = false)
        problems += report.unsupportedNames
        problems += report.unsupportedLabels
        val source = InjectionFilter.clean(original)
        if (source.length >= 160) {
            val ratio = translation.length.toDouble() / source.length
            if (ratio < 0.5 || ratio > 2.2) problems += "longitud"
        }
        return problems
    }

    /** true si la salida y el origen se pueden comparar palabra a palabra por nombres propios. */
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
                checkNames = GroundingChecker.namesComparable(outputLanguage, sourceLanguage),
                outputLanguage = outputLanguage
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
