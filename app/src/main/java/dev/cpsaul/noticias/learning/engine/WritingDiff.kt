package dev.cpsaul.noticias.learning.engine

/** Un trozo del texto comparado: igual, quitado (solo en lo que escribiste) o añadido (solo en la corrección). */
data class DiffPart(val text: String, val kind: Kind) {
    enum class Kind { SAME, REMOVED, ADDED }
}

/**
 * Compara lo que escribiste con la corrección palabra a palabra, para marcar qué cambió
 * (tachado lo que sobra y resaltado lo nuevo). Los espacios se conservan con cada palabra.
 */
object WritingDiff {
    private const val MAX_TOKENS = 400

    fun words(original: String, corrected: String): List<DiffPart> {
        val a = tokens(original)
        val b = tokens(corrected)
        if (a.size > MAX_TOKENS || b.size > MAX_TOKENS) {
            return listOf(DiffPart(corrected, DiffPart.Kind.SAME))
        }
        // Subsecuencia común más larga comparando las palabras sin los espacios
        val n = a.size
        val m = b.size
        val lcs = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                lcs[i][j] = if (a[i].trim() == b[j].trim()) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
            }
        }
        val parts = mutableListOf<DiffPart>()
        fun add(text: String, kind: DiffPart.Kind) {
            val last = parts.lastOrNull()
            if (last != null && last.kind == kind) parts[parts.lastIndex] = last.copy(text = last.text + text)
            else parts += DiffPart(text, kind)
        }
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                a[i].trim() == b[j].trim() -> { add(b[j], DiffPart.Kind.SAME); i++; j++ }
                lcs[i + 1][j] >= lcs[i][j + 1] -> { add(a[i], DiffPart.Kind.REMOVED); i++ }
                else -> { add(b[j], DiffPart.Kind.ADDED); j++ }
            }
        }
        while (i < n) { add(a[i], DiffPart.Kind.REMOVED); i++ }
        while (j < m) { add(b[j], DiffPart.Kind.ADDED); j++ }
        return parts
    }

    /** Palabras con el espacio que las sigue («Die », «Regierung »). */
    private fun tokens(text: String): List<String> =
        Regex("""\S+\s*""").findAll(text.trim()).map { it.value }.toList()
}
