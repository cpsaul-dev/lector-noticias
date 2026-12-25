package dev.cpsaul.noticias.backup

import org.json.JSONArray
import org.json.JSONObject

/**
 * Copia de seguridad de Pulse (1.15.0): lo que es tuyo y no se puede volver a bajar de la red.
 *
 * - Fuentes (las categorías van en cada fuente).
 * - Guardados, con su texto: el otro móvil puede no tener ya el artículo.
 * - Aprender: palabras, tarjetas, repasos, frases de contexto, sesiones y perfiles.
 * - Ajustes que no son secretos (nunca la clave de DeepL, tokens ni avisos aceptados).
 *
 * Las palabras se identifican por su clave natural (idioma, lema y sentido), no por su id: cada móvil
 * crea su propio id y la base de datos no deja dos filas con la misma clave.
 */
data class BackupDoc(
    val version: Int = VERSION,
    val exportedAt: Long = 0L,
    val feeds: List<BackupFeed> = emptyList(),
    val bookmarks: List<BackupArticle> = emptyList(),
    val vocabulary: List<BackupVocab> = emptyList(),
    val cards: List<BackupCard> = emptyList(),
    val events: List<BackupEvent> = emptyList(),
    val contexts: List<BackupContext> = emptyList(),
    val sessions: List<BackupSession> = emptyList(),
    val profiles: List<BackupProfile> = emptyList(),
    val settings: Map<String, String> = emptyMap()
) {
    companion object {
        const val VERSION = 1
        const val FORMAT = "pulse-copia"
    }
}

data class BackupFeed(val id: String, val title: String, val url: String, val category: String)

data class BackupArticle(
    val id: String,
    val feedId: String,
    /** Nombre del medio, por si en el otro móvil no existe la fuente (va a «Guardados»). */
    val sourceName: String,
    val title: String,
    val author: String?,
    val contentMarkdown: String,
    val summary: String?,
    val url: String,
    val imageUrl: String?,
    val publishedAt: Long
)

data class BackupVocab(
    val id: String,
    val targetLang: String,
    val explanationLang: String,
    val lemma: String,
    val surfaceForm: String,
    val senseKey: String,
    val contextualMeaning: String,
    val partOfSpeech: String,
    val grammarJson: String,
    val exampleSentence: String,
    val sourceArticleId: String?,
    val state: String,
    val declaredKnown: Boolean,
    val isSaved: Boolean,
    val exposureCount: Int,
    val lookupCount: Int,
    val updatedAt: Long
) {
    val key: String get() = vocabKey(targetLang, lemma, senseKey)
}

fun vocabKey(targetLang: String, lemma: String, senseKey: String): String = "$targetLang\u0001$lemma\u0001$senseKey"

data class BackupCard(
    val vocabKey: String,
    val targetLang: String,
    val stabilityDays: Double,
    val difficulty: Double,
    val reps: Int,
    val lapses: Int,
    val consecutiveGood: Int,
    val lastReviewMillis: Long,
    val nextReviewMillis: Long,
    val fsrsVersion: String
)

data class BackupEvent(
    val id: String,
    val vocabKey: String,
    val targetLang: String,
    val rating: Int,
    val reviewedAtMillis: Long,
    val elapsedDays: Double
)

data class BackupContext(
    val id: String,
    val vocabKey: String,
    val articleId: String,
    val sentence: String,
    val createdAt: Long
)

data class BackupSession(
    val id: String,
    val articleId: String,
    val targetLang: String,
    val activeMillis: Long,
    val audioOnlyMillis: Long,
    val readAndHeardMillis: Long,
    val lookupsCount: Int,
    val wordsRead: Int,
    val startedAtMillis: Long
)

data class BackupProfile(
    val targetLang: String,
    val explanationLang: String,
    val cefrLevel: String,
    val bimodalMode: String,
    val preferredVoiceId: String?,
    val desiredRetention: Double,
    val estimatedCefr: String,
    val updatedAt: Long
)

/** Pasa la copia a JSON y de vuelta. Un archivo que no es una copia de Pulse da [BackupFormatException]. */
object BackupJson {

