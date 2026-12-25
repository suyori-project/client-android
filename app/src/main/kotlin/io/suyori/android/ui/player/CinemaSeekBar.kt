package io.suyori.android.ui.player

import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriSpacing
import io.suyori.android.ui.theme.tabular
import io.suyori.core.ChapterMark
import io.suyori.core.MediaSegment
import io.suyori.core.MediaSegmentKind
import io.suyori.core.TrickplaySheet
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Precision Cinema timeline featuring buffered range, skip segment intro/outro markers,
 * chapter diamond ticks, TV D-pad focus & scrubbing, and cropped Trickplay tile preview.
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
    onSeekBy: ((Double) -> Unit)? = null,
) {
    val formFactor = LocalSuyoriFormFactor.current
    var scrubbing by remember { mutableStateOf(false) }
    var dpadScrubVisible by remember { mutableStateOf(false) }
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

    LaunchedEffect(dpadScrubVisible, position) {
        if (dpadScrubVisible) {
            delay(1500)
            dpadScrubVisible = false
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .focusable(enabled = enabled && safeDuration > 0.0)
            .onPreviewKeyEvent { event ->
                if (!enabled || safeDuration <= 0.0 || event.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) {
                    return@onPreviewKeyEvent false
                }
                when (event.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        dpadScrubVisible = true
                        onSeekBy?.invoke(-10.0) ?: onSeek((position - 10.0).coerceAtLeast(0.0))
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        dpadScrubVisible = true
                        onSeekBy?.invoke(10.0) ?: onSeek((position + 10.0).coerceAtMost(safeDuration))
                        true
                    }
                    else -> false
                }
            },
    ) {
        val trackWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val previewWidth = if (formFactor.isTv) 208.dp else if (formFactor.isCompactPhone) 144.dp else 176.dp
        val previewWidthPx = with(density) { previewWidth.toPx() }

        if ((scrubbing || dpadScrubVisible) && safeDuration > 0.0) {
            val rawX = activeFraction * trackWidthPx - previewWidthPx / 2f
            val clampedX = rawX.coerceIn(0f, (trackWidthPx - previewWidthPx).coerceAtLeast(0f))
            val chapterTitle = chapters.lastOrNull { it.startSeconds <= previewSeconds }?.title

            val gapPx = with(density) { 8.dp.roundToPx() }
            Column(
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                        layout(0, 0) {
                            placeable.place(clampedX.roundToInt(), -placeable.height - gapPx)
                        }
                    }
                    .width(previewWidth)
                    .clip(RoundedCornerShape(SuyoriRadii.Sm))
                    .background(SuyoriPalette.SurfaceFrosted)
                    .border(1.dp, SuyoriPalette.BorderDefault, RoundedCornerShape(SuyoriRadii.Sm))
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (trickplay != null) {
                    TrickplayTilePreview(
                        trickplay = trickplay,
                        seconds = previewSeconds,
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(SuyoriRadii.Xs)),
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
                .height(48.dp)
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
            Canvas(modifier = Modifier.fillMaxWidth().height(28.dp)) {
                val trackHeight = if (scrubbing || focused) 6.dp.toPx() else 4.dp.toPx()
                val cy = size.height / 2f
                val top = cy - trackHeight / 2f
                val radius = CornerRadius(trackHeight / 2f, trackHeight / 2f)

                drawRoundRect(SuyoriPalette.ProgressTrack, Offset(0f, top), Size(size.width, trackHeight), radius)
                if (bufferFraction > 0f) {
                    drawRoundRect(SuyoriPalette.ProgressBuffer, Offset(0f, top), Size(size.width * bufferFraction, trackHeight), radius)
                }
                if (activeFraction > 0f) {
                    drawRoundRect(SuyoriPalette.ProgressFill, Offset(0f, top), Size(size.width * activeFraction, trackHeight), radius)
                }
                if (safeDuration > 0.0) {
                    segments.forEach { seg ->
                        if (seg.kind != MediaSegmentKind.MEDIA_SEGMENT_KIND_UNSPECIFIED) {
                            val sx = ((seg.startSeconds / safeDuration).coerceIn(0.0, 1.0) * size.width).toFloat()
                            val ex = ((seg.endSeconds / safeDuration).coerceIn(0.0, 1.0) * size.width).toFloat()
                            if (ex > sx) {
                                drawRoundRect(SuyoriPalette.SkipSegment.copy(alpha = 0.9f), Offset(sx, top), Size(ex - sx, trackHeight), radius)
                            }
                        }
                    }
                }
                if (safeDuration > 0.0) {
                    val d = 3.5.dp.toPx()
                    chapters.forEach { ch ->
                        if (ch.startSeconds > 1.0 && ch.startSeconds < safeDuration) {
                            val x = ((ch.startSeconds / safeDuration) * size.width).toFloat()
                            val diamond = Path().apply {
                                moveTo(x, cy - d); lineTo(x + d, cy); lineTo(x, cy + d); lineTo(x - d, cy); close()
                            }
                            drawPath(diamond, color = SuyoriPalette.ChapterTick)
                        }
                    }
                }
                val thumbRadius = if (scrubbing || focused) 8.dp.toPx() else 5.5.dp.toPx()
                val offsetGap = SuyoriSpacing.TvFocusRingOffset.toPx()
                val ringStroke = SuyoriSpacing.TvFocusRingWidth.toPx()
                val outerEdge = if (focused) thumbRadius + offsetGap + ringStroke else thumbRadius
                val tx = (size.width * activeFraction).coerceIn(outerEdge, (size.width - outerEdge).coerceAtLeast(outerEdge))
                if (focused) {
                    drawCircle(
                        color = SuyoriPalette.FocusRingOffset,
                        radius = thumbRadius + offsetGap,
                        center = Offset(tx, cy),
                    )
                    drawCircle(
                        color = SuyoriPalette.FocusRing,
                        radius = thumbRadius + offsetGap + ringStroke / 2f,
                        center = Offset(tx, cy),
                        style = Stroke(width = ringStroke),
                    )
                }
                drawCircle(color = SuyoriPalette.ProgressFill, radius = thumbRadius, center = Offset(tx, cy))
            }
        }
    }
}

/** Crops and renders the exact `(col, row)` sprite tile for [seconds]. */
@Composable
private fun TrickplayTilePreview(
    trickplay: TrickplaySheet,
    seconds: Double,
    modifier: Modifier = Modifier,
) {
    if (trickplay.intervalSeconds <= 0 || trickplay.columns <= 0 || trickplay.rows <= 0 || trickplay.spriteUrls.isEmpty()) {
        return
    }
    val tileIdx = (seconds / trickplay.intervalSeconds).toInt().coerceAtLeast(0)
    val perSheet = trickplay.columns * trickplay.rows
    val spriteUrl = trickplay.spriteUrls.getOrNull(tileIdx / perSheet) ?: return
    val localIdx = tileIdx % perSheet
    val col = localIdx % trickplay.columns
    val row = localIdx / trickplay.columns

    val context = LocalContext.current
    var spriteBitmap by remember(spriteUrl) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(spriteUrl) {
        val loader = SingletonImageLoader.get(context)
        val result = loader.execute(ImageRequest.Builder(context).data(spriteUrl).build())
        if (result is SuccessResult) {
            spriteBitmap = result.image.toBitmap().asImageBitmap()
        }
    }

    val bmp = spriteBitmap ?: return
    Canvas(modifier = modifier.background(SuyoriPalette.ArtworkFallback)) {
        val srcW = if (trickplay.tileWidth > 0) trickplay.tileWidth else (bmp.width / trickplay.columns)
        val srcH = if (trickplay.tileHeight > 0) trickplay.tileHeight else (bmp.height / trickplay.rows)
        val srcX = (col * srcW).coerceIn(0, (bmp.width - 1).coerceAtLeast(0))
        val srcY = (row * srcH).coerceIn(0, (bmp.height - 1).coerceAtLeast(0))
        val clampedW = srcW.coerceAtMost(bmp.width - srcX).coerceAtLeast(1)
        val clampedH = srcH.coerceAtMost(bmp.height - srcY).coerceAtLeast(1)
        drawImage(
            image = bmp,
            srcOffset = IntOffset(srcX, srcY),
            srcSize = IntSize(clampedW, clampedH),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        )
    }
}

fun formatPlayerClock(seconds: Double): String {
    if (!seconds.isFinite() || seconds <= 0.0) return "00:00"
    val total = seconds.toLong().coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

/** Formats unknown or unloaded duration (`<= 0` or non-finite) as `--:--`. */
fun formatPlayerDuration(durationSeconds: Double): String =
    if (!durationSeconds.isFinite() || durationSeconds <= 0.0) "--:--" else formatPlayerClock(durationSeconds)
