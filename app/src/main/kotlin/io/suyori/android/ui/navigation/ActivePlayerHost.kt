package io.suyori.android.ui.navigation

import androidx.compose.runtime.Composable
import io.suyori.android.ui.player.PlayerScreen
import io.suyori.core.CanonicalMedia
import io.suyori.core.EpisodeMetadata
import io.suyori.core.EpisodeRef
import io.suyori.core.MediaDomain

@Composable
internal fun ActivePlayerHost(
    playing: ActivePlayerState,
    autoNextEnabled: Boolean,
    autoSkipIntroEnabled: Boolean,
    autoSkipOutroEnabled: Boolean,
    toastMessage: String?,
    streamPicker: StreamPickerState?,
    acquireState: AcquireUiState,
    playback: PlaybackController,
    buildOnNaturalEnd: (CanonicalMedia, EpisodeRef?, List<EpisodeMetadata>) -> () -> Boolean,
    onAutoNextChange: (Boolean) -> Unit,
    onAutoSkipIntroChange: (Boolean) -> Unit,
    onAutoSkipOutroChange: (Boolean) -> Unit,
    onPlayNextEpisode: (EpisodeRef) -> Unit,
    onRetryPlayback: () -> Unit,
    onDismissStreamPicker: () -> Unit,
    onBack: () -> Unit,
) {
    val currentEpIdx = playing.episode?.let { ep ->
        playing.episodes.indexOfFirst { it.episodeRef?.canonicalEpisodeId == ep.canonicalEpisodeId }
    } ?: -1
    val nextEpisode = if (currentEpIdx >= 0) playing.episodes.getOrNull(currentEpIdx + 1) else null
    val epSubtitle = playing.episode?.let { ep ->
        val match = playing.episodes.firstOrNull { it.episodeRef?.canonicalEpisodeId == ep.canonicalEpisodeId }
        match?.primaryTitle()?.let { "Episode ${ep.episodeNumber} · $it" } ?: "Episode ${ep.episodeNumber}"
    }

    val mediaDomain = playing.media.ref?.domain
        ?: playing.media.metadata?.domain
        ?: MediaDomain.MEDIA_DOMAIN_UNSPECIFIED

    PlayerScreen(
        engine = playing.engine,
        title = playing.media.primaryTitle(),
        subtitle = epSubtitle,
        nextEpisode = nextEpisode,
        autoNextEnabled = autoNextEnabled,
        autoSkipIntroEnabled = autoSkipIntroEnabled,
        autoSkipOutroEnabled = autoSkipOutroEnabled,
        toastMessage = toastMessage,
        onAutoNextChange = onAutoNextChange,
        onAutoSkipIntroChange = onAutoSkipIntroChange,
        onAutoSkipOutroChange = onAutoSkipOutroChange,
        onOpenVersions = { pos ->
            playback.openStreamSelector(
                playing.media,
                playing.episode,
                playing.episodes,
                savedPositionSeconds = pos,
                activeOptionId = playing.engine.resolved.selectedOptionId,
            )
        },
        onPlayNextEpisode = {
            val nextRef = nextEpisode?.episodeRef ?: return@PlayerScreen
            onPlayNextEpisode(nextRef)
        },
        onBack = onBack,
        playbackError = playing.playbackError,
        retryingPlayback = playing.retrying,
        onRetryPlayback = onRetryPlayback,
        mediaDomain = mediaDomain,
    )
    streamPicker?.let { picker ->
        StreamPickerOverlay(
            picker = picker,
            acquireState = acquireState,
            playback = playback,
            buildOnNaturalEnd = buildOnNaturalEnd,
            onDismiss = onDismissStreamPicker,
        )
    }
}
