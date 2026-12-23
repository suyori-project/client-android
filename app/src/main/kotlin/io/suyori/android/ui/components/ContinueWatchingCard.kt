package io.suyori.android.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriScrims
import io.suyori.android.ui.theme.suyoriFocusable
import io.suyori.android.ui.theme.tabular
import io.suyori.core.CanonicalMedia
import io.suyori.core.MediaDomain

/**
 * Canonical 16:9 Continue Watching card with bottom progress bar, tabular remaining count,
 * and explicit play affordance. Long-press opens Title Details.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ContinueWatchingCard(
    media: CanonicalMedia,
    onResume: () -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 248.dp,
) {
    val domain = media.ref?.domain ?: media.metadata?.domain ?: MediaDomain.MEDIA_DOMAIN_UNSPECIFIED
    val entry = media.profileEntry
    val watched = entry?.progressCount ?: 0
    val total = media.metadata?.totalEpisodes
    val nextEpisode = watched + 1
    val isMovie = domain == MediaDomain.MEDIA_DOMAIN_MOVIE
    val fraction = if (total != null && total > 0 && watched > 0) {
        (watched.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val remainingLabel = when {
        isMovie -> media.metadata?.runtimeSeconds?.takeIf { it > 0 }?.let { "${it / 60}m" }
        total != null && total > watched -> {
            val left = total - watched
            "$left ${if (left == 1) "ep" else "eps"} left"
        }
        media.metadata?.runtimeSeconds?.takeIf { it > 0 } != null ->
            "${media.metadata!!.runtimeSeconds!! / 60}m"
        else -> null
    }
    var focused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .width(width)
            .suyoriFocusable(
                shape = RoundedCornerShape(SuyoriRadii.Md),
                onFocused = { focused = it },
            )
            .clip(RoundedCornerShape(SuyoriRadii.Md))
            .combinedClickable(
                onClick = onResume,
                onLongClick = onOpenDetails,
            ),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            StillArtwork(
                url = media.backdropUrl() ?: media.posterUrl(),
                contentDescription = media.primaryTitle(),
                domain = domain,
                modifier = Modifier.fillMaxWidth(),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(SuyoriRadii.Md))
                    .background(SuyoriScrims.CardBottom),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (focused) SuyoriPalette.PrimaryBg else SuyoriPalette.SurfaceFrosted,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Resume",
                    tint = if (focused) SuyoriPalette.PrimaryFg else SuyoriPalette.TextPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(SuyoriPalette.ProgressTrack),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(3.dp)
                            .background(SuyoriPalette.CardProgressFill),
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = media.primaryTitle(),
                style = MaterialTheme.typography.titleSmall,
                color = SuyoriPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (remainingLabel != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = remainingLabel,
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = SuyoriPalette.TextTertiary,
                )
            }
        }

        val epSubtitle = if (domain == MediaDomain.MEDIA_DOMAIN_MOVIE) {
            "Resume movie"
        } else {
            val capped = if (total != null && total > 0) nextEpisode.coerceAtMost(total) else nextEpisode
            "Episode $capped"
        }
        Text(
            text = epSubtitle,
            style = MaterialTheme.typography.bodySmall.tabular(),
            color = SuyoriPalette.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
