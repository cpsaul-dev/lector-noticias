package dev.cpsaul.noticias.data.local

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "feeds")
data class FeedEntity(
    @PrimaryKey val id: String,
    val title: String,
    val url: String,
    val category: String,
    @ColumnInfo(name = "icon_url") val iconUrl: String? = null,
    @ColumnInfo(name = "last_synced_at") val lastSyncedAt: Long,
    @ColumnInfo(name = "etag") val etag: String? = null,
    @ColumnInfo(name = "last_modified") val lastModified: String? = null,
    @ColumnInfo(name = "consecutive_failures", defaultValue = "0") val consecutiveFailures: Int = 0,
    @ColumnInfo(name = "backoff_until", defaultValue = "0") val backoffUntil: Long = 0L
)

@Entity(
    tableName = "articles",
    foreignKeys = [
        ForeignKey(
            entity = FeedEntity::class,
            parentColumns = ["id"],
            childColumns = ["feed_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["feed_id"], name = "idx_articles_feed_id"),
        Index(value = ["timeline_id"], name = "idx_articles_timeline_id"),
        Index(value = ["published_at"], name = "idx_articles_published_at")
    ]
)
data class ArticleEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "feed_id") val feedId: String,
    @ColumnInfo(name = "timeline_id") val timelineId: String? = null,
    val title: String,
    @ColumnInfo(name = "rewritten_title") val rewrittenTitle: String? = null,
    val author: String? = null,
    @ColumnInfo(name = "content_markdown") val contentMarkdown: String,
    val summary: String? = null,
    @ColumnInfo(name = "summary_origin") val summaryOrigin: String? = null,
    val url: String,
    @ColumnInfo(name = "image_local_path") val imageLocalPath: String? = null,
    @ColumnInfo(name = "published_at") val publishedAt: Long,
    @ColumnInfo(name = "is_read", defaultValue = "0") val isRead: Boolean = false,
    @ColumnInfo(name = "is_bookmarked", defaultValue = "0") val isBookmarked: Boolean = false,
    @ColumnInfo(name = "is_truncated", defaultValue = "0") val isTruncated: Boolean = false,
    /** Dirección de la foto en la web: con ella se vuelve a bajar si el archivo local ya no está (v7). */
    @ColumnInfo(name = "image_url") val imageUrl: String? = null
)

// unicode61: sin mayúsculas ni tildes también fuera del ASCII («österreich» encuentra «Österreich»,
// «energia» encuentra «energía»). El tokenizador «simple» de antes solo plegaba el ASCII.
@Fts4(contentEntity = ArticleEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "articles_fts")
data class ArticleFtsEntity(
    val title: String,
    @ColumnInfo(name = "content_markdown") val contentMarkdown: String
)

@Entity(tableName = "article_timelines")
data class ArticleTimelineEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "topic_name") val topicName: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "last_updated_at") val lastUpdatedAt: Long
)

@Entity(
    tableName = "article_quick_action_cache",
    foreignKeys = [
        ForeignKey(
            entity = ArticleEntity::class,
            parentColumns = ["id"],
            childColumns = ["article_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(
            value = ["article_id", "action_type", "input_hash"],
            name = "idx_quick_action_hash",
            unique = true
        )
    ]
)
data class QuickActionCacheEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "article_id") val articleId: String,
    @ColumnInfo(name = "action_type") val actionType: String,
    @ColumnInfo(name = "input_hash") val inputHash: String,
    @ColumnInfo(name = "output_result") val outputResult: String,
    @ColumnInfo(name = "created_at") val createdAt: Long
)

/**
 * Catálogo local-first de verificaciones de hechos (Schema.org ClaimReview / Data Commons / Full Fact / Google Fact Check).
 */
@Entity(
    tableName = "claim_reviews",
    indices = [
        Index(value = ["source_provider"], name = "idx_claim_reviews_provider"),
        Index(value = ["synced_at"], name = "idx_claim_reviews_synced_at")
    ]
)
data class ClaimReviewEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "claim_text") val claimText: String,
    @ColumnInfo(name = "rating_label") val ratingLabel: String,
    @ColumnInfo(name = "publisher_name") val publisherName: String,
    @ColumnInfo(name = "review_url") val reviewUrl: String,
    @ColumnInfo(name = "source_provider") val sourceProvider: String,
    @ColumnInfo(name = "published_date") val publishedDate: String? = null,
    @ColumnInfo(name = "synced_at") val syncedAt: Long
)

