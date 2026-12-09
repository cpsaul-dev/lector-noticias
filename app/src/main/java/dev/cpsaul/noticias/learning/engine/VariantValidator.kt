package dev.cpsaul.noticias.learning.engine

import dev.cpsaul.conectoria.Origin
import dev.cpsaul.noticias.learning.model.AlignedSentence
import dev.cpsaul.noticias.learning.model.ArticleVariantContent
import dev.cpsaul.noticias.learning.model.ArticleVersionType
import dev.cpsaul.noticias.learning.model.ComprehensionQuestion
import dev.cpsaul.noticias.learning.model.VariantParagraph
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

sealed class VariantValidationResult {
    data class Valid(val content: ArticleVariantContent) : VariantValidationResult()
    data class Invalid(val reason: String) : VariantValidationResult()
}

/**
 * Validación determinista previa a mostrar variantes traducidas/adaptadas y preguntas de comprensión (§4, §13b, §14).
 */
object VariantValidator {
    private val allowedRootKeys = setOf("title", "estimatedCefr", "sentences", "paragraphs")
    private val allowedSentenceKeys = setOf("id", "text", "sourceRefs")
    private val allowedParagraphKeys = setOf("id", "text", "sourceParagraphIndices")
    private val numericRegex = Regex("""\d+(?:[.,]\d+)?%?""")

