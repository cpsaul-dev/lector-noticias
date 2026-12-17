package dev.cpsaul.noticias.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import dev.cpsaul.noticias.data.local.AppPreferences
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.ArticleLimits
import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.data.local.NewsDatabase
import dev.cpsaul.noticias.data.local.SavedArchiveFeed
import dev.cpsaul.noticias.diagnostics.ErrorLog
import dev.cpsaul.noticias.learning.data.LearningDatabase
import dev.cpsaul.noticias.learning.data.LearningProfileEntity
import dev.cpsaul.noticias.learning.data.ReadingSessionEntity
import dev.cpsaul.noticias.learning.data.ReviewCardEntity
import dev.cpsaul.noticias.learning.data.ReviewEventEntity
import dev.cpsaul.noticias.learning.data.VocabularyContextEntity
import dev.cpsaul.noticias.learning.data.VocabularyKnowledgeEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Estado de la sincronización para Ajustes. */
data class BackupSyncState(
    val syncUri: String? = null,
    val syncFileName: String? = null,
    val lastSyncAt: Long = 0L,
    val running: Boolean = false,
    /** El último intento falló (sin red, archivo borrado, permiso perdido…). */
    val lastFailed: Boolean = false
)

/**
 * Copia de seguridad, restauración y sincronización entre móviles (1.15.0).
 *
 * Sincronizar = un archivo JSON en la nube que ya tengas (Google Drive u otra app de archivos), elegido
 * una vez con el selector de Android. Al abrir y al salir de Pulse, cada móvil lee el archivo, lo junta
 * con lo suyo ([BackupMerge]) y lo vuelve a escribir. Sin servidor, sin cuenta nueva y sin coste.
 */
object BackupManager {

    private const val PREFS = "pulse_copia"
    private const val KEY_URI = "sync_uri"
    private const val KEY_NAME = "sync_name"
    private const val KEY_LAST = "sync_last_at"
    private const val BASE_FILE = "copia/sync-base.json"

    /** Al volver a la app, no más de una sincronización cada 15 minutos. */
    private const val FOREGROUND_MIN_GAP_MS = 15 * 60_000L

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(BackupSyncState())
    val state: StateFlow<BackupSyncState> = _state.asStateFlow()

