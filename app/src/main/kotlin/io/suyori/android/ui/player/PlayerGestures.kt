package io.suyori.android.ui.player

import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.theme.SuyoriMotion
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.tabular
import io.suyori.core.MediaSegment
import io.suyori.core.MediaSegmentKind
import kotlin.math.ceil

enum class TapSeekZone {
    REWIND,
    CENTER,
    FORWARD,
}

/** 33% left rewind / 34% center neutral / 33% right forward touch stage zones. */
fun classifyTapSeekZone(tapX: Float, stageWidth: Float): TapSeekZone {
    if (!tapX.isFinite() || !stageWidth.isFinite() || stageWidth <= 0f) return TapSeekZone.CENTER
    val ratio = (tapX / stageWidth).coerceIn(0f, 1f)
    return when {
        ratio < 0.33f -> TapSeekZone.REWIND
        ratio > 0.67f -> TapSeekZone.FORWARD
        else -> TapSeekZone.CENTER
    }
}

data class SeekComboState(
    val zone: TapSeekZone,
    val deltaSeconds: Int,
    val updatedAtMs: Long,
    val pulseId: Int = 1,
) {
    val badgeText: String
        get() = if (deltaSeconds > 0) "+${deltaSeconds}s" else "${deltaSeconds}s"
}

object SeekComboAccumulator {
    const val STEP_SECONDS = 10
    const val COMBO_WINDOW_MS = 900L

    fun onDoubleTap(
        current: SeekComboState?,
        zone: TapSeekZone,
        nowMs: Long,
    ): SeekComboState? {
        if (zone == TapSeekZone.CENTER) return null
        val step = if (zone == TapSeekZone.REWIND) -STEP_SECONDS else STEP_SECONDS
        val active = current != null && current.zone == zone && nowMs - current.updatedAtMs <= COMBO_WINDOW_MS
        return if (active) {
            current.copy(
                deltaSeconds = current.deltaSeconds + step,
                updatedAtMs = nowMs,
                pulseId = current.pulseId + 1,
            )
        } else {
            SeekComboState(
                zone = zone,
                deltaSeconds = step,
                updatedAtMs = nowMs,
                pulseId = (current?.pulseId ?: 0) + 1,
            )
        }
    }

    /** Allow rapid follow-up taps in the same side zone to continue stacking the active seek combo. */
    fun onFollowUpTap(
        current: SeekComboState?,
        zone: TapSeekZone,
        nowMs: Long,
    ): SeekComboState? {
        if (current == null || zone == TapSeekZone.CENTER) return null
        if (current.zone != zone || nowMs - current.updatedAtMs > COMBO_WINDOW_MS) return null
        val step = if (zone == TapSeekZone.REWIND) -STEP_SECONDS else STEP_SECONDS
        return current.copy(
            deltaSeconds = current.deltaSeconds + step,
            updatedAtMs = nowMs,
            pulseId = current.pulseId + 1,
        )
    }
}

data class AutoSkipPolicy(
    val skipIntro: Boolean = false,
    val skipOutro: Boolean = false,
)

/**
 * Guards automatic intro/outro skipping so each segment is skipped at most once per episode
 * (preventing rewind infinite-skip loops) and resets cleanly when the episode changes.
 */
class AutoSkipTracker {
    private var episodeKey: String? = null
    private val skippedSegmentKeys = mutableSetOf<String>()

    fun resetForEpisode(key: String?) {
        if (episodeKey != key) {
            episodeKey = key
            skippedSegmentKeys.clear()
        }
    }

    fun segmentKey(segment: MediaSegment): String =
        "${segment.kind.name}:${segment.startSeconds.toLong()}:${segment.endSeconds.toLong()}"

    fun markSkipped(segment: MediaSegment) {
        skippedSegmentKeys.add(segmentKey(segment))
    }

    fun shouldAutoSkip(segment: MediaSegment, positionSeconds: Double, policy: AutoSkipPolicy): Boolean {
        if (!positionSeconds.isFinite() || positionSeconds >= segment.endSeconds - 1.0) return false
        val enabled = when (segment.kind) {
            MediaSegmentKind.MEDIA_SEGMENT_KIND_INTRO -> policy.skipIntro
            MediaSegmentKind.MEDIA_SEGMENT_KIND_OUTRO,
            MediaSegmentKind.MEDIA_SEGMENT_KIND_CREDITS -> policy.skipOutro
            else -> false
        }
        if (!enabled) return false
        return segmentKey(segment) !in skippedSegmentKeys
    }

    fun consumeAutoSkipTarget(segment: MediaSegment, positionSeconds: Double, policy: AutoSkipPolicy): Double? {
        if (!shouldAutoSkip(segment, positionSeconds, policy)) return null
        markSkipped(segment)
        return segment.endSeconds
    }
}

internal fun remainingWallSeconds(duration: Double, position: Double, playbackSpeed: Float): Long? {
    if (!duration.isFinite() || duration <= 0.0) return null
    val speed = playbackSpeed.takeIf { it.isFinite() && it > 0f } ?: 1.0f
    val mediaRemaining = (duration - position.coerceAtLeast(0.0)).coerceAtLeast(0.0)
    return ceil(mediaRemaining / speed.toDouble()).toLong()
}

