package dev.cpsaul.noticias.learning.engine

import java.util.Locale
import kotlin.random.Random

/** Números en alemán escritos con letras, para que la voz los lea bien y se vean tras responder. */
object GermanNumbers {
    private val ONES = listOf(
        "null", "eins", "zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun",
        "zehn", "elf", "zwölf", "dreizehn", "vierzehn", "fünfzehn", "sechzehn", "siebzehn", "achtzehn", "neunzehn"
    )
    private val TENS = listOf("", "", "zwanzig", "dreißig", "vierzig", "fünfzig", "sechzig", "siebzig", "achtzig", "neunzig")

    /** 0 a 999.999.999. Con [year], 1100–1999 se lee «neunzehnhundert…». */
    fun toWords(n: Long, year: Boolean = false): String {
        require(n in 0..999_999_999) { "fuera de rango: $n" }
        if (year && n in 1100..1999) {
            val rest = n % 100
            return below1000(n / 100, true) + "hundert" + if (rest == 0L) "" else below100(rest, false)
        }
        if (n == 0L) return "null"
        return build(n)
    }

    private fun build(n: Long): String {
        val millions = n / 1_000_000
        val thousands = (n / 1000) % 1000
        val rest = n % 1000
        val sb = StringBuilder()
        if (millions > 0) {
            sb.append(if (millions == 1L) "eine Million" else below1000(millions, false) + " Millionen")
            if (thousands > 0 || rest > 0) sb.append(' ')
        }
        if (thousands > 0) sb.append(if (thousands == 1L) "eintausend" else below1000(thousands, true) + "tausend")
        if (rest > 0) sb.append(below1000(rest, false))
        return sb.toString()
    }

    /** [compound]: «ein» en vez de «eins» cuando va pegado a otra palabra («einhundert», «eintausend»). */
    private fun below1000(n: Long, compound: Boolean): String {
        val h = n / 100
        val r = n % 100
        val hundreds = if (h == 0L) "" else (if (h == 1L) "ein" else ONES[h.toInt()]) + "hundert"
        val tail = if (r == 0L) "" else below100(r, compound)
        return hundreds + tail
    }

    private fun below100(n: Long, compound: Boolean): String {
        val i = n.toInt()
        if (i < 20) return if (i == 1 && compound) "ein" else if (i == 1) "eins" else ONES[i]
        val t = i / 10
        val o = i % 10
        if (o == 0) return TENS[t]
        val unit = if (o == 1) "ein" else ONES[o]
        return unit + "und" + TENS[t]
    }

    /** Con el punto de miles alemán: 12.500. */
    fun digits(n: Long): String = String.format(Locale.GERMANY, "%,d", n)
}

/**
 * «Números al oído» (1.24.0): suena una cifra y se elige entre 4. Las opciones falsas son las que se
 * confunden de verdad en alemán: las unidades y las decenas al revés (23 y 32), la decena de al lado
 * y, en los años, el siglo. Las cifras salen de tus lecturas cuando las hay.
 */
object NumberDrill {
    const val ROUND_SIZE = 6

    data class Item(
        val value: Long,
        val isYear: Boolean,
        /** Lo que lee la voz. */
        val spoken: String,
        val options: List<Long>,
        val correctIndex: Int
    ) {
        val optionLabels: List<String> get() = options.map { if (isYear) it.toString() else GermanNumbers.digits(it) }
    }

    private val NUMBER = Regex("(?<![\\d.,])(\\d{1,3}(?:\\.\\d{3})+|\\d{1,7})(?!\\d|[,.]\\d)")

    /** Cifras enteras de los textos (sin decimales ni fechas con puntos), de 13 a 9.999.999. */
    fun numbersIn(texts: List<String>): List<Long> = texts.flatMap { text ->
        NUMBER.findAll(text).mapNotNull { it.groupValues[1].replace(".", "").toLongOrNull() }.toList()
    }.filter { it in 13..9_999_999 }.distinct()

    fun isYearLike(n: Long): Boolean = n in 1900..2099

    fun build(fromReading: List<Long>, random: Random, count: Int = ROUND_SIZE): List<Item> {
        val chosen = fromReading.shuffled(random).take(count).toMutableList()
        while (chosen.size < count) {
            val n = when (random.nextInt(4)) {
                0 -> random.nextLong(21, 100)
                1 -> random.nextLong(101, 1000)
                2 -> random.nextLong(1950, 2031)
                else -> random.nextLong(1_001, 100_000)
            }
            if (n !in chosen) chosen += n
        }
        return chosen.map { itemFor(it, random) }
    }

