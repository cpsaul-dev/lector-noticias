package dev.cpsaul.noticias.learning.model

import dev.cpsaul.conectoria.Origin

enum class CefrLevel(val label: String) {
    A1("A1"),
    A2("A2"),
    B1("B1"),
    B2("B2"),
    C1("C1"),
    C2("C2")
}

enum class ArticleVersionType {
    ORIGINAL,
    TRANSLATED,
    ADAPTED
}

enum class BimodalMode {
    OFF,
    M1_SUBTITLED,
    M2_CAPTIONED,
    M3_REVERSED,
    M4_BOTH,
    M5_ALTERNATING
}

enum class VocabState {
    UNKNOWN,
    ENCOUNTERED,
    LEARNING,
    CONSOLIDATED
}

enum class FsrsRating(val value: Int) {
    AGAIN(1),
    HARD(2),
    GOOD(3),
    EASY(4)
}

data class AlignedSentence(
    val id: String,
    val text: String,
    val sourceRefs: List<String>
)

data class VariantParagraph(
    val id: String,
    val text: String,
    val sourceParagraphIndices: List<Int>
)

data class ArticleVariantContent(
    val title: String,
    val estimatedCefr: String,
    val targetLanguage: String,
    val versionType: ArticleVersionType,
    val sentences: List<AlignedSentence>,
    val paragraphs: List<VariantParagraph>,
    val modelId: String?,
    val origin: Origin
)

data class LexicalLookupResult(
    val selectedText: String,
    val spanStart: Int,
    val spanEnd: Int,
    val lemma: String,
    val contextualTranslation: String,
    val partOfSpeech: String,
    val grammarFeatures: Map<String, String> = emptyMap(),
    val exampleSentence: String = "",
    val alternatives: List<String> = emptyList(),
    val ambiguityNote: String? = null,
    val senseKey: String = ""
)

data class SentenceAnalysisResult(
    val originalSentence: String,
    val translation: String,
    val grammarExplanation: String,
    val idiomNote: String? = null
)

data class ComprehensionQuestion(
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val evidenceSpan: String,
    val paragraphRef: String? = null
)

data class TextSpan(
    val start: Int,
    val end: Int,
    val text: String
)

data class LexicalCoverageEstimate(
    val totalRunningWords: Int,
    val knownOrFrequentCount: Int,
    val coveragePercentLow: Int,
    val coveragePercentHigh: Int,
    val lemmatisedCount: Int
)