@Entity(
    tableName = "article_variants",
    indices = [
        Index(
            value = ["article_id", "source_hash", "target_lang", "cefr_level", "version_type", "prompt_version", "model_marker"],
            name = "idx_variant_lookup",
            unique = true
        )
    ]
)
data class ArticleVariantEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "article_id") val articleId: String,
    @ColumnInfo(name = "source_hash") val sourceHash: String,
    @ColumnInfo(name = "target_lang") val targetLang: String,
    @ColumnInfo(name = "cefr_level") val cefrLevel: String,
    @ColumnInfo(name = "version_type") val versionType: String,
    @ColumnInfo(name = "prompt_version") val promptVersion: String,
    @ColumnInfo(name = "model_marker") val modelMarker: String,
    val origin: String,
    @ColumnInfo(name = "variant_json") val variantJson: String,
    @ColumnInfo(name = "created_at") val createdAt: Long
)

@Entity(
    tableName = "lexical_request_cache",
    indices = [
        Index(value = ["request_key"], name = "idx_lexical_req_key", unique = true)
    ]
)
data class LexicalRequestCacheEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "request_key") val requestKey: String,
    @ColumnInfo(name = "response_json") val responseJson: String,
    @ColumnInfo(name = "model_marker") val modelMarker: String,
    val origin: String,
    @ColumnInfo(name = "created_at") val createdAt: Long
)

@Entity(
    tableName = "lexical_entries",
    indices = [
        Index(value = ["source_lang", "target_lang", "lemma", "sense_key"], name = "idx_lexical_sense", unique = true)
    ]
)
data class LexicalEntryEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "source_lang") val sourceLang: String,
    @ColumnInfo(name = "target_lang") val targetLang: String,
    val lemma: String,
    @ColumnInfo(name = "sense_key") val senseKey: String,
    @ColumnInfo(name = "entry_json") val entryJson: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)

@Entity(
    tableName = "audio_cache_index",
    indices = [
        Index(value = ["cache_key"], name = "idx_audio_cache_key", unique = true)
    ]
)
data class AudioCacheIndexEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "cache_key") val cacheKey: String,
    @ColumnInfo(name = "file_path") val filePath: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "last_accessed_at") val lastAccessedAt: Long
)

/**
 * Lista de lectura del usuario (1.16.0): «Leer luego» ([ReadingLists.READ_LATER], siempre existe) y
 * las listas por tema que cree. Un artículo en una lista no se recorta nunca, como un guardado.
 */
@Entity(tableName = "reading_lists")
data class ReadingListEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long
)

