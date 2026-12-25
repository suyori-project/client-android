package io.suyori.android.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import io.suyori.android.player.PlayerEngine
import io.suyori.android.player.PlayerSnapshot
import io.suyori.android.ui.components.FrostedIconButton
import io.suyori.android.ui.components.PrimaryActionPill
import io.suyori.android.ui.components.SecondaryActionPill
import io.suyori.android.ui.components.StillArtwork
import io.suyori.android.ui.components.SuyoriSpinner
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriMotion
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriSpacing
import io.suyori.android.ui.theme.tabular
import io.suyori.core.EpisodeMetadata
import io.suyori.core.MediaDomain
import io.suyori.core.MediaSegment
import io.suyori.core.MediaSegmentKind
import kotlinx.coroutines.delay

/** Centered frosted buffering spinner rendered without disturbing HUD visibility. */
@Composable
internal fun PlayerBufferingOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(SuyoriMotion.FastMs)),
        exit = fadeOut(tween(SuyoriMotion.FastMs)),
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(SuyoriPalette.SurfaceFrosted)
                .border(1.dp, SuyoriPalette.BorderDefault, CircleShape)
                .semantics { contentDescription = "Buffering" },
            contentAlignment = Alignment.Center,
        ) {
            SuyoriSpinner(
                size = 32.dp,
                strokeWidth = 3.dp,
                color = SuyoriPalette.TextPrimary,
                trackColor = SuyoriPalette.ProgressTrack,
            )
        }
    }
}

/**
 * In-player error recovery overlay offering Retry and Choose version actions
 * without abruptly tearing down the player screen.
 */
@Composable
fun PlayerErrorRecoveryOverlay(
    message: String,
    onRetry: () -> Unit,
    onChooseVersion: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val formFactor = LocalSuyoriFormFactor.current
    val retryFocus = remember { FocusRequester() }
    val horizontalPad = if (formFactor.isTv) SuyoriSpacing.TvSafeHorizontal else 20.dp
    val verticalPad = if (formFactor.isTv) SuyoriSpacing.TvSafeVertical else 16.dp

    LaunchedEffect(formFactor.isTv) {
        if (formFactor.isTv) {
            delay(50)
            runCatching { retryFocus.requestFocus() }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SuyoriPalette.ModalBackdrop)
            .pointerInput(Unit) { detectTapGestures {} },
    ) {
        FrostedIconButton(
            icon = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .displayCutoutPadding()
                .padding(start = horizontalPad, top = verticalPad),
        )

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .displayCutoutPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp)
                .clip(RoundedCornerShape(SuyoriRadii.Xl))
                .background(SuyoriPalette.SurfaceFrostedModal)
                .border(1.dp, SuyoriPalette.BorderDefault, RoundedCornerShape(SuyoriRadii.Xl))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = SuyoriPalette.Error,
                modifier = Modifier.size(34.dp),
            )
            Text(
                text = "Playback couldn't continue",
                style = MaterialTheme.typography.titleMedium,
                color = SuyoriPalette.TextPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = SuyoriPalette.TextSecondary,
                textAlign = TextAlign.Center,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PrimaryActionPill(
                    label = "Retry",
                    icon = Icons.Outlined.Refresh,
                    onClick = onRetry,
                    modifier = Modifier.focusRequester(retryFocus),
                )
                SecondaryActionPill(
                    label = "Choose version",
                    icon = Icons.Outlined.Layers,
                    onClick = onChooseVersion,
                )
            }
        }
    }
}

@Composable
internal fun PlayerSkipSegmentPill(
    segment: MediaSegment,
    hudVisible: Boolean,
    canControl: Boolean,
    horizontalPad: Dp,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = when (segment.kind) {
        MediaSegmentKind.MEDIA_SEGMENT_KIND_INTRO -> "Skip Intro"
        MediaSegmentKind.MEDIA_SEGMENT_KIND_OUTRO -> "Skip Outro"
        MediaSegmentKind.MEDIA_SEGMENT_KIND_RECAP -> "Skip Recap"
        MediaSegmentKind.MEDIA_SEGMENT_KIND_CREDITS -> "Skip Credits"
        else -> "Skip"
    }
    SecondaryActionPill(
        label = label,
        enabled = canControl,
        onClick = onSkip,
        modifier = modifier
            .displayCutoutPadding()
            .navigationBarsPadding()
            .padding(end = horizontalPad, bottom = if (hudVisible) 132.dp else 32.dp)
            .background(SuyoriPalette.SurfaceFrosted, RoundedCornerShape(SuyoriRadii.Full)),
    )
}

