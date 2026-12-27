package io.suyori.android.ui.navigation

import io.suyori.android.player.PlayerEngine
import io.suyori.android.session.Target
import io.suyori.core.CacheProgress
import io.suyori.core.CanonicalMedia
import io.suyori.core.EpisodeMetadata
import io.suyori.core.EpisodeRef
import io.suyori.core.PlaybackContinuation
import io.suyori.core.PlaybackFailureReason
import io.suyori.core.RankedStreamOption
import io.suyori.core.ResolvePlaybackResponse

internal data class ActivePlayerState(
    val engine: PlayerEngine,
    val media: CanonicalMedia,
    val episode: EpisodeRef?,
    val episodes: List<EpisodeMetadata>,
    val excludedOptionIds: MutableList<String>,
    val playbackError: String? = null,
    val retrying: Boolean = false,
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
    preferredAudioLanguages: List<String>,
    onFailover: (PlaybackFailureReason) -> Boolean,
    onEnded: (() -> Boolean)?,
) -> PlayerEngine
