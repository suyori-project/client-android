package io.suyori.android.ui.components

import android.provider.Settings
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.theme.SuyoriMotion
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import kotlinx.coroutines.delay

/**
 * Suppresses loading skeletons/spinners for fast requests finishing under [delayMs] (150ms)
 * so cached or low-latency loads never flash transient chrome.
 */
@Composable
fun rememberDelayedLoading(
    loading: Boolean,
    delayMs: Long = SuyoriMotion.SkeletonDelayMs,
): Boolean {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(loading, delayMs) {
        if (!loading) {
            visible = false
        } else {
            delay(delayMs)
            visible = true
        }
    }
    return loading && visible
}

@Composable
internal fun isReduceMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

/**
 * Spinning indeterminate progress indicator that respects Android's system "Remove animations"
 * accessibility setting (`ANIMATOR_DURATION_SCALE == 0`) by rendering a static arc instead of
 * scheduling infinite frame callbacks.
 */
@Composable
fun SuyoriSpinner(
    size: Dp,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 2.dp,
    color: Color = SuyoriPalette.Accent,
    trackColor: Color = SuyoriPalette.BorderDefault,
) {
    if (isReduceMotionEnabled()) {
        CircularProgressIndicator(
            progress = { 0.72f },
            modifier = modifier.size(size),
            strokeWidth = strokeWidth,
            color = color,
            trackColor = trackColor,
        )
    } else {
        CircularProgressIndicator(
            modifier = modifier.size(size),
            strokeWidth = strokeWidth,
            color = color,
            trackColor = trackColor,
        )
    }
}

@Composable
fun rememberSkeletonColor(): Color {
    if (isReduceMotionEnabled()) return SuyoriPalette.SurfaceElevated
    val transition = rememberInfiniteTransition(label = "skeletonPulse")
    val fraction by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeletonFraction",
    )
    return lerp(SuyoriPalette.SurfaceElevated, SuyoriPalette.SurfaceOverlay, fraction)
}

@Composable
fun PosterShelfSkeleton(
    cardWidth: Int,
    count: Int = 6,
    modifier: Modifier = Modifier,
) {
    val color = rememberSkeletonColor()
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            modifier = Modifier
                .width(148.dp)
                .height(20.dp)
                .clip(RoundedCornerShape(SuyoriRadii.Xs))
                .background(color),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(count) {
                Column(modifier = Modifier.width(cardWidth.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(SuyoriRadii.Md))
                            .background(color),
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.82f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(SuyoriRadii.Xs))
                            .background(color),
                    )
                }
            }
        }
    }
}

@Composable
fun HomeLoadingSkeleton(isTv: Boolean) {
    val color = rememberSkeletonColor()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isTv) 380.dp else 360.dp)
                .background(color),
        )
        Column(
            modifier = Modifier.padding(horizontal = if (isTv) 32.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(26.dp),
        ) {
            PosterShelfSkeleton(cardWidth = if (isTv) 160 else 110, count = if (isTv) 7 else 3)
            PosterShelfSkeleton(cardWidth = if (isTv) 160 else 110, count = if (isTv) 7 else 3)
        }
    }
}

/** Exact-geometry skeleton matching `TitleHeroHeader` and episode rows to prevent layout shifts. */
@Composable
fun TitleDetailsLoadingSkeleton(
    isTv: Boolean,
    isCompactPhone: Boolean,
    modifier: Modifier = Modifier,
) {
    val color = rememberSkeletonColor()
    val backdropHeight = if (isCompactPhone) 320.dp else 440.dp
    val horizontalPad = if (isTv) 32.dp else 20.dp
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(backdropHeight)
                .background(color),
        )
        Column(
            modifier = Modifier.padding(horizontal = horizontalPad),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(28.dp)
                    .clip(RoundedCornerShape(SuyoriRadii.Xs))
                    .background(color),
            )
            repeat(2) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .clip(RoundedCornerShape(SuyoriRadii.Lg))
                        .background(color),
                )
            }
        }
    }
}

/** Exact-geometry skeleton matching `LibraryScreen` poster grid cells. */
@Composable
fun LibraryGridSkeleton(
    columns: Int,
    horizontalPad: Dp,
    spacing: Dp,
    modifier: Modifier = Modifier,
) {
    val color = rememberSkeletonColor()
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = horizontalPad, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        repeat(2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                repeat(columns) {
                    Column(modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(SuyoriRadii.Md))
                                .background(color),
                        )
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.78f)
                                .height(14.dp)
                                .clip(RoundedCornerShape(SuyoriRadii.Xs))
                                .background(color),
                        )
                    }
                }
            }
        }
    }
}

/** Exact-geometry skeleton matching `ScheduleScreen` agenda or 7-column week grid. */
@Composable
fun ScheduleLoadingSkeleton(
    isCompactPhone: Boolean,
    horizontalPad: Dp,
    modifier: Modifier = Modifier,
) {
    val color = rememberSkeletonColor()
    if (isCompactPhone) {
        Column(
            modifier = modifier.fillMaxWidth().padding(horizontal = horizontalPad),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(7) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(RoundedCornerShape(SuyoriRadii.Md))
                            .background(color),
                    )
                }
            }
            repeat(3) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp)
                        .clip(RoundedCornerShape(SuyoriRadii.Lg))
                        .background(color),
                )
            }
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth().padding(horizontal = horizontalPad),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(7) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(RoundedCornerShape(SuyoriRadii.Md))
                            .background(color),
                    )
                    repeat(2) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(SuyoriRadii.Md))
                                .background(color),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    guidance: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = SuyoriPalette.TextDisabled,
            modifier = Modifier.size(40.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = SuyoriPalette.TextPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = guidance,
            style = MaterialTheme.typography.bodyMedium,
            color = SuyoriPalette.TextSecondary,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(4.dp))
            PrimaryActionPill(label = actionLabel, onClick = onAction)
        }
    }
}

@Composable
fun ErrorRetryState(
    title: String,
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp)
            .clip(RoundedCornerShape(SuyoriRadii.Lg))
            .background(SuyoriPalette.SurfaceElevated)
            .border(1.dp, SuyoriPalette.BorderSubtle, RoundedCornerShape(SuyoriRadii.Lg))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.CloudOff,
            contentDescription = null,
            tint = SuyoriPalette.Error,
            modifier = Modifier.size(32.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = SuyoriPalette.TextPrimary,
            textAlign = TextAlign.Center,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = SuyoriPalette.TextSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        PrimaryActionPill(label = "Retry", onClick = onRetry)
    }
}