    fun encode(doc: BackupDoc): String = JSONObject()
        .put("format", BackupDoc.FORMAT)
        .put("version", doc.version)
        .put("exportedAt", doc.exportedAt)
        .put("feeds", JSONArray(doc.feeds.map { feed ->
            JSONObject().put("id", feed.id).put("title", feed.title).put("url", feed.url).put("category", feed.category)
        }))
        .put("bookmarks", JSONArray(doc.bookmarks.map { a ->
            JSONObject()
                .put("id", a.id).put("feedId", a.feedId).put("sourceName", a.sourceName)
                .put("title", a.title).putOpt("author", a.author)
                .put("contentMarkdown", a.contentMarkdown).putOpt("summary", a.summary)
                .put("url", a.url).putOpt("imageUrl", a.imageUrl).put("publishedAt", a.publishedAt)
        }))
        .put("vocabulary", JSONArray(doc.vocabulary.map { v ->
            JSONObject()
                .put("id", v.id).put("targetLang", v.targetLang).put("explanationLang", v.explanationLang)
                .put("lemma", v.lemma).put("surfaceForm", v.surfaceForm).put("senseKey", v.senseKey)
                .put("contextualMeaning", v.contextualMeaning).put("partOfSpeech", v.partOfSpeech)
                .put("grammarJson", v.grammarJson).put("exampleSentence", v.exampleSentence)
                .putOpt("sourceArticleId", v.sourceArticleId).put("state", v.state)
                .put("declaredKnown", v.declaredKnown).put("isSaved", v.isSaved)
                .put("exposureCount", v.exposureCount).put("lookupCount", v.lookupCount)
                .put("updatedAt", v.updatedAt)
        }))
        .put("cards", JSONArray(doc.cards.map { c ->
            JSONObject()
                .put("vocabKey", c.vocabKey).put("targetLang", c.targetLang)
                .put("stabilityDays", c.stabilityDays).put("difficulty", c.difficulty)
                .put("reps", c.reps).put("lapses", c.lapses).put("consecutiveGood", c.consecutiveGood)
                .put("lastReviewMillis", c.lastReviewMillis).put("nextReviewMillis", c.nextReviewMillis)
                .put("fsrsVersion", c.fsrsVersion)
        }))
        .put("events", JSONArray(doc.events.map { e ->
            JSONObject()
                .put("id", e.id).put("vocabKey", e.vocabKey).put("targetLang", e.targetLang)
                .put("rating", e.rating).put("reviewedAtMillis", e.reviewedAtMillis).put("elapsedDays", e.elapsedDays)
        }))
        .put("contexts", JSONArray(doc.contexts.map { c ->
            JSONObject()
                .put("id", c.id).put("vocabKey", c.vocabKey).put("articleId", c.articleId)
                .put("sentence", c.sentence).put("createdAt", c.createdAt)
        }))
        .put("sessions", JSONArray(doc.sessions.map { s ->
            JSONObject()
                .put("id", s.id).put("articleId", s.articleId).put("targetLang", s.targetLang)
                .put("activeMillis", s.activeMillis).put("audioOnlyMillis", s.audioOnlyMillis)
                .put("readAndHeardMillis", s.readAndHeardMillis).put("lookupsCount", s.lookupsCount)
                .put("wordsRead", s.wordsRead).put("startedAtMillis", s.startedAtMillis)
        }))
        .put("profiles", JSONArray(doc.profiles.map { p ->
            JSONObject()
                .put("targetLang", p.targetLang).put("explanationLang", p.explanationLang)
                .put("cefrLevel", p.cefrLevel).put("bimodalMode", p.bimodalMode)
                .putOpt("preferredVoiceId", p.preferredVoiceId).put("desiredRetention", p.desiredRetention)
                .put("estimatedCefr", p.estimatedCefr).put("updatedAt", p.updatedAt)
        }))
        .put("settings", JSONObject(doc.settings.toSortedMap() as Map<*, *>))
        .toString()

