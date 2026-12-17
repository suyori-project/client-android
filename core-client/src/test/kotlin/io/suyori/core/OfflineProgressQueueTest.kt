package io.suyori.core

import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OfflineProgressQueueTest {
    private val baseTime: Instant = Instant.ofEpochSecond(1_800_000_000L)

    @Test
    fun coalescesEpisodeProgressAndGeneratesUuidV7Keys() {
        val queue = OfflineProgressQueue()
        val key1 = queue.enqueueEpisodeProgress(
            OfflineMutation.EpisodeProgress(
                profileId = "prof-1",
                canonicalMediaId = "media-1",
                canonicalEpisodeId = "ep-1",
                watched = false,
                positionSeconds = 120.0,
                durationSeconds = 1440.0,
                paused = false,
                playbackSessionId = "sess-1",
            ),
            now = baseTime,
        )
        val key2 = queue.enqueueEpisodeProgress(
            OfflineMutation.EpisodeProgress(
                profileId = "prof-1",
                canonicalMediaId = "media-1",
                canonicalEpisodeId = "ep-1",
                watched = true,
                positionSeconds = 1380.0,
                durationSeconds = 1440.0,
                paused = true,
                playbackSessionId = "sess-1",
            ),
            now = baseTime.plusSeconds(30),
        )

        assertEquals(1, queue.size)
        assertNotEquals(key1, key2)
        val uuid = UUID.fromString(key2)
        assertEquals(7, uuid.version())

        val ready = queue.nextReady(baseTime.plusSeconds(30))
        val payload = assertIs<OfflineMutation.EpisodeProgress>(ready?.payload)
        assertTrue(payload.watched)
        assertEquals(1380.0, payload.positionSeconds)
    }

    @Test
    fun mergesLibraryUpdatesAcrossNativeStatuses() {
        assertEquals(6, WatchStatus.NATIVE_STATUSES.size)
        assertTrue(WatchStatus.WATCH_STATUS_PAUSED in WatchStatus.NATIVE_STATUSES)
        assertTrue(WatchStatus.WATCH_STATUS_REWATCHING in WatchStatus.NATIVE_STATUSES)

        val queue = OfflineProgressQueue()
        queue.enqueueLibraryUpdate(
            OfflineMutation.LibraryUpdate(
                profileId = "prof-1",
                canonicalMediaId = "media-1",
                status = WatchStatus.WATCH_STATUS_REWATCHING,
                rewatchCount = 2,
            ),
            now = baseTime,
        )
        val key2 = queue.enqueueLibraryUpdate(
            OfflineMutation.LibraryUpdate(
                profileId = "prof-1",
                canonicalMediaId = "media-1",
                scoreNormalized = 94,
                notes = "Still phenomenal",
            ),
            now = baseTime.plusSeconds(10),
        )

        assertEquals(1, queue.size)
        val item = queue.nextReady(baseTime.plusSeconds(10))!!
        assertEquals(key2, item.idempotencyKey)
        val merged = assertIs<OfflineMutation.LibraryUpdate>(item.payload)
        assertEquals(WatchStatus.WATCH_STATUS_REWATCHING, merged.status)
        assertEquals(2, merged.rewatchCount)
        assertEquals(94, merged.scoreNormalized)
        assertEquals("Still phenomenal", merged.notes)
    }

    @Test
    fun enforcesExponentialBackoffJsonRoundtripAndMaxAttempts() {
        val queue = OfflineProgressQueue(
            backoff = BackoffPolicy(baseDelaySeconds = 5, maxDelaySeconds = 20, maxAttempts = 3),
        )
        val key = queue.enqueueEpisodeProgress(
            OfflineMutation.EpisodeProgress(
                profileId = "prof-1",
                canonicalMediaId = "media-1",
                canonicalEpisodeId = "ep-1",
                watched = true,
                positionSeconds = 1400.0,
                durationSeconds = 1440.0,
            ),
            now = baseTime,
        )

        val retry1 = assertIs<RetryOutcome.Scheduled>(queue.recordFailure(key, baseTime, "offline"))
        assertEquals(1, retry1.attempts)
        assertEquals(baseTime.plusSeconds(5), retry1.nextRetryAt)
        assertNull(queue.nextReady(baseTime.plusSeconds(4)))
        assertEquals(key, queue.nextReady(baseTime.plusSeconds(5))?.idempotencyKey)

        // JSON persistence roundtrip
        val persisted = queue.toJson()
        val restored = OfflineProgressQueue.fromJson(persisted)
        assertEquals(queue.snapshot(), restored.snapshot())

        val retry2 = assertIs<RetryOutcome.Scheduled>(
            restored.recordFailure(key, baseTime.plusSeconds(5), "503 unavailable"),
        )
        assertEquals(2, retry2.attempts)
        assertEquals(baseTime.plusSeconds(15), retry2.nextRetryAt)

        val retry3 = assertIs<RetryOutcome.Exhausted>(
            restored.recordFailure(key, baseTime.plusSeconds(15), "still failing"),
        )
        assertEquals(3, retry3.attempts)
        assertTrue(restored.isEmpty())
    }

    @Test
    fun allowsCoalescingAtMaxCapacityWhileRejectingDistinctEntries() {
        val queue = OfflineProgressQueue(maxCapacity = 1)
        queue.enqueueEpisodeProgress(
            OfflineMutation.EpisodeProgress("p1", "m1", "e1", watched = false, positionSeconds = 10.0),
            now = baseTime,
        )
        // Coalescing existing episode succeeds even at capacity.
        queue.enqueueEpisodeProgress(
            OfflineMutation.EpisodeProgress("p1", "m1", "e1", watched = true, positionSeconds = 95.0),
            now = baseTime.plusSeconds(5),
        )
        assertEquals(1, queue.size)

        assertFailsWith<IllegalStateException> {
            queue.enqueueEpisodeProgress(
                OfflineMutation.EpisodeProgress("p1", "m1", "e2", watched = false, positionSeconds = 5.0),
                now = baseTime.plusSeconds(10),
            )
        }
    }
}
