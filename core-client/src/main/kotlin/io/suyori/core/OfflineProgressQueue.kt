package io.suyori.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant
import java.util.UUID

/** RFC 9562 UUIDv7 generator for monotonic client idempotency keys. */
object UuidV7 {
    private val random = SecureRandom()

    fun generate(now: Instant = Instant.now()): String {
        val millis = now.toEpochMilli()
        val randBytes = ByteArray(10)
        random.nextBytes(randBytes)

        val buf = ByteBuffer.allocate(16)
        buf.put(((millis ushr 40) and 0xFF).toByte())
        buf.put(((millis ushr 32) and 0xFF).toByte())
        buf.put(((millis ushr 24) and 0xFF).toByte())
        buf.put(((millis ushr 16) and 0xFF).toByte())
        buf.put(((millis ushr 8) and 0xFF).toByte())
        buf.put((millis and 0xFF).toByte())

        // Version 7 (0111xxxx)
        buf.put(((randBytes[0].toInt() and 0x0F) or 0x70).toByte())
        buf.put(randBytes[1])
        // Variant 2 (10xxxxxx)
        buf.put(((randBytes[2].toInt() and 0x3F) or 0x80).toByte())
        for (i in 3 until 10) {
            buf.put(randBytes[i])
        }

        buf.flip()
        val msb = buf.long
        val lsb = buf.long
        return UUID(msb, lsb).toString()
    }
}

@Serializable
sealed class OfflineMutation {
    @Serializable
    @SerialName("episode_progress")
    data class EpisodeProgress(
        val profileId: String,
        val canonicalMediaId: String,
        val canonicalEpisodeId: String,
        val watched: Boolean,
        val positionSeconds: Double? = null,
        val durationSeconds: Double? = null,
        val paused: Boolean = false,
        val playbackSessionId: String? = null,
    ) : OfflineMutation() {
        fun toMarkEpisodeWatchedRequest(idempotencyKey: String): MarkEpisodeWatchedRequest =
            MarkEpisodeWatchedRequest(
                profileId = profileId,
                canonicalMediaId = canonicalMediaId,
                canonicalEpisodeId = canonicalEpisodeId,
                watched = watched,
                positionSeconds = positionSeconds,
                durationSeconds = durationSeconds,
                idempotencyKey = idempotencyKey,
            )

        fun toReportPlaybackProgressRequest(): ReportPlaybackProgressRequest? {
            val pos = positionSeconds ?: return null
            val dur = durationSeconds ?: return null
            return ReportPlaybackProgressRequest(
                profileId = profileId,
                canonicalMediaId = canonicalMediaId,
                canonicalEpisodeId = canonicalEpisodeId,
                positionSeconds = pos,
                durationSeconds = dur,
                paused = paused,
                playbackSessionId = playbackSessionId.orEmpty(),
            )
        }
    }

    @Serializable
    @SerialName("library_update")
    data class LibraryUpdate(
        val profileId: String,
        val canonicalMediaId: String,
        val status: WatchStatus? = null,
        val scoreNormalized: Int? = null,
        val rewatchCount: Int? = null,
        val notes: String? = null,
        val isPrivate: Boolean? = null,
        val customLists: List<String>? = null,
    ) : OfflineMutation() {
        fun toUpdateLibraryEntryRequest(idempotencyKey: String): UpdateLibraryEntryRequest =
            UpdateLibraryEntryRequest(
                profileId = profileId,
                canonicalMediaId = canonicalMediaId,
                status = status,
                scoreNormalized = scoreNormalized,
                rewatchCount = rewatchCount,
                notes = notes,
                isPrivate = isPrivate,
                customLists = customLists ?: emptyList(),
                idempotencyKey = idempotencyKey,
            )
    }
}

@Serializable
data class QueuedMutation(
    val idempotencyKey: String,
    val enqueuedAt: String,
    val updatedAt: String,
    val attempts: Int = 0,
    val nextRetryAt: String? = null,
    val lastError: String? = null,
    val payload: OfflineMutation,
)