    @Volatile
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _state.value = BackupSyncState(
            syncUri = p.getString(KEY_URI, null),
            syncFileName = p.getString(KEY_NAME, null),
            lastSyncAt = p.getLong(KEY_LAST, 0L)
        )
        loaded = true
    }

    // ---------- Copia a mano ----------

    /** Escribe la copia entera en [uri] (un archivo que eligió el usuario). */
    suspend fun exportTo(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val doc = snapshot(context).copy(exportedAt = System.currentTimeMillis())
            write(context, uri, BackupJson.encode(doc))
        }
    }

    /** Junta la copia de [uri] con lo que hay: añade y actualiza, nunca borra. */
    suspend fun importFrom(context: Context, uri: Uri): BackupChanges = withContext(Dispatchers.IO) {
        mutex.withLock {
            val incoming = BackupJson.decode(read(context, uri) ?: throw BackupFormatException("Archivo vacío"))
            val local = snapshot(context)
            val merged = BackupMerge.merge(base = null, local = local, remote = incoming)
            apply(context, local, merged)
            BackupChanges.between(local, merged)
        }
    }

    // ---------- Sincronización ----------

    /** Empieza a sincronizar con [uri] (recién creado o elegido) y sincroniza ya. */
    suspend fun startSync(context: Context, uri: Uri): BackupChanges? {
        val app = context.applicationContext
        runCatching {
            app.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        val name = displayName(app, uri)
        prefs(app).edit().putString(KEY_URI, uri.toString()).putString(KEY_NAME, name).apply()
        // Otro archivo: la base anterior no vale (si no, se borrarían cosas que nunca estuvieron en él).
        baseFile(app).delete()
        _state.update { it.copy(syncUri = uri.toString(), syncFileName = name, lastSyncAt = 0L, lastFailed = false) }
        return syncNow(app)
    }

    fun stopSync(context: Context) {
        val app = context.applicationContext
        val uri = _state.value.syncUri
        if (uri != null) {
            runCatching {
                app.contentResolver.releasePersistableUriPermission(
                    Uri.parse(uri),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
        }
        prefs(app).edit().clear().apply()
        baseFile(app).delete()
        _state.value = BackupSyncState()
    }

    /** Sincroniza ahora. null si no hay archivo elegido o si falló (queda en [state]). */
    suspend fun syncNow(context: Context): BackupChanges? = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        load(app)
        val uri = _state.value.syncUri?.let(Uri::parse) ?: return@withContext null
        _state.update { it.copy(running = true) }
        try {
            val changes = mutex.withLock {
                val remoteText = read(app, uri)
                val remote = remoteText?.takeIf { it.isNotBlank() }?.let(BackupJson::decode)
                val base = readBase(app)
                val local = snapshot(app)
                val merged = if (remote == null) {
                    local.copy(exportedAt = System.currentTimeMillis())
                } else {
                    BackupMerge.merge(base, local, remote)
                }
                apply(app, local, merged)
                val text = BackupJson.encode(merged)
                write(app, uri, text)
                baseFile(app).apply { parentFile?.mkdirs() }.writeText(text)
                BackupChanges.between(local, merged)
            }
            val now = System.currentTimeMillis()
            prefs(app).edit().putLong(KEY_LAST, now).apply()
            _state.update { it.copy(running = false, lastSyncAt = now, lastFailed = false) }
            changes
        } catch (e: kotlinx.coroutines.CancellationException) {
            _state.update { it.copy(running = false) }
            throw e
        } catch (e: Exception) {
            // Sin red o sin permiso no es un fallo de Pulse: solo se avisa en Ajustes.
            if (e !is IOException && e !is SecurityException) ErrorLog.record(app, "Sincronizar copia", e)
            _state.update { it.copy(running = false, lastFailed = true) }
            null
        }
    }

    /** Al abrir Pulse o volver a ella. */
    fun onAppForeground(context: Context) {
        val app = context.applicationContext
        load(app)
        val st = _state.value
        if (st.syncUri == null || st.running) return
        if (System.currentTimeMillis() - st.lastSyncAt < FOREGROUND_MIN_GAP_MS) return
        scope.launch { syncNow(app) }
    }

    /** Al salir de Pulse: lo que hiciste se sube enseguida. */
    fun onAppBackground(context: Context) {
        val app = context.applicationContext
        load(app)
        if (_state.value.syncUri == null || _state.value.running) return
        scope.launch { syncNow(app) }
    }

    // ---------- Leer y aplicar ----------

    internal suspend fun snapshot(context: Context): BackupDoc {
        val newsDao = NewsDatabase.getInstance(context).newsDao()
        val learning = LearningDatabase.getInstance(context).backupDao()
        val feeds = newsDao.getAllFeeds()
        val titles = feeds.associate { it.id to it.title }
        val vocab = learning.vocabulary()
        val keyById = vocab.associate { it.id to vocabKey(it.targetLang, it.lemma, it.senseKey) }
        return BackupDoc(
            feeds = feeds.map { BackupFeed(it.id, it.title, it.url, it.category) },
            bookmarks = newsDao.observeBookmarkedArticles().first().map { a ->
                BackupArticle(
                    id = a.id,
                    feedId = a.feedId,
                    sourceName = titles[a.feedId] ?: a.author.orEmpty(),
                    title = a.title,
                    author = a.author,
                    contentMarkdown = a.contentMarkdown,
                    summary = a.summary,
                    url = a.url,
                    imageUrl = a.imageUrl,
                    publishedAt = a.publishedAt
                )
            },
            vocabulary = vocab.map { v ->
                BackupVocab(
                    id = v.id, targetLang = v.targetLang, explanationLang = v.explanationLang, lemma = v.lemma,
                    surfaceForm = v.surfaceForm, senseKey = v.senseKey, contextualMeaning = v.contextualMeaning,
                    partOfSpeech = v.partOfSpeech, grammarJson = v.grammarJson, exampleSentence = v.exampleSentence,
                    sourceArticleId = v.sourceArticleId, state = v.state, declaredKnown = v.declaredKnown,
                    isSaved = v.isSaved, exposureCount = v.exposureCount, lookupCount = v.lookupCount,
                    updatedAt = v.updatedAt
                )
            },
            cards = learning.cards().mapNotNull { c ->
                val key = keyById[c.vocabId] ?: return@mapNotNull null
                BackupCard(
                    vocabKey = key, targetLang = c.targetLang, stabilityDays = c.stabilityDays,
                    difficulty = c.difficulty, reps = c.reps, lapses = c.lapses,
                    consecutiveGood = c.consecutiveGood, lastReviewMillis = c.lastReviewMillis,
                    nextReviewMillis = c.nextReviewMillis, fsrsVersion = c.fsrsVersion
                )
            },
            events = learning.events().mapNotNull { e ->
                val key = keyById[e.vocabId] ?: return@mapNotNull null
                BackupEvent(e.id, key, e.targetLang, e.rating, e.reviewedAtMillis, e.elapsedDays)
            },
            contexts = learning.contexts().mapNotNull { c ->
                val key = keyById[c.vocabId] ?: return@mapNotNull null
                BackupContext(c.id, key, c.articleId, c.sentence, c.createdAt)
            },
            sessions = learning.sessions().map { s ->
                BackupSession(
                    s.id, s.articleId, s.targetLang, s.activeMillis, s.audioOnlyMillis,
                    s.readAndHeardMillis, s.lookupsCount, s.wordsRead, s.startedAtMillis
                )
            },
            profiles = learning.profiles().map { p ->
                BackupProfile(
                    p.targetLang, p.explanationLang, p.cefrLevel, p.bimodalMode, p.preferredVoiceId,
                    p.desiredRetention, p.estimatedCefr, p.updatedAt
                )
            },
            settings = AppPreferences.get(context).exportPortable()
        )
    }

    /** Deja este móvil como dice [target], tocando solo lo que cambia respecto a [current]. */
    internal suspend fun apply(context: Context, current: BackupDoc, target: BackupDoc) {
        applyNews(context, current, target)
        applyLearning(context, current, target)
        if (target.settings != current.settings) {
            AppPreferences.get(context).importPortable(target.settings)
        }
    }

    private suspend fun applyNews(context: Context, current: BackupDoc, target: BackupDoc) {
        val db = NewsDatabase.getInstance(context)
        val dao = db.newsDao()
        db.withTransaction {
            val before = current.feeds.associateBy { it.id }
            val after = target.feeds.associateBy { it.id }
            val added = after.values.filter { it.id !in before }
            if (added.isNotEmpty()) {
                dao.upsertFeeds(added.map { FeedEntity(id = it.id, title = it.title, url = it.url, category = it.category, lastSyncedAt = 0L) })
            }
            after.values.filter { f -> before[f.id]?.let { it != f } == true }.forEach { f ->
                dao.updateFeedDetails(f.id, f.title, f.url, f.category)
            }
            before.values.filter { it.id !in after }.forEach { f ->
                // Como al borrar una fuente a mano: sus guardados no se pierden.
                dao.insertFeedIfMissing(SavedArchiveFeed.entity())
                dao.moveBookmarkedArticles(f.id, SavedArchiveFeed.ID, f.title)
                dao.deleteFeed(f.id)
            }

            val bmBefore = current.bookmarks.map { it.id }.toSet()
            val bmAfter = target.bookmarks.associateBy { it.id }
            val feedIds = after.keys
            for (a in bmAfter.values) {
                if (a.id in bmBefore) continue
                if (dao.getArticleById(a.id) != null) {
                    dao.setArticleBookmarked(a.id, true)
                    continue
                }
                val ownFeed = a.feedId in feedIds
                if (!ownFeed) dao.insertFeedIfMissing(SavedArchiveFeed.entity())
                dao.insertNewArticles(
                    listOf(
                        ArticleLimits.capped(
                            ArticleEntity(
                                id = a.id,
                                feedId = if (ownFeed) a.feedId else SavedArchiveFeed.ID,
                                title = a.title,
                                author = a.author ?: a.sourceName.takeIf { !ownFeed && it.isNotBlank() },
                                contentMarkdown = a.contentMarkdown,
                                summary = a.summary,
                                url = a.url,
                                publishedAt = a.publishedAt,
                                isRead = true,
                                isBookmarked = true,
                                imageUrl = a.imageUrl
                            )
                        )
                    )
                )
            }
            bmBefore.filter { it !in bmAfter }.forEach { dao.setArticleBookmarked(it, false) }
        }
    }

    private suspend fun applyLearning(context: Context, current: BackupDoc, target: BackupDoc) {
        val db = LearningDatabase.getInstance(context)
        val dao = db.backupDao()
        db.withTransaction {
            val vBefore = current.vocabulary.associateBy { it.key }
            val vAfter = target.vocabulary.associateBy { it.key }
            val removedIds = vBefore.values.filter { it.key !in vAfter }.map { it.id }
            if (removedIds.isNotEmpty()) dao.deleteVocabulary(removedIds)
            val changedVocab = vAfter.values.filter { vBefore[it.key] != it }
            if (changedVocab.isNotEmpty()) dao.upsertVocabulary(changedVocab.map { it.toEntity() })
            val idByKey = vAfter.mapValues { it.value.id }

            val cBefore = current.cards.associateBy { it.vocabKey }
            val cAfter = target.cards.associateBy { it.vocabKey }
            val changedCards = cAfter.values.filter { cBefore[it.vocabKey] != it }.mapNotNull { c ->
                val id = idByKey[c.vocabKey] ?: return@mapNotNull null
                ReviewCardEntity(
                    vocabId = id, targetLang = c.targetLang, stabilityDays = c.stabilityDays, difficulty = c.difficulty,
                    reps = c.reps, lapses = c.lapses, consecutiveGood = c.consecutiveGood,
                    lastReviewMillis = c.lastReviewMillis, nextReviewMillis = c.nextReviewMillis, fsrsVersion = c.fsrsVersion
                )
            }
            if (changedCards.isNotEmpty()) dao.upsertCards(changedCards)
            val goneCards = cBefore.keys.filter { it !in cAfter && it in vAfter }.mapNotNull { idByKey[it] }
            if (goneCards.isNotEmpty()) dao.deleteCards(goneCards)

            val evBefore = current.events.map { it.id }.toSet()
            val newEvents = target.events.filter { it.id !in evBefore }.mapNotNull { e ->
                val id = idByKey[e.vocabKey] ?: return@mapNotNull null
                ReviewEventEntity(e.id, id, e.targetLang, e.rating, e.reviewedAtMillis, e.elapsedDays)
            }
            if (newEvents.isNotEmpty()) dao.insertEvents(newEvents)

            val ctxBefore = current.contexts.map { it.id }.toSet()
            val newContexts = target.contexts.filter { it.id !in ctxBefore }.mapNotNull { c ->
                val id = idByKey[c.vocabKey] ?: return@mapNotNull null
                VocabularyContextEntity(c.id, id, c.articleId, c.sentence, c.createdAt)
            }
            if (newContexts.isNotEmpty()) dao.insertContexts(newContexts)

            val sBefore = current.sessions.map { it.id }.toSet()
            val newSessions = target.sessions.filter { it.id !in sBefore }.map { s ->
                ReadingSessionEntity(
                    id = s.id, articleId = s.articleId, targetLang = s.targetLang, activeMillis = s.activeMillis,
                    audioOnlyMillis = s.audioOnlyMillis, readAndHeardMillis = s.readAndHeardMillis,
                    lookupsCount = s.lookupsCount, wordsRead = s.wordsRead, startedAtMillis = s.startedAtMillis
                )
            }
            if (newSessions.isNotEmpty()) dao.insertSessions(newSessions)

            val pBefore = current.profiles.associateBy { it.targetLang }
            val changedProfiles = target.profiles.filter { pBefore[it.targetLang] != it }.map { p ->
                LearningProfileEntity(
                    targetLang = p.targetLang, explanationLang = p.explanationLang, cefrLevel = p.cefrLevel,
                    bimodalMode = p.bimodalMode, preferredVoiceId = p.preferredVoiceId,
                    desiredRetention = p.desiredRetention, estimatedCefr = p.estimatedCefr, updatedAt = p.updatedAt
                )
            }
            if (changedProfiles.isNotEmpty()) dao.upsertProfiles(changedProfiles)
        }
    }

    private fun BackupVocab.toEntity() = VocabularyKnowledgeEntity(
        id = id, targetLang = targetLang, explanationLang = explanationLang, lemma = lemma, surfaceForm = surfaceForm,
        senseKey = senseKey, contextualMeaning = contextualMeaning, partOfSpeech = partOfSpeech,
        grammarJson = grammarJson, exampleSentence = exampleSentence, sourceArticleId = sourceArticleId,
        state = state, declaredKnown = declaredKnown, isSaved = isSaved, exposureCount = exposureCount,
        lookupCount = lookupCount, updatedAt = updatedAt
    )

    // ---------- Archivos ----------

    private fun read(context: Context, uri: Uri): String? =
        context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }

    private fun write(context: Context, uri: Uri, text: String) {
        val resolver = context.contentResolver
        // «wt» vacía el archivo antes de escribir; algunos proveedores solo aceptan «w».
        val stream = runCatching { resolver.openOutputStream(uri, "wt") }.getOrNull()
            ?: resolver.openOutputStream(uri, "w")
            ?: throw IOException("No se pudo escribir en el archivo")
        stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    private fun readBase(context: Context): BackupDoc? =
        baseFile(context).takeIf { it.isFile }?.let { runCatching { BackupJson.decode(it.readText()) }.getOrNull() }

    private fun baseFile(context: Context) = File(context.applicationContext.filesDir, BASE_FILE)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    /** Solo para tests: olvida el estado guardado en memoria. */
    internal fun resetForTests() {
        loaded = false
        _state.value = BackupSyncState()
    }
}