@Entity(
    tableName = "reading_list_items",
    primaryKeys = ["list_id", "article_id"],
    foreignKeys = [
        ForeignKey(
            entity = ReadingListEntity::class,
            parentColumns = ["id"],
            childColumns = ["list_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ArticleEntity::class,
            parentColumns = ["id"],
            childColumns = ["article_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["article_id"], name = "idx_reading_list_items_article")]
)
data class ReadingListItemEntity(
    @ColumnInfo(name = "list_id") val listId: String,
    @ColumnInfo(name = "article_id") val articleId: String,
    @ColumnInfo(name = "added_at") val addedAt: Long
)

object ReadingLists {
    /** La lista fija «Leer luego»; su nombre lo pone la interfaz en el idioma del móvil. */
    const val READ_LATER = "leer-luego"
    fun readLater(now: Long = 0L) = ReadingListEntity(id = READ_LATER, name = "", createdAt = now)
}

/**
 * 1.26.0: fila de las listas (Portada, Artículos). El cuerpo llega recortado a
 * [ArticleBodies.LIST_CHARS] caracteres y [bodyLength] dice cuánto mide entero: así abrir la app
 * no lee de golpe el texto completo de hasta 1.500 artículos. El lector pide el cuerpo entero.
 */
data class ArticleListRow(
    @Embedded val article: ArticleEntity,
    @ColumnInfo(name = "body_length") val bodyLength: Int
)

/** Lo que hace falta para decidir qué artículos se recortan (ver ArticleRetention). */
data class RetentionRow(
    val id: String,
    @ColumnInfo(name = "feed_id") val feedId: String,
    @ColumnInfo(name = "published_at") val publishedAt: Long
)

/**
 * Fuente oculta que guarda los artículos guardados de una fuente o categoría borrada: así un
 * favorito no se pierde al borrar su fuente. No se sincroniza ni sale en las listas.
 */
object SavedArchiveFeed {
    const val ID = "pulse-guardados"
    fun entity(): FeedEntity = FeedEntity(id = ID, title = "", url = "", category = "", lastSyncedAt = 0L)
}

/** Lo mínimo de un artículo para filtrarlo sin leer su texto (1.13.5, ver [NewsDao.getArticleRefsOfFeeds]). */
data class ArticleRef(
    val id: String,
    @ColumnInfo(name = "feed_id") val feedId: String,
    val url: String,
    @ColumnInfo(name = "is_bookmarked") val isBookmarked: Boolean
)

/** Dueño de cada artículo: la fuente que lo guardó (ver ArticleOwnership). */
data class ArticleOwner(
    val id: String,
    @ColumnInfo(name = "feed_id") val feedId: String
)

/** Foto encontrada para un artículo (ver [NewsDao.setArticleImages]). */
data class ArticleImageUpdate(val articleId: String, val imageUrl: String, val imageLocalPath: String?)

@Dao
interface NewsDao {
    @Query("SELECT * FROM feeds WHERE id != 'pulse-guardados' ORDER BY category ASC, title ASC")
    fun observeFeeds(): Flow<List<FeedEntity>>

    @Query("SELECT * FROM feeds WHERE id != 'pulse-guardados' ORDER BY category ASC, title ASC")
    suspend fun getAllFeeds(): List<FeedEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFeedIfMissing(feed: FeedEntity)

    /** Pasa los guardados de [feedId] a [toFeedId]; el medio queda en el autor si no había. */
    @Query(
        "UPDATE articles SET feed_id = :toFeedId, author = COALESCE(NULLIF(author, ''), :sourceName) " +
            "WHERE feed_id = :feedId AND (is_bookmarked = 1 OR id IN (SELECT article_id FROM reading_list_items))"
    )
    suspend fun moveBookmarkedArticles(feedId: String, toFeedId: String, sourceName: String): Int

    @Query("SELECT id, feed_id, published_at FROM articles WHERE is_bookmarked = 0 AND id NOT IN (SELECT article_id FROM reading_list_items)")
    suspend fun getRetentionRows(): List<RetentionRow>

    @Query("DELETE FROM articles WHERE id IN (:ids)")
    suspend fun deleteArticlesByIds(ids: List<String>): Int

    @Upsert
    suspend fun upsertFeeds(feeds: List<FeedEntity>)

    @Upsert
    suspend fun upsertFeed(feed: FeedEntity)

    @Query("DELETE FROM feeds WHERE id = :feedId")
    suspend fun deleteFeed(feedId: String)

    @Query("UPDATE feeds SET last_synced_at = :timestamp WHERE id = :feedId")
    suspend fun updateFeedLastSynced(feedId: String, timestamp: Long)

    /** Lo que edita el usuario; la sincronización nunca escribe estas columnas. */
    @Query("UPDATE feeds SET title = :title, url = :url, category = :category WHERE id = :feedId")
    suspend fun updateFeedDetails(feedId: String, title: String, url: String, category: String)

    /** Lo que guarda la sincronización, sin tocar nombre ni categoría (pueden cambiar mientras tanto). */
    @Query(
        """
        UPDATE feeds SET last_synced_at = :lastSyncedAt, etag = :etag, last_modified = :lastModified,
            consecutive_failures = :consecutiveFailures, backoff_until = :backoffUntil
        WHERE id = :feedId
        """
    )
    suspend fun updateFeedSyncState(
        feedId: String,
        lastSyncedAt: Long,
        etag: String?,
        lastModified: String?,
        consecutiveFailures: Int,
        backoffUntil: Long
    )

    /** La dirección real del feed (redirecciones), solo si el usuario no la ha cambiado entretanto. */
    @Query("UPDATE feeds SET url = :newUrl WHERE id = :feedId AND url = :oldUrl")
    suspend fun updateFeedUrlIfUnchanged(feedId: String, oldUrl: String, newUrl: String)

    @Query("UPDATE feeds SET title = :title WHERE id = :feedId AND title = ''")
    suspend fun fillFeedTitleIfBlank(feedId: String, title: String)

    /**
     * 1.33.0: lo que deja una fuente al sincronizar, en una sola transacción. Antes eran hasta
     * cuatro escrituras sueltas y cada una hacía que Room volviera a leer la lista y la Portada se
     * rehiciera otra vez (tirones al actualizar).
     */
    @Transaction
    suspend fun saveFeedSync(
        state: FeedEntity,
        originalUrl: String,
        fillTitle: Boolean,
        newArticles: List<ArticleEntity>
    ) {
        updateFeedSyncState(
            state.id, state.lastSyncedAt, state.etag, state.lastModified,
            state.consecutiveFailures, state.backoffUntil
        )
        if (state.url != originalUrl) updateFeedUrlIfUnchanged(state.id, originalUrl, state.url)
        if (fillTitle) fillFeedTitleIfBlank(state.id, state.title)
        if (newArticles.isNotEmpty()) insertNewArticles(newArticles)
    }

    @Query("UPDATE feeds SET category = :newName WHERE category = :oldName")
    suspend fun renameCategory(oldName: String, newName: String)

    @Query("UPDATE feeds SET category = :category WHERE id IN (:feedIds)")
    suspend fun setFeedsCategory(feedIds: List<String>, category: String)

    @Query("DELETE FROM feeds WHERE category = :category")
    suspend fun deleteFeedsInCategory(category: String)

    @Query("SELECT * FROM articles ORDER BY published_at DESC")
    fun observeArticles(): Flow<List<ArticleEntity>>

    /** Listas: cuerpo recortado (el 2000 es [ArticleBodies.LIST_CHARS]) y su largo entero. */
    @Query(
        """
        SELECT id, feed_id, timeline_id, title, rewritten_title, author,
            substr(content_markdown, 1, 2000) AS content_markdown,
            summary, summary_origin, url, image_local_path, published_at, is_read, is_bookmarked,
            is_truncated, image_url, length(content_markdown) AS body_length
        FROM articles ORDER BY published_at DESC
        """
    )
    fun observeArticleList(): Flow<List<ArticleListRow>>

    @Query("SELECT content_markdown FROM articles WHERE id = :articleId LIMIT 1")
    suspend fun getArticleBody(articleId: String): String?

    /** El texto entero de un artículo que llegó cortado (1.42.0). */
    @Query("UPDATE articles SET content_markdown = :body, is_truncated = :isTruncated WHERE id = :articleId")
    suspend fun updateArticleBody(articleId: String, body: String, isTruncated: Boolean)

    /** Guarda el cuerpo de varios artículos de una vez (2.12.1). */
    @Transaction
    suspend fun updateArticleBodies(articles: List<ArticleEntity>) {
        articles.forEach { updateArticleBody(it.id, it.contentMarkdown, it.isTruncated) }
    }

    /** Artículos cuyo cuerpo contiene [fragment], del más reciente al más antiguo. */
    @Query("SELECT id FROM articles WHERE instr(content_markdown, :fragment) > 0 ORDER BY published_at DESC")
    suspend fun articleIdsWithText(fragment: String): List<String>

    @Query("SELECT * FROM articles WHERE is_bookmarked = 1 ORDER BY published_at DESC")
    fun observeBookmarkedArticles(): Flow<List<ArticleEntity>>

    @Query("SELECT * FROM articles WHERE feed_id = :feedId ORDER BY published_at DESC")
    fun observeArticlesByFeed(feedId: String): Flow<List<ArticleEntity>>

    @Query("SELECT * FROM articles WHERE timeline_id = :timelineId ORDER BY published_at ASC")
    fun observeTimelineArticles(timelineId: String): Flow<List<ArticleEntity>>

    @Query(
        """
        SELECT * FROM articles
        WHERE title LIKE '%' || :query || '%'
           OR content_markdown LIKE '%' || :query || '%'
           OR COALESCE(summary, '') LIKE '%' || :query || '%'
        ORDER BY published_at DESC
        """
    )
    fun searchArticles(query: String): Flow<List<ArticleEntity>>

    @Query("SELECT * FROM articles WHERE id = :articleId LIMIT 1")
    suspend fun getArticleById(articleId: String): ArticleEntity?

    @Query("SELECT id FROM articles")
    suspend fun getExistingArticleIds(): List<String>

    @Query("SELECT id, feed_id FROM articles")
    suspend fun getArticleOwners(): List<ArticleOwner>

    /** Solo artículos nuevos: uno que ya existe no cambia de fuente ni pierde leído o favorito. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNewArticles(articles: List<ArticleEntity>)

    @Upsert
    suspend fun upsertArticles(articles: List<ArticleEntity>)

    @Query("UPDATE articles SET is_read = :isRead WHERE id = :articleId")
    suspend fun setArticleRead(articleId: String, isRead: Boolean)

    @Query("UPDATE articles SET is_bookmarked = :isBookmarked WHERE id = :articleId")
    suspend fun setArticleBookmarked(articleId: String, isBookmarked: Boolean)

    @Query("SELECT COUNT(*) FROM articles WHERE is_bookmarked = 0 AND is_read = 0 AND published_at < :olderThanMs AND id NOT IN (SELECT article_id FROM reading_list_items)")
    suspend fun countPurgeCandidates(olderThanMs: Long): Int

    @Query("DELETE FROM articles WHERE is_bookmarked = 0 AND is_read = 0 AND published_at < :olderThanMs AND id NOT IN (SELECT article_id FROM reading_list_items)")
    suspend fun purgeOldUnreadArticles(olderThanMs: Long): Int

    /** Keeps only the newest [keep] articles that aren't bookmarked; bookmarks are never removed. */
    @Query(
        """
        DELETE FROM articles WHERE is_bookmarked = 0
            AND id NOT IN (SELECT article_id FROM reading_list_items)
            AND id NOT IN (
                SELECT id FROM articles WHERE is_bookmarked = 0 ORDER BY published_at DESC LIMIT :keep
            )
        """
    )
    suspend fun trimArticlesToNewest(keep: Int): Int

    /**
     * 1.13.5: recorta en SQL los textos de una fila demasiado grande, sin leerla. Una fila que no
     * cabe en la ventana de 2 MB del cursor cerraba la app al cargar todos los artículos
     * («Couldn't read row …, col 0 from CursorWindow»). Las fotos con dirección enorme o `data:`
     * se quitan (se vuelven a buscar). Ver [ArticleLimits].
     */
    @Query(
        """
        UPDATE articles SET
            title = substr(title, 1, :maxTitle),
            rewritten_title = substr(rewritten_title, 1, :maxTitle),
            author = substr(author, 1, :maxAuthor),
            content_markdown = substr(content_markdown, 1, :maxContent),
            summary = substr(summary, 1, :maxSummary),
            summary_origin = substr(summary_origin, 1, :maxAuthor),
            url = substr(url, 1, :maxUrl),
            image_url = CASE WHEN length(image_url) > :maxUrl OR image_url LIKE 'data:%' THEN NULL ELSE image_url END,
            image_local_path = CASE WHEN length(image_local_path) > :maxUrl THEN NULL ELSE image_local_path END
        WHERE length(title) > :maxTitle OR length(rewritten_title) > :maxTitle
            OR length(author) > :maxAuthor OR length(content_markdown) > :maxContent
            OR length(summary) > :maxSummary OR length(summary_origin) > :maxAuthor
            OR length(url) > :maxUrl OR length(image_url) > :maxUrl OR image_url LIKE 'data:%'
            OR length(image_local_path) > :maxUrl
        """
    )
    suspend fun capOversizedArticleText(
        maxTitle: Int,
        maxAuthor: Int,
        maxContent: Int,
        maxSummary: Int,
        maxUrl: Int
    ): Int

    /** Solo id, fuente, dirección y guardado de las fuentes dadas: nunca el cuerpo (1.13.5). */
    @Query("SELECT id, feed_id, url, is_bookmarked FROM articles WHERE feed_id IN (:feedIds)")
    suspend fun getArticleRefsOfFeeds(feedIds: List<String>): List<ArticleRef>

    @Query("DELETE FROM articles WHERE id = :articleId")
    suspend fun deleteArticleById(articleId: String)

    @Query("DELETE FROM articles WHERE feed_id = :feedId AND is_bookmarked = 0 AND id NOT IN (SELECT article_id FROM reading_list_items)")
    suspend fun deleteUnsavedArticlesOfFeed(feedId: String)

    /** Carga la tabla entera con el cuerpo: solo para tests. La app usa proyecciones (1.13.5). */
    @Query("SELECT * FROM articles")
    suspend fun getAllArticlesOnce(): List<ArticleEntity>

    @Query("UPDATE articles SET summary = :summary, summary_origin = :summaryOrigin WHERE id = :articleId")
    suspend fun updateArticleSummary(articleId: String, summary: String, summaryOrigin: String)

    @Query("UPDATE articles SET rewritten_title = :rewrittenTitle WHERE id = :articleId")
    suspend fun updateArticleRewrittenTitle(articleId: String, rewrittenTitle: String)

    /** Foto de la web de la noticia cuyo archivo local es [imageLocalPath] (para volver a bajarla). */
    @Query("SELECT image_url FROM articles WHERE image_local_path = :imageLocalPath AND image_url IS NOT NULL AND image_url != '' LIMIT 1")
    suspend fun imageUrlForLocalPath(imageLocalPath: String): String?

    /** Noticias de antes de la v7 (sin dirección de foto), las más recientes primero. */
    @Query("SELECT * FROM articles WHERE image_url IS NULL ORDER BY published_at DESC LIMIT :limit")
    suspend fun articlesWithoutImageUrl(limit: Int): List<ArticleEntity>

    /** Guarda la foto encontrada; `image_url` vacío marca «ya mirada, sin foto» para no volver a bajar la página. */
    @Query("UPDATE articles SET image_url = :imageUrl, image_local_path = :imageLocalPath WHERE id = :articleId")
    suspend fun setArticleImage(articleId: String, imageUrl: String, imageLocalPath: String?)

    @Query("UPDATE articles SET image_local_path = :imageLocalPath WHERE image_url = :imageUrl")
    suspend fun updateArticleImagePathForUrl(imageUrl: String, imageLocalPath: String)

    /** 1.33.0: las fotos recuperadas de una tanda, de una vez (una sola relectura de la lista). */
    @Transaction
    suspend fun setArticleImages(images: List<ArticleImageUpdate>) {
        images.forEach { setArticleImage(it.articleId, it.imageUrl, it.imageLocalPath) }
    }

    @Query("UPDATE articles SET image_local_path = :imageLocalPath WHERE id = :articleId")
    suspend fun updateArticleImageLocalPath(articleId: String, imageLocalPath: String?)

    @Query("SELECT * FROM article_timelines ORDER BY last_updated_at DESC")
    fun observeTimelines(): Flow<List<ArticleTimelineEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTimeline(timeline: ArticleTimelineEntity)

    @Query("SELECT * FROM article_quick_action_cache WHERE article_id = :articleId AND action_type = :actionType AND input_hash = :inputHash LIMIT 1")
    suspend fun getQuickActionCache(articleId: String, actionType: String, inputHash: String): QuickActionCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQuickActionCache(entry: QuickActionCacheEntity)

    @Query("DELETE FROM article_quick_action_cache")
    suspend fun clearQuickActionCache()

    @Query("SELECT * FROM claim_reviews ORDER BY synced_at DESC")
    fun observeClaimReviews(): Flow<List<ClaimReviewEntity>>

    @Query("SELECT * FROM claim_reviews ORDER BY synced_at DESC")
    suspend fun getAllClaimReviews(): List<ClaimReviewEntity>

    @Query("SELECT COUNT(*) FROM claim_reviews")
    suspend fun getClaimReviewCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertClaimReviews(entries: List<ClaimReviewEntity>)

    @Query("DELETE FROM claim_reviews WHERE review_url IN (:urls)")
    suspend fun deleteClaimReviewsByUrls(urls: List<String>)

    @Query(
        """
        DELETE FROM claim_reviews
        WHERE id NOT IN (
            SELECT id FROM claim_reviews
            ORDER BY synced_at DESC
            LIMIT :maxCount
        )
        """
    )
    suspend fun trimOldestClaimReviews(maxCount: Int)

    @Query("DELETE FROM claim_reviews")
    suspend fun clearClaimReviews()

    @Query(
        """
        SELECT * FROM article_variants
        WHERE article_id = :articleId AND source_hash = :sourceHash AND target_lang = :targetLang
          AND cefr_level = :cefrLevel AND version_type = :versionType AND prompt_version = :promptVersion
        ORDER BY created_at DESC LIMIT 1
        """
    )
    suspend fun getArticleVariant(
        articleId: String,
        sourceHash: String,
        targetLang: String,
        cefrLevel: String,
        versionType: String,
        promptVersion: String
    ): ArticleVariantEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArticleVariant(variant: ArticleVariantEntity)

    @Query("DELETE FROM article_variants")
    suspend fun clearArticleVariants()

    @Query("SELECT * FROM lexical_request_cache WHERE request_key = :requestKey LIMIT 1")
    suspend fun getLexicalRequestCache(requestKey: String): LexicalRequestCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLexicalRequestCache(entry: LexicalRequestCacheEntity)

    @Query("DELETE FROM lexical_request_cache")
    suspend fun clearLexicalRequestCache()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLexicalEntry(entry: LexicalEntryEntity)

    @Query("SELECT * FROM lexical_entries WHERE source_lang = :sourceLang AND target_lang = :targetLang AND lemma = :lemma AND sense_key = :senseKey LIMIT 1")
    suspend fun getLexicalEntry(sourceLang: String, targetLang: String, lemma: String, senseKey: String): LexicalEntryEntity?

    @Query("DELETE FROM lexical_entries")
    suspend fun clearLexicalEntries()

    @Query(
        """
        SELECT articles.id FROM articles
        JOIN articles_fts ON articles.rowid = articles_fts.docid
        WHERE articles_fts MATCH :ftsQuery
        ORDER BY articles.published_at DESC
        LIMIT :limit
        """
    )
    suspend fun searchArticleIdsFts(ftsQuery: String, limit: Int = 250): List<String>
}

/** Listas de lectura (1.16.0). Aparte de [NewsDao] para no tocar sus dobles de test. */
@Dao
interface ReadingListDao {
    @Query("SELECT * FROM reading_lists ORDER BY CASE WHEN id = 'leer-luego' THEN 0 ELSE 1 END, created_at ASC")
    fun observeReadingLists(): Flow<List<ReadingListEntity>>

    @Query("SELECT * FROM reading_list_items ORDER BY added_at DESC")
    fun observeReadingListItems(): Flow<List<ReadingListItemEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertReadingList(list: ReadingListEntity)

    @Query("UPDATE reading_lists SET name = :name WHERE id = :listId")
    suspend fun renameReadingList(listId: String, name: String)

    @Query("DELETE FROM reading_lists WHERE id = :listId AND id != 'leer-luego'")
    suspend fun deleteReadingList(listId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addReadingListItem(item: ReadingListItemEntity)

    @Query("DELETE FROM reading_list_items WHERE list_id = :listId AND article_id = :articleId")
    suspend fun removeReadingListItem(listId: String, articleId: String)

    @Query(
        """
        SELECT articles.* FROM articles JOIN reading_list_items ON reading_list_items.article_id = articles.id
        WHERE reading_list_items.list_id = :listId ORDER BY reading_list_items.added_at DESC
        """
    )
    suspend fun getReadingListArticles(listId: String): List<ArticleEntity>
}

@Database(
    entities = [
        FeedEntity::class,
        ArticleEntity::class,
        ArticleFtsEntity::class,
        ArticleTimelineEntity::class,
        QuickActionCacheEntity::class,
        ClaimReviewEntity::class,
        ArticleVariantEntity::class,
        LexicalRequestCacheEntity::class,
        LexicalEntryEntity::class,
        AudioCacheIndexEntity::class,
        ReadingListEntity::class,
        ReadingListItemEntity::class
    ],
    version = 8,
    exportSchema = true
)
abstract class NewsDatabase : RoomDatabase() {
    abstract fun newsDao(): NewsDao
    abstract fun readingListDao(): ReadingListDao

    companion object {
        const val DATABASE_NAME = "pulso_news.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `claim_reviews` (
                        `id` TEXT NOT NULL,
                        `claim_text` TEXT NOT NULL,
                        `rating_label` TEXT NOT NULL,
                        `publisher_name` TEXT NOT NULL,
                        `review_url` TEXT NOT NULL,
                        `source_provider` TEXT NOT NULL,
                        `published_date` TEXT,
                        `synced_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `idx_claim_reviews_provider` ON `claim_reviews` (`source_provider`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `idx_claim_reviews_synced_at` ON `claim_reviews` (`synced_at`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `articles` ADD COLUMN `summary_origin` TEXT")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `article_variants` (
                        `id` TEXT NOT NULL,
                        `article_id` TEXT NOT NULL,
                        `source_hash` TEXT NOT NULL,
                        `target_lang` TEXT NOT NULL,
                        `cefr_level` TEXT NOT NULL,
                        `version_type` TEXT NOT NULL,
                        `prompt_version` TEXT NOT NULL,
                        `model_marker` TEXT NOT NULL,
                        `origin` TEXT NOT NULL,
                        `variant_json` TEXT NOT NULL,
                        `created_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `idx_variant_lookup` ON `article_variants` (`article_id`, `source_hash`, `target_lang`, `cefr_level`, `version_type`, `prompt_version`, `model_marker`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `lexical_request_cache` (
                        `id` TEXT NOT NULL,
                        `request_key` TEXT NOT NULL,
                        `response_json` TEXT NOT NULL,
                        `model_marker` TEXT NOT NULL,
                        `origin` TEXT NOT NULL,
                        `created_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `idx_lexical_req_key` ON `lexical_request_cache` (`request_key`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `lexical_entries` (
                        `id` TEXT NOT NULL,
                        `source_lang` TEXT NOT NULL,
                        `target_lang` TEXT NOT NULL,
                        `lemma` TEXT NOT NULL,
                        `sense_key` TEXT NOT NULL,
                        `entry_json` TEXT NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `idx_lexical_sense` ON `lexical_entries` (`source_lang`, `target_lang`, `lemma`, `sense_key`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `audio_cache_index` (
                        `id` TEXT NOT NULL,
                        `cache_key` TEXT NOT NULL,
                        `file_path` TEXT NOT NULL,
                        `size_bytes` INTEGER NOT NULL,
                        `last_accessed_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `idx_audio_cache_key` ON `audio_cache_index` (`cache_key`)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `feeds` ADD COLUMN `etag` TEXT")
                db.execSQL("ALTER TABLE `feeds` ADD COLUMN `last_modified` TEXT")
                db.execSQL("ALTER TABLE `feeds` ADD COLUMN `consecutive_failures` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `feeds` ADD COLUMN `backoff_until` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `articles` ADD COLUMN `is_truncated` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `articles_fts` USING FTS4(`title` TEXT NOT NULL, `content_markdown` TEXT NOT NULL, content=`articles`)")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_articles_fts_BEFORE_UPDATE BEFORE UPDATE ON `articles` BEGIN DELETE FROM `articles_fts` WHERE `docid`=OLD.`rowid`; END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_articles_fts_BEFORE_DELETE BEFORE DELETE ON `articles` BEGIN DELETE FROM `articles_fts` WHERE `docid`=OLD.`rowid`; END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_articles_fts_AFTER_UPDATE AFTER UPDATE ON `articles` BEGIN INSERT INTO `articles_fts`(`docid`, `title`, `content_markdown`) VALUES (NEW.`rowid`, NEW.`title`, NEW.`content_markdown`); END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_articles_fts_AFTER_INSERT AFTER INSERT ON `articles` BEGIN INSERT INTO `articles_fts`(`docid`, `title`, `content_markdown`) VALUES (NEW.`rowid`, NEW.`title`, NEW.`content_markdown`); END")
                db.execSQL("INSERT INTO `articles_fts`(`articles_fts`) VALUES('rebuild')")
            }
        }

        /** Rehace el índice de búsqueda con unicode61; los triggers de Room siguen valiendo. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `articles_fts`")
                db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `articles_fts` USING FTS4(`title` TEXT NOT NULL, `content_markdown` TEXT NOT NULL, tokenize=unicode61, content=`articles`)")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_articles_fts_BEFORE_UPDATE BEFORE UPDATE ON `articles` BEGIN DELETE FROM `articles_fts` WHERE `docid`=OLD.`rowid`; END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_articles_fts_BEFORE_DELETE BEFORE DELETE ON `articles` BEGIN DELETE FROM `articles_fts` WHERE `docid`=OLD.`rowid`; END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_articles_fts_AFTER_UPDATE AFTER UPDATE ON `articles` BEGIN INSERT INTO `articles_fts`(`docid`, `title`, `content_markdown`) VALUES (NEW.`rowid`, NEW.`title`, NEW.`content_markdown`); END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_articles_fts_AFTER_INSERT AFTER INSERT ON `articles` BEGIN INSERT INTO `articles_fts`(`docid`, `title`, `content_markdown`) VALUES (NEW.`rowid`, NEW.`title`, NEW.`content_markdown`); END")
                db.execSQL("INSERT INTO `articles_fts`(`articles_fts`) VALUES('rebuild')")
            }
        }

        /** Guarda la dirección web de la foto para recuperarla si se borra el archivo local. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `articles` ADD COLUMN `image_url` TEXT")
            }
        }

        /** Listas de lectura (1.16.0): «Leer luego» y las listas por tema. */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `reading_lists` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `created_at` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `reading_list_items` (`list_id` TEXT NOT NULL, `article_id` TEXT NOT NULL, `added_at` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`list_id`, `article_id`), " +
                        "FOREIGN KEY(`list_id`) REFERENCES `reading_lists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                        "FOREIGN KEY(`article_id`) REFERENCES `articles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `idx_reading_list_items_article` ON `reading_list_items` (`article_id`)")
                db.execSQL("INSERT OR IGNORE INTO `reading_lists` (`id`, `name`, `created_at`) VALUES ('leer-luego', '', 0)")
            }
        }

        @Volatile
        private var instance: NewsDatabase? = null

        fun getInstance(context: Context): NewsDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NewsDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
