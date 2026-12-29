package dev.cpsaul.noticias.ai

/**
 * Meses y días de la semana de una frase de la IA que no están en el origen (2.9.0): «1 de junio» en vez de
 * «1 de marzo» trae las mismas cifras y es una fecha inventada. Se comparan entre español, alemán e inglés.
 */
internal object CalendarWords {

    /** Por mes: nombres completos y abreviaturas, sin tildes. Las abreviaturas solo cuentan en el origen. */
    private val months = listOf(
        "enero|january|januar|janner" to "ene|jan", "febrero|february|februar|feber" to "feb",
        "marzo|march|marz" to "mar", "abril|april" to "abr|apr", "mayo|may|mai" to "may", "junio|june|juni" to "jun",
        "julio|july|juli" to "jul", "agosto|august" to "ago|aug", "septiembre|setiembre|september" to "sep|sept",
        "octubre|october|oktober" to "oct|okt", "noviembre|november" to "nov", "diciembre|december|dezember" to "dic|dez|dec"
    )
    private val days = listOf(
        "lunes|monday|montag", "martes|tuesday|dienstag", "miercoles|wednesday|mittwoch", "jueves|thursday|donnerstag",
        "viernes|friday|freitag", "sabado|saturday|samstag|sonnabend", "domingo|sunday|sonntag"
    )

    /** «may» y «march» también son verbos en inglés: en la frase solo cuentan junto a una cifra. */
    private val ambiguous = Regex("""\b(?:may|march)\b(?!\s+\d)(?<!\d\s(?:may|march))""")

    private fun word(alternatives: String) = Regex("""\b(?:$alternatives)s?\b""")

    private val monthRegexes = months.mapIndexed { index, (names, short) ->
        val number = index + 1
        // «09.12.2026», «9/12» y «2026-12-09» también dicen el mes.
        val digits = """(?<!\d)\d{1,2}[./-]0?$number(?!\d)|(?<!\d)\d{4}-0?$number(?!\d)"""
        word(names) to Regex("""\b(?:$names|$short)s?\b|$digits""")
    }
    private val dayRegexes = days.map { word(it) to Regex("""\b(?:$it)""") }

    fun missing(output: String, source: String): Set<String> {
        val said = GroundingChecker.fold(output).replace(ambiguous, " ")
        val known = GroundingChecker.fold(source)
        return (monthRegexes + dayRegexes).mapNotNull { (inOutput, inSource) ->
            inOutput.find(said)?.value?.takeUnless { inSource.containsMatchIn(known) }
        }.toSet()
    }
}
