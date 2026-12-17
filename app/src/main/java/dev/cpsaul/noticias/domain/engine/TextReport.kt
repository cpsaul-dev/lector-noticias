package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.ai.GroundingChecker
import java.net.URI
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/**
 * «Cómo está hecho este texto» (1.22.0): lo que se puede ver del propio artículo con reglas, sin IA.
 *
 * Describe, no juzga (P6): cuenta frases atribuidas a fuentes con nombre y sin nombre, citas y cifras,
 * dice qué instituciones cita y qué enlaces trae, y avisa de marcas que el lector suele no ver (pieza
 * patrocinada, nota de prensa, texto de agencia, corrección del medio, titular con datos que el cuerpo
 * no recoge, fechas antiguas, última hora). Cada aviso lleva la frase del texto de la que sale (P1).
 * Nada de esto es una nota de calidad ni dice si la noticia es verdad: no hay puntuación ni semáforo.
 */
data class TextReport(
    /** Frases que atribuyen lo que dicen a alguien con nombre («según Eurostat», «sagte Stocker»). */
    val namedSourceSentences: Int,
    /** Frases con fuentes sin nombre («fuentes cercanas», «aus Regierungskreisen»), literales. */
    val anonymousSourceSentences: List<String>,
    /** Citas entre comillas del cuerpo. */
    val quotes: Int,
    /** Frases con alguna cifra. */
    val figureSentences: Int,
    /** Frases con cifra en las que la misma frase no dice de dónde sale (literal, hasta [MAX_EXAMPLES]). */
    val figuresWithoutSource: List<String>,
    /** Total de frases con cifra sin fuente en la frase (puede ser más que los ejemplos). */
    val figuresWithoutSourceCount: Int,
    /** Instituciones que el texto nombra y que publican sus propios datos, con su web oficial. */
    val primarySources: List<PrimarySource>,
    /** Webs a las que enlaza el propio artículo (otro dominio que el del medio). */
    val linkedSites: List<LinkedSite>,
    /** Cifras del titular que no aparecen en el cuerpo. */
    val headlineFiguresNotInBody: List<String>,
    /** Nombres del titular que no aparecen en el cuerpo. */
    val headlineNamesNotInBody: List<String>,
    val headlineIsQuestion: Boolean,
    /** Pieza pagada o nota de prensa, con la marca que lo dice. */
    val paidOrPress: PaidMarker?,
    /** Agencias que firman o a las que se atribuye el texto (APA, dpa, EFE…). */
    val agencies: List<String>,
    /** El medio dice que corrigió o actualizó la pieza: la frase literal. */
    val correctionNote: String?,
    /** Todas las fechas completas del texto son de hace más de un año respecto a la publicación. */
    val oldDates: OldDates?,
    /** Publicada hace menos de [BREAKING_HOURS] horas. */
    val isBreaking: Boolean,
    val hasByline: Boolean,
    val isExcerpt: Boolean,
    /** Búsqueda inversa de la foto (enlaces que abre el usuario; Pulse no sube la foto). */
    val imageSearch: List<ImageSearchLink>
) {
    /** true si no hay nada que contar (texto vacío). */
    val isEmpty: Boolean
        get() = namedSourceSentences == 0 && anonymousSourceSentences.isEmpty() && quotes == 0 && figureSentences == 0 &&
            primarySources.isEmpty() && linkedSites.isEmpty() && headlineFiguresNotInBody.isEmpty() &&
            headlineNamesNotInBody.isEmpty() && !headlineIsQuestion && paidOrPress == null && agencies.isEmpty() &&
            correctionNote == null && oldDates == null && !isBreaking && imageSearch.isEmpty()
}

/** [linkedByArticle]: el propio artículo enlaza a esa web (mejor que la portada de la institución). */
data class PrimarySource(val name: String, val url: String, val linkedByArticle: Boolean = false)

data class LinkedSite(val host: String, val url: String)

enum class PaidKind { SPONSORED, PRESS_RELEASE }

data class PaidMarker(val kind: PaidKind, val evidence: String)

data class OldDates(val newestYear: Int, val publishedYear: Int)

data class ImageSearchLink(val name: String, val url: String)

object TextReports {

    const val MAX_EXAMPLES = 3
    const val BREAKING_HOURS = 2L

    /** Cuerpo mínimo para comparar titular y texto: con menos, el feed solo trae una entradilla. */
    private const val MIN_BODY_FOR_HEADLINE = 400

