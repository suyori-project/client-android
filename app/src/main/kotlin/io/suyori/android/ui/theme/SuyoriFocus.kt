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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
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
                val base = resolveRoundRect(shape, cornerRadius.toPx(), size, layoutDirection, this)
                if (drawOutward) {
                    drawRoundRectOutline(base, expand = gap / 2f, color = SuyoriPalette.FocusRingOffset, strokeWidth = gap)
                    drawRoundRectOutline(base, expand = gap + outerStroke / 2f, color = SuyoriPalette.FocusRing, strokeWidth = outerStroke)
                } else {
                    val inset = outerStroke / 2f
                    drawRoundRectOutline(base, expand = -(inset + gap / 2f), color = SuyoriPalette.FocusRingOffset, strokeWidth = gap)
                    drawRoundRectOutline(base, expand = -inset, color = SuyoriPalette.FocusRing, strokeWidth = outerStroke)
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
                val base = resolveRoundRect(shape, cornerRadius.toPx(), size, layoutDirection, this)
                drawRoundRectOutline(base, expand = -stroke / 2f, color = SuyoriPalette.FocusRing, strokeWidth = stroke)
            }
        }
}

private fun resolveRoundRect(
    shape: Shape?,
    fallback: Float,
    size: Size,
    layoutDirection: androidx.compose.ui.unit.LayoutDirection,
    density: androidx.compose.ui.unit.Density,
): RoundRect {
    val outline = shape?.createOutline(size, layoutDirection, density)
    return when (outline) {
        is Outline.Rounded -> outline.roundRect
        is Outline.Rectangle -> RoundRect(Rect(Offset.Zero, size), CornerRadius.Zero)
        is Outline.Generic -> {
            val r = size.minDimension / 2f
            RoundRect(Rect(Offset.Zero, size), CornerRadius(r))
        }
        null -> RoundRect(Rect(Offset.Zero, size), CornerRadius(fallback))
    }
}

private fun DrawScope.drawRoundRectOutline(
    base: RoundRect,
    expand: Float,
    color: androidx.compose.ui.graphics.Color,
    strokeWidth: Float,
) {
    fun CornerRadius.adjusted(): CornerRadius =
        if (x == 0f && y == 0f) CornerRadius.Zero
        else CornerRadius((x + expand).coerceAtLeast(0f), (y + expand).coerceAtLeast(0f))

    val left = base.left - expand
    val top = base.top - expand
    val right = (base.right + expand).coerceAtLeast(left)
    val bottom = (base.bottom + expand).coerceAtLeast(top)
    val rect = RoundRect(
        left = left,
        top = top,
        right = right,
        bottom = bottom,
        topLeftCornerRadius = base.topLeftCornerRadius.adjusted(),
        topRightCornerRadius = base.topRightCornerRadius.adjusted(),
        bottomRightCornerRadius = base.bottomRightCornerRadius.adjusted(),
        bottomLeftCornerRadius = base.bottomLeftCornerRadius.adjusted(),
    )
    val path = Path().apply { addRoundRect(rect) }
    drawPath(path, color = color, style = Stroke(width = strokeWidth))
}
