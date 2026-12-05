package dev.cpsaul.noticias.robolectric

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.cpsaul.conectoria.Origin
import dev.cpsaul.noticias.ai.NewsAiRules
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.learning.ai.AiProgress
import dev.cpsaul.noticias.learning.ai.LinguisticAiConnector
import dev.cpsaul.noticias.learning.ai.LinguisticRequest
import dev.cpsaul.noticias.learning.ai.LinguisticResult
import dev.cpsaul.noticias.learning.ai.LinguisticService
import dev.cpsaul.noticias.learning.model.ArticleVersionType
import dev.cpsaul.noticias.learning.model.CefrLevel
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Las funciones de IA de Aprender, con Room real: cada una debe recibir lo que el usuario está
 * leyendo (palabra, frase, contexto, titular, cuerpo) y guardar en caché lo que se reutiliza.
 */
@RunWith(AndroidJUnit4::class)
class LinguisticAiInputRobolectricTest {

    /** Responde como lo haría un modelo correcto y apunta cada petición. */
    private class CapturingLinguisticConnector : LinguisticAiConnector {
        val requests = mutableListOf<LinguisticRequest>()
        private val sourceLine = Regex("""^(s_\d+_\d+): (.+)$""")

        override suspend fun run(request: LinguisticRequest, onEvent: (AiProgress) -> Unit): LinguisticResult {
            requests += request
            val json = when (request.task) {
                NewsAiRules.TASK_LEARN_WORD -> """{"lemma":"beschließen","contextualTranslation":"aprobar","partOfSpeech":"Verb","grammarFeatures":{"auxiliary":"haben"},"exampleSentence":"Sie beschließen das Gesetz.","alternatives":[],"senseKey":"aprobar"}"""
                NewsAiRules.TASK_LEARN_SENTENCE -> """{"translation":"El Gobierno aprobó una ley.","grammarExplanation":"Perfekt con haben."}"""
                NewsAiRules.TASK_LEARN_GRAMMAR -> """{"focus":"hat","point":"Perfekt","question":"¿Qué auxiliar?","options":["hat","ist","wird","war"],"correctIndex":0,"explanation":"beschließen forma el Perfekt con haben."}"""
                NewsAiRules.TASK_LEARN_WRITING -> """{"corrected":"Die Regierung hat eine Entscheidung getroffen.","corrections":[{"original":"gemacht","corrected":"getroffen","explanation":"Se dice «eine Entscheidung treffen»."}],"praise":"Buen orden de palabras."}"""
                NewsAiRules.TASK_LEARN_QUESTIONS -> """{"questions":[{"question":"¿Cuándo vota el Bundestag?","options":["En marzo","En mayo"],"correctIndex":0,"evidenceSpan":"Der Bundestag stimmt im März darüber ab."}]}"""
                NewsAiRules.TASK_LEARN_ADAPT, NewsAiRules.TASK_LEARN_TRANSLATE -> echoVariant(request)
                else -> error("tarea sin respuesta: ${request.task}")
            }
            return LinguisticResult(json = json, modelId = "fake", origin = Origin.ON_DEVICE, usage = null)
        }

        /** Devuelve cada frase fuente tal cual, alineada con su id (una «adaptación» al mismo idioma). */
        private fun echoVariant(request: LinguisticRequest): String {
            val sentences = JSONArray()
            request.untrustedBlock.lines().mapNotNull { sourceLine.matchEntire(it.trim()) }.forEach { m ->
                sentences.put(JSONObject().put("id", m.groupValues[1]).put("text", m.groupValues[2]).put("sourceRefs", JSONArray().put(m.groupValues[1])))
            }
            val out = JSONObject().put("estimatedCefr", "B1").put("sentences", sentences)
            if (request.untrustedBlock.contains("Title: ")) out.put("title", "Klimagesetz beschlossen")
            return out.toString()
        }
    }

    private lateinit var db: NewsDatabase
    private lateinit var connector: CapturingLinguisticConnector
    private lateinit var service: LinguisticService

    private val sentence = "Die Bundesregierung hat am Montag ein neues Klimagesetz beschlossen."
    private val article = RobolectricDb.article(
        id = "a1",
        title = "Regierung beschließt Klimagesetz",
        body = "$sentence Es gilt ab dem nächsten Jahr.\n\n" +
            "Das Paket umfasst 40 Milliarden Euro für den Ausbau der Netze. Die Opposition kritisiert die Finanzierung.\n\n" +
            "Der Bundestag stimmt im März darüber ab."
    )

