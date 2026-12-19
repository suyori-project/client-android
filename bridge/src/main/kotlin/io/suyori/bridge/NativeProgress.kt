package io.suyori.bridge

import io.suyori.core.ConnectRpcException
import io.suyori.core.MarkEpisodeWatchedRequest
import io.suyori.core.ReportPlaybackProgressRequest
import io.suyori.core.SuyoriConnectClient
import kotlinx.serialization.json.Json
import org.suyori.client.core.OfflineQueue
import org.suyori.client.core.ReplayRequest
import java.io.IOException

/** One native queue per authenticated endpoint, owner and profile. The caller persists snapshots. */
class NativeProgress(private val profileId: String, snapshot: String?) : AutoCloseable {
    private val queue = OfflineQueue(snapshot)
    val size: Int get() = queue.pendingCount().toInt()
    fun snapshot(): String = queue.snapshot()
    override fun close() = queue.close()

    fun record(
        mediaId: String,
        episodeId: String?,
        sessionId: String,
        position: Double,
        duration: Double,
        paused: Boolean,
        watched: Boolean,
    ) {
        require(sessionId.isNotBlank())
        queue.enqueueProgress(profileId, mediaId, episodeId.orEmpty(), watched, position, duration, paused, sessionId)
    }

    /** Acknowledge only the mutation that was sent. Never replay a foreign profile or alternate URL. */
    fun flush(client: SuyoriConnectClient): Int {
        var sent = 0
        for (item in queue.ready()) {
            val result = try {
                replay(client, item)
                sent++
                ""
            } catch (e: ConnectRpcException) {
                e.code
            } catch (_: IOException) {
                "unavailable"
            }
            queue.complete(item.idempotencyKey, result)
            if (result == "unauthenticated") throw ConnectRpcException(result, 401)
            if (result == "unavailable" || result == "resource_exhausted") break
        }
        return sent
    }

    private fun replay(client: SuyoriConnectClient, item: ReplayRequest) {
        when (item.procedure) {
            "/suyori.api.v1.PlaybackService/ReportPlaybackProgress" -> {
                val request = Json.decodeFromString<ReportPlaybackProgressRequest>(item.bodyJson)
                require(request.profileId == profileId && request.idempotencyKey == item.idempotencyKey)
                client.playback.reportPlaybackProgress(request)
            }
            "/suyori.api.v1.LibraryService/MarkEpisodeWatched" -> {
                val request = Json.decodeFromString<MarkEpisodeWatchedRequest>(item.bodyJson)
                require(request.profileId == profileId && request.idempotencyKey == item.idempotencyKey)
                client.library.markEpisodeWatched(request)
            }
            else -> error("Unsupported progress mutation")
        }
    }
}
