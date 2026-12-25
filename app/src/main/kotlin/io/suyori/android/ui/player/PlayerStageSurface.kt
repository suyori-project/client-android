package io.suyori.android.ui.player

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import io.suyori.android.player.PlayerEngine
import io.suyori.android.player.PlayerSnapshot
import io.suyori.android.ui.components.SuyoriSpinner
import io.suyori.android.ui.theme.SuyoriPalette

/** Locks sensor landscape & hides system bars on Phone/Tablet while playing; restores on exit. */
@Composable
internal fun PlayerImmersiveSystemBarsEffect(
    activity: Activity?,
    isTv: Boolean,
) {
    DisposableEffect(activity, isTv) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (!isTv && activity != null) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (!isTv && activity != null) {
                activity.requestedOrientation = prevOrientation
                controller?.show(WindowInsetsCompat.Type.systemBars())
            }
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
    onSeekBy: (Double) -> Unit,
    onHudInteraction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.pointerInput(Unit) { detectTapGestures { onHudInteraction() } },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        CenterTransportButton(Icons.Outlined.Replay10, "Rewind 10 seconds", 52.dp, 26.dp, canControl) {
            onSeekBy(-10.0)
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
            onSeekBy(10.0)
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
