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
import io.suyori.core.ClientCapabilities
import io.suyori.core.EpisodeMetadata
import io.suyori.core.EpisodeRef
import io.suyori.core.ListPlaybackOptionsRequest
import io.suyori.core.PlaybackContinuation
import io.suyori.core.PlaybackFailureReason
import io.suyori.core.RankedStreamOption
import io.suyori.core.ReportPlaybackFailureRequest
import io.suyori.core.ResolvePlaybackRequest
import io.suyori.core.ResolvePlaybackResponse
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

internal fun nextEpisodeRef(episode: EpisodeRef?, episodes: List<EpisodeMetadata>): EpisodeRef? {
    val epId = episode?.canonicalEpisodeId ?: return null
    val idx = episodes.indexOfFirst { it.episodeRef?.canonicalEpisodeId == epId }
    return if (idx >= 0) episodes.getOrNull(idx + 1)?.episodeRef else null
}

internal fun liveAutoNextHandler(
    isAutoNextEnabled: () -> Boolean,
    media: CanonicalMedia,
    episode: EpisodeRef?,
    episodes: List<EpisodeMetadata>,
    onAdvance: (CanonicalMedia, EpisodeRef, List<EpisodeMetadata>) -> Unit,
): () -> Boolean = {
    if (isAutoNextEnabled()) {
        val nextRef = nextEpisodeRef(episode, episodes)
        if (nextRef != null) {
            onAdvance(media, nextRef, episodes)
            true
        } else {
            false
        }
    } else {
        false
    }
}

internal typealias EngineFactory = (
    target: Target,
    resolved: ResolvePlaybackResponse,
    continuation: PlaybackContinuation,
    onFailover: (PlaybackFailureReason) -> Boolean,
    onEnded: (() -> Boolean)?,
) -> PlayerEngine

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
    private val capabilitiesProvider: () -> ClientCapabilities = { deviceCapabilities(tv) },
    private val engineFactory: EngineFactory = { target, resolved, continuation, failover, ended ->
        PlayerEngine(
            context = context,
            profile = profile,
            target = target,
            resolved = resolved,
            initialSeekSeconds = continuation.positionSeconds,
            initialContinuation = continuation,
            onFailover = failover,
            onEnded = ended,
            onFinish = onReleasePlayer,
        )
    },
) {
    private var acquireJob: Job? = null
    private var streamPickerGen: Int = 0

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
        val gen = ++streamPickerGen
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
                            client = capabilitiesProvider(),
                            bypassDiscoveryCache = bypassCache,
                        ),
                    ).options
                }
            }.onSuccess { opts ->
                if (gen != streamPickerGen) return@onSuccess
                setStreamPicker(
                    StreamPickerState(media, episode, episodes, opts, loading = false, savedPositionSeconds, activeOptionId),
                )
            }.onFailure {
                if (gen != streamPickerGen) return@onFailure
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
        initialContinuation: PlaybackContinuation? = null,
        excludedIds: MutableList<String> = mutableListOf(),
        onNaturalEnd: (() -> Boolean)? = null,
    ) {
        val mediaId = media.ref?.canonicalId ?: return
        val episodeId = episode?.canonicalEpisodeId
        val watched = episodeId != null && media.profileEntry?.watchedEpisodeIds?.contains(episodeId) == true
        val target = Target(mediaId, episodeId, watched)
        val continuation = initialContinuation?.copy(
            positionSeconds = if (initialSeekSeconds > 0.0) initialSeekSeconds else initialContinuation.positionSeconds,
        ) ?: PlaybackContinuation(positionSeconds = initialSeekSeconds.coerceAtLeast(0.0))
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
                            client = capabilitiesProvider(),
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
                    activateSession(
                        target = target,
                        media = media,
                        episode = episode,
                        episodes = episodes,
                        resolved = result,
                        continuation = continuation,
                        excludedIds = excludedIds,
                        onNaturalEnd = onNaturalEnd,
                    )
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

    private suspend fun activateSession(
        target: Target,
        media: CanonicalMedia,
        episode: EpisodeRef?,
        episodes: List<EpisodeMetadata>,
        resolved: ResolvePlaybackResponse,
        continuation: PlaybackContinuation,
        excludedIds: MutableList<String>,
        onNaturalEnd: (() -> Boolean)?,
    ) = withContext(Dispatchers.Main.immediate) {
        getActivePlayer()?.engine?.release()
        setStreamPicker(null)
        val engine = engineFactory(
            target,
            resolved,
            continuation,
            { reason -> handleFailover(target, media, episode, episodes, reason, onNaturalEnd) },
            onNaturalEnd,
        )
        setActivePlayer(ActivePlayerState(engine, media, episode, episodes, excludedIds))
    }

    private fun handleFailover(
        target: Target,
        media: CanonicalMedia,
        episode: EpisodeRef?,
        episodes: List<EpisodeMetadata>,
        reason: PlaybackFailureReason,
        onNaturalEnd: (() -> Boolean)?,
    ): Boolean {
        val current = getActivePlayer() ?: return false
        val failedSession = current.engine.resolved.primaryStream?.sessionId ?: return false
        val continuation = current.engine.currentContinuation()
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
            if (next.selectedOptionId.isNotBlank() && next.selectedOptionId !in current.excludedOptionIds) {
                current.excludedOptionIds.add(next.selectedOptionId)
            }
            activateSession(
                target = target,
                media = media,
                episode = episode,
                episodes = episodes,
                resolved = next,
                continuation = continuation,
                excludedIds = current.excludedOptionIds,
                onNaturalEnd = onNaturalEnd,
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
        initialSeekSeconds: Double = 0.0,
        onNaturalEnd: (() -> Boolean)? = null,
    ) {
        val mediaId = media.ref?.canonicalId ?: return
        val episodeId = episode?.canonicalEpisodeId
        val watched = episodeId != null && media.profileEntry?.watchedEpisodeIds?.contains(episodeId) == true
        val target = Target(mediaId, episodeId, watched)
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
                                canonicalEpisodeId = episodeId,
                                client = capabilitiesProvider(),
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
                        val excluded = mutableListOf(option.optionId)
                        if (resp.selectedOptionId.isNotBlank() && resp.selectedOptionId !in excluded) {
                            excluded.add(resp.selectedOptionId)
                        }
                        activateSession(
                            target = target,
                            media = media,
                            episode = episode,
                            episodes = episodes,
                            resolved = resp,
                            continuation = PlaybackContinuation(positionSeconds = initialSeekSeconds.coerceAtLeast(0.0)),
                            excludedIds = excluded,
                            onNaturalEnd = onNaturalEnd,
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
