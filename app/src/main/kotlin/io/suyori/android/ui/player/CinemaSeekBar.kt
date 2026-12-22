package io.suyori.android.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.components.StillArtwork
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.tabular
import io.suyori.core.ChapterMark
import io.suyori.core.MediaDomain
import io.suyori.core.MediaSegment
import io.suyori.core.MediaSegmentKind
import io.suyori.core.TrickplaySheet
import kotlin.math.roundToInt

/**
 * Precision Cinema timeline featuring buffered range, AniSkip intro/outro markers,
 * chapter diamond ticks, and floating Trickplay preview card while scrubbing.
 */
@Composable
fun CinemaSeekBar(
    position: Double,
    bufferedPosition: Double,
    duration: Double,
    segments: List<MediaSegment>,
    chapters: List<ChapterMark>,
    trickplay: TrickplaySheet?,
    enabled: Boolean,
    onSeek: (Double) -> Unit,
    onScrubbingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val formFactor = LocalSuyoriFormFactor.current
    var scrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var focused by remember { mutableStateOf(false) }

    val safeDuration = duration.coerceAtLeast(0.0)
    val activeFraction = if (scrubbing) {
        scrubFraction
    } else if (safeDuration > 0.0) {
        (position / safeDuration).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val bufferFraction = if (safeDuration > 0.0) {
        (bufferedPosition / safeDuration).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val previewSeconds = activeFraction * safeDuration
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused },
    ) {
        val trackWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val previewWidth = if (formFactor.isTv) 208.dp else if (formFactor.isCompactPhone) 144.dp else 176.dp
        val previewWidthPx = with(density) { previewWidth.toPx() }

        // Floating Trickplay preview card shown during active scrubbing
        if (scrubbing && safeDuration > 0.0) {
            val rawX = activeFraction * trackWidthPx - previewWidthPx / 2f
            val clampedX = rawX.coerceIn(0f, (trackWidthPx - previewWidthPx).coerceAtLeast(0f))
            val chapterTitle = chapters.lastOrNull { it.startSeconds <= previewSeconds }?.title
            val spriteUrl = trickplay?.let { sheet ->
                if (sheet.intervalSeconds > 0 && sheet.spriteUrls.isNotEmpty()) {
                    val tileIdx = (previewSeconds / sheet.intervalSeconds).toInt()
                    val perSheet = (sheet.columns * sheet.rows).coerceAtLeast(1)
                    sheet.spriteUrls.getOrNull(tileIdx / perSheet)
                } else null
            }

            Column(
                modifier = Modifier
                    .offset { IntOffset(clampedX.roundToInt(), with(density) { (-118).dp.roundToPx() }) }
                    .width(previewWidth)
                    .clip(RoundedCornerShape(SuyoriRadii.Sm))
                    .background(SuyoriPalette.SurfaceFrosted)
                    .border(1.dp, SuyoriPalette.BorderDefault, RoundedCornerShape(SuyoriRadii.Sm))
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (spriteUrl != null) {
                    StillArtwork(
                        url = spriteUrl,
                        contentDescription = null,
                        domain = MediaDomain.MEDIA_DOMAIN_MOVIE,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    text = formatPlayerClock(previewSeconds),
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = SuyoriPalette.TextPrimary,
                )
                if (!chapterTitle.isNullOrBlank()) {
                    Text(
                        text = chapterTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = SuyoriPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .then(
                    if (enabled && safeDuration > 0.0) {
                        Modifier
                            .pointerInput(safeDuration) {
                                detectTapGestures { offset ->
                                    val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    onSeek(fraction * safeDuration)
                                }
                            }
                            .pointerInput(safeDuration) {
                                detectHorizontalDragGestures(
                                    onDragStart = { offset ->
                                        scrubbing = true
                                        onScrubbingChange(true)
                                        scrubFraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    },
                                    onDragEnd = {
                                        onSeek(scrubFraction * safeDuration)
                                        scrubbing = false
                                        onScrubbingChange(false)
                                    },
                                    onDragCancel = {
                                        scrubbing = false
                                        onScrubbingChange(false)
                                    },
                                    onHorizontalDrag = { change, _ ->
                                        change.consume()
                                        scrubFraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    },
                                )
                            }
                    } else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
                val trackHeight = if (scrubbing || focused) 6.dp.toPx() else 4.dp.toPx()
                val cy = size.height / 2f
                val top = cy - trackHeight / 2f
                val radius = CornerRadius(trackHeight / 2f, trackHeight / 2f)

                // Base track
                drawRoundRect(
                    color = SuyoriPalette.ProgressTrack,
                    topLeft = Offset(0f, top),
                    size = Size(size.width, trackHeight),
                    cornerRadius = radius,
                )

                // Buffered track
                if (bufferFraction > 0f) {
                    drawRoundRect(
                        color = SuyoriPalette.ProgressBuffer,
                        topLeft = Offset(0f, top),
                        size = Size(size.width * bufferFraction, trackHeight),
                        cornerRadius = radius,
                    )
                }

                // AniSkip segments (Intro / Outro / Recap)
                if (safeDuration > 0.0) {
                    segments.forEach { seg ->
                        if (seg.kind != MediaSegmentKind.MEDIA_SEGMENT_KIND_UNSPECIFIED) {
                            val sx = ((seg.startSeconds / safeDuration).coerceIn(0.0, 1.0) * size.width).toFloat()
                            val ex = ((seg.endSeconds / safeDuration).coerceIn(0.0, 1.0) * size.width).toFloat()
                            if (ex > sx) {
                                drawRoundRect(
                                    color = SuyoriPalette.SkipSegment.copy(alpha = 0.85f),
                                    topLeft = Offset(sx, top),
                                    size = Size(ex - sx, trackHeight),
                                    cornerRadius = radius,
                                )
                            }
                        }
                    }
                }

                // Played fill
                if (activeFraction > 0f) {
                    drawRoundRect(
                        color = SuyoriPalette.ProgressFill,
                        topLeft = Offset(0f, top),
                        size = Size(size.width * activeFraction, trackHeight),
                        cornerRadius = radius,
                    )
                }

                // Chapter diamond ticks
                if (safeDuration > 0.0) {
                    val d = 3.5.dp.toPx()
                    chapters.forEach { ch ->
                        if (ch.startSeconds > 1.0 && ch.startSeconds < safeDuration) {
                            val x = ((ch.startSeconds / safeDuration) * size.width).toFloat()
                            val diamond = Path().apply {
                                moveTo(x, cy - d)
                                lineTo(x + d, cy)
                                lineTo(x, cy + d)
                                lineTo(x - d, cy)
                                close()
                            }
                            drawPath(diamond, color = Color(0xCCFFFFFF))
                        }
                    }
                }

                // Thumb
                val thumbRadius = if (scrubbing || focused) 8.dp.toPx() else 5.5.dp.toPx()
                val tx = (size.width * activeFraction).coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius))
                if (focused) {
                    drawCircle(color = SuyoriPalette.FocusRing.copy(alpha = 0.35f), radius = thumbRadius + 5.dp.toPx(), center = Offset(tx, cy))
                }
                drawCircle(color = SuyoriPalette.ProgressFill, radius = thumbRadius, center = Offset(tx, cy))
            }
        }
    }
}

fun formatPlayerClock(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