    fun itemFor(n: Long, random: Random): Item {
        val year = isYearLike(n)
        val distractors = distractorsFor(n, year).filter { it != n && it > 0 }.distinct().take(3)
        val options = (distractors + n).shuffled(random)
        return Item(
            value = n,
            isYear = year,
            spoken = GermanNumbers.toWords(n, year),
            options = options,
            correctIndex = options.indexOf(n)
        )
    }

    /** Las confusiones típicas, por orden: unidades y decenas al revés, decena de al lado, ±1. */
    fun distractorsFor(n: Long, year: Boolean): List<Long> {
        val out = mutableListOf<Long>()
        val units = n % 10
        val tens = (n / 10) % 10
        if (units != tens && units != 0L) out += n - units - tens * 10 + tens + units * 10
        if (year) {
            out += if (n >= 2000) n - 100 else n + 100
        }
        out += n + 10
        out += n - 10
        if (n >= 1000 && !year) {
            val hundreds = (n / 100) % 10
            out += n + if (hundreds < 9) 100 else -100
        }
        out += n + 1
        out += n - 1
        return out
    }
}

/**
 * «Ordena la frase» (1.24.0): una frase real de tus lecturas partida en 4 a 6 trozos, desordenados.
 * Los artículos y las preposiciones van pegados a la palabra siguiente («in der», «die Regierung»),
 * así cada trozo se puede colocar con sentido. La puntuación final se quita de los trozos.
 */
object WordOrder {
    const val ROUND_SIZE = 5
    const val MIN_WORDS = 5
    const val MAX_WORDS = 14
    private const val MIN_PIECES = 4
    private const val MAX_PIECES = 6

    private val GLUE_NEXT = setOf(
        "der", "die", "das", "den", "dem", "des", "ein", "eine", "einen", "einem", "einer", "eines", "kein", "keine",
        "an", "auf", "aus", "bei", "durch", "für", "gegen", "in", "im", "ins", "am", "mit", "nach", "von", "vom",
        "zu", "zum", "zur", "über", "unter", "vor", "seit", "ohne", "um", "nicht", "sehr", "noch", "mehr", "wie",
        "sein", "seine", "ihr", "ihre", "unser", "unsere", "dieser", "diese", "dieses", "jeder", "jede", "alle"
    )

    data class Item(
        val vocabId: String,
        val sentence: String,
        /** Los trozos en su orden. */
        val pieces: List<String>,
        /** El orden en que se enseñan: índices de [pieces]. */
        val shuffled: List<Int>,
        val endPunctuation: String
    ) {
        fun isCorrect(order: List<Int>): Boolean =
            order.size == pieces.size && order.joinToString(" ") { pieces[it] } == pieces.joinToString(" ")
    }

    fun piecesOf(sentence: String): Pair<List<String>, String>? {
        val trimmed = sentence.trim()
        val end = trimmed.takeLastWhile { it in ".!?…:;" }
        val body = trimmed.dropLast(end.length).trim()
        if (body.any { it == '«' || it == '»' || it == '"' || it == '„' || it == '“' || it == '(' }) return null
        val words = body.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size !in MIN_WORDS..MAX_WORDS) return null
        val pieces = mutableListOf<String>()
        var pending = ""
        words.forEach { w ->
            val joined = if (pending.isEmpty()) w else "$pending $w"
            val glue = w.lowercase(Locale.GERMAN).trimEnd(',') in GLUE_NEXT && !w.endsWith(",")
            if (glue) pending = joined else {
                pieces += joined
                pending = ""
            }
        }
        if (pending.isNotEmpty()) {
            if (pieces.isEmpty()) pieces += pending else pieces[pieces.lastIndex] = pieces.last() + " " + pending
        }
        // Demasiados trozos: se juntan los dos más cortos que van seguidos
        while (pieces.size > MAX_PIECES) {
            val i = (0 until pieces.lastIndex).minBy { pieces[it].length + pieces[it + 1].length }
            pieces[i] = pieces[i] + " " + pieces[i + 1]
            pieces.removeAt(i + 1)
        }
        if (pieces.size < MIN_PIECES) return null
        if (pieces.distinct().size != pieces.size) return null
        return pieces to end
    }

    fun itemFor(vocabId: String, sentence: String, random: Random): Item? {
        val (pieces, end) = piecesOf(sentence) ?: return null
        var order = pieces.indices.shuffled(random)
        var tries = 0
        while (order == pieces.indices.toList() && tries++ < 5) order = pieces.indices.shuffled(random)
        if (order == pieces.indices.toList()) order = order.reversed()
        return Item(vocabId, sentence.trim(), pieces, order, end)
    }

    fun build(sentences: List<Pair<String, String>>, random: Random, count: Int = ROUND_SIZE): List<Item> =
        sentences.shuffled(random)
            .distinctBy { it.second.trim() }
            .mapNotNull { (id, s) -> itemFor(id, s, random) }
            .take(count)
}
