package io.suyori.android.session

import android.content.Context
import io.suyori.bridge.NativeProgress
import io.suyori.core.ConnectRpcException
import io.suyori.core.LeaveWatchTogetherRoomRequest
import io.suyori.core.OfflineMutation
import io.suyori.core.OfflineProgressQueue
import io.suyori.core.StopPlaybackSessionRequest
import io.suyori.core.SuyoriConnectClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class Target(val mediaId: String, val episodeId: String?, val alreadyWatched: Boolean = false)

data class ProgressSample(
    val target: Target,
    val sessionId: String,
    val position: Double,
    val duration: Double,
    val paused: Boolean,
    val watched: Boolean,
)

data class QueueStatus(val pending: Int = 0, val error: String? = null)

/**
 * Serialize durable writes, replay and sign-out, including final work after Activity disposal.
 * Each operation reloads the scoped file so a later sign-in cannot overwrite in-flight cleanup.
 */
class ProfileSync(
    context: Context,
    val client: SuyoriConnectClient,
    userId: String,
    val profileId: String,
) {
    private val journal = ProfileJournal(context.applicationContext, client.endpoint, userId, profileId)
    private val state = MutableStateFlow(QueueStatus())
    val status = state.asStateFlow()
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val libraryChanges = changes.asSharedFlow()

    fun retry() = submit()
    fun save(update: OfflineMutation.LibraryUpdate) = submit(update = update)
    fun markEpisodeWatched(progress: OfflineMutation.EpisodeProgress) = submit(episodeProgress = progress)
    fun progress(sample: ProgressSample) = submit(sample = sample)
    fun stop(sessionId: String, sample: ProgressSample?, roomId: String?) =
        submit(sample = sample, stop = sessionId, leave = roomId)
    fun leave(roomId: String) = submit(leave = roomId)

    fun logout() {
        worker.launch { runCatching { client.auth.logout() } }
    }

    private fun submit(
        sample: ProgressSample? = null,
        update: OfflineMutation.LibraryUpdate? = null,
        episodeProgress: OfflineMutation.EpisodeProgress? = null,
        stop: String? = null,
        leave: String? = null,
    ) {
        worker.launch {
            try {
                val stored = journal.read()
                val library = stored.library?.let(OfflineProgressQueue::fromJson) ?: OfflineProgressQueue()
                val stops = stored.stops.toMutableSet()
                val leaves = stored.leaves.toMutableSet()
                NativeProgress(profileId, stored.playback).use { playback ->
                    update?.let {
                        require(it.profileId == profileId)
                        library.enqueueLibraryUpdate(it)
                    }
                    episodeProgress?.let {
                        require(it.profileId == profileId)
                        library.enqueueEpisodeProgress(it)
                    }
                    sample?.let {
                        playback.record(
                            it.target.mediaId, it.target.episodeId, it.sessionId,
                            it.position, it.duration, it.paused, it.watched,
                        )
                    }
                    stop?.let(stops::add)
                    leave?.let(leaves::add)
                    fun persist() {
                        val size = playback.size + library.size + stops.size + leaves.size
                        journal.write(
                            JournalState(
                                playback.snapshot().takeIf { playback.size > 0 },
                                library.toJson().takeIf { !library.isEmpty() },
                                stops,
                                leaves,
                            ),
                        )
                        state.value = QueueStatus(size)
                    }
                    if (sample != null || update != null || episodeProgress != null || stop != null || leave != null) persist()

                    try {
                        playback.flush(client)
                        if (client.flushOfflineQueue(library).acknowledged > 0) changes.tryEmit(Unit)
                    } finally {
                        // Progress uses its own idempotency key. A failed replay must not hold a stream open.
                        stops.removeAll { releasePlayback(it) }
                        leaves.removeAll { releaseRoom(it) }
                        persist()
                    }
                }
            } catch (_: LinkageError) {
                stop?.let(::releasePlayback)
                leave?.let(::releaseRoom)
                state.value = state.value.copy(error = "Missing a compatible native library.")
            } catch (_: ConnectRpcException) {
                state.value = state.value.copy(error = "Sign in again to sync progress.")
            } catch (_: Exception) {
                // Storage failures must not strand server resources or overwrite an unreadable queue.
                stop?.let(::releasePlayback)
                leave?.let(::releaseRoom)
                state.value = state.value.copy(error = "Could not save pending changes. Retry sync.")
            }
        }
    }

    private fun releasePlayback(sessionId: String): Boolean = runCatching {
        client.playback.stopPlaybackSession(StopPlaybackSessionRequest(profileId, sessionId))
    }.isSuccess

    private fun releaseRoom(roomId: String): Boolean = runCatching {
        client.watchTogether.leaveWatchTogetherRoom(LeaveWatchTogetherRoomRequest(profileId, roomId))
    }.isSuccess

    private companion object {
        // No UI/Activity references. Work ends when the last submitted blocking call returns.
        val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    }
}