    fun analyze(
        title: String,
        body: String,
        url: String,
        author: String?,
        publishedAt: Long,
        isTruncated: Boolean,
        imageUrl: String?,
        nowMs: Long = System.currentTimeMillis()
    ): TextReport {
        val plain = plainText(body)
        val sentences = sentencesOf(plain)
        var named = 0
        val anonymous = mutableListOf<String>()
        var figureSentences = 0
        val figuresNoSource = mutableListOf<String>()
        var figuresNoSourceCount = 0
        val sourcedFlags = sentences.map { s ->
            val isAnon = anonymousSource.containsMatchIn(s)
            val isNamed = !isAnon && isNamedAttribution(s)
            if (isAnon) anonymous += s
            if (isNamed) named++
            isAnon || isNamed || dataSource.containsMatchIn(s) || primarySourceCatalog.any { it.pattern.containsMatchIn(s) }
        }
        sentences.forEachIndexed { i, s ->
            if (hasFigure(s)) {
                figureSentences++
                // Como hacen los verificadores, se mira el contexto: la fuente suele ir en la frase anterior.
                val sourced = sourcedFlags[i] || (i > 0 && sourcedFlags[i - 1])
                if (!sourced) {
                    figuresNoSourceCount++
                    if (figuresNoSource.size < MAX_EXAMPLES) figuresNoSource += s
                }
            }
        }
        val bodyFolded = GroundingChecker.fold(plain)
        val compareHeadline = !isTruncated && plain.length >= MIN_BODY_FOR_HEADLINE
        val headlineFigures = if (compareHeadline) headlineFiguresMissing(title, plain) else emptyList()
        val headlineNames = if (compareHeadline) headlineNamesMissing(title, bodyFolded) else emptyList()
        return TextReport(
            namedSourceSentences = named,
            anonymousSourceSentences = anonymous.distinct().take(MAX_EXAMPLES + 2),
            quotes = GroundingChecker.quotesIn(plain).size,
            figureSentences = figureSentences,
            figuresWithoutSource = figuresNoSource,
            figuresWithoutSourceCount = figuresNoSourceCount,
            primarySources = primarySourcesIn(plain, body),
            linkedSites = linkedSitesIn(body, url),
            headlineFiguresNotInBody = headlineFigures,
            headlineNamesNotInBody = headlineNames,
            headlineIsQuestion = title.trim().trimEnd('»', '"', '”', '“').endsWith("?"),
            paidOrPress = paidMarker(title, plain, url),
            agencies = agenciesIn(plain, author),
            correctionNote = correctionNoteIn(sentences),
            oldDates = oldDatesIn(plain, publishedAt),
            isBreaking = isBreaking(publishedAt, nowMs),
            hasByline = !author.isNullOrBlank(),
            isExcerpt = isTruncated,
            imageSearch = imageSearchLinks(imageUrl)
        )
    }

    // ── Texto ────────────────────────────────────────────────────────────────

    private val imageLink = Regex("""!\[[^\]]*]\([^)]*\)""")
    private val mdLink = Regex("""\[([^\]]*)]\((https?://[^)\s]+)[^)]*\)""")
    private val mdMarks = Regex("""(?m)^\s{0,3}(#{1,6}\s+|>\s?|[-*•]\s+)|\*\*|__|`""")

    /** El cuerpo sin la sintaxis Markdown: enlaces → su texto, sin imágenes ni marcas. */
    fun plainText(markdown: String): String = markdown
        .replace(imageLink, " ")
        .replace(mdLink) { it.groupValues[1] }
        .replace(mdMarks, "")
        .replace('\u00A0', ' ')

    private val sentenceEnd = Regex("""(?<=[.!?…])\s+(?=[\p{Lu}«"„“¿¡(\d])""")

    fun sentencesOf(plain: String): List<String> = plain.lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .flatMap { line -> line.split(sentenceEnd) }
        .map { it.trim() }
        .filter { it.count(Char::isLetter) >= 12 }

    // ── Fuentes ──────────────────────────────────────────────────────────────

