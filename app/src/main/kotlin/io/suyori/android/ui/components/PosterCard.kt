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
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.suyoriFocusable
import io.suyori.android.ui.theme.tabular
import io.suyori.android.ui.theme.watchStatusColor
import io.suyori.core.CanonicalMedia
import io.suyori.core.MediaDomain
import io.suyori.core.WatchStatus

/**
 * Canonical borderless 2:3 poster card.
 * Surface contract: clicking or pressing OK ALWAYS opens Title Details — never auto-plays.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterCard(
    media: CanonicalMedia,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = null,
    onLongClick: (() -> Unit)? = null,
    showProgressBar: Boolean = false,
    showScoreBadge: Boolean = false,
) {
    val domain = media.ref?.domain ?: media.metadata?.domain ?: MediaDomain.MEDIA_DOMAIN_UNSPECIFIED
    val entry = media.profileEntry
    val status = entry?.status?.takeIf { it != WatchStatus.WATCH_STATUS_UNSPECIFIED }
    val totalEpisodes = media.metadata?.totalEpisodes
    val progress = entry?.progressCount ?: 0
    val progressFraction = if (totalEpisodes != null && totalEpisodes > 0 && progress > 0) {
        (progress.toFloat() / totalEpisodes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val sizedModifier = if (width != null) modifier.width(width) else modifier.fillMaxWidth()

    Column(
        modifier = sizedModifier
            .suyoriFocusable(shape = RoundedCornerShape(SuyoriRadii.Md))
            .clip(RoundedCornerShape(SuyoriRadii.Md))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            PosterArtwork(
                url = media.posterUrl(),
                title = media.primaryTitle(),
                domain = domain,
                modifier = Modifier.fillMaxWidth(),
            )
            if (showScoreBadge) {
                val score = entry?.scoreNormalized?.takeIf { it > 0 }
                    ?: media.metadata?.communityScore?.takeIf { it > 0f }?.let {
                        if (it <= 10f) (it * 10f).toInt() else it.toInt()
                    }
                if (score != null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(SuyoriRadii.Xs))
                            .background(SuyoriPalette.SurfaceFrosted)
                            .border(1.dp, SuyoriPalette.BorderSubtle, RoundedCornerShape(SuyoriRadii.Xs))
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Star,
                            contentDescription = null,
                            tint = SuyoriPalette.StatusPaused,
                            modifier = Modifier.size(11.dp),
                        )
                        Text(
                            text = score.toString(),
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = SuyoriPalette.TextPrimary,
                        )
                    }
                }
            }
            if (showProgressBar && progressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(SuyoriPalette.ProgressTrack),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction)
                            .height(3.dp)
                            .background(SuyoriPalette.CardProgressFill),
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        Text(
            text = media.primaryTitle(),
            style = MaterialTheme.typography.titleSmall,
            color = SuyoriPalette.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(2.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (status != null) {
                if (status == WatchStatus.WATCH_STATUS_REWATCHING) {
                    Icon(
                        imageVector = Icons.Outlined.Repeat,
                        contentDescription = status.displayLabel,
                        tint = watchStatusColor(status),
                        modifier = Modifier.size(12.dp),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(watchStatusColor(status)),
                    )
                }
            }
            val caption = buildPosterCaption(media, showProgressBar)
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = SuyoriPalette.TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun buildPosterCaption(media: CanonicalMedia, preferProgress: Boolean): String {
    val entry = media.profileEntry
    val total = media.metadata?.totalEpisodes
    if (preferProgress && entry != null && (entry.progressCount > 0 || total != null)) {
        return if (total != null && total > 0) "${entry.progressCount} / $total" else "Ep ${entry.progressCount}"
    }
    val year = media.metadata?.releaseYear?.toString()
    val kind = when (media.ref?.domain ?: media.metadata?.domain) {
        MediaDomain.MEDIA_DOMAIN_ANIME -> when (media.metadata?.animeFormat) {
            io.suyori.core.AnimeFormat.ANIME_FORMAT_MOVIE -> "Movie"
            io.suyori.core.AnimeFormat.ANIME_FORMAT_OVA -> "OVA"
            io.suyori.core.AnimeFormat.ANIME_FORMAT_ONA -> "ONA"
            io.suyori.core.AnimeFormat.ANIME_FORMAT_SPECIAL -> "Special"
            else -> "Anime"
        }
        MediaDomain.MEDIA_DOMAIN_SHOW -> "Show"
        MediaDomain.MEDIA_DOMAIN_MOVIE -> "Movie"
        else -> null
    }
    return listOfNotNull(year, kind).joinToString(" · ").ifBlank {
        entry?.status?.takeIf { it != WatchStatus.WATCH_STATUS_UNSPECIFIED }?.displayLabel ?: "Title"
    }
}
