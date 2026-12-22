package io.suyori.android.ui.navigation

import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import io.suyori.android.bridge.deviceCapabilities
import io.suyori.android.player.PlayerEngine
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.Target
import io.suyori.core.CacheProgress
import io.suyori.core.CacheState
import io.suyori.core.CanonicalMedia
import io.suyori.core.EpisodeMetadata
import io.suyori.core.EpisodeRef
import io.suyori.core.ListPlaybackOptionsRequest
import io.suyori.core.PlaybackFailureReason
import io.suyori.core.RankedStreamOption
import io.suyori.core.ReportPlaybackFailureRequest
import io.suyori.core.ResolvePlaybackRequest
import io.suyori.core.StopPlaybackSessionRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ActivePlayerState(
    val engine: PlayerEngine,
    val media: CanonicalMedia,
    val episode: EpisodeRef?,
    val episodes: List<EpisodeMetadata>,
    val excludedOptionIds: MutableList<String>,
)

internal class StreamPickerState(
    val media: CanonicalMedia,
    val episode: EpisodeRef?,
    val episodes: List<EpisodeMetadata>,
    val options: List<RankedStreamOption>,
    val loading: Boolean,
    val savedPositionSeconds: Double = 0.0,
    val activeOptionId: String? = null,
)

internal data class AcquireUiState(
    val optionId: String? = null,
    val progress: CacheProgress? = null,
    val sessionId: String? = null,
)