    /** Atribución a alguien sin nombre, en es, de y en. Literal y conservador: mejor callar que acusar. */
    val anonymousSource = Regex(
        listOf(
            // es
            """fuentes (?:cercanas|próximas|proximas|conocedoras|consultadas|oficiales|policiales|gubernamentales|internas|del (?:gobierno|partido|ministerio|ejecutivo|equipo)|de (?:la|el) \p{L}+)""",
            """según (?:ha podido saber|ha sabido|informaciones|han informado fuentes|fuentes)""",
            """(?:personas|una persona) (?:cercanas?|conocedoras?|próximas?|al tanto)""",
            """(?:pidi[oó]|pidieron|prefiere|prefieren) (?:no ser identificad|mantener el anonimato|el anonimato)""",
            """bajo (?:condición de )?anonimato""",
            // de
            """aus (?:\p{L}+)?kreisen""",
            """laut (?:Insidern|Informationen|mehreren Quellen|einer Quelle|Quellen)""",
            """nach (?:\p{L}+ )?Informationen (?:von|des|der|aus)""",
            """informierte[nr]? Kreise""",
            """mit der (?:Sache|Angelegenheit|Sachlage) vertraute""",
            """hinter vorgehaltener Hand""",
            """(?:wie|so) es (?:aus \p{L}+ )?heißt""",
            """(?:ungenannte|anonyme)[nr]? (?:Quelle|Insider|Beamte|Mitarbeiter)""",
            // en
            """sources? (?:close to|familiar with|said|say|told|who)""",
            """(?:people|persons?|officials?) (?:familiar with|briefed on|with knowledge of)""",
            """(?:on|under) (?:the )?condition of anonymity""",
            """speaking anonymously""",
            """who (?:declined|asked) (?:not )?to be (?:named|identified)"""
        ).joinToString("|", prefix = "(?i)(?<![\\p{L}])(?:", postfix = ")")
    )

    /** Verbos y preposiciones de atribución; con un nombre en la frase cuentan como fuente con nombre. */
    private val attribution = Regex(
        "(?i)(?<![\\p{L}])(?:según|de acuerdo con|en palabras de|ha (?:dicho|explicado|asegurado|señalado|afirmado|declarado|indicado|anunciado|informado|confirmado)|" +
            "dijo|afirmó|declaró|aseguró|explicó|señaló|indicó|anunció|informó|confirmó|advirtió|criticó|denunció|" +
            "laut|zufolge|sagte|sagt|erklärte|betonte|meinte|kritisierte|bestätigte|kündigte|teilte|warnte|so (?=\\p{Lu})|" +
            "according to|said|says|told|stated|announced|confirmed|warned)(?![\\p{L}])"
    )

    private fun isNamedAttribution(sentence: String): Boolean {
        val quoted = GroundingChecker.quotesIn(sentence).isNotEmpty()
        if (!attribution.containsMatchIn(sentence) && !quoted) return false
        return GroundingChecker.namesIn(sentence).isNotEmpty()
    }

    /** «Datos de…», «laut Statistik…»: la cifra dice de dónde sale aunque no sea una persona. */
    private val dataSource = Regex(
        "(?i)(?:datos (?:de|del)|según (?:el|la|los|las) (?:informe|estudio|encuesta|estadística|registro|balance)|" +
            "fuente:|Quelle:|Daten (?:der|des|von)|laut (?:Statistik|Bericht|Studie|Umfrage|Erhebung)|" +
            "(?:report|study|survey|data) (?:by|from)|figures from)"
    )

    // ── Cifras ───────────────────────────────────────────────────────────────

    private val yearOnly = Regex("""^(?:19|20)\d\d$""")
    private val digitRun = Regex("""\d""")

    /** Una frase lleva cifra si tiene un número que no es solo un año ni una hora. */
    private fun hasFigure(sentence: String): Boolean {
        if (!digitRun.containsMatchIn(sentence)) return false
        val numbers = GroundingChecker.numbersIn(sentence)
        return numbers.any { n -> !yearOnly.matches(n) && !n.contains('h') && n.any(Char::isDigit) && n != "1" }
    }

    private fun headlineFiguresMissing(title: String, body: String): List<String> {
        val inBody = GroundingChecker.numbersIn(body)
        return GroundingChecker.numbersIn(title)
            .filter { it.any(Char::isDigit) && it !in inBody && !it.contains('h') }
            .filter { n -> GroundingChecker.canonicalNumber(n)?.let { it !in inBody } ?: true }
            .sorted()
            .take(MAX_EXAMPLES)
    }

