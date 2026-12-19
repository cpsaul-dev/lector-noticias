package dev.cpsaul.noticias.learning.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class WordInsightsAndDrillsTest {

    // --- Pistas del reverso ---

    @Test
    fun genderHintOnlyWhenItAgreesOrIsAKnownException() {
        val ung = GenderHints.hintFor("Regierung", GrammaticalGender.FEMININE)!!
        assertEquals("ung", ung.first.suffix)
        assertFalse(ung.second)
        // «-nis» es casi siempre das: «die Erlaubnis» es una excepción que vale la pena decir
        val nis = GenderHints.hintFor("Erlaubnis", GrammaticalGender.FEMININE)!!
        assertTrue(nis.second)
        // «-ung» siempre es die: si el dato dice otra cosa, mejor no decir nada
        assertNull(GenderHints.hintFor("Regierung", GrammaticalGender.MASCULINE))
        assertNull(GenderHints.hintFor("Ring", GrammaticalGender.MASCULINE))
        assertNull(GenderHints.hintFor("Haus", GrammaticalGender.NEUTER))
        assertNull(GenderHints.hintFor("Regierung", null))
        assertEquals("ismus", GenderHints.ruleFor("Populismus")!!.suffix)
        assertEquals("schaft", GenderHints.ruleFor("Wirtschaft")!!.suffix)
    }

    @Test
    fun compoundsSplitOnlyWithYourWords() {
        val known = listOf("Bund", "Regierung", "Plan", "fahren", "Haus", "Kanzler", "Amt", "Wahl", "Kampf")
        assertEquals(listOf("Bund", "Regierung"), CompoundSplitter.split("Bundesregierung", known))
        assertEquals(listOf("fahren", "Plan"), CompoundSplitter.split("Fahrplan", known))
        assertEquals(listOf("Kanzler", "Amt"), CompoundSplitter.split("Kanzleramt", known))
        assertEquals(listOf("Wahl", "Kampf"), CompoundSplitter.split("Wahlkampf", known))
        assertNull(CompoundSplitter.split("Regierung", known))
        assertNull(CompoundSplitter.split("Krankenhaus", known))
        assertNull(CompoundSplitter.split("Bundesregierung", listOf("Bundesregierung")))
    }

    @Test
    fun compoundOfThreeParts() {
        val known = listOf("Bund", "Kanzler", "Amt")
        assertEquals(listOf("Bund", "Kanzler", "Amt"), CompoundSplitter.split("Bundeskanzleramt", known))
    }

    @Test
    fun falseFriendsAndAustrianForms() {
        assertEquals("estantería", FalseFriends.forSpanish("Regal")!!.second)
        assertEquals("grupo parlamentario", FalseFriends.forSpanish("Fraktion")!!.second)
        assertNull(FalseFriends.forSpanish("Regierung"))
        assertEquals("Januar", AustrianStandard.germanyForm("Jänner"))
        assertEquals("Tomate", AustrianStandard.germanyForm(" Paradeiser "))
        assertNull(AustrianStandard.germanyForm("Januar"))
    }

    // --- «Formas»: plural y caso ---

    private fun word(lemma: String, pos: String, grammar: Map<String, String>, sentence: String) =
        FormsQuiz.Word("id-$lemma", lemma, lemma, pos, grammar, sentence)

    @Test
    fun pluralResolvesTheUsualNotations() {
        assertEquals("Regierungen", FormsQuiz.resolvePlural("Regierung", "-en"))
        assertEquals("Regierungen", FormsQuiz.resolvePlural("Regierung", "die Regierungen"))
        assertEquals("Lehrer", FormsQuiz.resolvePlural("Lehrer", "-"))
        assertEquals("Väter", FormsQuiz.resolvePlural("Vater", "¨-"))
        assertEquals("Häuser", FormsQuiz.resolvePlural("Haus", "¨-er"))
        assertEquals("Häuser", FormsQuiz.resolvePlural("Haus", "Häuser"))
        assertNull(FormsQuiz.resolvePlural("Haus", ""))
        assertNull(FormsQuiz.resolvePlural("Haus", "Häuser / Hause"))
        assertEquals("Bäume", FormsQuiz.umlaut("Baum")?.plus("e"))
        assertEquals("Häuser", FormsQuiz.umlaut("Haus")?.plus("er"))
    }

    @Test
    fun pluralQuestionHasFourDistinctOptionsAndTheRule() {
        val w = word("Regierung", "noun", mapOf("article" to "die", "plural" to "-en"), "Die Regierung tagt.")
        val item = FormsQuiz.itemsFor(w).first { it.kind == FormsQuiz.Kind.PLURAL }
        assertEquals(4, item.options.distinct().size)
        assertEquals("die Regierungen", item.options[item.correctIndex])
        assertEquals("die Regierung · die Regierungen", item.answerLine)
        assertEquals(FormsQuiz.RuleKind.PLURAL_EN, item.rule!!.kind)
        assertTrue(item.options.all { it.length <= 32 })
    }

    @Test
    fun articleQuestionCarriesTheSuffixRule() {
        val w = word("Regierung", "noun", mapOf("article" to "die"), "Die Regierung tagt.")
        val item = FormsQuiz.itemFor(w)!!
        assertEquals(FormsQuiz.RuleKind.GENDER_SUFFIX, item.rule!!.kind)
        assertEquals("ung", item.rule!!.suffix)
        val aux = FormsQuiz.itemFor(word("ankommen", "verb", mapOf("auxiliary" to "sein"), "Er wird ankommen."))!!
        assertEquals(FormsQuiz.RuleKind.AUX_SEIN, aux.rule!!.kind)
    }

    @Test
    fun caseQuestionOnlyWithAClearCase() {
        assertEquals(1, FormsQuiz.caseIndex("+ Dativ"))
        assertEquals(0, FormsQuiz.caseIndex("auf + Akk."))
        assertEquals(2, FormsQuiz.caseIndex("+ Genitiv"))
        assertEquals(3, FormsQuiz.caseIndex("Akkusativ (wohin) o Dativ (wo)"))
        assertEquals(1, FormsQuiz.caseIndex("dative"))
        assertNull(FormsQuiz.caseIndex("Nominativ"))
        assertNull(FormsQuiz.caseIndex(""))
        val item = FormsQuiz.itemsFor(word("helfen", "verb", mapOf("governs" to "+ Dativ"), "Wir helfen den Leuten."))
            .first { it.kind == FormsQuiz.Kind.CASE }
        assertEquals(FormsQuiz.CASES, item.options)
        assertEquals(1, item.correctIndex)
        assertEquals("helfen + Dativ", item.answerLine)
    }

    // --- Números ---

    @Test
    fun germanNumbersInWords() {
        assertEquals("dreiundzwanzig", GermanNumbers.toWords(23))
        assertEquals("einundzwanzig", GermanNumbers.toWords(21))
        assertEquals("einhunderteins", GermanNumbers.toWords(101))
        assertEquals("siebzehn", GermanNumbers.toWords(17))
        assertEquals("zweitausendvierundzwanzig", GermanNumbers.toWords(2024, year = true))
        assertEquals("neunzehnhundertachtundneunzig", GermanNumbers.toWords(1998, year = true))
        assertEquals("eintausendneunhundertachtundneunzig", GermanNumbers.toWords(1998))
        assertEquals("zwölftausendfünfhundert", GermanNumbers.toWords(12_500))
        assertEquals("eine Million zweihunderttausend", GermanNumbers.toWords(1_200_000))
        assertEquals("drei Millionen", GermanNumbers.toWords(3_000_000))
        assertEquals("12.500", GermanNumbers.digits(12_500))
    }

    @Test
    fun numberDrillUsesRealConfusions() {
        val item = NumberDrill.itemFor(23, Random(3))
        assertEquals(4, item.options.distinct().size)
        assertTrue(32L in item.options)
        assertEquals(23L, item.options[item.correctIndex])
        val year = NumberDrill.itemFor(2024, Random(3))
        assertTrue(year.isYear)
        assertTrue(year.optionLabels.contains("2024"))
        assertEquals(listOf(1500L, 12500L, 2024L), NumberDrill.numbersIn(listOf("1.500 Menschen, 12.500 Euro im Jahr 2024, Punkt 3,5 und 7")))
        val round = NumberDrill.build(listOf(48L), Random(1))
        assertEquals(NumberDrill.ROUND_SIZE, round.size)
        assertTrue(round.any { it.value == 48L })
    }

    // --- Ordena la frase ---

    @Test
    fun wordOrderKeepsArticlesWithTheirNoun() {
        val (pieces, end) = WordOrder.piecesOf("Die Regierung hat am Montag ein neues Gesetz beschlossen.")!!
        assertEquals(".", end)
        assertEquals(listOf("Die Regierung", "hat", "am Montag", "ein neues", "Gesetz", "beschlossen"), pieces)
        assertNull(WordOrder.piecesOf("Zu kurz hier."))
        assertNull(WordOrder.piecesOf("Er sagte: „Wir kommen morgen sicher wieder zurück.“"))
    }

    @Test
    fun wordOrderShufflesAndChecks() {
        val item = WordOrder.itemFor("v", "Die Regierung hat am Montag ein neues Gesetz beschlossen.", Random(2))!!
        assertFalse(item.shuffled == item.pieces.indices.toList())
        assertTrue(item.isCorrect(item.pieces.indices.toList()))
        assertFalse(item.isCorrect(item.shuffled))
        val round = WordOrder.build(
            listOf("a" to "Die Regierung hat am Montag ein neues Gesetz beschlossen.", "b" to "Kurz."),
            Random(1)
        )
        assertEquals(1, round.size)
        assertNotNull(round.first())
    }

    @Test
    fun wordOrderNeverMoreThanSixPieces() {
        val (pieces, _) = WordOrder.piecesOf("Gestern haben viele Menschen in Wien lange gegen hohe Mieten und Preise protestiert.")!!
        assertTrue(pieces.size in 4..6)
    }
}
