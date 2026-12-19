package io.suyori.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.suyori.core.CanonicalMedia
import io.suyori.core.WatchStatus
import kotlin.math.roundToInt

/**
 * Library update sheet exposing all 6 native Suyori watch statuses (explicitly preserving
 * `Paused` and `Rewatching`), episode progress stepper, and 0–100 normalized score slider.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibrarySheet(
    media: CanonicalMedia,
    onSave: (status: WatchStatus, episodeProgress: Int, scoreNormalized: Int) -> Unit,
    onPlay: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val existing = media.profileEntry
    var selectedStatus by remember(media) {
        mutableStateOf(
            existing?.status?.takeIf { it != WatchStatus.WATCH_STATUS_UNSPECIFIED }
                ?: WatchStatus.WATCH_STATUS_WATCHING,
        )
    }
    var episodeProgress by remember(media) {
        mutableIntStateOf(existing?.progressCount ?: 0)
    }
    var scoreNormalized by remember(media) {
        mutableIntStateOf(existing?.scoreNormalized ?: 0)
    }
    val maxEpisodes = media.metadata?.totalEpisodes

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        tonalElevation = 6.dp,
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = media.primaryTitle(),
                style = MaterialTheme.typography.titleLarge,
            )

            Text(
                text = "Watch Status",
                style = MaterialTheme.typography.labelLarge,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WatchStatus.NATIVE_STATUSES.forEach { status ->
                    FilterChip(
                        selected = selectedStatus == status,
                        onClick = { selectedStatus = status },
                        label = { Text(status.displayLabel) },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val capLabel = maxEpisodes?.let { " / $it" } ?: ""
                Text(
                    text = "Episode Progress: $episodeProgress$capLabel",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { episodeProgress = (episodeProgress - 1).coerceAtLeast(0) }) {
                        Text("-")
                    }
                    OutlinedButton(
                        onClick = {
                            val next = episodeProgress + 1
                            episodeProgress = if (maxEpisodes != null) next.coerceAtMost(maxEpisodes) else next
                        },
                    ) {
                        Text("+")
                    }
                }
            }

            Column {
                Text(
                    text = "Score (0–100): $scoreNormalized",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Slider(
                    value = scoreNormalized.toFloat(),
                    onValueChange = { scoreNormalized = it.roundToInt().coerceIn(0, 100) },
                    valueRange = 0f..100f,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            ) {
                OutlinedButton(onClick = onDismiss) {
                    Text("Close")
                }
                OutlinedButton(onClick = onPlay) {
                    Text("Play")
                }
                Button(onClick = { onSave(selectedStatus, episodeProgress, scoreNormalized) }) {
                    Text("Save")
                }
            }
        }
    }
}