    private fun headlineNamesMissing(title: String, bodyFolded: String): List<String> {
        val language = guessLanguage(title + " " + bodyFolded)
        return GroundingChecker.strongNamesIn(title, bodyFolded, language)
            .filter { name -> name.split(' ').none { part -> part.length >= 4 && bodyFolded.contains(part.take(5)) } }
            .take(MAX_EXAMPLES)
    }

    /** Idioma aproximado por palabras frecuentes; solo se usa para no mirar la mayúscula de cada sustantivo alemán. */
    fun guessLanguage(text: String): String {
        val words = Regex("""\p{L}+""").findAll(text.lowercase()).map { it.value }.toList()
        val de = words.count { it in setOf("der", "die", "das", "und", "nicht", "mit", "für", "ist", "auf", "sich") }
        val es = words.count { it in setOf("el", "la", "los", "las", "que", "del", "por", "para", "con", "una") }
        val en = words.count { it in setOf("the", "and", "of", "to", "is", "for", "with", "that", "on", "was") }
        return when (maxOf(de, es, en)) {
            0 -> "und"
            de -> "de"
            es -> "es"
            else -> "en"
        }
    }

    // ── Fuentes primarias y enlaces ──────────────────────────────────────────

    private class PrimaryEntry(val name: String, val url: String, val pattern: Regex)

    private fun entry(name: String, url: String, vararg aliases: String) = PrimaryEntry(
        name,
        url,
        Regex(aliases.joinToString("|", prefix = "(?<![\\p{L}\\d])(?:", postfix = ")(?![\\p{L}\\d])") { Regex.escape(it) })
    )

    /**
     * Instituciones que publican sus propios datos, con su web oficial (comprobadas a mano). Es una lista
     * cerrada, como los medios satíricos: se amplía en METODOLOGIA.md, nunca la decide la IA.
     * Las siglas van en mayúscula exacta para no confundirlas con palabras.
     */
    private val primarySourceCatalog = listOf(
        entry("INE", "https://www.ine.es", "INE", "Instituto Nacional de Estadística"),
        entry("CIS", "https://www.cis.es", "CIS", "Centro de Investigaciones Sociológicas"),
        entry("BOE", "https://www.boe.es", "BOE", "Boletín Oficial del Estado"),
        entry("Banco de España", "https://www.bde.es", "Banco de España"),
        entry("Congreso de los Diputados", "https://www.congreso.es", "Congreso de los Diputados"),
        entry("SEPE", "https://www.sepe.es", "SEPE"),
        entry("AEMET", "https://www.aemet.es", "AEMET", "Aemet"),
        entry("Statistik Austria", "https://www.statistik.at", "Statistik Austria"),
        entry("RIS", "https://www.ris.bka.gv.at", "Rechtsinformationssystem", "RIS", "Bundesgesetzblatt"),
        entry("Parlament Österreich", "https://www.parlament.gv.at", "Parlamentskorrespondenz", "Nationalrat", "Bundesrat"),
        entry("Rechnungshof", "https://www.rechnungshof.gv.at", "Rechnungshof", "Rechnungshofs", "RH-Bericht"),
        entry("WIFO", "https://www.wifo.ac.at", "WIFO", "Wifo"),
        entry("IHS", "https://www.ihs.ac.at", "IHS"),
        entry("AMS", "https://www.ams.at", "AMS", "Arbeitsmarktservice"),
        entry("OeNB", "https://www.oenb.at", "OeNB", "Nationalbank", "Oesterreichische Nationalbank"),
        entry("GeoSphere Austria", "https://www.geosphere.at", "GeoSphere", "ZAMG"),
        entry("Destatis", "https://www.destatis.de", "Destatis", "Statistisches Bundesamt", "Statistischen Bundesamt", "Statistischen Bundesamts"),
        entry("Eurostat", "https://ec.europa.eu/eurostat", "Eurostat"),
        entry("Eurobarómetro", "https://europa.eu/eurobarometer", "Eurobarómetro", "Eurobarometer"),
        entry("BCE", "https://www.ecb.europa.eu", "BCE", "EZB", "ECB", "Banco Central Europeo", "Europäische Zentralbank", "European Central Bank"),
        entry("OMS", "https://www.who.int", "OMS", "WHO", "Organización Mundial de la Salud", "Weltgesundheitsorganisation", "World Health Organization"),
        entry("FMI", "https://www.imf.org", "FMI", "IWF", "IMF", "Fondo Monetario Internacional", "Internationale Währungsfonds", "International Monetary Fund"),
        entry("OCDE", "https://www.oecd.org", "OCDE", "OECD"),
        entry("ONU", "https://www.un.org", "ONU", "UNO", "Naciones Unidas", "Vereinte Nationen", "Vereinten Nationen", "United Nations"),
        entry("Comisión Europea", "https://commission.europa.eu", "Comisión Europea", "EU-Kommission", "Europäische Kommission", "European Commission")
    )

