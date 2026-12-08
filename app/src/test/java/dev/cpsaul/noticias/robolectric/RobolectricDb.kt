package dev.cpsaul.noticias.robolectric

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.cpsaul.noticias.data.local.ArticleEntity
import dev.cpsaul.noticias.data.local.FeedEntity
import dev.cpsaul.noticias.data.local.NewsDatabase

/** Base de datos Room real (SQLite de Robolectric) en memoria, una por test. */
internal object RobolectricDb {
    fun context(): Context = ApplicationProvider.getApplicationContext()

    /**
     * Sin las fuentes de recetas del primer arranque ni la actualización al abrir: las dos
     * sincronizarían por la red.
     */
    fun skipRecipeSeed() {
        dev.cpsaul.noticias.sync.AutoSyncPolicy.enabled = false
        dev.cpsaul.noticias.data.local.AppPreferences(context()).markRecipesSeeded()
    }

    fun inMemory(): NewsDatabase =
        Room.inMemoryDatabaseBuilder(context(), NewsDatabase::class.java)
            .allowMainThreadQueries()
            .build()

    fun feed(id: String = "feed-1", title: String = "Der Standard") = FeedEntity(
        id = id,
        title = title,
        url = "https://example.org/$id.xml",
        category = "General",
        lastSyncedAt = 0L
    )

    fun article(
        id: String,
        title: String,
        body: String,
        feedId: String = "feed-1",
        publishedAt: Long = 1_000L,
        summary: String? = null,
        bookmarked: Boolean = false
    ) = ArticleEntity(
        id = id,
        feedId = feedId,
        title = title,
        contentMarkdown = body,
        summary = summary,
        url = "https://example.org/$id",
        publishedAt = publishedAt,
        isBookmarked = bookmarked
    )
}
