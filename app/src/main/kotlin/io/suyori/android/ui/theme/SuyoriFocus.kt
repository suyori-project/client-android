package io.suyori.android.ui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.suyori.android.ui.components.isReduceMotionEnabled

/**
 * Canonical focus treatment for Android TV and keyboard navigation.
 * Draws a 2dp `#F4F4F6` ring with a 2dp `#09090B` inner gap via `drawWithContent` so layout
 * dimensions never shift on focus change. Tracks `isFocused` strictly (not `hasFocus`) so
 * focusing an inner action button does not light up its parent card.
 */
fun Modifier.suyoriFocusable(
    shape: Shape? = null,
    cornerRadius: Dp = SuyoriRadii.Md,
    scaleOnFocus: Float = 1.04f,
    ringPadding: Dp = SuyoriSpacing.TvFocusRingOffset,
    drawOutward: Boolean = false,
    onFocused: ((Boolean) -> Unit)? = null,
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val reduceMotion = isReduceMotionEnabled()
    val scale = if (reduceMotion) {
        if (focused) scaleOnFocus else 1f
    } else {
        animateFloatAsState(
            targetValue = if (focused) scaleOnFocus else 1f,
            animationSpec = tween(SuyoriMotion.FastMs, easing = SuyoriMotion.EasingStandard),
            label = "focusScale",
        ).value
    }
    this
        .then(if (focused) Modifier.zIndex(2f) else Modifier)
        .then(
            if (scale != 1f) {
                Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
            } else {
                Modifier
            },
        )
        .onFocusChanged {
            focused = it.isFocused
            onFocused?.invoke(focused)
        }
        .drawWithContent {
            drawContent()
            if (focused) {
                val outerStroke = SuyoriSpacing.TvFocusRingWidth.toPx()
                val gap = ringPadding.toPx()
                val cornerPx = resolveCornerPx(shape, cornerRadius.toPx(), size, layoutDirection, this)
                if (drawOutward) {
                    val gapCenter = gap / 2f
                    val ringCenter = gap + outerStroke / 2f
                    drawRoundRect(
                        color = SuyoriPalette.FocusRingOffset,
                        topLeft = Offset(-gapCenter, -gapCenter),
                        size = Size(size.width + gap, size.height + gap),
                        cornerRadius = CornerRadius(cornerPx + gapCenter),
                        style = Stroke(width = gap),
                    )
                    drawRoundRect(
                        color = SuyoriPalette.FocusRing,
                        topLeft = Offset(-ringCenter, -ringCenter),
                        size = Size(size.width + 2f * ringCenter, size.height + 2f * ringCenter),
                        cornerRadius = CornerRadius(cornerPx + ringCenter),
                        style = Stroke(width = outerStroke),
                    )
                } else {
                    val inset = outerStroke / 2f
                    drawRoundRect(
                        color = SuyoriPalette.FocusRingOffset,
                        topLeft = Offset(inset + gap / 2f, inset + gap / 2f),
                        size = Size(
                            (size.width - outerStroke - gap).coerceAtLeast(0f),
                            (size.height - outerStroke - gap).coerceAtLeast(0f),
                        ),
                        cornerRadius = CornerRadius((cornerPx - gap / 2f).coerceAtLeast(0f)),
                        style = Stroke(width = gap),
                    )
                    drawRoundRect(
                        color = SuyoriPalette.FocusRing,
                        topLeft = Offset(inset, inset),
                        size = Size(
                            (size.width - outerStroke).coerceAtLeast(0f),
                            (size.height - outerStroke).coerceAtLeast(0f),
                        ),
                        cornerRadius = CornerRadius(cornerPx),
                        style = Stroke(width = outerStroke),
                    )
                }
            }
        }
}

/** Lighter focus ring without inner gap, suited for pill buttons, chips, and rail items. */
fun Modifier.suyoriRingFocus(
    shape: Shape? = null,
    cornerRadius: Dp = SuyoriRadii.Full,
    scaleOnFocus: Float = 1.02f,
    onFocused: ((Boolean) -> Unit)? = null,
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val reduceMotion = isReduceMotionEnabled()
    val scale = if (reduceMotion) {
        if (focused) scaleOnFocus else 1f
    } else {
        animateFloatAsState(
            targetValue = if (focused) scaleOnFocus else 1f,
            animationSpec = tween(SuyoriMotion.FastMs, easing = SuyoriMotion.EasingStandard),
            label = "ringFocusScale",
        ).value
    }
    this
        .then(if (focused) Modifier.zIndex(2f) else Modifier)
        .then(
            if (scale != 1f) {
                Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
            } else {
                Modifier
            },
        )
        .onFocusChanged {
            focused = it.isFocused
            onFocused?.invoke(focused)
        }
        .drawWithContent {
            drawContent()
            if (focused) {
                val stroke = SuyoriSpacing.TvFocusRingWidth.toPx()
                val inset = stroke / 2f
                val cornerPx = resolveCornerPx(shape, cornerRadius.toPx(), size, layoutDirection, this)
                drawRoundRect(
                    color = SuyoriPalette.FocusRing,
                    topLeft = Offset(inset, inset),
                    size = Size(
                        (size.width - stroke).coerceAtLeast(0f),
                        (size.height - stroke).coerceAtLeast(0f),
                    ),
                    cornerRadius = CornerRadius(cornerPx),
                    style = Stroke(width = stroke),
                )
            }
        }
}

private fun resolveCornerPx(
    shape: Shape?,
    fallback: Float,
    size: Size,
    layoutDirection: androidx.compose.ui.unit.LayoutDirection,
    density: androidx.compose.ui.unit.Density,
): Float {
    val outline = shape?.createOutline(size, layoutDirection, density) ?: return fallback
    return when (outline) {
        is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
        is Outline.Rectangle -> 0f
        is Outline.Generic -> size.minDimension / 2f
    }
}