    fun primarySourcesIn(plain: String, markdown: String = ""): List<PrimarySource> {
        val links = mdLink.findAll(markdown.replace(imageLink, " ")).map { it.groupValues[2] }.toList()
        return primarySourceCatalog.filter { it.pattern.containsMatchIn(plain) }
            .map { entry ->
                // Si el artículo enlaza a un documento de esa institución, se enseña ese enlace (rastrear al original).
                val own = links.firstOrNull { link -> belongsTo(link, entry.url) }
                PrimarySource(entry.name, own ?: entry.url, linkedByArticle = own != null)
            }
            .distinctBy { it.name }
    }

    fun linkedSitesIn(markdown: String, articleUrl: String): List<LinkedSite> {
        val own = hostOf(articleUrl)?.let(::baseDomain)
        return mdLink.findAll(markdown.replace(imageLink, " "))
            .mapNotNull { m ->
                val link = m.groupValues[2]
                val host = hostOf(link) ?: return@mapNotNull null
                if (own != null && baseDomain(host) == own) null else LinkedSite(host, link)
            }
            .distinctBy { it.host }
            .take(8)
            .toList()
    }

    /** true si [link] está en la web de [home] (mismo host o subdominio y, si [home] tiene ruta, bajo esa ruta). */
    private fun belongsTo(link: String, home: String): Boolean {
        val linkHost = hostOf(link) ?: return false
        val homeHost = hostOf(home) ?: return false
        if (linkHost != homeHost && !linkHost.endsWith(".$homeHost")) return false
        val homePath = runCatching { URI(home).path }.getOrNull().orEmpty().trimEnd('/')
        val linkPath = runCatching { URI(link.trim()).path }.getOrNull().orEmpty()
        return homePath.isEmpty() || linkPath.startsWith(homePath)
    }

    private fun hostOf(url: String): String? =
        runCatching { URI(url.trim()).host }.getOrNull()?.lowercase()?.removePrefix("www.")?.removePrefix("m.")

    /** «politik.orf.at» → «orf.at»; «bbc.co.uk» se queda igual. */
    fun baseDomain(host: String): String {
        val parts = host.split('.')
        if (parts.size <= 2) return host
        val secondLevel = parts[parts.size - 2]
        val keep = if (secondLevel in setOf("co", "com", "gv", "ac", "or", "org", "gob", "net") && parts.size >= 3) 3 else 2
        return parts.takeLast(keep).joinToString(".")
    }

    // ── Marcas de la pieza ───────────────────────────────────────────────────

    private val sponsoredText = Regex(
        "(?i)(?<![\\p{L}])(?:entgeltliche einschaltung|bezahlte anzeige|bezahlter inhalt|sponsored content|sponsored post|" +
            "paid content|paid post|advertorial|publirreportaje|contenido patrocinado|contenido de marca|" +
            "in kooperation mit|mit freundlicher unterstützung von|en colaboración con)(?![\\p{L}])"
    )
    private val sponsoredLabel = Regex("""(?i)^\s*\[?(?:anzeige|werbung|patrocinado|sponsored|promoted|publicidad)\]?\s*[:|·–—-]?\s*$""")
    private val sponsoredTitle = Regex("""(?i)^\s*\[?(?:anzeige|werbung|patrocinado|sponsored|promoted|publicidad)\]?\s*[:|·–—-]""")
    private val sponsoredPath = Regex("""(?i)/(?:sponsored|patrocinado|contenido-patrocinado|anzeige|advertorial|brandstudio|brand-?content|promotion|publirreportaje|branded)(?:/|$|-)""")
    private val pressHosts = setOf("ots.at", "presseportal.de", "prnewswire.com", "businesswire.com", "globenewswire.com")
    private val pressText = Regex(
        "(?i)(?<![\\p{L}])(?:rückfragehinweis|rückfragen & kontakt|pressemitteilung|presseaussendung|nota de prensa|" +
            "comunicado de prensa|press release|ots-originaltext)(?![\\p{L}])"
    )