@Composable
internal fun PlayerUpNextCard(
    nextEpisode: EpisodeMetadata,
    hudVisible: Boolean,
    horizontalPad: Dp,
    onPlayNow: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val epNum = nextEpisode.episodeRef?.episodeNumber ?: 0
    Column(
        modifier = modifier
            .displayCutoutPadding()
            .navigationBarsPadding()
            .padding(end = horizontalPad, bottom = if (hudVisible) 136.dp else 32.dp)
            .width(272.dp)
            .clip(RoundedCornerShape(SuyoriRadii.Lg))
            .background(SuyoriPalette.SurfaceFrosted)
            .border(1.dp, SuyoriPalette.BorderDefault, RoundedCornerShape(SuyoriRadii.Lg))
            .pointerInput(Unit) { detectTapGestures {} }
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StillArtwork(
            url = nextEpisode.resolvedStillUrl(),
            contentDescription = "Up next",
            domain = MediaDomain.MEDIA_DOMAIN_ANIME,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = "Up Next · Ep $epNum",
            style = MaterialTheme.typography.titleSmall.tabular(),
            color = SuyoriPalette.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryActionPill(
                label = "Play Now",
                onClick = onPlayNow,
                modifier = Modifier.weight(1f),
            )
            SecondaryActionPill(
                label = "Cancel",
                onClick = onDismiss,
            )
        }
    }
}

/** Centered touch transport controls (`-10s` · Play/Pause · `+10s`) with `>= 48.dp` targets. */
@Composable
internal fun MobileCenterTransportControls(
    snapshot: PlayerSnapshot,
    canControl: Boolean,
    showBufferingSpinner: Boolean,
    onTogglePlay: () -> Unit,
    onSeek: (Double) -> Unit,
    onHudInteraction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.pointerInput(Unit) { detectTapGestures { onHudInteraction() } },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        CenterTransportButton(Icons.Outlined.Replay10, "Rewind 10 seconds", 52.dp, 26.dp, canControl) {
            onSeek(snapshot.position - 10.0)
        }
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(SuyoriPalette.SurfaceFrosted)
                .border(1.dp, SuyoriPalette.BorderDefault, CircleShape)
                .semantics {
                    role = Role.Button
                    if (showBufferingSpinner) contentDescription = "Buffering"
                }
                .clickable(enabled = canControl, onClick = onTogglePlay),
            contentAlignment = Alignment.Center,
        ) {
            if (showBufferingSpinner) {
                SuyoriSpinner(
                    size = 30.dp,
                    strokeWidth = 3.dp,
                    color = SuyoriPalette.TextPrimary,
                    trackColor = SuyoriPalette.ProgressTrack,
                )
            } else {
                Icon(
                    imageVector = if (snapshot.playWhenReady) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (snapshot.playWhenReady) "Pause" else "Play",
                    tint = SuyoriPalette.TextPrimary,
                    modifier = Modifier.size(34.dp),
                )
            }
        }
        CenterTransportButton(Icons.Outlined.Forward10, "Forward 10 seconds", 52.dp, 26.dp, canControl) {
            onSeek(snapshot.position + 10.0)
        }
    }
}

@Composable
private fun CenterTransportButton(
    icon: ImageVector,
    contentDescription: String,
    size: Dp,
    iconSize: Dp,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(SuyoriPalette.SurfaceFrosted)
            .border(1.dp, SuyoriPalette.BorderDefault, CircleShape)
            .semantics { role = Role.Button }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) SuyoriPalette.TextPrimary else SuyoriPalette.TextDisabled,
            modifier = Modifier.size(iconSize),
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
internal fun PlayerVideoSurface(
    engine: PlayerEngine,
    aspectMode: VideoAspectMode,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                keepScreenOn = true
                isFocusable = false
                player = engine.player
            }
        },
        update = { view ->
            if (view.player !== engine.player) {
                view.player = engine.player
            }
            view.resizeMode = when (aspectMode) {
                VideoAspectMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                VideoAspectMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                VideoAspectMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            }
        },
        onRelease = {
            it.player = null
            it.keepScreenOn = false
        },
        modifier = modifier,
    )
}
