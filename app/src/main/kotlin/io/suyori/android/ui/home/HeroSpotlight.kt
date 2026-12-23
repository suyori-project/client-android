package io.suyori.android.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.PlayArrow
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
import io.suyori.android.ui.components.FrostedIconButton
import io.suyori.android.ui.components.PrimaryActionPill
import io.suyori.android.ui.components.SecondaryActionPill
import io.suyori.android.ui.components.SplitPrimaryPlayPill
import io.suyori.android.ui.components.SuyoriArtwork
import io.suyori.android.ui.components.isReduceMotionEnabled
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriMotion
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriScrims
import io.suyori.android.ui.theme.SuyoriSpacing
import io.suyori.android.ui.theme.suyoriRingFocus
import io.suyori.android.ui.theme.tabular
import io.suyori.core.AnimeFormat
import io.suyori.core.CanonicalMedia
import io.suyori.core.MediaDomain
import io.suyori.core.ReleaseStatus

/**
 * Full-bleed atmospheric Hero Spotlight dissolving into `#09090B` via multi-stop scrims.
 * One dominant white Play/Resume pill plus secondary Details action and subtle pager dots.
 */
@Composable
fun HeroSpotlight(
    items: List<CanonicalMedia>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    onPlay: (CanonicalMedia) -> Unit,
    onOpenDetails: (CanonicalMedia) -> Unit,
    primaryFocusRequester: FocusRequester? = null,
    alwaysChooseStream: Boolean = false,
    onOpenVersions: ((CanonicalMedia) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val formFactor = LocalSuyoriFormFactor.current
    val reduceMotion = isReduceMotionEnabled()
    val media = items.getOrNull(selectedIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))) ?: return
    val domain = media.ref?.domain ?: media.metadata?.domain ?: MediaDomain.MEDIA_DOMAIN_UNSPECIFIED
    val heroHeight = when {
        formFactor.isTv -> 380.dp
        formFactor.isCompactPhone -> 360.dp
        else -> 380.dp
    }
    val progress = media.profileEntry?.progressCount ?: 0
    val ctaLabel = when {
        domain == MediaDomain.MEDIA_DOMAIN_MOVIE && progress > 0 -> "Resume"
        domain == MediaDomain.MEDIA_DOMAIN_MOVIE -> "Play"
        progress > 0 -> "Resume Ep ${progress + 1}"
        else -> "Play"
    }
    val metadataLine = buildHeroMetadata(media)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(heroHeight),
    ) {
        Crossfade(
            targetState = media,
            animationSpec = tween(if (reduceMotion) 0 else SuyoriMotion.NormalMs, easing = SuyoriMotion.EasingStandard),
            label = "heroBackdropCrossfade",
            modifier = Modifier.fillMaxSize(),
        ) { target ->
            val targetDomain = target.ref?.domain ?: target.metadata?.domain ?: MediaDomain.MEDIA_DOMAIN_UNSPECIFIED
            SuyoriArtwork(
                url = target.backdropUrl() ?: target.posterUrl(),
                contentDescription = target.primaryTitle(),
                domain = targetDomain,
                shape = RoundedCornerShape(SuyoriRadii.None),
                contentScale = ContentScale.Crop,
                iconSize = 48.dp,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(modifier = Modifier.fillMaxSize().background(SuyoriScrims.HeroBottom))
        if (!formFactor.isCompactPhone) {
            Box(modifier = Modifier.fillMaxSize().background(SuyoriScrims.HeroLeft))
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(
                    horizontal = if (formFactor.isTv) SuyoriSpacing.TvSafeHorizontal - 16.dp else 20.dp,
                    vertical = if (formFactor.isTv) 36.dp else 20.dp,
                ),
        ) {
            Column(
                modifier = Modifier.widthIn(max = if (formFactor.isCompactPhone) 360.dp else 560.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = media.primaryTitle(),
                    style = if (formFactor.isCompactPhone) {
                        MaterialTheme.typography.displaySmall
                    } else {
                        MaterialTheme.typography.displayLarge
                    },
                    color = SuyoriPalette.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                if (metadataLine.isNotBlank()) {
                    Text(
                        text = metadataLine,
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = SuyoriPalette.TextSecondary,
                        maxLines = 1,
                    )
                }

                media.primarySynopsis()?.let { synopsis ->
                    Text(
                        text = synopsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SuyoriPalette.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (!alwaysChooseStream && onOpenVersions != null) {
                            SplitPrimaryPlayPill(
                                label = ctaLabel,
                                icon = Icons.Rounded.PlayArrow,
                                onPlayClick = { onPlay(media) },
                                onVersionsClick = { onOpenVersions(media) },
                                modifier = if (primaryFocusRequester != null) {
                                    Modifier.focusRequester(primaryFocusRequester)
                                } else {
                                    Modifier
                                },
                            )
                        } else {
                            PrimaryActionPill(
                                label = ctaLabel,
                                icon = Icons.Rounded.PlayArrow,
                                onClick = { onPlay(media) },
                                modifier = if (primaryFocusRequester != null) {
                                    Modifier.focusRequester(primaryFocusRequester)
                                } else {
                                    Modifier
                                },
                            )
                        }
                        if (formFactor.isCompactPhone) {
                            FrostedIconButton(
                                icon = Icons.Outlined.Info,
                                contentDescription = "Details",
                                onClick = { onOpenDetails(media) },
                            )
                        } else {
                            SecondaryActionPill(
                                label = "Details",
                                icon = Icons.Outlined.Info,
                                onClick = { onOpenDetails(media) },
                            )
                        }
                    }

                    if (items.size > 1) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            items.forEachIndexed { idx, _ ->
                                val active = idx == selectedIndex
                                Box(
                                    modifier = Modifier
                                        .size(width = if (active) 18.dp else 6.dp, height = 6.dp)
                                        .suyoriRingFocus(shape = CircleShape, scaleOnFocus = 1.2f)
                                        .clip(CircleShape)
                                        .background(if (active) SuyoriPalette.TextPrimary else SuyoriPalette.PagerInactive)
                                        .clickable { onSelectIndex(idx) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun buildHeroMetadata(media: CanonicalMedia): String {
    val meta = media.metadata ?: return ""
    val year = meta.releaseYear?.toString()
    val kind = when (meta.domain) {
        MediaDomain.MEDIA_DOMAIN_ANIME -> when (meta.animeFormat) {
            AnimeFormat.ANIME_FORMAT_MOVIE -> "Movie"
            AnimeFormat.ANIME_FORMAT_OVA -> "OVA"
            AnimeFormat.ANIME_FORMAT_ONA -> "ONA"
            else -> "TV"
        }
        MediaDomain.MEDIA_DOMAIN_SHOW -> "Show"
        MediaDomain.MEDIA_DOMAIN_MOVIE -> "Movie"
        else -> null
    }
    val status = when (meta.releaseStatus) {
        ReleaseStatus.RELEASE_STATUS_RELEASING -> "Airing"
        ReleaseStatus.RELEASE_STATUS_FINISHED -> "Finished"
        ReleaseStatus.RELEASE_STATUS_HIATUS -> "Hiatus"
        else -> null
    }
    val score = meta.communityScore?.takeIf { it > 0f }?.let { raw ->
        val pct = if (raw <= 10f) (raw * 10).toInt() else raw.toInt()
        "$pct%"
    }
    return listOfNotNull(year, kind, status, score).joinToString(" · ")
}