/** Coordinates playback resolution, guarded Cache & Play polling, and transparent stream failover. */
internal class PlaybackController(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val scope: CoroutineScope,
    private val profile: ProfileSync,
    private val tv: Boolean,
    private val getActivePlayer: () -> ActivePlayerState?,
    private val setActivePlayer: (ActivePlayerState?) -> Unit,
    private val setStreamPicker: (StreamPickerState?) -> Unit,
    private val getAcquireState: () -> AcquireUiState,
    private val setAcquireState: (AcquireUiState) -> Unit,
    private val onToast: (String) -> Unit,
    private val onReleasePlayer: (String?) -> Unit,
) {
    private var acquireJob: Job? = null

    fun cancelAcquire() {
        acquireJob?.cancel()
        acquireJob = null
        val sid = getAcquireState().sessionId
        setAcquireState(AcquireUiState())
        if (!sid.isNullOrBlank()) {
            scope.launch(Dispatchers.IO) {
                runCatching {
                    profile.client.playback.stopPlaybackSession(StopPlaybackSessionRequest(profile.profileId, sid))
                }
            }
        }
    }

    fun openStreamSelector(
        media: CanonicalMedia,
        episode: EpisodeRef?,
        episodes: List<EpisodeMetadata> = emptyList(),
        bypassCache: Boolean = false,
        savedPositionSeconds: Double = 0.0,
        activeOptionId: String? = null,
    ) {
        val mediaId = media.ref?.canonicalId ?: return
        setStreamPicker(
            StreamPickerState(media, episode, episodes, emptyList(), loading = true, savedPositionSeconds, activeOptionId),
        )
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    profile.client.playback.listPlaybackOptions(
                        ListPlaybackOptionsRequest(
                            profileId = profile.profileId,
                            canonicalMediaId = mediaId,
                            canonicalEpisodeId = episode?.canonicalEpisodeId,
                            client = deviceCapabilities(tv),
                            bypassDiscoveryCache = bypassCache,
                        ),
                    ).options
                }
            }.onSuccess { opts ->
                setStreamPicker(
                    StreamPickerState(media, episode, episodes, opts, loading = false, savedPositionSeconds, activeOptionId),
                )
            }.onFailure {
                setStreamPicker(
                    StreamPickerState(media, episode, episodes, emptyList(), loading = false, savedPositionSeconds, activeOptionId),
                )
                onToast("Couldn't load available versions")
            }
        }
    }

    fun launch(
        media: CanonicalMedia,
        episode: EpisodeRef?,
        episodes: List<EpisodeMetadata>,
        preferredOptionId: String? = null,
        acquireUncached: Boolean = false,
        initialSeekSeconds: Double = 0.0,
        excludedIds: MutableList<String> = mutableListOf(),
        onNaturalEnd: (() -> Unit)? = null,
    ) {
        val mediaId = media.ref?.canonicalId ?: return
        val episodeId = episode?.canonicalEpisodeId
        val watched = episodeId != null && media.profileEntry?.watchedEpisodeIds?.contains(episodeId) == true
        val target = Target(mediaId, episodeId, watched)
        scope.launch {
            val route = this
            withContext(NonCancellable) {
                var reservedSessionId: String? = null
                try {
                    val result = withContext(Dispatchers.IO) {
                        val req = ResolvePlaybackRequest(
                            profileId = profile.profileId,
                            canonicalMediaId = mediaId,
                            canonicalEpisodeId = episodeId,
                            client = deviceCapabilities(tv),
                            preferredOptionId = preferredOptionId,
                            excludeOptionIds = excludedIds.toList(),
                            acquireUncached = acquireUncached,
                        )
                        profile.client.playback.resolvePlayback(req)
                    }
                    if (result.primaryStream?.sessionId.isNullOrBlank()) {
                        onToast("No compatible stream found")
                        return@withContext
                    }
                    reservedSessionId = result.primaryStream?.sessionId
                    if (!route.isActive || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                        return@withContext
                    }
                    if (result.selectedOptionId.isNotBlank() && result.selectedOptionId !in excludedIds) {
                        excludedIds.add(result.selectedOptionId)
                    }
                    getActivePlayer()?.engine?.release()
                    setStreamPicker(null)

                    val engine = PlayerEngine(
                        context = context,
                        profile = profile,
                        target = target,
                        resolved = result,
                        initialSeekSeconds = initialSeekSeconds,
                        onFailover = { reason -> handleFailover(target, media, episode, episodes, reason) },
                        onEnded = onNaturalEnd,
                        onFinish = onReleasePlayer,
                    )
                    setActivePlayer(ActivePlayerState(engine, media, episode, episodes, excludedIds))
                    reservedSessionId = null
                } catch (_: LinkageError) {
                    onToast("Missing a compatible native library")
                } catch (_: Exception) {
                    onToast("Couldn't start playback. Try another version.")
                } finally {
                    reservedSessionId?.let { profile.stop(it, null, null) }
                }
            }
        }
    }

    private fun handleFailover(
        target: Target,
        media: CanonicalMedia,
        episode: EpisodeRef?,
        episodes: List<EpisodeMetadata>,
        reason: PlaybackFailureReason,
    ): Boolean {
        val current = getActivePlayer() ?: return false
        val failedSession = current.engine.resolved.primaryStream?.sessionId ?: return false
        val resumeAt = current.engine.player.currentPosition / 1000.0
        scope.launch {
            val replacement = runCatching {
                withContext(Dispatchers.IO) {
                    profile.client.playback.reportPlaybackFailure(
                        ReportPlaybackFailureRequest(
                            profileId = profile.profileId,
                            playbackSessionId = failedSession,
                            reason = reason,
                            excludeOptionIds = current.excludedOptionIds.toList(),
                        ),
                    ).playback
                }
            }.getOrNull()
            if (replacement?.primaryStream?.sessionId.isNullOrBlank()) {
                onReleasePlayer("No alternate stream available")
                return@launch
            }
            val next = replacement ?: return@launch
            if (next.selectedOptionId.isNotBlank()) current.excludedOptionIds.add(next.selectedOptionId)
            current.engine.release()
            setActivePlayer(
                ActivePlayerState(
                    engine = PlayerEngine(context, profile, target, next, resumeAt, onFinish = onReleasePlayer),
                    media = media,
                    episode = episode,
                    episodes = episodes,
                    excludedOptionIds = current.excludedOptionIds,
                ),
            )
            onToast("Switched stream")
        }
        return true
    }

    fun startAcquireAndPlay(
        media: CanonicalMedia,
        episode: EpisodeRef?,
        episodes: List<EpisodeMetadata>,
        option: RankedStreamOption,
    ) {
        val mediaId = media.ref?.canonicalId ?: return
        cancelAcquire()
        setAcquireState(AcquireUiState(option.optionId, CacheProgress(CacheState.CACHE_STATE_QUEUED, 0, 2)))
        acquireJob = scope.launch {
            var sessionId: String? = null
            while (isActive) {
                val resp = runCatching {
                    withContext(Dispatchers.IO) {
                        profile.client.playback.resolvePlayback(
                            ResolvePlaybackRequest(
                                profileId = profile.profileId,
                                canonicalMediaId = mediaId,
                                canonicalEpisodeId = episode?.canonicalEpisodeId,
                                client = deviceCapabilities(tv),
                                preferredOptionId = option.optionId,
                                acquireUncached = true,
                                acquisitionSessionId = sessionId,
                            ),
                        )
                    }
                }.getOrNull()
                if (resp == null) {
                    cancelAcquire()
                    onToast("Couldn't prepare that stream")
                    return@launch
                }
                val prog = resp.cacheProgress
                sessionId = resp.acquisitionSessionId ?: sessionId
                setAcquireState(AcquireUiState(option.optionId, prog, sessionId))
                when {
                    !resp.primaryStream?.sessionId.isNullOrBlank() -> {
                        setAcquireState(AcquireUiState())
                        setStreamPicker(null)
                        setActivePlayer(
                            ActivePlayerState(
                                engine = PlayerEngine(
                                    context, profile, Target(mediaId, episode?.canonicalEpisodeId), resp, onFinish = onReleasePlayer,
                                ),
                                media = media,
                                episode = episode,
                                episodes = episodes,
                                excludedOptionIds = mutableListOf(option.optionId),
                            ),
                        )
                        return@launch
                    }
                    prog?.state == CacheState.CACHE_STATE_FAILED -> {
                        cancelAcquire()
                        onToast("Stream couldn't be prepared")
                        return@launch
                    }
                    else -> delay((prog?.retryAfterSeconds ?: 2).coerceIn(1, 15) * 1000L)
                }
            }
        }
    }
}