@Serializable
data class BackoffPolicy(
    val baseDelaySeconds: Long = 2L,
    val maxDelaySeconds: Long = 300L,
    val maxAttempts: Int? = null,
) {
    fun delayForAttempt(attempt: Int): Duration {
        val base = baseDelaySeconds.coerceAtLeast(1L)
        val maxDelay = maxDelaySeconds.coerceAtLeast(base)
        val shift = (attempt - 1).coerceIn(0, 30)
        val factor = 1L shl shift
        val secs = if (base > Long.MAX_VALUE / factor) maxDelay else (base * factor).coerceAtMost(maxDelay)
        return Duration.ofSeconds(secs)
    }
}

sealed interface RetryOutcome {
    data class Scheduled(val attempts: Int, val nextRetryAt: Instant) : RetryOutcome
    data class Exhausted(val attempts: Int) : RetryOutcome
}

sealed interface DrainAction {
    data object Ack : DrainAction
    data class Retry(val reason: String) : DrainAction
    data class Drop(val reason: String) : DrainAction
}

data class DrainReport(
    val acknowledged: Int = 0,
    val retried: Int = 0,
    val dropped: Int = 0,
)

@Serializable
private data class QueueSnapshot(
    val items: List<QueuedMutation>,
    val backoff: BackoffPolicy = BackoffPolicy(),
    val maxCapacity: Int? = null,
)

/**
 * Coalescing offline watch-progress and library mutation queue with UUIDv7 idempotency keys,
 * JSON persistence, FIFO replay, and capped exponential retry backoff.
 */
