package io.suyori.android.ui.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.components.EpisodeCard
import io.suyori.android.ui.components.FilterPillRow
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.tabular
import io.suyori.core.EpisodeMetadata
import io.suyori.core.EpisodeRef
import io.suyori.core.LibraryEntry
import io.suyori.core.MediaDomain
import io.suyori.core.resolveEpisodeWatchStates

@Composable
fun EpisodeSection(
    episodes: List<EpisodeMetadata>,
    domain: MediaDomain,
    fallbackBackdropUrl: String?,
    entry: LibraryEntry?,
    nextEpisodeId: String?,
    onPlayEpisode: (EpisodeRef) -> Unit,
    onOpenVersions: (EpisodeRef) -> Unit,
    onToggleWatched: (EpisodeRef, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    alwaysChooseStream: Boolean = false,
) {
    val formFactor = LocalSuyoriFormFactor.current
    val episodeStates = remember(episodes, entry) {
        resolveEpisodeWatchStates(episodes, entry)
    }
    val seasons = remember(episodes) {
        episodes.mapNotNull { it.episodeRef?.seasonNumber }.distinct().sorted()
    }
    var selectedSeason by remember(seasons) {
        mutableIntStateOf(seasons.firstOrNull { it > 0 } ?: seasons.firstOrNull() ?: 0)
    }
    val visible = remember(episodeStates, seasons, selectedSeason) {
        if (seasons.size > 1) {
            episodeStates.filter { it.episode.episodeRef?.seasonNumber == selectedSeason }
        } else {
            episodeStates
        }
    }
    val twoColumns = formFactor.usesLeftRail

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Episodes (${visible.size})",
            style = MaterialTheme.typography.titleMedium.tabular(),
            color = SuyoriPalette.TextPrimary,
        )

        if (seasons.size > 1) {
            FilterPillRow(
                items = seasons,
                selected = selectedSeason,
                labelOf = { if (it == 0) "Specials" else "Season $it" },
                onSelect = { selectedSeason = it },
                contentPadding = PaddingValues(0.dp),
            )
        }

        if (twoColumns) {
            val rows = visible.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        pair.forEach { state ->
                            val ep = state.episode
                            val ref = ep.episodeRef
                            if (ref != null) {
                                val watched = state.watched
                                EpisodeCard(
                                    episode = ep,
                                    domain = domain,
                                    fallbackBackdropUrl = fallbackBackdropUrl,
                                    watched = watched,
                                    isNextUnwatched = ref.canonicalEpisodeId == nextEpisodeId,
                                    onPlay = { onPlayEpisode(ref) },
                                    onOpenVersions = { onOpenVersions(ref) },
                                    onToggleWatched = { onToggleWatched(ref, !watched) },
                                    alwaysChooseStream = alwaysChooseStream,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        if (pair.size == 1) {
                            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                visible.forEach { state ->
                    val ep = state.episode
                    val ref = ep.episodeRef ?: return@forEach
                    val watched = state.watched
                    EpisodeCard(
                        episode = ep,
                        domain = domain,
                        fallbackBackdropUrl = fallbackBackdropUrl,
                        watched = watched,
                        isNextUnwatched = ref.canonicalEpisodeId == nextEpisodeId,
                        onPlay = { onPlayEpisode(ref) },
                        onOpenVersions = { onOpenVersions(ref) },
                        onToggleWatched = { onToggleWatched(ref, !watched) },
                        compactHorizontal = formFactor.isCompactPhone,
                        alwaysChooseStream = alwaysChooseStream,
                    )
                }
            }
        }
    }
}