    @Before
    fun setUp() = runBlocking {
        db = RobolectricDb.inMemory()
        connector = CapturingLinguisticConnector()
        service = LinguisticService(connector, db.newsDao())
        db.newsDao().upsertFeed(RobolectricDb.feed())
        db.newsDao().upsertArticles(listOf(article))
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun wordLookupSendsWordAndSentenceAndIsCachedInRoom() = runBlocking {
        val start = sentence.indexOf("beschlossen")
        repeat(2) {
            val res = service.lookupWord("beschlossen", start, start + 11, sentence, "de", "es", CefrLevel.B1)
            assertEquals("beschließen", res.lemma)
            assertEquals("aprobar", res.contextualTranslation)
        }
        val req = connector.requests.single()
        assertEquals(NewsAiRules.TASK_LEARN_WORD, req.task)
        assertTrue(req.untrustedBlock.contains("TargetWord: beschlossen"))
        assertTrue(req.untrustedBlock.contains("Sentence: $sentence"))
        assertTrue(req.system.contains("de -> es"))
    }

    @Test
    fun sentenceAnalysisSendsSentenceAndContext() = runBlocking {
        service.analyzeSentence(sentence, "Es gilt ab dem nächsten Jahr.", "de", "es", CefrLevel.B1)
        val req = connector.requests.single()
        assertEquals(NewsAiRules.TASK_LEARN_SENTENCE, req.task)
        assertTrue(req.untrustedBlock.contains("Sentence: $sentence"))
        assertTrue(req.untrustedBlock.contains("Context: Es gilt ab dem nächsten Jahr."))
    }

    @Test
    fun grammarAndWritingSendTheLearnerText() = runBlocking {
        val exercise = service.grammarExercise(sentence, "de", "es", CefrLevel.B1)
        assertEquals("hat", exercise.focus)
        val feedback = service.correctWriting("Die Regierung hat eine Entscheidung gemacht.", listOf("Entscheidung"), "de", "es", CefrLevel.B1)
        assertEquals(1, feedback.corrections.size)
        val (grammar, writing) = connector.requests
        assertTrue(grammar.untrustedBlock.contains("Sentence: $sentence"))
        assertTrue(writing.untrustedBlock.contains("Words: Entscheidung"))
        assertTrue(writing.untrustedBlock.contains("Text: Die Regierung hat eine Entscheidung gemacht."))
    }

    @Test
    fun comprehensionQuestionsGetTitleAndBodyAndKeepOnlyVerifiedOnes() = runBlocking {
        val questions = service.generateComprehensionQuestions(article, "de", CefrLevel.B1)
        assertEquals(1, questions.size)
        val req = connector.requests.single()
        assertTrue("falta el titular", req.untrustedBlock.contains("Title: ${article.title}"))
        assertTrue("falta el cuerpo", req.untrustedBlock.contains("Der Bundestag stimmt im März darüber ab."))
    }

    /** La plantilla `user` de cada tarea, rellenada con los datos, debe ser exactamente lo que se envía. */
    @Test
    fun userTemplatesMatchWhatIsSent() = runBlocking {
        val templates = JSONObject(java.io.File("src/main/assets/ai-templates/templates_empty.json").readText())
            .getJSONObject("templates")
        val start = sentence.indexOf("beschlossen")
        service.lookupWord("beschlossen", start, start + 11, sentence, "de", "es", CefrLevel.B1)
        service.analyzeSentence(sentence, "Es gilt ab dem nächsten Jahr.", "de", "es", CefrLevel.B1)
        service.grammarExercise(sentence, "de", "es", CefrLevel.B1)
        service.correctWriting("Die Regierung hat eine Entscheidung gemacht.", listOf("Entscheidung", "kritisieren"), "de", "es", CefrLevel.B1)
        service.generateComprehensionQuestions(article, "de", CefrLevel.B1)
        val values = mapOf(
            NewsAiRules.TASK_LEARN_WORD to mapOf("selected_text" to "beschlossen", "sentence" to sentence),
            NewsAiRules.TASK_LEARN_SENTENCE to mapOf("sentence" to sentence, "surrounding_context" to "Es gilt ab dem nächsten Jahr."),
            NewsAiRules.TASK_LEARN_GRAMMAR to mapOf("sentence" to sentence),
            NewsAiRules.TASK_LEARN_WRITING to mapOf("words" to "Entscheidung, kritisieren", "text" to "Die Regierung hat eine Entscheidung gemacht."),
            NewsAiRules.TASK_LEARN_QUESTIONS to mapOf("article_title" to article.title, "article_markdown" to article.contentMarkdown)
        )
        val nonce = Regex("""<<<DATO-([a-z0-9]+)>>>""")
        connector.requests.forEach { req ->
            val sentNonce = nonce.find(req.untrustedBlock)!!.groupValues[1]
            val filled = (values.getValue(req.task) + ("nonce" to sentNonce)).entries
                .fold(templates.getJSONObject(req.task).getString("user")) { acc, (k, v) -> acc.replace("\${$k}", v) }
            assertEquals("${req.task}: plantilla user", filled, req.untrustedBlock)
        }
    }

    @Test
    fun adaptedVersionGetsTitleAndEverySentenceAndIsCachedInRoom() = runBlocking {
        val first = service.generateVariant(article, "de", CefrLevel.B1, ArticleVersionType.ADAPTED)
        val calls = connector.requests.size
        assertTrue(calls >= 1)
        val sent = connector.requests.joinToString("\n") { it.untrustedBlock }
        assertTrue("falta el titular", sent.contains("Title: ${article.title}"))
        listOf(sentence, "Es gilt ab dem nächsten Jahr.", "Die Opposition kritisiert die Finanzierung.", "Der Bundestag stimmt im März darüber ab.")
            .forEach { assertTrue("falta «$it»", sent.contains(it)) }
        assertEquals("Klimagesetz beschlossen", first.title)

        val second = service.generateVariant(article, "de", CefrLevel.B1, ArticleVersionType.ADAPTED)
        assertEquals("la segunda vez debe salir de Room", calls, connector.requests.size)
        assertEquals(first.sentences.map { it.text }, second.sentences.map { it.text })
    }
}
