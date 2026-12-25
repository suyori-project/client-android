package io.suyori.android.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.suyori.android.player.PlayerSnapshot
import io.suyori.android.ui.components.FrostedIconButton
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriScrims
import io.suyori.android.ui.theme.SuyoriSpacing
import io.suyori.android.ui.theme.suyoriRingFocus
import io.suyori.android.ui.theme.tabular
import io.suyori.core.ChapterMark
import io.suyori.core.EpisodeMetadata
import io.suyori.core.MediaDomain
import io.suyori.core.MediaSegment
import io.suyori.core.TrickplaySheet
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val endsAtFormatter = DateTimeFormatter.ofPattern("HH:mm")

enum class PlayerSheetKind {
    NONE,
    VERSIONS,
    AUDIO,
    SUBTITLES,
    CHAPTERS,
    SETTINGS,
    TOGETHER,
}

/**
 * Custom auto-hiding Cinema Player HUD over Media3/ExoPlayer.
 * Zero diagnostics appear on the default canvas — Stats for Nerds opens strictly from Settings.
 */
@Composable
fun CinemaHudOverlay(
    hudVisible: Boolean,
    title: String,
    subtitle: String?,
    snapshot: PlayerSnapshot,
    chapters: List<ChapterMark>,
    segments: List<MediaSegment>,
    trickplay: TrickplaySheet?,
    roomParticipantCount: Int?,
    canControl: Boolean,
    nextEpisode: EpisodeMetadata?,
    nextEpisodeDismissed: Boolean,
    onBack: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Double) -> Unit,
    onScrubbingChange: (Boolean) -> Unit,
    onSkipSegment: (Double) -> Unit,
    onPlayNextEpisode: () -> Unit,
    onDismissNextEpisode: () -> Unit,
    onOpenSheet: (PlayerSheetKind) -> Unit,
    playButtonFocus: FocusRequester,
    modifier: Modifier = Modifier,
    onHudInteraction: () -> Unit = {},
    showBufferingSpinner: Boolean = false,
    onSeekBy: (Double) -> Unit = { onSeek(snapshot.position + it) },
    mediaDomain: MediaDomain = MediaDomain.MEDIA_DOMAIN_UNSPECIFIED,
    showFloatingPrompts: Boolean = true,
) {
    val formFactor = LocalSuyoriFormFactor.current
    val horizontalPad = if (formFactor.isTv) SuyoriSpacing.TvSafeHorizontal else 20.dp
    val verticalPad = if (formFactor.isTv) SuyoriSpacing.TvSafeVertical else 16.dp
    val remaining = (snapshot.duration - snapshot.position).coerceAtLeast(0.0)
    val wallRemaining = remainingWallSeconds(snapshot.duration, snapshot.position, snapshot.playbackSpeed)
    val endsAt = remember(wallRemaining?.div(30)) {
        wallRemaining?.let { LocalTime.now().plusSeconds(it).format(endsAtFormatter) }
    }
    val showUpNext = nextEpisode != null && !nextEpisodeDismissed &&
        snapshot.duration > 45.0 && remaining in 0.5..30.0

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top scrim: full-bleed backdrop, cutout-padded content, absorbs stray taps
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(SuyoriScrims.PlayerTop)
                        .pointerInput(Unit) { detectTapGestures { onHudInteraction() } },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .displayCutoutPadding()
                            .padding(horizontal = horizontalPad, vertical = verticalPad),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        FrostedIconButton(
                            icon = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            onClick = onBack,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall,
                                color = SuyoriPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SuyoriPalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (roomParticipantCount != null) {
                            Row(
                                modifier = Modifier
                                    .suyoriRingFocus(shape = RoundedCornerShape(SuyoriRadii.Full))
                                    .clip(RoundedCornerShape(SuyoriRadii.Full))
                                    .background(SuyoriPalette.AccentMuted)
                                    .border(1.dp, SuyoriPalette.Accent.copy(alpha = 0.45f), RoundedCornerShape(SuyoriRadii.Full))
                                    .clickable { onOpenSheet(PlayerSheetKind.TOGETHER) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Outlined.Groups, contentDescription = null, tint = SuyoriPalette.AccentHover, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "Room · $roomParticipantCount",
                                    style = MaterialTheme.typography.labelSmall.tabular(),
                                    color = SuyoriPalette.AccentHover,
                                )
                            }
                        }
                        if (endsAt != null) {
                            Text(
                                text = "Ends at $endsAt",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = SuyoriPalette.TextSecondary,
                            )
                        }
                    }
                }

                // Center touch playback controls (Phone & Tablet only — >= 48dp targets)
                if (!formFactor.isTv) {
                    MobileCenterTransportControls(
                        snapshot = snapshot,
                        canControl = canControl,
                        showBufferingSpinner = showBufferingSpinner,
                        onTogglePlay = onTogglePlay,
                        onSeekBy = onSeekBy,
                        onHudInteraction = onHudInteraction,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                // Bottom scrim: full-bleed backdrop, cutout/nav-padded precision timeline + icon strip, absorbs taps
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(SuyoriScrims.PlayerBottom)
                        .pointerInput(Unit) { detectTapGestures { onHudInteraction() } },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .displayCutoutPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = horizontalPad, vertical = verticalPad),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        CinemaSeekBar(
                            position = snapshot.position,
                            bufferedPosition = snapshot.bufferedPosition,
                            duration = snapshot.duration,
                            segments = segments,
                            chapters = chapters,
                            trickplay = trickplay,
                            enabled = canControl,
                            onSeek = onSeek,
                            onScrubbingChange = onScrubbingChange,
                            onSeekBy = onSeekBy,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (formFactor.isTv) {
                                    FrostedIconButton(
                                        icon = if (snapshot.playWhenReady) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (snapshot.playWhenReady) "Pause" else "Play",
                                        enabled = canControl,
                                        onClick = onTogglePlay,
                                        modifier = Modifier.focusRequester(playButtonFocus),
                                    )
                                }
                                if (nextEpisode != null) {
                                    FrostedIconButton(
                                        icon = Icons.Outlined.SkipNext,
                                        contentDescription = "Next episode",
                                        enabled = canControl,
                                        onClick = onPlayNextEpisode,
                                    )
                                }
                                if (formFactor.isTv || nextEpisode != null) {
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(
                                    text = "${formatPlayerClock(snapshot.position)} / ${formatPlayerDuration(snapshot.duration)}",
                                    style = MaterialTheme.typography.bodySmall.tabular(),
                                    color = SuyoriPalette.TextPrimary,
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FrostedIconButton(
                                    icon = Icons.Outlined.Layers,
                                    contentDescription = "Versions",
                                    onClick = { onOpenSheet(PlayerSheetKind.VERSIONS) },
                                )
                                if (snapshot.audioTracks.size > 1) {
                                    FrostedIconButton(
                                        icon = Icons.Outlined.GraphicEq,
                                        contentDescription = "Audio",
                                        onClick = { onOpenSheet(PlayerSheetKind.AUDIO) },
                                    )
                                }
                                if (snapshot.captions.isNotEmpty()) {
                                    FrostedIconButton(
                                        icon = Icons.Outlined.Subtitles,
                                        contentDescription = "Subtitles",
                                        onClick = { onOpenSheet(PlayerSheetKind.SUBTITLES) },
                                    )
                                }
                                if (chapters.isNotEmpty()) {
                                    FrostedIconButton(
                                        icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
                                        contentDescription = "Chapters",
                                        enabled = canControl,
                                        onClick = { onOpenSheet(PlayerSheetKind.CHAPTERS) },
                                    )
                                }
                                FrostedIconButton(
                                    icon = Icons.Outlined.Settings,
                                    contentDescription = "Player settings",
                                    onClick = { onOpenSheet(PlayerSheetKind.SETTINGS) },
                                )
                            }
                        }
                    }
                }
            }
        }

        val activeSkip = snapshot.skip
        if (showFloatingPrompts && activeSkip != null && !showUpNext) {
            PlayerSkipSegmentPill(
                segment = activeSkip,
                hudVisible = hudVisible,
                canControl = canControl,
                horizontalPad = horizontalPad,
                onSkip = { onSkipSegment(activeSkip.endSeconds) },
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }

        if (showFloatingPrompts && showUpNext) {
            PlayerUpNextCard(
                nextEpisode = nextEpisode,
                mediaDomain = mediaDomain,
                hudVisible = hudVisible,
                horizontalPad = horizontalPad,
                onPlayNow = onPlayNextEpisode,
                onDismiss = onDismissNextEpisode,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
    }
}