class OfflineProgressQueue(
    private val backoff: BackoffPolicy = BackoffPolicy(),
    private val maxCapacity: Int? = null,
) {
    private val items: ArrayDeque<QueuedMutation> = ArrayDeque()

    val size: Int get() = items.size
    fun isEmpty(): Boolean = items.isEmpty()
    fun snapshot(): List<QueuedMutation> = items.toList()

    /**
     * Enqueue or coalesce an episode watch progress mutation by
     * `(profileId, canonicalMediaId, canonicalEpisodeId)`.
     */
    fun enqueueEpisodeProgress(
        mutation: OfflineMutation.EpisodeProgress,
        now: Instant = Instant.now(),
    ): String {
        val idx = items.indexOfFirst { entry ->
            val prev = entry.payload as? OfflineMutation.EpisodeProgress
            prev != null &&
                prev.profileId == mutation.profileId &&
                prev.canonicalMediaId == mutation.canonicalMediaId &&
                prev.canonicalEpisodeId == mutation.canonicalEpisodeId
        }

        if (idx >= 0) {
            val newKey = UuidV7.generate(now)
            val prev = items[idx]
            items[idx] = prev.copy(
                idempotencyKey = newKey,
                updatedAt = now.toString(),
                attempts = 0,
                nextRetryAt = null,
                lastError = null,
                payload = mutation,
            )
            return newKey
        }

        ensureCapacity()
        val key = UuidV7.generate(now)
        items.addLast(
            QueuedMutation(
                idempotencyKey = key,
                enqueuedAt = now.toString(),
                updatedAt = now.toString(),
                payload = mutation,
            ),
        )
        return key
    }

    /**
     * Enqueue or coalesce a title-level library entry update by `(profileId, canonicalMediaId)`,
     * merging non-null optional fields so earlier fields are preserved.
     */
    fun enqueueLibraryUpdate(
        mutation: OfflineMutation.LibraryUpdate,
        now: Instant = Instant.now(),
    ): String {
        val idx = items.indexOfFirst { entry ->
            val prev = entry.payload as? OfflineMutation.LibraryUpdate
            prev != null &&
                prev.profileId == mutation.profileId &&
                prev.canonicalMediaId == mutation.canonicalMediaId
        }

        if (idx >= 0) {
            val prevEntry = items[idx]
            val prev = prevEntry.payload as OfflineMutation.LibraryUpdate
            val merged = OfflineMutation.LibraryUpdate(
                profileId = prev.profileId,
                canonicalMediaId = prev.canonicalMediaId,
                status = mutation.status ?: prev.status,
                scoreNormalized = mutation.scoreNormalized ?: prev.scoreNormalized,
                rewatchCount = mutation.rewatchCount ?: prev.rewatchCount,
                notes = mutation.notes ?: prev.notes,
                isPrivate = mutation.isPrivate ?: prev.isPrivate,
                customLists = mutation.customLists ?: prev.customLists,
            )
            val newKey = UuidV7.generate(now)
            items[idx] = prevEntry.copy(
                idempotencyKey = newKey,
                updatedAt = now.toString(),
                attempts = 0,
                nextRetryAt = null,
                lastError = null,
                payload = merged,
            )
            return newKey
        }

        ensureCapacity()
        val key = UuidV7.generate(now)
        items.addLast(
            QueuedMutation(
                idempotencyKey = key,
                enqueuedAt = now.toString(),
                updatedAt = now.toString(),
                payload = mutation,
            ),
        )
        return key
    }

    /** Return all mutations eligible for delivery at [now], preserving FIFO order. */
    fun readyItems(now: Instant = Instant.now()): List<QueuedMutation> =
        items.filter { item ->
            val retryAt = item.nextRetryAt?.let(Instant::parse)
            retryAt == null || !retryAt.isAfter(now)
        }

    /** Peek at the next eligible mutation at [now]. */
    fun nextReady(now: Instant = Instant.now()): QueuedMutation? =
        readyItems(now).firstOrNull()

    /** Acknowledge and remove a mutation by [idempotencyKey]. */
    fun ack(idempotencyKey: String): Boolean {
        val idx = items.indexOfFirst { it.idempotencyKey == idempotencyKey }
        if (idx < 0) return false
        items.removeAt(idx)
        return true
    }

    /**
     * Record a failed delivery attempt while preserving [idempotencyKey] intact for safe
     * idempotent replay under exponential backoff.
     */
    fun recordFailure(
        idempotencyKey: String,
        now: Instant,
        error: String,
    ): RetryOutcome? {
        val idx = items.indexOfFirst { it.idempotencyKey == idempotencyKey }
        if (idx < 0) return null

        val current = items[idx]
        val attempts = current.attempts + 1
        val limit = backoff.maxAttempts
        if (limit != null && attempts >= limit) {
            items.removeAt(idx)
            return RetryOutcome.Exhausted(attempts)
        }

        val nextRetryAt = now.plus(backoff.delayForAttempt(attempts))
        items[idx] = current.copy(
            attempts = attempts,
            nextRetryAt = nextRetryAt.toString(),
            lastError = error,
        )
        return RetryOutcome.Scheduled(attempts, nextRetryAt)
    }

    /** Replay all ready mutations in FIFO order through [send]. */
    fun flushWith(
        now: Instant = Instant.now(),
        send: (QueuedMutation) -> DrainAction,
    ): DrainReport {
        val ready = readyItems(now)
        var acked = 0
        var retried = 0
        var dropped = 0

        for (item in ready) {
            when (val outcome = send(item)) {
                is DrainAction.Ack -> {
                    if (ack(item.idempotencyKey)) acked += 1
                }
                is DrainAction.Retry -> {
                    when (recordFailure(item.idempotencyKey, now, outcome.reason)) {
                        is RetryOutcome.Scheduled -> retried += 1
                        is RetryOutcome.Exhausted -> dropped += 1
                        null -> {}
                    }
                }
                is DrainAction.Drop -> {
                    if (ack(item.idempotencyKey)) dropped += 1
                }
            }
        }
        return DrainReport(acknowledged = acked, retried = retried, dropped = dropped)
    }

    /** Serialize queue state to portable JSON for local device storage. */
    fun toJson(): String =
        jsonFormat.encodeToString(
            QueueSnapshot.serializer(),
            QueueSnapshot(items = items.toList(), backoff = backoff, maxCapacity = maxCapacity),
        )

    private fun ensureCapacity() {
        val cap = maxCapacity ?: return
        check(items.size < cap) { "Offline progress queue reached capacity limit ($cap)" }
    }

    companion object {
        private val jsonFormat = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        /** Restore a previously persisted [OfflineProgressQueue] from JSON. */
        fun fromJson(raw: String): OfflineProgressQueue {
            val snap = jsonFormat.decodeFromString(QueueSnapshot.serializer(), raw)
            val queue = OfflineProgressQueue(backoff = snap.backoff, maxCapacity = snap.maxCapacity)
            snap.items.forEach { queue.items.addLast(it) }
            return queue
        }
    }
}
