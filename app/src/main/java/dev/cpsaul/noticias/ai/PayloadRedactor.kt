package dev.cpsaul.noticias.ai

/**
 * Redacción de datos personales identificables (PII) y secretos antes de transmitir
 * cualquier payload a proveedores en la nube (§6 de aihub-integration.md).
 */
object PayloadRedactor {
    private val emailRegex = Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""")
    private val phoneRegex = Regex("""(?<!\d)(?:\+?\d{1,3}[\s.-]?)?(?:\(?\d{2,4}\)?[\s.-]?)?\d{3}[\s.-]?\d{3,4}(?!\d)""")
    private val dniNieRegex = Regex("""\b(?:\d{8}|[XYZ]\d{7})[- ]?[TRWAGMYFPDXBNJZSQVHLCKE]\b""")
    private val secretRegex = Regex("""(?i)\b(bearer\s+[a-z0-9._\-]+|sk-[a-z0-9]{20,}|ghp_[a-z0-9]{20,}|(?:api[_-]?key|token|password|secret)\s*[:=]\s*[^\s,;]+)""")

    /** Cifra con miles agrupados de tres en tres («1.250.000.000», «1 600 000 000»). */
    private val groupedAmountRegex = Regex("""\d{1,3}(?:[.\s]\d{3}){3,}""")

    /** Lo que sigue a una cifra cuando es una cantidad y no un teléfono. */
    private val amountUnitAfter = Regex(
        """^\s*(?:de\s+|of\s+|von\s+)?(?:€|\$|£|%|eur|euros?|d[oó]lar(?:es)?|dollars?|libras?|pounds?|millones|millions?|mil\b|billones|billions?|habitantes|personas|people|menschen|einwohner|toneladas|tons?|tonnes?|km|kil[oó]metros?|metros?|mw|gw|kwh|mwh|gwh|votos?|votes?|stimmen)""",
        RegexOption.IGNORE_CASE
    )
    private val currencyBefore = Regex("""(?:€|\$|£|eur|usd)\s*$""", RegexOption.IGNORE_CASE)

    fun redact(input: String): String {
        if (input.isBlank()) return input
        return input
            .replace(emailRegex, "[correo-redactado]")
            .replace(secretRegex, "[credencial-redactada]")
            .replace(dniNieRegex, "[documento-redactado]")
            .replace(phoneRegex) { match ->
                val digits = match.value.count { it.isDigit() }
                if (digits >= 9 && !looksLikeAmount(input, match)) "[telefono-redactado]" else match.value
            }
    }

    /**
     * Las cifras de las noticias no son teléfonos: «1.250.000.000 euros» o «$ 2 500 000 000» se
     * mandaban como «[telefono-redactado]» y el resumen perdía sus cifras y plazos.
     */
    private fun looksLikeAmount(input: String, match: MatchResult): Boolean {
        val value = match.value.trim()
        if (value.startsWith("+")) return false
        if (groupedAmountRegex.matches(value)) return true
        val after = input.substring(match.range.last + 1).take(24)
        if (amountUnitAfter.containsMatchIn(after)) return true
        val before = input.substring(0, match.range.first).takeLast(6)
        return currencyBefore.containsMatchIn(before)
    }
}
