package io.suyori.android.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Refresh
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
 * In-player error recovery overlay offering Retry (with in-flight deduping) and
 * Choose version actions without abruptly tearing down the player screen.
 */
@Composable
fun PlayerErrorRecoveryOverlay(
    message: String,
    onRetry: () -> Unit,
    onChooseVersion: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    retrying: Boolean = false,
) {
    val formFactor = LocalSuyoriFormFactor.current
    val retryFocus = remember { FocusRequester() }
    val horizontalPad = if (formFactor.isTv) SuyoriSpacing.TvSafeHorizontal else 20.dp
    val verticalPad = if (formFactor.isTv) SuyoriSpacing.TvSafeVertical else 16.dp

    LaunchedEffect(formFactor.isTv, retrying) {
        if (formFactor.isTv && !retrying) {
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
                if (retrying) {
                    Row(
                        modifier = Modifier
                            .height(46.dp)
                            .clip(CircleShape)
                            .background(SuyoriPalette.SurfaceInteractive)
                            .padding(horizontal = 22.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        SuyoriSpinner(
                            size = 16.dp,
                            strokeWidth = 2.dp,
                            color = SuyoriPalette.TextSecondary,
                            trackColor = SuyoriPalette.BorderDefault,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Retrying…",
                            style = MaterialTheme.typography.labelLarge.tabular(),
                            color = SuyoriPalette.TextSecondary,
                            maxLines = 1,
                        )
                    }
                } else {
                    PrimaryActionPill(
                        label = "Retry",
                        icon = Icons.Outlined.Refresh,
                        onClick = onRetry,
                        modifier = Modifier.focusRequester(retryFocus),
                    )
                }
                SecondaryActionPill(
                    label = "Choose version",
                    icon = Icons.Outlined.Layers,
                    enabled = !retrying,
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
    val bottomOffset by animateDpAsState(
        targetValue = if (hudVisible) 132.dp else 32.dp,
        animationSpec = tween(SuyoriMotion.NormalMs),
        label = "skipPillBottomOffset",
    )
    SecondaryActionPill(
        label = label,
        enabled = canControl,
        containerColor = SuyoriPalette.SurfaceFrosted,
        onClick = onSkip,
        modifier = modifier
            .displayCutoutPadding()
            .navigationBarsPadding()
            .padding(end = horizontalPad, bottom = bottomOffset),
    )
}

@Composable
internal fun PlayerUpNextCard(
    nextEpisode: EpisodeMetadata,
    mediaDomain: MediaDomain,
    hudVisible: Boolean,
    horizontalPad: Dp,
    onPlayNow: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val epNum = nextEpisode.episodeRef?.episodeNumber ?: 0
    val bottomOffset by animateDpAsState(
        targetValue = if (hudVisible) 136.dp else 32.dp,
        animationSpec = tween(SuyoriMotion.NormalMs),
        label = "upNextBottomOffset",
    )
    Column(
        modifier = modifier
            .displayCutoutPadding()
            .navigationBarsPadding()
            .padding(end = horizontalPad, bottom = bottomOffset)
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
            domain = mediaDomain,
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
            PrimaryActionPill(label = "Play Now", onClick = onPlayNow, modifier = Modifier.weight(1f))
            SecondaryActionPill(label = "Cancel", onClick = onDismiss)
        }
    }
}
