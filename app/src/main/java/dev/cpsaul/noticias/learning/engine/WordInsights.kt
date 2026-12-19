package dev.cpsaul.noticias.learning.engine

import java.util.Locale

/**
 * Pistas del reverso que no necesitan IA ni conexión (1.24.0). Todo son reglas fijas o listas
 * cortas revisadas a mano: si no hay una pista clara, no se enseña nada.
 */

/** Pista de género por la terminación: «-ung → die (siempre)». */
data class GenderHint(val suffix: String, val gender: GrammaticalGender, val always: Boolean)

object GenderHints {
    private data class Rule(val suffix: String, val gender: GrammaticalGender, val always: Boolean)

    // Ordenadas de más larga a más corta: «-ismus» antes que «-us», «-schaft» antes que «-aft»
    private val RULES = listOf(
        Rule("schaft", GrammaticalGender.FEMININE, true),
        Rule("ismus", GrammaticalGender.MASCULINE, true),
        Rule("chen", GrammaticalGender.NEUTER, true),
        Rule("lein", GrammaticalGender.NEUTER, true),
        Rule("heit", GrammaticalGender.FEMININE, true),
        Rule("keit", GrammaticalGender.FEMININE, true),
        Rule("ung", GrammaticalGender.FEMININE, true),
        Rule("tät", GrammaticalGender.FEMININE, true),
        Rule("ion", GrammaticalGender.FEMININE, true),
        Rule("enz", GrammaticalGender.FEMININE, true),
        Rule("anz", GrammaticalGender.FEMININE, true),
        Rule("ling", GrammaticalGender.MASCULINE, true),
        Rule("ment", GrammaticalGender.NEUTER, false),
        Rule("tum", GrammaticalGender.NEUTER, false),
        Rule("nis", GrammaticalGender.NEUTER, false),
        Rule("eur", GrammaticalGender.MASCULINE, true),
        Rule("ist", GrammaticalGender.MASCULINE, false),
        Rule("ik", GrammaticalGender.FEMININE, false),
        Rule("ei", GrammaticalGender.FEMININE, false),
        Rule("ur", GrammaticalGender.FEMININE, false),
        Rule("um", GrammaticalGender.NEUTER, false),
        Rule("or", GrammaticalGender.MASCULINE, false)
    )

    /** La regla que encaja con la palabra, o null. Hace falta algo de raíz delante de la terminación. */
    fun ruleFor(lemma: String): GenderHint? {
        val w = lemma.trim().lowercase(Locale.GERMAN)
        if (w.isBlank() || w.contains(' ')) return null
        val rule = RULES.firstOrNull { w.endsWith(it.suffix) && w.length >= it.suffix.length + 3 } ?: return null
        return GenderHint(rule.suffix, rule.gender, rule.always)
    }

    /**
     * Lo que se enseña en el reverso: la regla solo si coincide con el género guardado. Si una regla
     * «casi siempre» no coincide, se devuelve igualmente para decir que es una excepción; si una regla
     * «siempre» no coincide, el dato es dudoso y no se dice nada.
     */
    fun hintFor(lemma: String, gender: GrammaticalGender?): Pair<GenderHint, Boolean>? {
        if (gender == null) return null
        val rule = ruleFor(lemma) ?: return null
        return when {
            rule.gender == gender -> rule to false
            !rule.always -> rule to true
            else -> null
        }
    }
}

/** Palabras compuestas: «Bundesregierung» = Bund + Regierung, solo con palabras que ya tienes. */
object CompoundSplitter {
    private const val MIN_PART = 3
    private val LINKS = listOf("", "s", "es", "n", "en", "e", "er", "ens")

    /**
     * Partes de [lemma] (2 o 3) que son palabras de [knownLemmas], o null. La última parte manda
     * (es la que da el género). Los verbos valen por su raíz («Fahrplan» = fahren + Plan).
     */
    fun split(lemma: String, knownLemmas: Collection<String>): List<String>? {
        val word = lemma.trim()
        if (word.length < MIN_PART * 2 || word.contains(' ') || word.contains('-')) return null
        val index = HashMap<String, String>()
        knownLemmas.forEach { k ->
            val t = k.trim()
            if (t.length < MIN_PART || t.contains(' ')) return@forEach
            val key = t.lowercase(Locale.GERMAN)
            if (key == word.lowercase(Locale.GERMAN)) return@forEach
            index.putIfAbsent(key, t)
            // Raíz de un verbo: «fahren» → «fahr», «handeln» → «handel»
            if (key.endsWith("en") && key.length - 2 >= MIN_PART) index.putIfAbsent(key.dropLast(2), t)
            else if (key.endsWith("n") && key.length - 1 >= MIN_PART && (key.endsWith("eln") || key.endsWith("ern"))) {
                index.putIfAbsent(key.dropLast(1), t)
            }
        }
        return splitFrom(word.lowercase(Locale.GERMAN), index, depth = 0)
    }

    private fun splitFrom(w: String, index: Map<String, String>, depth: Int): List<String>? {
        // La última parte, la más larga primero: «Regierung» antes que «Rung»
        for (cut in MIN_PART until w.length - MIN_PART + 1) {
            val head = w.substring(0, cut)
            val tail = w.substring(cut)
            val last = index[tail] ?: continue
            for (link in LINKS) {
                if (link.isNotEmpty() && !head.endsWith(link)) continue
                val stem = head.dropLast(link.length)
                if (stem.length < MIN_PART) continue
                index[stem]?.let { first -> return listOf(first, last) }
                if (depth == 0) {
                    splitFrom(stem, index, depth + 1)?.let { return it + last }
                }
            }
        }
        return null
    }
}

