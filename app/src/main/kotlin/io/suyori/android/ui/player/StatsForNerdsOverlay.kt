package io.suyori.android.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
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
    val cardWidth = if (formFactor.isTv) 320.dp else 272.dp
    val maxCardHeight = if (formFactor.isTv) 420.dp else 220.dp
    val bottomClearance = if (formFactor.isTv) 156.dp else 132.dp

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
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Stats for Nerds", style = MaterialTheme.typography.titleSmall, color = SuyoriPalette.TextPrimary)
            FrostedIconButton(icon = Icons.Outlined.Close, contentDescription = "Close stats", onClick = onClose)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