    fun parseAndValidateVariant(
        rawJson: String,
        sourceParagraphs: List<String>,
        sourceSentenceIds: List<String>,
        targetLanguage: String,
        versionType: ArticleVersionType,
        modelId: String?,
        origin: Origin
    ): VariantValidationResult {
        val json = runCatching { JSONObject(extractJsonObject(rawJson)) }.getOrNull()
            ?: return VariantValidationResult.Invalid("JSON inválido")

        val unknownRoot = json.keys().asSequence().filter { it !in allowedRootKeys }.toList()
        if (unknownRoot.isNotEmpty()) {
            return VariantValidationResult.Invalid("Campos no permitidos: ${unknownRoot.joinToString()}")
        }

        val title = json.optString("title").trim()
        if (title.isBlank()) return VariantValidationResult.Invalid("Falta el título")
        val estimatedCefr = json.optString("estimatedCefr", "B1").trim().ifBlank { "B1" }

        val sentencesArr = json.optJSONArray("sentences")
            ?: return VariantValidationResult.Invalid("Falta sentences[]")
        val sentences = mutableListOf<AlignedSentence>()
        val coveredSourceSentences = mutableSetOf<String>()
        for (i in 0 until sentencesArr.length()) {
            val obj = sentencesArr.optJSONObject(i)
                ?: return VariantValidationResult.Invalid("Elemento inválido en sentences[$i]")
            val unknownS = obj.keys().asSequence().filter { it !in allowedSentenceKeys }.toList()
            if (unknownS.isNotEmpty()) {
                return VariantValidationResult.Invalid("Campos extra en sentences[$i]")
            }
            val id = obj.optString("id").trim()
            val text = obj.optString("text").trim()
            val refsArr = obj.optJSONArray("sourceRefs")
            if (id.isBlank() || text.isBlank() || refsArr == null || refsArr.length() == 0) {
                return VariantValidationResult.Invalid("Alineación incompleta en sentences[$i]")
            }
            val refs = (0 until refsArr.length()).mapNotNull { j ->
                refsArr.optString(j).takeIf { it.isNotBlank() }
            }
            if (refs.isEmpty()) {
                return VariantValidationResult.Invalid("sourceRefs vacío en sentences[$i]")
            }
            coveredSourceSentences.addAll(refs)
            sentences += AlignedSentence(id = id, text = text, sourceRefs = refs)
        }
        if (sentences.isEmpty()) {
            return VariantValidationResult.Invalid("sentences[] vacío")
        }
        if (sourceSentenceIds.isNotEmpty() && !sourceSentenceIds.all { it in coveredSourceSentences }) {
            return VariantValidationResult.Invalid("Faltan frases fuente en la alineación")
        }

        val paragraphsArr = json.optJSONArray("paragraphs")
            ?: return VariantValidationResult.Invalid("Falta paragraphs[]")
        val paragraphs = mutableListOf<VariantParagraph>()
        val coveredParagraphs = mutableSetOf<Int>()
        for (i in 0 until paragraphsArr.length()) {
            val obj = paragraphsArr.optJSONObject(i)
                ?: return VariantValidationResult.Invalid("Elemento inválido en paragraphs[$i]")
            val unknownP = obj.keys().asSequence().filter { it !in allowedParagraphKeys }.toList()
            if (unknownP.isNotEmpty()) {
                return VariantValidationResult.Invalid("Campos extra en paragraphs[$i]")
            }
            val id = obj.optString("id").trim()
            val text = obj.optString("text").trim()
            val idxArr = obj.optJSONArray("sourceParagraphIndices")
            if (id.isBlank() || text.isBlank() || idxArr == null || idxArr.length() == 0) {
                return VariantValidationResult.Invalid("Referencia de párrafo faltante en paragraphs[$i]")
            }
            val indices = (0 until idxArr.length()).map { idxArr.getInt(it) }
            if (indices.any { it < 0 || it >= sourceParagraphs.size }) {
                return VariantValidationResult.Invalid("Índice de párrafo fuera de rango")
            }
            coveredParagraphs.addAll(indices)
            paragraphs += VariantParagraph(id = id, text = text, sourceParagraphIndices = indices)
        }
        if (paragraphs.isEmpty() || coveredParagraphs.size < sourceParagraphs.size) {
            return VariantValidationResult.Invalid("Faltan párrafos de la fuente")
        }

        val sourceFull = sourceParagraphs.joinToString("\n")
        val outputFull = paragraphs.joinToString("\n") { it.text }

        // Traducción: fiel al artículo, sin perder cifras (escritas como sea: «09.12.» = «9 de diciembre»).
        if (versionType == ArticleVersionType.TRANSLATED &&
            !dev.cpsaul.noticias.ai.GroundingChecker.keepsNumbers(sourceFull, outputFull)
        ) {
            return VariantValidationResult.Invalid("Faltan cifras numéricas de la fuente")
        }

        // 1.13.2 (Saúl, 2026-12-09): traducir no es verificar. La versión traducida tiene que ser fiel al
        // artículo y enseñarse entera: no pasa por las comprobaciones contra invenciones (cifras, nombres,
        // etiquetas), que tomaban exónimos («Mecklemburgo-Pomerania Occidental») o fechas escritas con
        // letra por datos inventados y la descartaban. Solo las adaptaciones (ADAPTED) las pasan; a la traducción
        // solo se le pide no perder cifras (arriba).
        if (versionType != ArticleVersionType.TRANSLATED) {
            // Preservación de cifras, fechas y porcentajes
            val sourceNumbers = extractNormalizedNumbers(sourceFull)
            val outputNumbers = extractNormalizedNumbers(outputFull)
            if (!sourceNumbers.all { it in outputNumbers }) {
                return VariantValidationResult.Invalid("Faltan cifras numéricas de la fuente")
            }
            // P0 (1.8.0): y al revés, la versión adaptada no puede traer cifras que no estaban en la fuente.
            val sourceAll = dev.cpsaul.noticias.ai.GroundingChecker.numbersIn(sourceFull)
            val added = dev.cpsaul.noticias.ai.GroundingChecker.numbersIn(outputFull.replace(Regex("""\p{L}+"""), " "))
                .filterNot { it in sourceAll }
            if (added.isNotEmpty()) {
                return VariantValidationResult.Invalid("Cifras que no están en la fuente: ${added.joinToString()}")
            }

            // 1.8.1: tampoco nombres, siglas, etiquetas ni valoraciones que no están en la fuente
            // («Bundeskanzler Christian Stocker (ÖVP)» en una adaptación de un texto que no los nombra).
            val sourceLanguage = UnicodeTextTokenizer.detectLanguage(sourceFull)
            val grounding = dev.cpsaul.noticias.ai.GroundingChecker.check(
                output = outputFull,
                sources = listOf(sourceFull),
                checkNames = dev.cpsaul.noticias.ai.GroundingChecker.namesComparable(targetLanguage, sourceLanguage),
                outputLanguage = targetLanguage,
                checkQuotes = false
            )
            val addedNames = grounding.unsupportedNames + grounding.unsupportedLabels
            if (addedNames.isNotEmpty()) {
                return VariantValidationResult.Invalid("Nombres o etiquetas que no están en la fuente: ${addedNames.joinToString()}")
            }
        }

        // Límites de proporción de longitud
        val ratio = outputFull.length.toDouble() / sourceFull.length.coerceAtLeast(1).toDouble()
        if (ratio < 0.30 || ratio > 3.2) {
            return VariantValidationResult.Invalid("Proporción de longitud anómala ($ratio)")
        }

        // Idioma detectado debe coincidir con targetLanguage (cuando el detector tiene suficiente señal)
        val detected = UnicodeTextTokenizer.detectLanguage(outputFull)
        if (detected != "unknown" && !detected.equals(targetLanguage, ignoreCase = true)) {
            return VariantValidationResult.Invalid("Idioma de salida ($detected) distinto al objetivo ($targetLanguage)")
        }

        return VariantValidationResult.Valid(
            ArticleVariantContent(
                title = title,
                estimatedCefr = estimatedCefr,
                targetLanguage = targetLanguage,
                versionType = versionType,
                sentences = sentences,
                paragraphs = paragraphs,
                modelId = modelId,
                origin = origin
            )
        )
    }