sealed interface PlayerKeyAction {
    data object TogglePlayPause : PlayerKeyAction
    data object Play : PlayerKeyAction
    data object Pause : PlayerKeyAction
    data class SeekDelta(val deltaSeconds: Double) : PlayerKeyAction
    data object ToggleMute : PlayerKeyAction
    data object CycleCaptions : PlayerKeyAction
    data object SkipActiveSegment : PlayerKeyAction
    data object ShowHud : PlayerKeyAction
    data object KeepHudPassThrough : PlayerKeyAction
    data object Ignore : PlayerKeyAction
}

internal fun resolvePlayerKeyAction(
    keyCode: Int,
    hudVisible: Boolean,
    sheetOpen: Boolean,
    canControl: Boolean,
    hasActiveSkip: Boolean,
    hasCaptions: Boolean,
): PlayerKeyAction {
    if (sheetOpen) return PlayerKeyAction.Ignore
    return when (keyCode) {
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_SPACE,
        KeyEvent.KEYCODE_K -> PlayerKeyAction.TogglePlayPause
        KeyEvent.KEYCODE_MEDIA_PLAY -> PlayerKeyAction.Play
        KeyEvent.KEYCODE_MEDIA_PAUSE -> PlayerKeyAction.Pause
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
        KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD ->
            if (canControl) PlayerKeyAction.SeekDelta(10.0) else PlayerKeyAction.ShowHud
        KeyEvent.KEYCODE_MEDIA_REWIND,
        KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD ->
            if (canControl) PlayerKeyAction.SeekDelta(-10.0) else PlayerKeyAction.ShowHud
        KeyEvent.KEYCODE_M -> PlayerKeyAction.ToggleMute
        KeyEvent.KEYCODE_C -> if (hasCaptions) PlayerKeyAction.CycleCaptions else PlayerKeyAction.Ignore
        KeyEvent.KEYCODE_S ->
            if (hasActiveSkip && canControl) PlayerKeyAction.SkipActiveSegment else PlayerKeyAction.Ignore
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER -> when {
            !hudVisible && hasActiveSkip && canControl -> PlayerKeyAction.SkipActiveSegment
            !hudVisible -> PlayerKeyAction.TogglePlayPause
            else -> PlayerKeyAction.KeepHudPassThrough
        }
        KeyEvent.KEYCODE_DPAD_LEFT -> when {
            !hudVisible && canControl -> PlayerKeyAction.SeekDelta(-10.0)
            else -> PlayerKeyAction.KeepHudPassThrough
        }
        KeyEvent.KEYCODE_DPAD_RIGHT -> when {
            !hudVisible && canControl -> PlayerKeyAction.SeekDelta(10.0)
            else -> PlayerKeyAction.KeepHudPassThrough
        }
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN ->
            if (!hudVisible) PlayerKeyAction.ShowHud else PlayerKeyAction.KeepHudPassThrough
        else -> PlayerKeyAction.Ignore
    }
}

/** Translucent left/right curved zone ripple + delta badge for double-tap seek feedback. */
@Composable
internal fun SeekRippleFeedbackOverlay(
    combo: SeekComboState?,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        SideRipple(
            visible = combo?.zone == TapSeekZone.REWIND,
            isForward = false,
            badgeText = combo?.takeIf { it.zone == TapSeekZone.REWIND }?.badgeText ?: "-10s",
            modifier = Modifier.align(Alignment.CenterStart),
        )
        SideRipple(
            visible = combo?.zone == TapSeekZone.FORWARD,
            isForward = true,
            badgeText = combo?.takeIf { it.zone == TapSeekZone.FORWARD }?.badgeText ?: "+10s",
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

@Composable
private fun SideRipple(
    visible: Boolean,
    isForward: Boolean,
    badgeText: String,
    modifier: Modifier = Modifier,
) {
    val shape = if (isForward) {
        RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50)
    } else {
        RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50)
    }
    val gradient = if (isForward) {
        Brush.horizontalGradient(listOf(Color(0x00FFFFFF), Color(0x24FFFFFF)))
    } else {
        Brush.horizontalGradient(listOf(Color(0x24FFFFFF), Color(0x00FFFFFF)))
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(SuyoriMotion.FastMs)),
        exit = fadeOut(tween(SuyoriMotion.NormalMs)),
        modifier = modifier
            .fillMaxWidth(0.36f)
            .fillMaxHeight(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(gradient),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(SuyoriRadii.Full))
                    .background(SuyoriPalette.SurfaceFrosted)
                    .border(1.dp, SuyoriPalette.BorderDefault, RoundedCornerShape(SuyoriRadii.Full))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Icon(
                    imageVector = if (isForward) Icons.Outlined.Forward10 else Icons.Outlined.Replay10,
                    contentDescription = null,
                    tint = SuyoriPalette.TextPrimary,
                    modifier = Modifier.size(26.dp),
                )
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold).tabular(),
                    color = SuyoriPalette.TextPrimary,
                )
            }
        }
    }
}
