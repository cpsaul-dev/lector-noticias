package dev.cpsaul.noticias.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupMergeTest {

    private fun feed(id: String, category: String = "General") = BackupFeed(id, "Medio $id", "https://$id.example/rss", category)

    private fun article(id: String) = BackupArticle(
        id = id, feedId = "f1", sourceName = "Der Standard", title = "Titular $id", author = null,
        contentMarkdown = "Texto", summary = null, url = "https://example.org/$id", imageUrl = null, publishedAt = 10L
    )

    private fun word(lemma: String, id: String = "id-$lemma", updatedAt: Long = 1L, known: Boolean = false) = BackupVocab(
        id = id, targetLang = "de", explanationLang = "es", lemma = lemma, surfaceForm = lemma, senseKey = "",
        contextualMeaning = "", partOfSpeech = "NOUN", grammarJson = "{}", exampleSentence = "", sourceArticleId = null,
        state = "LEARNING", declaredKnown = known, isSaved = true, exposureCount = 0, lookupCount = 1, updatedAt = updatedAt
    )

    private fun card(lemma: String, last: Long) = BackupCard(
        vocabKey = vocabKey("de", lemma, ""), targetLang = "de", stabilityDays = 1.5, difficulty = 5.0,
        reps = 1, lapses = 0, consecutiveGood = 1, lastReviewMillis = last, nextReviewMillis = last + 1000, fsrsVersion = "fsrs-6"
    )

    @Test
    fun firstSyncJoinsBothDevices() {
        val local = BackupDoc(feeds = listOf(feed("a")), bookmarks = listOf(article("1")), vocabulary = listOf(word("Haus")))
        val remote = BackupDoc(feeds = listOf(feed("b")), bookmarks = listOf(article("2")), vocabulary = listOf(word("Baum")))
        val merged = BackupMerge.merge(null, local, remote)
        assertEquals(setOf("a", "b"), merged.feeds.map { it.id }.toSet())
        assertEquals(setOf("1", "2"), merged.bookmarks.map { it.id }.toSet())
        assertEquals(setOf("Haus", "Baum"), merged.vocabulary.map { it.lemma }.toSet())
    }

    @Test
    fun removalOnOtherDeviceIsAppliedHere() {
        val base = BackupDoc(bookmarks = listOf(article("1"), article("2")))
        val local = base
        val remote = BackupDoc(bookmarks = listOf(article("1")))
        val merged = BackupMerge.merge(base, local, remote)
        assertEquals(listOf("1"), merged.bookmarks.map { it.id })
    }

    @Test
    fun removalHereSurvivesSync() {
        val base = BackupDoc(feeds = listOf(feed("a"), feed("b")))
        val local = BackupDoc(feeds = listOf(feed("a")))
        val merged = BackupMerge.merge(base, local, base)
        assertEquals(listOf("a"), merged.feeds.map { it.id })
    }

    @Test
    fun restoringWithoutBaseNeverDeletes() {
        val local = BackupDoc(bookmarks = listOf(article("1")))
        val remote = BackupDoc(bookmarks = listOf(article("2")))
        assertEquals(2, BackupMerge.merge(null, local, remote).bookmarks.size)
    }

    @Test
    fun sameWordWithDifferentIdsIsOneWordAndKeepsLocalId() {
        val local = BackupDoc(vocabulary = listOf(word("Haus", id = "local", updatedAt = 1)))
        val remote = BackupDoc(vocabulary = listOf(word("Haus", id = "remote", updatedAt = 5, known = true)))
        val merged = BackupMerge.merge(null, local, remote)
        assertEquals(1, merged.vocabulary.size)
        assertEquals("local", merged.vocabulary.single().id)
        assertTrue("Gana el cambio más reciente", merged.vocabulary.single().declaredKnown)
    }

    @Test
    fun wordUnchangedHereButIdDiffersIsNotAConflict() {
        val base = BackupDoc(vocabulary = listOf(word("Haus", id = "local")))
        val local = base
        // El otro móvil la marcó como conocida, con fecha más antigua que la de aquí: aun así gana,
        // porque aquí no se tocó desde la última sincronización.
        val remote = BackupDoc(vocabulary = listOf(word("Haus", id = "remote", updatedAt = 0, known = true)))
        val merged = BackupMerge.merge(base, local, remote)
        assertTrue(merged.vocabulary.single().declaredKnown)
        assertEquals("local", merged.vocabulary.single().id)
    }

    @Test
    fun newerCardWinsAndCardsOfRemovedWordsGo() {
        val base = BackupDoc(vocabulary = listOf(word("Haus"), word("Baum")), cards = listOf(card("Haus", 1), card("Baum", 1)))
        val local = base.copy(cards = listOf(card("Haus", 50), card("Baum", 1)))
        val remote = BackupDoc(vocabulary = listOf(word("Haus")), cards = listOf(card("Haus", 90)))
        val merged = BackupMerge.merge(base, local, remote)
        assertEquals(listOf("Haus"), merged.vocabulary.map { it.lemma })
        assertEquals(90L, merged.cards.single().lastReviewMillis)
    }

    @Test
    fun settingsMergeKeyByKey() {
        val base = BackupDoc(settings = mapOf("theme" to "SYSTEM", "cefr" to "B1"))
        val local = BackupDoc(settings = mapOf("theme" to "DARK", "cefr" to "B1"))
        val remote = BackupDoc(settings = mapOf("theme" to "SYSTEM", "cefr" to "B2"))
        val merged = BackupMerge.merge(base, local, remote)
        assertEquals(mapOf("cefr" to "B2", "theme" to "DARK"), merged.settings)
    }

    @Test
    fun restoringACopyTakesItsSettings() {
        val local = BackupDoc(settings = mapOf("theme" to "SYSTEM"))
        val copy = BackupDoc(settings = mapOf("theme" to "DARK"))
        assertEquals("DARK", BackupMerge.merge(null, local, copy).settings["theme"])
    }

    @Test
    fun eventsAreUnitedOnce() {
        val e1 = BackupEvent("e1", vocabKey("de", "Haus", ""), "de", 3, 10, 0.0)
        val e2 = BackupEvent("e2", vocabKey("de", "Haus", ""), "de", 1, 20, 1.0)
        val local = BackupDoc(vocabulary = listOf(word("Haus")), events = listOf(e1))
        val remote = BackupDoc(vocabulary = listOf(word("Haus")), events = listOf(e1, e2))
        assertEquals(listOf("e1", "e2"), BackupMerge.merge(null, local, remote).events.map { it.id })
    }

    @Test
    fun jsonRoundTripKeepsEverything() {
        val doc = BackupDoc(
            exportedAt = 42,
            feeds = listOf(feed("a", "Österreich")),
            bookmarks = listOf(article("1").copy(author = "Ana", imageUrl = "https://img.example/x.jpg")),
            vocabulary = listOf(word("Haus")),
            cards = listOf(card("Haus", 7)),
            events = listOf(BackupEvent("e1", vocabKey("de", "Haus", ""), "de", 3, 10, -1.0)),
            contexts = listOf(BackupContext("c1", vocabKey("de", "Haus", ""), "1", "Das Haus ist groß.", 5)),
            sessions = listOf(BackupSession("s1", "1", "de", 1000, 0, 0, 1, 50, 9)),
            profiles = listOf(BackupProfile("de", "es", "B1", "OFF", null, 0.9, "B1", 3)),
            settings = mapOf("theme" to "DARK", "category_order" to "Austria\nEspaña")
        )
        assertEquals(doc, BackupJson.decode(BackupJson.encode(doc)))
    }

    @Test(expected = BackupFormatException::class)
    fun aFileThatIsNotACopyIsRejected() {
        BackupJson.decode("""{"vocabulary": []}""")
    }

    @Test
    fun changesAreCounted() {
        val before = BackupDoc(bookmarks = listOf(article("1")))
        val after = BackupDoc(bookmarks = listOf(article("2"), article("3")), vocabulary = listOf(word("Haus")))
        val changes = BackupChanges.between(before, after)
        assertEquals(2, changes.bookmarksAdded)
        assertEquals(1, changes.bookmarksRemoved)
        assertEquals(1, changes.wordsAdded)
    }
}
