package io.suyori.android.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.suyori.android.player.PlayerEngine
import io.suyori.android.player.PlayerSnapshot
import io.suyori.android.ui.components.FrostedIconButton
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriMonoTextStyle
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.core.FallbackTrace

/**
 * Secondary diagnostics overlay ("Stats for Nerds").
 * Strictly hidden until explicitly opened from the Player Settings gear menu.
 */
@Composable
fun StatsForNerdsOverlay(
    engine: PlayerEngine,
    snapshot: PlayerSnapshot,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val trace = engine.resolved.trace
    val stream = engine.resolved.primaryStream
    val rawMode = trace?.selectedMode?.takeIf { it.name != "DELIVERY_MODE_UNSPECIFIED" }?.name
        ?: stream?.deliveryMode?.takeIf { it.name != "DELIVERY_MODE_UNSPECIFIED" }?.name
    val deliveryLabel = rawMode
        ?.removePrefix("DELIVERY_MODE_")
        ?.lowercase()
        ?.replace('_', ' ')
        ?.replaceFirstChar { it.uppercase() }
        ?: "Unknown"

    StatsForNerdsContent(
        deliveryLabel = deliveryLabel,
        videoFormatLabel = snapshot.videoFormatLabel,
        audioFormatLabel = snapshot.audioFormatLabel,
        sessionId = stream?.sessionId,
        trace = trace,
        onClose = onClose,
        modifier = modifier,
    )
}

@Composable
internal fun StatsForNerdsContent(
    deliveryLabel: String,
    videoFormatLabel: String,
    audioFormatLabel: String,
    sessionId: String?,
    trace: FallbackTrace?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val formFactor = LocalSuyoriFormFactor.current
    val isTv = formFactor.isTv
    val cardWidth = if (isTv) 320.dp else 272.dp
    val maxCardHeight = if (isTv) 420.dp else 226.dp
    val bottomClearance = if (isTv) 156.dp else 104.dp
    val rowSpacing = if (isTv) 8.dp else 4.dp
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .displayCutoutPadding()
            .navigationBarsPadding()
            .padding(bottom = bottomClearance)
            .width(cardWidth)
            .heightIn(max = maxCardHeight)
            .clip(RoundedCornerShape(SuyoriRadii.Lg))
            .background(SuyoriPalette.StatsOverlayBg)
            .border(1.dp, SuyoriPalette.BorderDefault, RoundedCornerShape(SuyoriRadii.Lg))
            .pointerInput(Unit) { detectTapGestures {} }
            .padding(horizontal = if (isTv) 14.dp else 12.dp, vertical = if (isTv) 14.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (isTv) 8.dp else 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Stats for Nerds", style = MaterialTheme.typography.titleSmall, color = SuyoriPalette.TextPrimary)
            if (isTv) {
                FrostedIconButton(icon = Icons.Outlined.Close, contentDescription = "Close stats", onClick = onClose)
            } else {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(SuyoriPalette.SurfaceFrosted)
                        .border(1.dp, SuyoriPalette.BorderSubtle, CircleShape)
                        .semantics { role = Role.Button }
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close stats",
                        tint = SuyoriPalette.TextPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(bottom = if (scrollState.canScrollForward) 16.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(rowSpacing),
            ) {
                TelemetryRow("Delivery", deliveryLabel)
                if (videoFormatLabel.isNotBlank()) TelemetryRow("Video", videoFormatLabel)
                if (audioFormatLabel.isNotBlank()) TelemetryRow("Audio", audioFormatLabel)
                TelemetryRow("Player", "Media3 ExoPlayer")
                sessionId?.takeIf { it.isNotBlank() }?.let { id ->
                    val short = if (id.length > 8) "…${id.takeLast(6)}" else id
                    TelemetryRow("Session", short)
                }
                trace?.selectedSourcePluginId?.takeIf { it.isNotBlank() }?.let { TelemetryRow("Source", it) }
                trace?.transformWorkerPluginId?.takeIf { it.isNotBlank() }?.let { TelemetryRow("Worker", it) }

                if (trace != null && trace.decisions.isNotEmpty()) {
                    HorizontalDivider(color = SuyoriPalette.BorderSubtle)
                    Text("Trace", style = MaterialTheme.typography.labelSmall, color = SuyoriPalette.TextSecondary)
                    trace.decisions.forEach { d ->
                        Text(
                            text = "${d.step} · ${d.outcome}${d.reason.takeIf { it.isNotBlank() }?.let { " — $it" }.orEmpty()}",
                            style = SuyoriMonoTextStyle,
                            color = SuyoriPalette.TextSecondary,
                        )
                    }
                }
            }

            if (scrollState.canScrollForward) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(22.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(SuyoriPalette.Transparent, SuyoriPalette.StatsOverlayBg),
                            ),
                        ),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = SuyoriPalette.TextSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = SuyoriPalette.TextTertiary)
        Text(
            text = value,
            style = SuyoriMonoTextStyle,
            color = SuyoriPalette.TextPrimary,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}
