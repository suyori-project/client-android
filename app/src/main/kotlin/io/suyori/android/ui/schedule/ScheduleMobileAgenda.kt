package io.suyori.android.ui.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.components.PosterArtwork
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriSpacing
import io.suyori.android.ui.theme.suyoriRingFocus
import io.suyori.android.ui.theme.tabular
import io.suyori.android.ui.theme.watchStatusColor
import io.suyori.core.MediaDomain
import io.suyori.core.WatchStatus
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun ScheduleMobileAgenda(
    weekDays: List<LocalDate>,
    today: LocalDate,
    selectedDayIndex: Int,
    onSelectDay: (Int) -> Unit,
    items: List<LocalAiringItem>,
    onOpenDetails: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            weekDays.forEachIndexed { index, day ->
                val isToday = day == today
                val isSelected = index == selectedDayIndex
                val dayLabel = day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(3)
                Column(
                    modifier = Modifier
                        .suyoriRingFocus(shape = RoundedCornerShape(SuyoriRadii.Md))
                        .clip(RoundedCornerShape(SuyoriRadii.Md))
                        .background(if (isSelected && !isToday) SuyoriPalette.SurfaceInteractive else SuyoriPalette.CanvasBase)
                        .clickable { onSelectDay(index) }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = dayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected || isToday) SuyoriPalette.TextPrimary else SuyoriPalette.TextTertiary,
                    )
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(if (isToday) SuyoriPalette.Accent else SuyoriPalette.CanvasBase),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = day.dayOfMonth.toString(),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                            ).tabular(),
                            color = when {
                                isToday -> SuyoriPalette.AccentFg
                                isSelected -> SuyoriPalette.TextPrimary
                                else -> SuyoriPalette.TextSecondary
                            },
                        )
                    }
                }
            }
        }

        if (items.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("No episodes airing this day.", style = MaterialTheme.typography.bodyMedium, color = SuyoriPalette.TextTertiary)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = SuyoriSpacing.BottomScrollPaddingMobile,
                ),
            ) {
                items(
                    items = items,
                    key = { "${it.entry.media?.ref?.canonicalId}-${it.entry.episode?.episodeRef?.canonicalEpisodeId}" },
                ) { item ->
                    val media = item.entry.media ?: return@items
                    val mediaId = media.ref?.canonicalId ?: return@items
                    val domain = media.ref?.domain ?: MediaDomain.MEDIA_DOMAIN_ANIME
                    val epNum = item.entry.episode?.episodeRef?.episodeNumber ?: 0
                    val status = media.profileEntry?.status?.takeIf { it != WatchStatus.WATCH_STATUS_UNSPECIFIED }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .suyoriRingFocus(shape = RoundedCornerShape(SuyoriRadii.Sm), scaleOnFocus = 1.01f)
                            .clip(RoundedCornerShape(SuyoriRadii.Sm))
                            .clickable { onOpenDetails(mediaId) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PosterArtwork(
                            url = media.posterUrl(),
                            title = media.primaryTitle(),
                            domain = domain,
                            modifier = Modifier.width(48.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = media.primaryTitle(),
                                style = MaterialTheme.typography.titleSmall,
                                color = if (item.airedAlready) SuyoriPalette.TextSecondary else SuyoriPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (status != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(watchStatusColor(status)),
                                    )
                                }
                                Text(
                                    text = "Episode $epNum",
                                    style = MaterialTheme.typography.bodySmall.tabular(),
                                    color = SuyoriPalette.TextTertiary,
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = item.localTimeLabel,
                            style = MaterialTheme.typography.labelLarge.tabular(),
                            color = if (item.airedAlready) SuyoriPalette.TextTertiary else SuyoriPalette.TextPrimary,
                        )
                    }
                    HorizontalDivider(color = SuyoriPalette.BorderSubtle, thickness = 1.dp)
                }
            }
        }
    }
}
