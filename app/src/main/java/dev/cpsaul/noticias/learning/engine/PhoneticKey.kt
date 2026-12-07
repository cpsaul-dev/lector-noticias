package dev.cpsaul.noticias.learning.engine

import java.util.Locale

/**
 * Cercanía de cómo suenan dos palabras alemanas para un oído hispanohablante, sin Android ni IA.
 * Reduce cada palabra a una clave que junta los contrastes que más se confunden de oído
 * (ü/u, ö/o, ä/e, ch/sch, s/z, b/w, d/t y g/k al final, vocal larga y corta) y compara las claves.
 * Sirve para que el dictado de oído ofrezca opciones que suenan parecido (Stadt / Staat / statt).
 */
object PhoneticKey {

    fun key(word: String): String {
        var w = word.trim().lowercase(Locale.GERMAN)
        if (w.isEmpty()) return w
        w = w.replace("ß", "ss")
            .replace("ä", "e").replace("ö", "o").replace("ü", "u")
            .replace("ae", "e").replace("oe", "o").replace("ue", "u")
            .replace("sch", "S").replace("ch", "S")
            .replace("tz", "ts").replace("z", "ts")
            .replace("ph", "f").replace("v", "f").replace("w", "b")
            .replace("ie", "i").replace("ei", "ai").replace("eu", "oi").replace("äu", "oi")
            .replace("ck", "k").replace("qu", "kb")
            .replace("dt", "t").replace("th", "t")
        // Vocal larga marcada con h («Stahl», «Sohn»): suena como la corta para quien empieza
        w = w.replace(Regex("([aeiou])h"), "$1")
        // Consonante y vocal dobles cuentan como una
        w = w.replace(Regex("(.)\\1+"), "$1")
        // Ensordecimiento final: Bund suena «Bunt», Tag suena «Tak», ab suena «ap»
        w = when (w.last()) {
            'd' -> w.dropLast(1) + "t"
            'g' -> w.dropLast(1) + "k"
            'b' -> w.dropLast(1) + "p"
            else -> w
        }
        return w
    }

    /** De 0 (suenan igual) a 1 (nada que ver): distancia de edición entre las claves, normalizada. */
    fun distance(a: String, b: String): Double {
        val ka = key(a)
        val kb = key(b)
        val longest = maxOf(ka.length, kb.length)
        if (longest == 0) return 0.0
        return levenshtein(ka, kb).toDouble() / longest
    }

    /** Suenan lo bastante parecido como para confundirse de oído. */
    fun soundsAlike(a: String, b: String): Boolean = distance(a, b) <= ALIKE_THRESHOLD

    const val ALIKE_THRESHOLD = 0.4

    private fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            prev = cur
        }
        return prev[b.length]
    }
}