    fun paidMarker(title: String, plain: String, url: String): PaidMarker? {
        val host = hostOf(url)
        val path = runCatching { URI(url.trim()).path }.getOrNull().orEmpty()
        sponsoredTitle.find(title)?.let { return PaidMarker(PaidKind.SPONSORED, title.trim()) }
        sponsoredPath.find(path)?.let { return PaidMarker(PaidKind.SPONSORED, url.trim()) }
        plain.lines().firstOrNull { sponsoredLabel.matches(it) }?.let { return PaidMarker(PaidKind.SPONSORED, it.trim()) }
        sponsoredText.find(plain)?.let { return PaidMarker(PaidKind.SPONSORED, sentenceAround(plain, it.range)) }
        if (host != null && pressHosts.any { host == it || host.endsWith(".$it") }) return PaidMarker(PaidKind.PRESS_RELEASE, host)
        pressText.find(plain)?.let { return PaidMarker(PaidKind.PRESS_RELEASE, sentenceAround(plain, it.range)) }
        return null
    }

    /** Firmas de agencia al principio o al final del texto, o en el autor. */
    private val agencyNames = listOf(
        "APA" to Regex("""(?<![\p{L}])APA(?![\p{L}])"""),
        "dpa" to Regex("""(?<![\p{L}])(?:dpa|DPA)(?![\p{L}])"""),
        "EFE" to Regex("""(?<![\p{L}])EFE(?![\p{L}])"""),
        "Europa Press" to Regex("""(?<![\p{L}])Europa Press(?![\p{L}])"""),
        "AFP" to Regex("""(?<![\p{L}])AFP(?![\p{L}])"""),
        "Reuters" to Regex("""(?<![\p{L}])Reuters(?![\p{L}])"""),
        "AP" to Regex("""\(AP\)|(?<![\p{L}])AP/|/AP(?![\p{L}])"""),
        "ANSA" to Regex("""(?<![\p{L}])ANSA(?![\p{L}])"""),
        "KNA" to Regex("""(?<![\p{L}])KNA(?![\p{L}])"""),
        "SDA" to Regex("""(?<![\p{L}])(?:SDA|Keystone-SDA)(?![\p{L}])""")
    )
    private val genericAgencies = Regex("""(?i)(?<![\p{L}])(?:agencias|agenturen|agencies)(?![\p{L}])""")

    fun agenciesIn(plain: String, author: String?): List<String> {
        val edges = plain.take(240) + "\n" + plain.takeLast(240) + "\n" + author.orEmpty()
        val found = agencyNames.filter { (_, pattern) -> pattern.containsMatchIn(edges) }.map { it.first }
        return if (found.isEmpty() && genericAgencies.containsMatchIn(edges)) listOf("agencias") else found
    }

    private val correctionMarker = Regex(
        "(?i)(?<![\\p{L}])(?:fe de errores|rectificación|nota de la redacción|este artículo (?:ha sido|fue) (?:actualizado|corregido|modificado)|" +
            "en una versión anterior|corrección:|actualización:|korrektur|richtigstellung|berichtigung|anmerkung der redaktion|" +
            "in einer früheren version|dieser artikel wurde (?:aktualisiert|korrigiert)|correction:|clarification:|editor's note|" +
            "this (?:article|story) (?:has been|was) (?:updated|corrected|amended)|an earlier version of this)"
    )

    /** Frase de [plain] en la que el medio dice que corrigió o actualizó la pieza. */
    fun correctionNoteIn(plain: String): String? = correctionNoteIn(sentencesOf(plain))

    private fun correctionNoteIn(sentences: List<String>): String? =
        sentences.firstOrNull { correctionMarker.containsMatchIn(it) }?.take(280)

    // ── Fechas ───────────────────────────────────────────────────────────────