/** Falsos amigos entre el español y el alemán, revisados a mano. Solo se enseñan con la interfaz en español. */
object FalseFriends {
    /** Lema alemán en minúsculas → (lo que parece, lo que significa). */
    private val ES = mapOf(
        "regal" to ("regalo" to "estantería"),
        "termin" to ("término" to "cita, fecha"),
        "notiz" to ("noticia" to "nota, apunte"),
        "novelle" to ("novela" to "reforma de una ley (o novela corta)"),
        "roman" to ("romano" to "novela"),
        "fraktion" to ("fracción" to "grupo parlamentario"),
        "konkurrenz" to ("concurrencia" to "competencia"),
        "konkurs" to ("concurso" to "quiebra"),
        "mappe" to ("mapa" to "carpeta"),
        "taste" to ("taza" to "tecla"),
        "rat" to ("rata" to "consejo"),
        "rente" to ("renta" to "pensión, jubilación"),
        "rentner" to ("rentista" to "jubilado"),
        "firma" to ("firma" to "empresa"),
        "mantel" to ("mantel" to "abrigo"),
        "konto" to ("cuento" to "cuenta (bancaria)"),
        "rakete" to ("raqueta" to "cohete, misil"),
        "rubrik" to ("rúbrica" to "sección (de un periódico)"),
        "gymnasium" to ("gimnasio" to "instituto de secundaria"),
        "aula" to ("aula" to "salón de actos"),
        "dose" to ("dosis" to "lata"),
        "brief" to ("breve" to "carta"),
        "präservativ" to ("conservante" to "preservativo"),
        "konsequent" to ("consecuente" to "coherente, firme"),
        "tablett" to ("tableta" to "bandeja"),
        "chef" to ("chef" to "jefe"),
        "prozess" to ("proceso" to "juicio (también proceso)"),
        "kanzler" to ("canciller de exteriores" to "jefe del Gobierno"),
        "mandat" to ("mandato" to "escaño (y mandato)"),
        "eventuell" to ("eventual" to "posiblemente"),
        "akt" to ("acto" to "expediente (en Austria)"),
        "primar" to ("primario" to "jefe de servicio médico (en Austria)"),
        "kommode" to ("cómodo" to "cómoda (mueble)"),
        "stipendium" to ("estipendio" to "beca"),
        "billion" to ("billion (inglés)" to "billón, un millón de millones"),
        "blamage" to ("blasfemia" to "ridículo, vergüenza"),
        "karton" to ("cartón" to "caja de cartón"),
        "kompetenz" to ("competición" to "competencia, capacidad")
    )

    fun forSpanish(lemma: String): Pair<String, String>? = ES[lemma.trim().lowercase(Locale.GERMAN)]
}

/** Austriacismos frecuentes en la prensa y su forma en Alemania («Jänner» → «Januar»). */
object AustrianStandard {
    private val TO_GERMANY = mapOf(
        "jänner" to "Januar",
        "feber" to "Februar",
        "heuer" to "dieses Jahr",
        "paradeiser" to "Tomate",
        "erdapfel" to "Kartoffel",
        "karfiol" to "Blumenkohl",
        "kren" to "Meerrettich",
        "marille" to "Aprikose",
        "topfen" to "Quark",
        "obers" to "Sahne",
        "schlagobers" to "Schlagsahne",
        "semmel" to "Brötchen",
        "sackerl" to "Tüte",
        "kasten" to "Schrank",
        "sessel" to "Stuhl",
        "stiege" to "Treppe",
        "spital" to "Krankenhaus",
        "matura" to "Abitur",
        "kassa" to "Kasse",
        "trafik" to "Tabakladen, Kiosk",
        "gehsteig" to "Bürgersteig",
        "rauchfangkehrer" to "Schornsteinfeger",
        "rauchfang" to "Schornstein",
        "polster" to "Kissen",
        "bim" to "Straßenbahn",
        "kundmachung" to "Bekanntmachung",
        "zuseher" to "Zuschauer",
        "erlagschein" to "Überweisungsträger",
        "jus" to "Jura",
        "ordination" to "Arztpraxis",
        "primar" to "Chefarzt",
        "turnsaal" to "Turnhalle",
        "fleischhauer" to "Metzger",
        "faschiertes" to "Hackfleisch",
        "fisole" to "grüne Bohne",
        "kohlsprossen" to "Rosenkohl",
        "ribisel" to "Johannisbeere",
        "zwetschke" to "Pflaume",
        "jause" to "Brotzeit, Imbiss",
        "gelse" to "Mücke",
        "kukuruz" to "Mais",
        "mistkübel" to "Mülleimer",
        "bub" to "Junge",
        "schularbeit" to "Klassenarbeit",
        "verlassenschaft" to "Nachlass",
        "akt" to "Akte",
        "pickerl" to "Aufkleber, Vignette",
        "hackler" to "Arbeiter",
        "angreifen" to "anfassen",
        "greißler" to "Tante-Emma-Laden"
    )

    fun germanyForm(lemma: String): String? = TO_GERMANY[lemma.trim().lowercase(Locale.GERMAN)]
}
