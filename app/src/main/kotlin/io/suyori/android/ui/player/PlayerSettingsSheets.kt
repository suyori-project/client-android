package io.suyori.android.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.suyori.android.player.PlayerEngine
import io.suyori.android.player.PlayerSnapshot
import io.suyori.android.ui.components.FrostedIconButton
import io.suyori.android.ui.components.SuyoriFilterChip
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.suyoriRingFocus
import io.suyori.android.ui.theme.tabular
import kotlinx.coroutines.delay

enum class VideoAspectMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    ZOOM("Zoom"),
}

/** Right-docked translucent in-player sheet keeping video visible behind it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerSideSheet(
    kind: PlayerSheetKind,
    engine: PlayerEngine,
    snapshot: PlayerSnapshot,
    aspectMode: VideoAspectMode,
    autoNext: Boolean,
    autoSkipIntro: Boolean,
    autoSkipOutro: Boolean,
    showStats: Boolean = false,
    onAspectChange: (VideoAspectMode) -> Unit,
    onAutoNextChange: (Boolean) -> Unit,
    onAutoSkipIntroChange: (Boolean) -> Unit,
    onAutoSkipOutroChange: (Boolean) -> Unit,
    onOpenTogether: () -> Unit,
    onToggleStatsForNerds: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetTitle = when (kind) {
        PlayerSheetKind.AUDIO -> "Audio"
        PlayerSheetKind.SUBTITLES -> "Subtitles"
        PlayerSheetKind.CHAPTERS -> "Chapters"
        PlayerSheetKind.SETTINGS -> "Settings"
        PlayerSheetKind.TOGETHER -> "Watch Together"
        else -> ""
    }
    val initialFocus = remember { FocusRequester() }
    LaunchedEffect(kind) {
        delay(50)
        runCatching { initialFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SuyoriPalette.ModalBackdrop.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(340.dp)
                .fillMaxHeight()
                .background(SuyoriPalette.SurfaceFrosted)
                .border(1.dp, SuyoriPalette.BorderSubtle)
                .pointerInput(Unit) { detectTapGestures {} }
                .displayCutoutPadding()
                .navigationBarsPadding()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(sheetTitle, style = MaterialTheme.typography.titleMedium, color = SuyoriPalette.TextPrimary)
                FrostedIconButton(
                    icon = Icons.Outlined.Close,
                    contentDescription = "Close",
                    onClick = onDismiss,
                    modifier = Modifier.focusRequester(initialFocus),
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (kind) {
                    PlayerSheetKind.AUDIO -> snapshot.audioTracks.forEach { track ->
                        SheetOptionRow(
                            label = track.label,
                            selected = track.selected,
                            onClick = { engine.selectAudioTrack(track); onDismiss() },
                        )
                    }
                    PlayerSheetKind.SUBTITLES -> {
                        val anySelected = snapshot.captions.any { it.selected }
                        SheetOptionRow(
                            label = "Off",
                            selected = !anySelected,
                            onClick = { engine.selectCaption(null); onDismiss() },
                        )
                        snapshot.captions.forEach { track ->
                            SheetOptionRow(
                                label = track.label,
                                selected = track.selected,
                                onClick = { engine.selectCaption(track); onDismiss() },
                            )
                        }
                    }
                    PlayerSheetKind.CHAPTERS -> engine.resolved.chapters.forEach { ch ->
                        val active = snapshot.position >= ch.startSeconds &&
                            (ch.endSeconds <= 0.0 || snapshot.position < ch.endSeconds)
                        SheetOptionRow(
                            label = "${formatPlayerClock(ch.startSeconds)} · ${ch.title}",
                            selected = active,
                            onClick = { engine.seek(ch.startSeconds); onDismiss() },
                        )
                    }
                    PlayerSheetKind.SETTINGS -> PlayerSettingsSheetBody(
                        playbackSpeed = snapshot.playbackSpeed,
                        aspectMode = aspectMode,
                        autoNext = autoNext,
                        autoSkipIntro = autoSkipIntro,
                        autoSkipOutro = autoSkipOutro,
                        showStats = showStats,
                        roomParticipantCount = engine.together.room?.participantProfileIds?.size,
                        onSpeedChange = engine::setSpeed,
                        onAspectChange = onAspectChange,
                        onAutoNextChange = onAutoNextChange,
                        onAutoSkipIntroChange = onAutoSkipIntroChange,
                        onAutoSkipOutroChange = onAutoSkipOutroChange,
                        onOpenTogether = onOpenTogether,
                        onToggleStatsForNerds = { onToggleStatsForNerds(); onDismiss() },
                    )
                    PlayerSheetKind.TOGETHER -> RoomSheetContent(engine.together)
                    else -> {}
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayerSettingsSheetPanel(
    playbackSpeed: Float,
    aspectMode: VideoAspectMode,
    autoNext: Boolean,
    autoSkipIntro: Boolean,
    autoSkipOutro: Boolean,
    showStats: Boolean,
    roomParticipantCount: Int?,
    onSpeedChange: (Float) -> Unit,
    onAspectChange: (VideoAspectMode) -> Unit,
    onAutoNextChange: (Boolean) -> Unit,
    onAutoSkipIntroChange: (Boolean) -> Unit,
    onAutoSkipOutroChange: (Boolean) -> Unit,
    onOpenTogether: () -> Unit,
    onToggleStatsForNerds: () -> Unit,
    onDismiss: () -> Unit,
    autoSkipIntroFocus: FocusRequester? = null,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SuyoriPalette.ModalBackdrop.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } },
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(340.dp)
                .fillMaxHeight()
                .background(SuyoriPalette.SurfaceFrosted)
                .border(1.dp, SuyoriPalette.BorderSubtle)
                .pointerInput(Unit) { detectTapGestures {} }
                .displayCutoutPadding()
                .navigationBarsPadding()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Settings", style = MaterialTheme.typography.titleMedium, color = SuyoriPalette.TextPrimary)
                FrostedIconButton(icon = Icons.Outlined.Close, contentDescription = "Close", onClick = onDismiss)
            }
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PlayerSettingsSheetBody(
                    playbackSpeed = playbackSpeed,
                    aspectMode = aspectMode,
                    autoNext = autoNext,
                    autoSkipIntro = autoSkipIntro,
                    autoSkipOutro = autoSkipOutro,
                    showStats = showStats,
                    roomParticipantCount = roomParticipantCount,
                    onSpeedChange = onSpeedChange,
                    onAspectChange = onAspectChange,
                    onAutoNextChange = onAutoNextChange,
                    onAutoSkipIntroChange = onAutoSkipIntroChange,
                    onAutoSkipOutroChange = onAutoSkipOutroChange,
                    onOpenTogether = onOpenTogether,
                    onToggleStatsForNerds = onToggleStatsForNerds,
                    autoSkipIntroFocus = autoSkipIntroFocus,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerSettingsSheetBody(
    playbackSpeed: Float,
    aspectMode: VideoAspectMode,
    autoNext: Boolean,
    autoSkipIntro: Boolean,
    autoSkipOutro: Boolean,
    showStats: Boolean,
    roomParticipantCount: Int?,
    onSpeedChange: (Float) -> Unit,
    onAspectChange: (VideoAspectMode) -> Unit,
    onAutoNextChange: (Boolean) -> Unit,
    onAutoSkipIntroChange: (Boolean) -> Unit,
    onAutoSkipOutroChange: (Boolean) -> Unit,
    onOpenTogether: () -> Unit,
    onToggleStatsForNerds: () -> Unit,
    autoSkipIntroFocus: FocusRequester? = null,
) {
    Text("Speed", style = MaterialTheme.typography.labelMedium, color = SuyoriPalette.TextSecondary)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
            SuyoriFilterChip(
                label = "${speed}x",
                selected = kotlin.math.abs(playbackSpeed - speed) < 0.05f,
                accentActive = true,
                onClick = { onSpeedChange(speed) },
            )
        }
    }

    Spacer(Modifier.height(4.dp))
    Text("Aspect Ratio", style = MaterialTheme.typography.labelMedium, color = SuyoriPalette.TextSecondary)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        VideoAspectMode.entries.forEach { mode ->
            SuyoriFilterChip(
                label = mode.label,
                selected = aspectMode == mode,
                accentActive = true,
                onClick = { onAspectChange(mode) },
            )
        }
    }

    Spacer(Modifier.height(4.dp))
    SheetToggleRow("Auto next", autoNext, onAutoNextChange)
    SheetToggleRow("Auto-skip intro", autoSkipIntro, onAutoSkipIntroChange, focusRequester = autoSkipIntroFocus)
    SheetToggleRow("Auto-skip outro", autoSkipOutro, onAutoSkipOutroChange)

    HorizontalDivider(color = SuyoriPalette.BorderSubtle)
    SheetOptionRow(
        label = if (roomParticipantCount == null) "Watch Together" else "Room · $roomParticipantCount",
        selected = false,
        leadingIcon = Icons.Outlined.Groups,
        onClick = onOpenTogether,
    )
    HorizontalDivider(color = SuyoriPalette.BorderSubtle)
    SheetOptionRow(
        label = "Stats for Nerds",
        selected = showStats,
        leadingIcon = Icons.Outlined.Info,
        onClick = onToggleStatsForNerds,
    )
}

@Composable
private fun SheetToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    focusRequester: FocusRequester? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .suyoriRingFocus(shape = RoundedCornerShape(SuyoriRadii.Md), scaleOnFocus = 1.01f)
            .clip(RoundedCornerShape(SuyoriRadii.Md))
            .background(if (checked) SuyoriPalette.AccentMuted else SuyoriPalette.SurfaceOverlay)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (checked) SuyoriPalette.AccentHover else SuyoriPalette.TextPrimary,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = SuyoriPalette.PrimaryFg,
                checkedTrackColor = SuyoriPalette.Accent,
            ),
        )
    }
}

@Composable
private fun SheetOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .suyoriRingFocus(shape = RoundedCornerShape(SuyoriRadii.Md), scaleOnFocus = 1.01f)
            .clip(RoundedCornerShape(SuyoriRadii.Md))
            .background(if (selected) SuyoriPalette.AccentMuted else SuyoriPalette.SurfaceOverlay)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, tint = SuyoriPalette.TextSecondary, modifier = Modifier.size(18.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.tabular(),
            color = if (selected) SuyoriPalette.AccentHover else SuyoriPalette.TextPrimary,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(Icons.Outlined.Check, contentDescription = "Selected", tint = SuyoriPalette.Accent, modifier = Modifier.size(18.dp))
        }
    }
}
