package dev.cpsaul.noticias.data.local

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteTransactionListener
import android.os.CancellationSignal
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.sqlite.db.SupportSQLiteStatement
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Locale

/**
 * Ejecuta y valida las migraciones reales de Room (`MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`)
 * sobre SQLite real usando los esquemas exportados en `app/schemas/` sin depender de descargas en red.
 */
class NewsDatabaseMigrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun schemaDir(): File {
        val candidates = listOf(
            File("schemas/dev.cpsaul.noticias.data.local.NewsDatabase"),
            File("app/schemas/dev.cpsaul.noticias.data.local.NewsDatabase")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("No se encontró el directorio de esquemas Room en ${File(".").absolutePath}")
    }

    private fun createV1SchemaSql(): List<String> {
        val v1Json = JSONObject(File(schemaDir(), "1.json").readText())
        val entities = v1Json.getJSONObject("database").getJSONArray("entities")
        val stmts = mutableListOf<String>()
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            val tableName = entity.getString("tableName")
            val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
            stmts += createSql
            val indices = entity.optJSONArray("indices") ?: continue
            for (j in 0 until indices.length()) {
                val idx = indices.getJSONObject(j)
                stmts += idx.getString("createSql").replace("\${TABLE_NAME}", tableName)
            }
        }
        return stmts
    }

    private fun expectedV4Tables(): Set<String> {
        val v4Json = JSONObject(File(schemaDir(), "4.json").readText())
        val entities = v4Json.getJSONObject("database").getJSONArray("entities")
        return (0 until entities.length()).map { entities.getJSONObject(it).getString("tableName") }.toSet()
    }

    private fun runPythonSqlite(dbFile: File, sqlBatch: String): String {
        val script = """
            import sqlite3, sys
            db_path = sys.argv[1]
            sql = sys.stdin.read()
            conn = sqlite3.connect(db_path)
            conn.executescript(sql)
            conn.commit()
            conn.close()
        """.trimIndent()
        val proc = ProcessBuilder("python3", "-c", script, dbFile.absolutePath)
            .redirectErrorStream(true)
            .start()
        proc.outputStream.bufferedWriter().use { it.write(sqlBatch) }
        val output = proc.inputStream.bufferedReader().readText()
        val code = proc.waitFor()
        if (code != 0) error("SQLite failed ($code): $output\nSQL:\n$sqlBatch")
        return output
    }

    private fun queryPythonSqlite(dbFile: File, query: String): List<String> {
        val script = """
            import sqlite3, sys
            conn = sqlite3.connect(sys.argv[1])
            cur = conn.execute(sys.argv[2])
            for row in cur.fetchall():
                print("|".join("" if v is None else str(v) for v in row))
            conn.close()
        """.trimIndent()
        val proc = ProcessBuilder("python3", "-c", script, dbFile.absolutePath, query)
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader().readText()
        val code = proc.waitFor()
        if (code != 0) error("SQLite query failed ($code): $output")
        return output.lines().filter { it.isNotEmpty() }
    }

    private fun recordingSqliteDb(dbFile: File): SupportSQLiteDatabase =
        java.lang.reflect.Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            when (method.name) {
                "execSQL" -> {
                    val sql = args?.firstOrNull() as? String ?: ""
                    runPythonSqlite(dbFile, "$sql;")
                    Unit
                }
                "close" -> Unit
                "isOpen", "isDatabaseIntegrityOk" -> true
                "inTransaction", "isReadOnly", "isWriteAheadLoggingEnabled" -> false
                else -> throw UnsupportedOperationException("Unsupported SupportSQLiteDatabase.${method.name}")
            }
        } as SupportSQLiteDatabase

    @Test
    fun migrate1To4_executesAllMigrationsOnRealSqliteWithLargeDatasetAndMatchesV4Schema() {
        val dbFile = tempFolder.newFile("pulso_migration_test.db")
        val initSql = buildString {
            createV1SchemaSql().forEach { append(it).append(";\n") }
            append(
                """
                INSERT INTO feeds (id, title, url, category, icon_url, last_synced_at)
                VALUES ('feed-bulk', 'Bulk Feed', 'https://example.com/rss', 'Tech', NULL, 1000);
                """.trimIndent()
            )
            append("\n")
            for (i in 1..500) {
                append(
                    """
                    INSERT INTO articles (id, feed_id, title, author, content_markdown, summary, url, image_local_path, published_at, is_read, is_bookmarked)
                    VALUES ('art-$i', 'feed-bulk', 'Title $i', 'Author', 'Body $i', NULL, 'https://example.com/$i', NULL, ${1000 + i}, ${i % 2}, ${if (i % 10 == 0) 1 else 0});
                    """.trimIndent()
                )
                append("\n")
            }
        }
        runPythonSqlite(dbFile, initSql)

        val sqliteDb = recordingSqliteDb(dbFile)
        NewsDatabase.MIGRATION_1_2.migrate(sqliteDb)
        NewsDatabase.MIGRATION_2_3.migrate(sqliteDb)
        NewsDatabase.MIGRATION_3_4.migrate(sqliteDb)
        NewsDatabase.MIGRATION_4_5.migrate(sqliteDb)

        val actualTables = queryPythonSqlite(
            dbFile,
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'"
        ).toSet()

        expectedV4Tables().forEach { expectedTable ->
            assertTrue("Missing table $expectedTable after 1->5 migration", expectedTable in actualTables)
        }
        assertTrue("Missing articles_fts after MIGRATION_4_5", "articles_fts" in actualTables)

        val articleCols = queryPythonSqlite(dbFile, "PRAGMA table_info(articles)")
            .map { it.split("|")[1] }
            .toSet()
        assertTrue("Missing summary_origin column after MIGRATION_2_3", "summary_origin" in articleCols)
        assertTrue("Missing is_truncated column after MIGRATION_4_5", "is_truncated" in articleCols)

        val feedCols = queryPythonSqlite(dbFile, "PRAGMA table_info(feeds)")
            .map { it.split("|")[1] }
            .toSet()
        assertTrue("Missing etag column after MIGRATION_4_5", "etag" in feedCols)
        assertTrue("Missing backoff_until column after MIGRATION_4_5", "backoff_until" in feedCols)

        assertEquals(listOf("500"), queryPythonSqlite(dbFile, "SELECT COUNT(*) FROM articles"))
        assertEquals(listOf("50"), queryPythonSqlite(dbFile, "SELECT COUNT(*) FROM articles WHERE is_bookmarked = 1"))

        val ftsHits = queryPythonSqlite(
            dbFile,
            "SELECT articles.id FROM articles JOIN articles_fts ON articles.rowid = articles_fts.docid WHERE articles_fts MATCH 'Title 42'"
        )
        assertTrue("Expected FTS4 match for 'Title 42'", "art-42" in ftsHits)
    }
}
