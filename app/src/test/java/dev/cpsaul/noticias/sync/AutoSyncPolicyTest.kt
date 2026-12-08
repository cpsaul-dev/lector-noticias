package dev.cpsaul.noticias.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AutoSyncPolicyTest {
    private val min = 60_000L
    private val now = 1_000_000_000L

    @Before
    fun enable() {
        AutoSyncPolicy.enabled = true
    }

    @Test
    fun syncsWhenNewsAreOlderThanHalfAnHour() {
        assertTrue(AutoSyncPolicy.shouldSync(lastSyncAt = now - 31 * min, lastAttemptAt = 0L, now = now))
        assertTrue(AutoSyncPolicy.shouldSync(lastSyncAt = 0L, lastAttemptAt = 0L, now = now))
    }

    @Test
    fun doesNotSyncWhenRecent() {
        assertFalse(AutoSyncPolicy.shouldSync(lastSyncAt = now - 10 * min, lastAttemptAt = 0L, now = now))
    }

    @Test
    fun doesNotRetryOnEveryReturnWhenOffline() {
        assertFalse(AutoSyncPolicy.shouldSync(lastSyncAt = now - 90 * min, lastAttemptAt = now - 5 * min, now = now))
        assertTrue(AutoSyncPolicy.shouldSync(lastSyncAt = now - 90 * min, lastAttemptAt = now - 31 * min, now = now))
    }
}