    fun decode(text: String): BackupDoc {
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw BackupFormatException("No es JSON", e)
        }
        if (root.optString("format") != BackupDoc.FORMAT) throw BackupFormatException("No es una copia de The Voile")
        val version = root.optInt("version", 0)
        if (version < 1 || version > BackupDoc.VERSION) throw BackupFormatException("Versión de copia no admitida: $version")
        return BackupDoc(
            version = version,
            exportedAt = root.optLong("exportedAt"),
            feeds = root.objects("feeds").map { o ->
                BackupFeed(o.getString("id"), o.optString("title"), o.getString("url"), o.optString("category"))
            },
            bookmarks = root.objects("bookmarks").map { o ->
                BackupArticle(
                    id = o.getString("id"),
                    feedId = o.optString("feedId"),
                    sourceName = o.optString("sourceName"),
                    title = o.optString("title"),
                    author = o.optStringOrNull("author"),
                    contentMarkdown = o.optString("contentMarkdown"),
                    summary = o.optStringOrNull("summary"),
                    url = o.optString("url"),
                    imageUrl = o.optStringOrNull("imageUrl"),
                    publishedAt = o.optLong("publishedAt")
                )
            },
            vocabulary = root.objects("vocabulary").map { o ->
                BackupVocab(
                    id = o.getString("id"),
                    targetLang = o.getString("targetLang"),
                    explanationLang = o.optString("explanationLang", "es"),
                    lemma = o.getString("lemma"),
                    surfaceForm = o.optString("surfaceForm"),
                    senseKey = o.optString("senseKey"),
                    contextualMeaning = o.optString("contextualMeaning"),
                    partOfSpeech = o.optString("partOfSpeech"),
                    grammarJson = o.optString("grammarJson", "{}"),
                    exampleSentence = o.optString("exampleSentence"),
                    sourceArticleId = o.optStringOrNull("sourceArticleId"),
                    state = o.optString("state", "ENCOUNTERED"),
                    declaredKnown = o.optBoolean("declaredKnown"),
                    isSaved = o.optBoolean("isSaved"),
                    exposureCount = o.optInt("exposureCount"),
                    lookupCount = o.optInt("lookupCount"),
                    updatedAt = o.optLong("updatedAt")
                )
            },
            cards = root.objects("cards").map { o ->
                BackupCard(
                    vocabKey = o.getString("vocabKey"),
                    targetLang = o.optString("targetLang"),
                    stabilityDays = o.optDouble("stabilityDays", 0.0),
                    difficulty = o.optDouble("difficulty", 0.0),
                    reps = o.optInt("reps"),
                    lapses = o.optInt("lapses"),
                    consecutiveGood = o.optInt("consecutiveGood"),
                    lastReviewMillis = o.optLong("lastReviewMillis"),
                    nextReviewMillis = o.optLong("nextReviewMillis"),
                    fsrsVersion = o.optString("fsrsVersion")
                )
            },
            events = root.objects("events").map { o ->
                BackupEvent(
                    id = o.getString("id"),
                    vocabKey = o.getString("vocabKey"),
                    targetLang = o.optString("targetLang"),
                    rating = o.optInt("rating"),
                    reviewedAtMillis = o.optLong("reviewedAtMillis"),
                    elapsedDays = o.optDouble("elapsedDays", 0.0)
                )
            },
            contexts = root.objects("contexts").map { o ->
                BackupContext(
                    id = o.getString("id"),
                    vocabKey = o.getString("vocabKey"),
                    articleId = o.optString("articleId"),
                    sentence = o.optString("sentence"),
                    createdAt = o.optLong("createdAt")
                )
            },
            sessions = root.objects("sessions").map { o ->
                BackupSession(
                    id = o.getString("id"),
                    articleId = o.optString("articleId"),
                    targetLang = o.optString("targetLang"),
                    activeMillis = o.optLong("activeMillis"),
                    audioOnlyMillis = o.optLong("audioOnlyMillis"),
                    readAndHeardMillis = o.optLong("readAndHeardMillis"),
                    lookupsCount = o.optInt("lookupsCount"),
                    wordsRead = o.optInt("wordsRead"),
                    startedAtMillis = o.optLong("startedAtMillis")
                )
            },
            profiles = root.objects("profiles").map { o ->
                BackupProfile(
                    targetLang = o.getString("targetLang"),
                    explanationLang = o.optString("explanationLang", "es"),
                    cefrLevel = o.optString("cefrLevel", "B1"),
                    bimodalMode = o.optString("bimodalMode", "OFF"),
                    preferredVoiceId = o.optStringOrNull("preferredVoiceId"),
                    desiredRetention = o.optDouble("desiredRetention", 0.9),
                    estimatedCefr = o.optString("estimatedCefr", "B1"),
                    updatedAt = o.optLong("updatedAt")
                )
            },
            settings = root.optJSONObject("settings")?.let { o ->
                o.keys().asSequence().associateWith { k -> o.optString(k) }
            }.orEmpty()
        )
    }

    private fun JSONObject.objects(name: String): List<JSONObject> {
        val array = optJSONArray(name) ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }

    private fun JSONObject.optStringOrNull(name: String): String? =
        if (!has(name) || isNull(name)) null else optString(name)
}

class BackupFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)
