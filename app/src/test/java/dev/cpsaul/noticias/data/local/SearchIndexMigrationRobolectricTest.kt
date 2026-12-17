package dev.cpsaul.noticias.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Migración 5 → 6 con SQLite real (Robolectric): una base de la versión 5, con artículos, se abre
 * con Room. Room comprueba que el esquema migrado es el que espera y el índice de búsqueda
 * (ahora unicode61) encuentra palabras sin mayúsculas ni tildes, también en el cuerpo.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class SearchIndexMigrationRobolectricTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val dbName = "migracion-5-6.db"
    private var room: NewsDatabase? = null

    @After
    fun tearDown() {
        room?.close()
        context.deleteDatabase(dbName)
    }

    private fun schemaV5(): JSONObject {
        val file = listOf(
            File("schemas/dev.cpsaul.noticias.data.local.NewsDatabase/5.json"),
            File("app/schemas/dev.cpsaul.noticias.data.local.NewsDatabase/5.json")
        ).first { it.isFile }
        return JSONObject(file.readText()).getJSONObject("database")
    }

    /** Crea la base tal como la dejaba la versión 5 de la app, con el índice «simple». */
    private fun createV5Database() {
        val schema = schemaV5()
        val path = context.getDatabasePath(dbName).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                entity.optJSONArray("indices")?.let { indices ->
                    for (j in 0 until indices.length()) {
                        db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                    }
                }
                entity.optJSONArray("contentSyncTriggers")?.let { triggers ->
                    for (j in 0 until triggers.length()) db.execSQL(triggers.getString(j))
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.execSQL("INSERT INTO feeds (id, title, url, category, last_synced_at) VALUES ('f', 'Der Standard', 'https://example.org/rss', 'General', 0)")
            insertArticle(db, "at", "Österreich erhöht die Pensionen", "Die Regierung in Wien hat die Erhöhung beschlossen.")
            insertArticle(db, "es", "Récord de renovables", "La energía solar y la eólica cubrieron el 62 % de la demanda en Österreich y España.")
            insertArticle(db, "ot", "Otra noticia", "Nada que ver.")
            db.version = 5
        }
    }

    private fun insertArticle(db: SQLiteDatabase, id: String, title: String, body: String) {
        db.execSQL(
            "INSERT INTO articles (id, feed_id, title, content_markdown, url, published_at) VALUES (?, 'f', ?, ?, ?, 0)",
            arrayOf<Any>(id, title, body, "https://example.org/$id")
        )
    }

    private fun openWithRoom(): NewsDatabase =
        Room.databaseBuilder(context, NewsDatabase::class.java, dbName)
            .addMigrations(
                NewsDatabase.MIGRATION_1_2,
                NewsDatabase.MIGRATION_2_3,
                NewsDatabase.MIGRATION_3_4,
                NewsDatabase.MIGRATION_4_5,
                NewsDatabase.MIGRATION_5_6,
                NewsDatabase.MIGRATION_6_7,
                NewsDatabase.MIGRATION_7_8
            )
            .allowMainThreadQueries()
            .build()
            .also { room = it }

    @Test
    fun migratedIndexIgnoresCaseAndAccentsInTitleAndBody() = runBlocking {
        createV5Database()
        val dao = openWithRoom().newsDao()

        // Room ha validado el esquema al abrir; los artículos de antes siguen ahí.
        assertEquals(3, dao.getExistingArticleIds().size)

        assertEquals(setOf("at", "es"), dao.searchArticleIdsFts("osterreich*").toSet())
        assertEquals(setOf("at", "es"), dao.searchArticleIdsFts("ÖSTERREICH*").toSet())
        assertEquals(listOf("es"), dao.searchArticleIdsFts("energia*"))
        assertEquals(listOf("es"), dao.searchArticleIdsFts("eolica*"))
    }

    @Test
    fun indexStaysInSyncAfterMigration() = runBlocking {
        createV5Database()
        val dao = openWithRoom().newsDao()

        dao.upsertArticles(
            listOf(
                ArticleEntity(
                    id = "nuevo",
                    feedId = "f",
                    title = "Múnich amplía el metro",
                    contentMarkdown = "La línea U9 costará 1.000 millones.",
                    url = "https://example.org/nuevo",
                    publishedAt = 1L
                )
            )
        )
        assertEquals(listOf("nuevo"), dao.searchArticleIdsFts("munich*"))
        assertEquals(listOf("nuevo"), dao.searchArticleIdsFts("linea*"))

        dao.deleteArticleById("nuevo")
        assertTrue(dao.searchArticleIdsFts("munich*").isEmpty())
    }

    @Test
    fun photoUrlSurvivesMigrationAndFindsTheLocalFile() = runBlocking {
        createV5Database()
        val dao = openWithRoom().newsDao()
        dao.upsertArticles(
            listOf(
                ArticleEntity(
                    id = "foto",
                    feedId = "f",
                    title = "Con foto",
                    contentMarkdown = "Texto.",
                    url = "https://example.org/foto",
                    imageLocalPath = "/cache/abc.img",
                    publishedAt = 1L,
                    imageUrl = "https://example.org/foto.jpg"
                )
            )
        )
        assertEquals("https://example.org/foto.jpg", dao.imageUrlForLocalPath("/cache/abc.img"))
        // Las noticias de antes de la v7 no tienen dirección: no se inventa ninguna.
        assertEquals(null, dao.imageUrlForLocalPath("/cache/otra.img"))
    }
}
