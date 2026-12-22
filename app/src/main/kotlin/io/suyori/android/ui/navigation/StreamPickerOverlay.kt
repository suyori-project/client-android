package io.suyori.android.ui.navigation

import androidx.compose.runtime.Composable
import io.suyori.android.ui.streams.StreamSelectorSheet
import io.suyori.core.AvailabilityState
import io.suyori.core.CanonicalMedia
import io.suyori.core.EpisodeMetadata
import io.suyori.core.EpisodeRef

@Composable
internal fun StreamPickerOverlay(
    picker: StreamPickerState,
    acquireState: AcquireUiState,
    playback: PlaybackController,
    buildOnNaturalEnd: (CanonicalMedia, EpisodeRef?, List<EpisodeMetadata>) -> () -> Boolean,
    onDismiss: () -> Unit,
) {
    val subtitle = picker.episode?.let { "Episode ${it.episodeNumber}" } ?: picker.media.metadata?.releaseYear?.toString()
    StreamSelectorSheet(
        title = picker.media.primaryTitle(),
        subtitle = subtitle,
        options = picker.options,
        loading = picker.loading,
        activeOptionId = picker.activeOptionId,
        savedPositionSeconds = picker.savedPositionSeconds,
        acquiringOptionId = acquireState.optionId,
        acquiringProgress = acquireState.progress,
        onSelectOption = { opt, resume ->
            val seekTo = if (resume) picker.savedPositionSeconds else 0.0
            val onNaturalEnd = buildOnNaturalEnd(picker.media, picker.episode, picker.episodes)
            val needsAcquire = opt.availability == AvailabilityState.AVAILABILITY_STATE_UNCACHED_DOWNLOAD_REQUIRED
            if (needsAcquire && opt.acquisitionAllowed) {
                playback.startAcquireAndPlay(
                    picker.media,
                    picker.episode,
                    picker.episodes,
                    opt,
                    initialSeekSeconds = seekTo,
                    onNaturalEnd = onNaturalEnd,
                )
            } else {
                playback.launch(
                    picker.media,
                    picker.episode,
                    picker.episodes,
                    preferredOptionId = opt.optionId,
                    initialSeekSeconds = seekTo,
                    onNaturalEnd = onNaturalEnd,
                )
            }
        },
        onCancelAcquire = playback::cancelAcquire,
        onRefresh = {
            playback.openStreamSelector(
                picker.media,
                picker.episode,
                picker.episodes,
                bypassCache = true,
                savedPositionSeconds = picker.savedPositionSeconds,
                activeOptionId = picker.activeOptionId,
            )
        },
        onDismiss = onDismiss,
    )
}
