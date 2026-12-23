package io.suyori.android.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.theme.SuyoriBadges
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriSpacing
import io.suyori.android.ui.theme.suyoriFocusable
import io.suyori.android.ui.theme.suyoriRingFocus
import io.suyori.android.ui.theme.tabular
import io.suyori.core.EpisodeMetadata
import io.suyori.core.MediaDomain
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val episodeDateFormatter = DateTimeFormatter.ofPattern("d MMM yyyy")

/**
 * Canonical 16:9 episode card with watched dimming, filler/recap tags,
 * next-unwatched emphasis, and mode-aware overflow menu (`Choose version` shown only in AUTO_PLAY).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EpisodeCard(
    episode: EpisodeMetadata,
    domain: MediaDomain,
    fallbackBackdropUrl: String?,
    watched: Boolean,
    isNextUnwatched: Boolean,
    onPlay: () -> Unit,
    onOpenVersions: () -> Unit,
    onToggleWatched: () -> Unit,
    modifier: Modifier = Modifier,
    compactHorizontal: Boolean = false,
    alwaysChooseStream: Boolean = false,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val ref = episode.episodeRef
    val epNumber = ref?.episodeNumber ?: 0
    val epTitle = episode.primaryTitle()?.let { "Ep $epNumber · $it" } ?: "Episode $epNumber"
    val runtimeMin = episode.runtimeSeconds?.takeIf { it > 0 }?.div(60)
    val airDateLabel = episode.airedAt?.let { raw ->
        runCatching {
            Instant.parse(raw).atZone(ZoneId.systemDefault()).format(episodeDateFormatter)
        }.getOrNull()
    }
    val metaLine = listOfNotNull(
        airDateLabel,
        runtimeMin?.let { "${it}m" },
    ).joinToString(" · ")
    val containerBg = if (isNextUnwatched) SuyoriPalette.SurfaceInteractive else SuyoriPalette.SurfaceElevated
    val borderColor = if (isNextUnwatched) SuyoriPalette.BorderStrong else SuyoriPalette.BorderSubtle

    Row(
        modifier = modifier
            .fillMaxWidth()
            .suyoriFocusable(shape = RoundedCornerShape(SuyoriRadii.Lg), scaleOnFocus = 1.015f)
            .clip(RoundedCornerShape(SuyoriRadii.Lg))
            .background(containerBg)
            .border(1.dp, borderColor, RoundedCornerShape(SuyoriRadii.Lg))
            .combinedClickable(onClick = onPlay, onLongClick = onToggleWatched)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.width(if (compactHorizontal) 128.dp else 156.dp),
        ) {
            StillArtwork(
                url = episode.resolvedStillUrl() ?: fallbackBackdropUrl,
                contentDescription = epTitle,
                domain = domain,
                alpha = if (watched) 0.56f else 1f,
                modifier = Modifier.fillMaxWidth(),
            )
            if (runtimeMin != null) {
                Text(
                    text = "${runtimeMin}m",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = SuyoriPalette.TextPrimary,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(SuyoriRadii.Xs))
                        .background(SuyoriPalette.SurfaceFrosted)
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
            if (watched) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(SuyoriPalette.StatusWatching),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = "Watched",
                        tint = SuyoriPalette.TextInverse,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
            if (isNextUnwatched && !watched) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp),
                ) {
                    SemanticBadge(text = "Up next", style = SuyoriBadges.DualAudio)
                }
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = epTitle,
                    style = MaterialTheme.typography.titleSmall.tabular(),
                    color = if (watched) SuyoriPalette.TextSecondary else SuyoriPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (episode.isFiller == true) {
                    SemanticBadge(text = "Filler", style = SuyoriBadges.Filler)
                } else if (episode.isRecap == true) {
                    SemanticBadge(text = "Recap", style = SuyoriBadges.Filler)
                }
            }
            if (metaLine.isNotBlank()) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = SuyoriPalette.TextTertiary,
                    maxLines = 1,
                )
            }
            episode.primarySynopsis()?.let { synopsis ->
                Text(
                    text = synopsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = SuyoriPalette.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Box {
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier
                    .size(SuyoriSpacing.MinTouchTarget)
                    .suyoriRingFocus(shape = CircleShape),
            ) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = "Episode options",
                    tint = SuyoriPalette.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = SuyoriPalette.SurfaceOverlay,
            ) {
                if (!alwaysChooseStream) {
                    DropdownMenuItem(
                        text = { Text("Choose version", color = SuyoriPalette.TextPrimary) },
                        leadingIcon = {
                            Icon(Icons.Outlined.Layers, contentDescription = null, tint = SuyoriPalette.TextSecondary)
                        },
                        onClick = {
                            menuOpen = false
                            onOpenVersions()
                        },
                    )
                }
                DropdownMenuItem(
                    text = {
                        Text(
                            text = if (watched) "Mark unwatched" else "Mark watched",
                            color = SuyoriPalette.TextPrimary,
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Outlined.Check, contentDescription = null, tint = SuyoriPalette.TextSecondary)
                    },
                    onClick = {
                        menuOpen = false
                        onToggleWatched()
                    },
                )
            }
        }
    }
}
