package io.suyori.android.ui.streams

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.components.SemanticBadge
import io.suyori.android.ui.theme.SuyoriBadges
import io.suyori.android.ui.theme.SuyoriMonoTextStyle
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.suyoriFocusable
import io.suyori.android.ui.theme.tabular
import io.suyori.core.AvailabilityState
import io.suyori.core.CacheProgress
import io.suyori.core.DolbyVisionProfile
import io.suyori.core.HdrProfile
import io.suyori.core.RankedStreamOption

/**
 * High-density 4-line Stream Option row using outlined vector icons (zero raw emoji)
 * with unmistakable 2dp `#F4F4F6` TV focus border and guarded Cache & Play state.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StreamOptionRow(
    option: RankedStreamOption,
    isActive: Boolean,
    acquiringProgress: CacheProgress?,
    onSelect: () -> Unit,
    onCancelAcquire: (() -> Unit)?,
    focusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val requiresCache = option.availability == AvailabilityState.AVAILABILITY_STATE_UNCACHED_DOWNLOAD_REQUIRED
    val rowBg = when {
        focused -> SuyoriPalette.SurfaceInteractive
        isActive -> SuyoriPalette.AccentMuted
        else -> SuyoriPalette.SurfaceOverlay
    }
    val rowBorder = when {
        isActive -> SuyoriPalette.Accent.copy(alpha = 0.5f)
        else -> SuyoriPalette.BorderSubtle
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .suyoriFocusable(
                shape = RoundedCornerShape(SuyoriRadii.Lg),
                scaleOnFocus = 1.01f,
                onFocused = { focused = it },
            )
            .clip(RoundedCornerShape(SuyoriRadii.Lg))
            .background(rowBg)
            .border(1.dp, rowBorder, RoundedCornerShape(SuyoriRadii.Lg))
            .clickable(enabled = acquiringProgress == null, onClick = onSelect)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (focused) SuyoriPalette.PrimaryBg else SuyoriPalette.SecondaryBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (requiresCache) Icons.Outlined.CloudDownload else Icons.Rounded.PlayArrow,
                contentDescription = if (requiresCache) "Cache and play" else "Play version",
                tint = if (focused) SuyoriPalette.PrimaryFg else SuyoriPalette.TextPrimary,
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            // Line 1: Resolution + Cached + Group + Revision
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val res = option.height?.takeIf { it > 0 }?.let { "${it}p" }
                if (res != null) {
                    val is4k = (option.height ?: 0) >= 2160
                    SemanticBadge(
                        text = res,
                        style = if (is4k) SuyoriBadges.Resolution4k else SuyoriBadges.Resolution1080p,
                    )
                }
                if (option.availability == AvailabilityState.AVAILABILITY_STATE_INSTANT_CACHED) {
                    SemanticBadge(text = "Cached", style = SuyoriBadges.Cached, icon = Icons.Outlined.Bolt)
                } else if (requiresCache && option.acquisitionAllowed) {
                    SemanticBadge(text = "Cache & Play", style = SuyoriBadges.Filler, icon = Icons.Outlined.CloudDownload)
                }
                option.releaseGroup?.takeIf { it.isNotBlank() }?.let {
                    SemanticBadge(text = it, style = SuyoriBadges.Neutral)
                }
                option.revisionTag?.takeIf { it.isNotBlank() }?.let {
                    SemanticBadge(text = it.uppercase(), style = SuyoriBadges.Neutral)
                }
            }

            // Line 2: Technical specs & semantic badges
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                option.sourceTier?.takeIf { it.isNotBlank() }?.let { tier ->
                    val style = if (tier.equals("remux", true)) SuyoriBadges.Remux else SuyoriBadges.Neutral
                    SemanticBadge(text = tier.uppercase(), style = style)
                }
                if (option.hdrProfile == HdrProfile.HDR_PROFILE_DOLBY_VISION) {
                    val label = if (option.dolbyVisionProfile == DolbyVisionProfile.DOLBY_VISION_PROFILE_DV_HDR10) "DV P8" else "DV"
                    SemanticBadge(text = label, style = SuyoriBadges.DolbyVision)
                } else if (option.hdrProfile in setOf(HdrProfile.HDR_PROFILE_HDR10, HdrProfile.HDR_PROFILE_HDR10_PLUS, HdrProfile.HDR_PROFILE_HLG)) {
                    val label = if (option.hdrProfile == HdrProfile.HDR_PROFILE_HDR10_PLUS) "HDR10+" else "HDR10"
                    SemanticBadge(text = label, style = SuyoriBadges.Hdr)
                }
                if (option.badges.any { it.equals("ASS", true) || it.equals("SSA", true) }) {
                    SemanticBadge(text = "ASS", style = SuyoriBadges.Ass)
                }
                if (option.dualAudio == true || option.audioLanguages.size >= 2) {
                    SemanticBadge(text = "Dual Audio", style = SuyoriBadges.DualAudio)
                }

                val codecSummary = buildList {
                    option.videoCodec?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
                    option.bitDepth?.takeIf { it >= 10 }?.let { add("${it}-bit") }
                    val audioPart = listOfNotNull(
                        option.audioCodec?.takeIf { it.isNotBlank() }?.uppercase(),
                        StreamFilterLogic.formatChannels(option.audioChannels),
                    ).joinToString(" ")
                    if (audioPart.isNotBlank()) add(audioPart)
                    if (option.audioLanguages.isNotEmpty()) {
                        add(option.audioLanguages.take(3).joinToString("/") { it.uppercase() })
                    }
                }.joinToString(" · ")
                if (codecSummary.isNotBlank()) {
                    Text(
                        text = codecSummary,
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = SuyoriPalette.TextSecondary,
                    )
                }
            }

            // Line 3: Size & bitrate (tabular)
            val metricsLine = buildList {
                val perEp = option.perEpisodeSizeBytes?.takeIf { it > 0L }
                if (perEp != null) {
                    add("${StreamFilterLogic.formatSize(perEp)}/ep")
                } else if (option.sizeBytes > 0L) {
                    add(StreamFilterLogic.formatSize(option.sizeBytes))
                }
                val bitrate = StreamFilterLogic.formatBitrate(option.bitrateKbps)
                if (bitrate.isNotBlank()) add(bitrate)
                if (option.isSeasonPack == true) add("Season Pack")
            }.joinToString(" · ")
            if (metricsLine.isNotBlank()) {
                Text(
                    text = metricsLine,
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = SuyoriPalette.TextPrimary,
                )
            }

            // Line 4: Subordinate raw release filename (monospace permitted here)
            Text(
                text = option.releaseTitle,
                style = SuyoriMonoTextStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            // Guarded Cache & Play progress inline state
            if (acquiringProgress != null) {
                Spacer(Modifier.height(4.dp))
                val pct = acquiringProgress.progressPercent
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = pct?.let { "Preparing stream… $it%" } ?: "Preparing stream…",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = SuyoriPalette.AccentHover,
                        )
                        LinearProgressIndicator(
                            progress = { ((pct ?: 0) / 100f).coerceIn(0f, 1f) },
                            color = SuyoriPalette.Accent,
                            trackColor = SuyoriPalette.ProgressTrack,
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                        )
                    }
                    if (onCancelAcquire != null) {
                        TextButton(onClick = onCancelAcquire) {
                            Text("Cancel", color = SuyoriPalette.TextSecondary)
                        }
                    }
                }
            }
        }
    }
}
