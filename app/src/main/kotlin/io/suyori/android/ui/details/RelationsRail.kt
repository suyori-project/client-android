package io.suyori.android.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.components.PosterArtwork
import io.suyori.android.ui.components.SemanticBadge
import io.suyori.android.ui.theme.SuyoriBadges
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.suyoriRingFocus
import io.suyori.core.CanonicalMediaRelation
import io.suyori.core.MediaDomain
import io.suyori.core.RelationType

@Composable
fun RelationsRail(
    relations: List<CanonicalMediaRelation>,
    onOpenRelated: (String) -> Unit,
    horizontalPad: Dp,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Related",
            style = MaterialTheme.typography.titleMedium,
            color = SuyoriPalette.TextPrimary,
            modifier = Modifier.padding(horizontal = horizontalPad),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = horizontalPad),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(relations, key = { "${it.relationType}-${it.target?.canonicalId}" }) { rel ->
                val targetId = rel.target?.canonicalId?.takeIf { it.isNotBlank() } ?: return@items
                val badgeStyle = when (rel.relationType) {
                    RelationType.RELATION_TYPE_SEQUEL -> SuyoriBadges.DualAudio
                    RelationType.RELATION_TYPE_PREQUEL -> SuyoriBadges.Neutral
                    else -> SuyoriBadges.Neutral
                }
                Row(
                    modifier = Modifier
                        .width(236.dp)
                        .suyoriRingFocus(shape = RoundedCornerShape(SuyoriRadii.Lg), scaleOnFocus = 1.02f)
                        .clip(RoundedCornerShape(SuyoriRadii.Lg))
                        .background(SuyoriPalette.SurfaceElevated)
                        .border(1.dp, SuyoriPalette.BorderSubtle, RoundedCornerShape(SuyoriRadii.Lg))
                        .clickable { onOpenRelated(targetId) }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PosterArtwork(
                        url = null,
                        title = rel.primaryTitle(),
                        domain = rel.target?.domain ?: MediaDomain.MEDIA_DOMAIN_ANIME,
                        modifier = Modifier.width(52.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SemanticBadge(text = rel.relationType.displayLabel, style = badgeStyle)
                        Text(
                            text = rel.primaryTitle(),
                            style = MaterialTheme.typography.titleSmall,
                            color = SuyoriPalette.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
