package io.suyori.android.ui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * Canonical focus treatment for Android TV and keyboard navigation.
 * Renders a 2dp `#F4F4F6` ring separated by a 2dp `#09090B` inner gap plus subtle scale lift.
 */
fun Modifier.suyoriFocusable(
    shape: Shape = RoundedCornerShape(SuyoriRadii.Md),
    scaleOnFocus: Float = 1.04f,
    ringPadding: Dp = SuyoriSpacing.TvFocusRingOffset,
    onFocused: ((Boolean) -> Unit)? = null,
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) scaleOnFocus else 1f,
        animationSpec = tween(SuyoriMotion.FastMs, easing = SuyoriMotion.EasingStandard),
        label = "focusScale",
    )
    this
        .zIndex(if (focused) 2f else 0f)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .onFocusChanged {
            focused = it.isFocused || it.hasFocus
            onFocused?.invoke(focused)
        }
        .then(
            if (focused) {
                Modifier
                    .border(SuyoriSpacing.TvFocusRingWidth, SuyoriPalette.FocusRing, shape)
                    .padding(ringPadding)
                    .border(1.dp, SuyoriPalette.FocusRingOffset, shape)
            } else {
                Modifier
            },
        )
}

/** Lighter focus ring without inner padding shift, suited for pill buttons, chips, and rail items. */
fun Modifier.suyoriRingFocus(
    shape: Shape = RoundedCornerShape(SuyoriRadii.Full),
    scaleOnFocus: Float = 1.02f,
    onFocused: ((Boolean) -> Unit)? = null,
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) scaleOnFocus else 1f,
        animationSpec = tween(SuyoriMotion.FastMs, easing = SuyoriMotion.EasingStandard),
        label = "ringFocusScale",
    )
    this
        .zIndex(if (focused) 2f else 0f)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .onFocusChanged {
            focused = it.isFocused || it.hasFocus
            onFocused?.invoke(focused)
        }
        .then(
            if (focused) {
                Modifier.border(SuyoriSpacing.TvFocusRingWidth, SuyoriPalette.FocusRing, shape)
            } else {
                Modifier
            },
        )
}