    private val monthNames = mapOf(
        "enero" to 1, "febrero" to 2, "marzo" to 3, "abril" to 4, "mayo" to 5, "junio" to 6, "julio" to 7,
        "agosto" to 8, "septiembre" to 9, "setiembre" to 9, "octubre" to 10, "noviembre" to 11, "diciembre" to 12,
        "januar" to 1, "jänner" to 1, "jaenner" to 1, "februar" to 2, "feber" to 2, "märz" to 3, "maerz" to 3, "april" to 4,
        "mai" to 5, "juni" to 6, "juli" to 7, "august" to 8, "oktober" to 10, "dezember" to 12,
        "january" to 1, "february" to 2, "march" to 3, "may" to 5, "june" to 6, "july" to 7, "october" to 10, "december" to 12,
        "september" to 9, "november" to 11
    )
    private val monthAlternation = monthNames.keys.sortedByDescending { it.length }.joinToString("|")
    private val dateDayMonthYear = Regex("""(?i)(?<!\d)(\d{1,2})\.?\s+(?:de\s+)?($monthAlternation)\s+(?:de\s+|del\s+)?((?:19|20)\d\d)(?!\d)""")
    private val dateMonthDayYear = Regex("""(?i)(?<![\p{L}])($monthAlternation)\s+(\d{1,2}),?\s+((?:19|20)\d\d)(?!\d)""")
    private val dateNumeric = Regex("""(?<![\d.])(\d{1,2})[./](\d{1,2})[./]((?:19|20)\d\d)(?![\d.])""")

    /** Fechas completas (día, mes y año) que aparecen en el texto. */
    fun fullDatesIn(plain: String): List<LocalDate> {
        val dates = mutableListOf<LocalDate>()
        dateDayMonthYear.findAll(plain).forEach { m ->
            date(m.groupValues[3], monthNames[m.groupValues[2].lowercase()], m.groupValues[1])?.let(dates::add)
        }
        dateMonthDayYear.findAll(plain).forEach { m ->
            date(m.groupValues[3], monthNames[m.groupValues[1].lowercase()], m.groupValues[2])?.let(dates::add)
        }
        dateNumeric.findAll(plain).forEach { m ->
            date(m.groupValues[3], m.groupValues[2].toIntOrNull(), m.groupValues[1])?.let(dates::add)
        }
        return dates
    }

    private fun date(year: String, month: Int?, day: String): LocalDate? =
        if (month == null) null else runCatching { LocalDate.of(year.toInt(), month, day.toInt()) }.getOrNull()

    /**
     * Posible noticia antigua publicada de nuevo: al menos dos fechas completas en el texto y todas de más
     * de un año antes de la publicación. Es prudente a propósito (un repaso histórico también lo cumple):
     * la app lo dice como dato, no como acusación.
     */
    fun oldDatesIn(plain: String, publishedAt: Long): OldDates? {
        if (publishedAt <= 0) return null
        val published = Instant.ofEpochMilli(publishedAt).atOffset(ZoneOffset.UTC).toLocalDate()
        val dates = fullDatesIn(plain)
        if (dates.size < 2) return null
        val newest = dates.max()
        return if (ChronoUnit.DAYS.between(newest, published) > 365) OldDates(newest.year, published.year) else null
    }

    fun isBreaking(publishedAt: Long, nowMs: Long): Boolean {
        if (publishedAt <= 0) return false
        val age = nowMs - publishedAt
        return age in 0 until BREAKING_HOURS * 60 * 60 * 1000
    }

    // ── Foto ─────────────────────────────────────────────────────────────────

    /** Buscadores que aceptan la dirección de una foto; se abren en el navegador, Pulse no sube nada. */
    fun imageSearchLinks(imageUrl: String?): List<ImageSearchLink> {
        val clean = imageUrl?.trim().orEmpty()
        if (!clean.startsWith("https://") && !clean.startsWith("http://")) return emptyList()
        val enc = URLEncoder.encode(clean, Charsets.UTF_8.name())
        return listOf(
            ImageSearchLink("Google Lens", "https://lens.google.com/uploadbyurl?url=$enc"),
            ImageSearchLink("TinEye", "https://tineye.com/search?url=$enc"),
            ImageSearchLink("Bing", "https://www.bing.com/images/search?view=detailv2&iss=sbi&q=imgurl:$enc")
        )
    }

    private fun sentenceAround(text: String, range: IntRange): String {
        val start = text.lastIndexOfAny(charArrayOf('.', '\n', '!', '?'), range.first).let { if (it < 0) 0 else it + 1 }
        val endIdx = text.indexOfAny(charArrayOf('.', '\n', '!', '?'), range.last).let { if (it < 0) text.length else it + 1 }
        return text.substring(start, endIdx).trim().take(240)
    }
}
