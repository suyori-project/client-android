package io.suyori.android.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.Target
import io.suyori.core.CreateWatchTogetherRoomRequest
import io.suyori.core.JoinWatchTogetherRoomRequest
import io.suyori.core.SyncAction
import io.suyori.core.SyncWatchTogetherStateRequest
import io.suyori.core.WatchTogetherClockSync
import io.suyori.core.WatchTogetherRoom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant

/** Room state remains authoritative. Only the active host publishes local playback transitions. */
class RoomController(
    private val profile: ProfileSync,
    private val target: Target,
    private val player: Player,
    private val correct: (SyncAction) -> Unit,
) {
    private val api = profile.client.watchTogether
    private val id = profile.profileId
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val publishing = Mutex()
    private var clock = WatchTogetherClockSync()
    private var socket: AutoCloseable? = null
    private var updates: Job? = null
    private var detached = false

    var room by mutableStateOf<WatchTogetherRoom?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var drift by mutableStateOf<Double?>(null)
        private set
    val canControl: Boolean get() = room == null || room?.hostProfileId == id

    fun enter(roomId: String? = null) {
        if (busy || detached || room != null) return
        busy = true
        message = null
        scope.launch {
            // A successful join must be paired with a leave even if the user exits during the RPC.
            withContext(NonCancellable) {
                try {
                    clock = WatchTogetherClockSync()
                    val response = withContext(Dispatchers.IO) {
                        val start = Instant.now()
                        val server = Instant.parse(api.getServerTime().serverTime)
                        clock.recordClockSample(start, server, Instant.now())
                        if (roomId == null) {
                            api.createWatchTogetherRoom(
                                CreateWatchTogetherRoomRequest(id, target.mediaId, target.episodeId),
                            ).room
                        } else {
                            api.joinWatchTogetherRoom(JoinWatchTogetherRoomRequest(id, roomId)).room
                        }
                    } ?: error("Missing room")
                    if (detached || !matches(response)) {
                        profile.leave(response.roomId)
                        message = "Open the same title and episode as the room host before joining."
                        return@withContext
                    }
                    room = response
                    if (roomId == null) publish() else observe(response)
                    watch(response.roomId)
                } catch (_: Exception) {
                    message = "Could not open the room. Verify the room ID and permissions."
                } finally {
                    busy = false
                }
            }
        }
    }

    private fun matches(next: WatchTogetherRoom) =
        next.roomId.isNotBlank() && next.media?.canonicalId == target.mediaId &&
            next.episode?.canonicalEpisodeId == target.episodeId && id in next.participantProfileIds

    private fun observe(next: WatchTogetherRoom) {
        if (next.roomId != room?.roomId || !matches(next) || clock.isStaleRevision(next.revision)) return
        clock.observeRevision(next.revision)
        room = next
        if (!canControl) align(next)
    }

    private fun align(current: WatchTogetherRoom) {
        try {
            val decision = clock.evaluate(
                current, player.playWhenReady, player.currentPosition / 1000.0, Instant.now(),
            )
            drift = decision.driftSeconds
            correct(decision.action)
        } catch (_: IllegalArgumentException) {
            message = "The server sent an invalid room timeline."
        }
    }

    private fun watch(roomId: String) {
        updates = scope.launch {
            var nextConnect = 0
            while (isActive && roomId == room?.roomId) {
                if (socket == null && nextConnect-- <= 0) {
                    nextConnect = 10
                    connect(roomId)
                }
                delay(1_000)
                if (socket == null && nextConnect % 3 == 0) refresh()
                if (!canControl && player.playbackState == Player.STATE_READY) room?.let(::align)
            }
        }
    }

    private suspend fun connect(roomId: String) {
        try {
            withContext(NonCancellable) {
                val connection = withContext(Dispatchers.IO) {
                    api.subscribe(
                        id, roomId,
                        onEvent = { event ->
                            scope.launch {
                                if (room?.roomId != roomId) return@launch
                                if (event.kind == "WATCH_TOGETHER_EVENT_KIND_ROOM_CLOSED") {
                                    clear()
                                    message = "The room closed."
                                } else {
                                    message = null
                                    event.room?.let(::observe)
                                }
                            }
                        },
                        onDisconnect = {
                            scope.launch {
                                if (room?.roomId == roomId) {
                                    socket = null
                                    message = "Live updates disconnected. Checking room state periodically."
                                }
                            }
                        },
                    )
                }
                if (detached || room?.roomId != roomId) connection.close() else socket = connection
            }
        } catch (_: Exception) {
            message = "Live updates unavailable. Checking room state periodically."
        }
    }

    /** Serialize host changes so the next RPC includes the revision returned by its predecessor. */
    fun publish() {
        if (!canControl || room == null || detached) return
        scope.launch {
            publishing.withLock {
                val current = room ?: return@withLock
                if (!canControl) return@withLock
                val request = SyncWatchTogetherStateRequest(
                    id, current.roomId, player.playWhenReady, player.currentPosition / 1000.0,
                    player.playbackParameters.speed.toDouble(), current.revision,
                )
                try {
                    val response = withContext(Dispatchers.IO) { api.syncWatchTogetherState(request).room }
                    observe(requireNotNull(response))
                    message = null
                } catch (_: Exception) {
                    message = "Could not publish playback. Sync again to retry."
                    refresh()
                }
            }
        }
    }

    fun sync() {
        if (canControl) publish() else scope.launch { refresh() }
    }

    private suspend fun refresh() {
        val roomId = room?.roomId ?: return
        try {
            val current = withContext(Dispatchers.IO) {
                api.joinWatchTogetherRoom(JoinWatchTogetherRoomRequest(id, roomId)).room
            }
            observe(requireNotNull(current))
        } catch (_: Exception) {
            message = "Room update failed. Check the connection or leave the room."
        }
    }

    fun leave() {
        val roomId = room?.roomId ?: return
        clear()
        profile.leave(roomId)
    }

    private fun clear() {
        room = null
        drift = null
        message = null
        updates?.cancel()
        socket?.close()
        socket = null
        player.setPlaybackSpeed(1f)
    }

    fun detach(): String? {
        val roomId = room?.roomId
        detached = true
        clear()
        scope.cancel()
        return roomId
    }
}