    /**
     * Una pregunta de comprensión vale si su prueba está en el artículo: una cita literal o, para
     * preguntas en otro idioma, una referencia a un párrafo. 1.8.1: además, las cifras de la respuesta
     * correcta tienen que estar en esa prueba, y sus siglas y nombres que no se traducen, también
     * (antes «evidenceSpan: "p1"» dejaba pasar cualquier respuesta).
     */
    fun verifyComprehensionQuestion(
        question: ComprehensionQuestion,
        sourceArticleText: String,
        /** Idioma de las opciones: en alemán no se mira la primera palabra (todos los sustantivos van en mayúscula). */
        answerLanguage: String? = null
    ): Boolean {
        if (question.options.size < 2 || question.correctIndex !in question.options.indices) {
            return false
        }
        val paragraphs = sourceArticleText
            .split(Regex("""\n\s*\n+"""))
            .map { it.trim() }
            .filter { it.isNotBlank() }

        val span = question.evidenceSpan.trim()
        val cleanSource = sourceArticleText.replace(Regex("""\s+"""), " ")
        val cleanSpan = span.replace(Regex("""\s+"""), " ")
        val evidence: String? = when {
            span.length >= 12 && cleanSource.contains(cleanSpan, ignoreCase = true) -> cleanSpan
            else -> {
                val ref = question.paragraphRef?.trim().orEmpty().takeIf { isValidParagraphRef(it, paragraphs.size) }
                    ?: span.takeIf { isValidParagraphRef(it, paragraphs.size) }
                ref?.let { paragraphFor(it, paragraphs) }
            }
        }
        if (evidence == null) return false
        val answer = question.options[question.correctIndex]
        val answerNumbers = dev.cpsaul.noticias.ai.GroundingChecker.numbersIn(answer.replace(Regex("""\p{L}+"""), " "))
        val evidenceNumbers = dev.cpsaul.noticias.ai.GroundingChecker.numbersIn(evidence)
        if (!answerNumbers.all { it in evidenceNumbers }) return false
        val names = dev.cpsaul.noticias.ai.GroundingChecker.strongNamesIn(
            answer,
            dev.cpsaul.noticias.ai.GroundingChecker.fold(sourceArticleText),
            outputLanguage = answerLanguage
        )
        return names.isEmpty()
    }

    /** El párrafo al que apunta «p_0», «p1», «§2», «párrafo 2»…: como el índice puede contar desde 0 o desde 1, valen los dos. */
    private fun paragraphFor(ref: String, paragraphs: List<String>): String? {
        val idx = Regex("""(\d+)""").find(ref)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return listOf(idx, idx - 1).filter { it in paragraphs.indices }.distinct()
            .takeIf { it.isNotEmpty() }?.joinToString("\n") { paragraphs[it] }
    }

    private fun isValidParagraphRef(ref: String, paragraphCount: Int): Boolean {
        if (paragraphCount <= 0 || ref.isBlank()) return false
        val pUnderscore = Regex("""^(?:p_|p|§|p[aá]rr(?:afo)?\s*|paragraph\s*)(\d+)$""", RegexOption.IGNORE_CASE)
            .matchEntire(ref.trim())
        if (pUnderscore != null) {
            val idx = pUnderscore.groupValues[1].toIntOrNull() ?: return false
            // Acepta índice 0-based (0..count-1) o 1-based (1..count)
            return idx in 0 until paragraphCount || idx in 1..paragraphCount
        }
        val plainInt = ref.trim().toIntOrNull()
        return plainInt != null && (plainInt in 0 until paragraphCount || plainInt in 1..paragraphCount)
    }

    fun extractNormalizedNumbers(text: String): Set<String> =
        numericRegex.findAll(text)
            .map { it.value.replace(',', '.').removeSuffix("%") }
            .toSet()

    fun generateDeterministicCloze(sentence: String, targetWord: String): String {
        val regex = Regex("""\b${Regex.escape(targetWord)}\b""", RegexOption.IGNORE_CASE)
        return if (regex.containsMatchIn(sentence)) {
            sentence.replaceFirst(regex, "_____")
        } else {
            val idx = sentence.indexOf(targetWord, ignoreCase = true)
            if (idx >= 0) sentence.replaceRange(idx, idx + targetWord.length, "_____") else "$sentence (_____)"
        }
    }

    fun isAnswerEquivalent(expected: String, actual: String): Boolean {
        val a = normalizeAnswer(expected)
        val b = normalizeAnswer(actual)
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        return a.length >= 5 && levenshtein(a, b) <= 1
    }

    private fun normalizeAnswer(raw: String): String =
        Normalizer.normalize(raw.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .replace(Regex("""\s+"""), " ")

    private fun levenshtein(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + cost)
                prev = temp
            }
        }
        return dp[b.length]
    }

    private fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        return if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
    }
}
