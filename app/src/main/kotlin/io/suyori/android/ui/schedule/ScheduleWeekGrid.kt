package io.suyori.android.ui.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.components.PosterArtwork
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.suyoriRingFocus
import io.suyori.android.ui.theme.tabular
import io.suyori.android.ui.theme.watchStatusColor
import io.suyori.core.MediaDomain
import io.suyori.core.WatchStatus
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Clean hairline 7-column Dark Cinema weekly schedule grid with TV 10-foot bottom preview bar. */
@Composable
fun ScheduleWeekGrid(
    weekDays: List<LocalDate>,
    today: LocalDate,
    itemsByDay: Map<LocalDate, List<LocalAiringItem>>,
    onOpenDetails: (String) -> Unit,
    initialFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {
    val formFactor = LocalSuyoriFormFactor.current
    var focusedItem by remember { mutableStateOf<LocalAiringItem?>(null) }

    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalDivider(color = SuyoriPalette.BorderSubtle)
        Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
            weekDays.forEachIndexed { dayIndex, day ->
                val isToday = day == today
                val isPast = day.isBefore(today)
                val dayItems = itemsByDay[day].orEmpty()

                if (dayIndex > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(1.dp)
                            .background(SuyoriPalette.BorderSubtle),
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(if (isToday) SuyoriPalette.SurfaceElevated else SuyoriPalette.Transparent)
                        .alpha(if (isPast) 0.60f else 1f)
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    ) {
                        Text(
                            text = day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(3),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isToday) SuyoriPalette.TextPrimary else SuyoriPalette.TextTertiary,
                        )
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(if (isToday) SuyoriPalette.Accent else SuyoriPalette.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = day.dayOfMonth.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                                ).tabular(),
                                color = if (isToday) SuyoriPalette.AccentFg else SuyoriPalette.TextSecondary,
                            )
                        }
                    }

                    HorizontalDivider(color = SuyoriPalette.BorderSubtle)

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(bottom = 12.dp),
                    ) {
                        items(
                            items = dayItems,
                            key = { "${it.entry.media?.ref?.canonicalId}-${it.entry.episode?.episodeRef?.canonicalEpisodeId}" },
                        ) { item ->
                            val media = item.entry.media ?: return@items
                            val mediaId = media.ref?.canonicalId ?: return@items
                            val epNum = item.entry.episode?.episodeRef?.episodeNumber ?: 0
                            val status = media.profileEntry?.status?.takeIf { it != WatchStatus.WATCH_STATUS_UNSPECIFIED }
                            val attachFocus = isToday && item == dayItems.firstOrNull() && initialFocusRequester != null

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (attachFocus) Modifier.focusRequester(initialFocusRequester) else Modifier)
                                    .suyoriRingFocus(
                                        shape = RoundedCornerShape(SuyoriRadii.Sm),
                                        scaleOnFocus = 1.02f,
                                        onFocused = { isFocused -> if (isFocused) focusedItem = item },
                                    )
                                    .clip(RoundedCornerShape(SuyoriRadii.Sm))
                                    .clickable { onOpenDetails(mediaId) }
                                    .padding(horizontal = 6.dp, vertical = 7.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    if (status != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(watchStatusColor(status)),
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .border(1.dp, SuyoriPalette.TextDisabled, CircleShape),
                                        )
                                    }
                                    Text(
                                        text = media.primaryTitle(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = SuyoriPalette.TextPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(start = 11.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "#$epNum",
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = SuyoriPalette.TextSecondary,
                                    )
                                    Text(
                                        text = item.localTimeLabel,
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = SuyoriPalette.TextTertiary,
                                    )
                                }
                            }
                            HorizontalDivider(color = SuyoriPalette.BorderSubtle.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }

        if (formFactor.isTv && focusedItem != null) {
            val current = focusedItem ?: return@Column
            val media = current.entry.media ?: return@Column
            val ep = current.entry.episode
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .height(60.dp)
                    .clip(RoundedCornerShape(SuyoriRadii.Lg))
                    .background(SuyoriPalette.SurfaceElevated)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PosterArtwork(
                    url = media.posterUrl(),
                    title = media.primaryTitle(),
                    domain = media.ref?.domain ?: MediaDomain.MEDIA_DOMAIN_ANIME,
                    modifier = Modifier.width(30.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = media.primaryTitle(),
                    style = MaterialTheme.typography.titleSmall,
                    color = SuyoriPalette.TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                val epLabel = ep?.primaryTitle()?.let { "Ep ${ep.episodeRef?.episodeNumber ?: 0} · $it" }
                    ?: "Episode ${ep?.episodeRef?.episodeNumber ?: 0}"
                Text(
                    text = "$epLabel  ·  ${current.localTimeLabel}",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = SuyoriPalette.TextSecondary,
                )
            }
        }
    }
}
