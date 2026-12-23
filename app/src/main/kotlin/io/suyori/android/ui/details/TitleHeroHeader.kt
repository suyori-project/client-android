package io.suyori.android.ui.details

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.components.PosterArtwork
import io.suyori.android.ui.components.PrimaryActionPill
import io.suyori.android.ui.components.SemanticBadge
import io.suyori.android.ui.components.SplitPrimaryPlayPill
import io.suyori.android.ui.components.SuyoriArtwork
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriBadges
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriScrims
import io.suyori.android.ui.theme.suyoriRingFocus
import io.suyori.android.ui.theme.tabular
import io.suyori.android.ui.theme.watchStatusColor
import io.suyori.core.CanonicalMedia
import io.suyori.core.MediaDomain
import io.suyori.core.ReleaseStatus
import io.suyori.core.WatchStatus

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TitleHeroHeader(
    media: CanonicalMedia,
    domain: MediaDomain,
    primaryLabel: String,
    expandSynopsis: Boolean,
    onToggleSynopsis: () -> Unit,
    onPrimaryClick: () -> Unit,
    onOpenVersions: () -> Unit,
    onEditLibrary: () -> Unit,
    primaryFocusRequester: FocusRequester?,
    alwaysChooseStream: Boolean = false,
) {
    val formFactor = LocalSuyoriFormFactor.current
    val backdropHeight = if (formFactor.isCompactPhone) 320.dp else 440.dp
    val horizontalPad = if (formFactor.isTv) 32.dp else 20.dp
    val entry = media.profileEntry
    val status = entry?.status?.takeIf { it != WatchStatus.WATCH_STATUS_UNSPECIFIED }

    Box(modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth().height(backdropHeight)) {
            SuyoriArtwork(
                url = media.backdropUrl() ?: media.posterUrl(),
                contentDescription = media.primaryTitle(),
                domain = domain,
                shape = RoundedCornerShape(SuyoriRadii.None),
                contentScale = ContentScale.Crop,
                iconSize = 48.dp,
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(SuyoriScrims.HeroBottom))
            if (!formFactor.isCompactPhone) {
                Box(Modifier.fillMaxSize().background(SuyoriScrims.HeroLeft))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (formFactor.isCompactPhone) 180.dp else 110.dp)
                .padding(horizontal = horizontalPad),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                if (!formFactor.isCompactPhone) {
                    PosterArtwork(
                        url = media.posterUrl(),
                        title = media.primaryTitle(),
                        domain = domain,
                        modifier = Modifier.width(if (formFactor.isTv) 200.dp else 160.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f).widthIn(max = 760.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = media.primaryTitle(),
                        style = if (formFactor.isCompactPhone) {
                            MaterialTheme.typography.headlineSmall
                        } else {
                            MaterialTheme.typography.displayLarge
                        },
                        color = SuyoriPalette.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    media.secondaryTitle()?.let { alt ->
                        Text(
                            text = alt,
                            style = MaterialTheme.typography.bodySmall,
                            color = SuyoriPalette.TextTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    val metaParts = buildList {
                        media.metadata?.releaseYear?.let { add(it.toString()) }
                        media.metadata?.totalEpisodes?.takeIf { it > 0 }?.let { add("$it Episodes") }
                        when (media.metadata?.releaseStatus) {
                            ReleaseStatus.RELEASE_STATUS_RELEASING -> add("Airing")
                            ReleaseStatus.RELEASE_STATUS_FINISHED -> add("Finished")
                            ReleaseStatus.RELEASE_STATUS_HIATUS -> add("Hiatus")
                            else -> {}
                        }
                        media.metadata?.communityScore?.takeIf { it > 0f }?.let { raw ->
                            val pct = if (raw <= 10f) (raw * 10).toInt() else raw.toInt()
                            add("$pct%")
                        }
                    }
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = SuyoriPalette.TextSecondary,
                        )
                    }

                    media.metadata?.genres?.take(4)?.takeIf { it.isNotEmpty() }?.let { genres ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            genres.forEach { SemanticBadge(text = it, style = SuyoriBadges.Neutral) }
                        }
                    }

                    media.primarySynopsis()?.let { synopsis ->
                        Text(
                            text = synopsis,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SuyoriPalette.TextSecondary,
                            maxLines = if (expandSynopsis) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable { onToggleSynopsis() },
                        )
                    }

                    Spacer(Modifier.height(4.dp))

                    val scoreVal = entry?.scoreNormalized?.takeIf { it > 0 }
                    val statusLabel = buildString {
                        append(status?.displayLabel ?: "Add to library")
                        if (entry != null && entry.progressCount > 0) {
                            append(" · ${entry.progressCount}")
                            media.metadata?.totalEpisodes?.takeIf { it > 0 }?.let { append("/$it") }
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (alwaysChooseStream) {
                            PrimaryActionPill(
                                label = primaryLabel,
                                icon = Icons.Rounded.PlayArrow,
                                onClick = onOpenVersions,
                                modifier = if (primaryFocusRequester != null) {
                                    Modifier.focusRequester(primaryFocusRequester)
                                } else {
                                    Modifier
                                },
                            )
                        } else {
                            SplitPrimaryPlayPill(
                                label = primaryLabel,
                                icon = Icons.Rounded.PlayArrow,
                                onPlayClick = onPrimaryClick,
                                onVersionsClick = onOpenVersions,
                                modifier = if (primaryFocusRequester != null) {
                                    Modifier.focusRequester(primaryFocusRequester)
                                } else {
                                    Modifier
                                },
                            )
                        }
                        Row(
                            modifier = Modifier
                                .height(44.dp)
                                .suyoriRingFocus(shape = RoundedCornerShape(SuyoriRadii.Full))
                                .clip(RoundedCornerShape(SuyoriRadii.Full))
                                .background(SuyoriPalette.SecondaryBg)
                                .border(1.dp, SuyoriPalette.BorderSubtle, RoundedCornerShape(SuyoriRadii.Full))
                                .clickable(onClick = onEditLibrary)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (status != null) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(watchStatusColor(status)),
                                )
                            } else {
                                Icon(
                                    Icons.Outlined.Edit,
                                    contentDescription = null,
                                    tint = SuyoriPalette.TextSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelLarge.tabular(),
                                color = SuyoriPalette.TextPrimary,
                                maxLines = 1,
                            )
                            if (scoreVal != null) {
                                Text(
                                    text = "·",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = SuyoriPalette.TextTertiary,
                                )
                                Icon(
                                    imageVector = Icons.Outlined.Star,
                                    contentDescription = null,
                                    tint = SuyoriPalette.StatusPaused,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = scoreVal.toString(),
                                    style = MaterialTheme.typography.labelLarge.tabular(),
                                    color = SuyoriPalette.TextPrimary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
