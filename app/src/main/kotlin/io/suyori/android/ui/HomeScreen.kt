package io.suyori.android.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card as TvCard
import androidx.tv.material3.ExperimentalTvMaterial3Api
import io.suyori.core.CanonicalMedia
import io.suyori.core.MediaDomain
import io.suyori.core.RenderedShelf

val HOME_PLACEMENTS: List<Pair<String, String>> = listOf(
    "home" to "Home",
    "anime_home" to "Anime",
    "shows_home" to "Shows",
    "movies_home" to "Movies",
)

/**
 * Adaptive Home & domain discovery screen rendering server-evaluated shelves from `ViewService`.
 *
 * Supports full D-pad focus navigation on Android TV (using Compose for TV cards) and shows a
 * clear degraded-shelf banner whenever upstream catalog/metadata sources are stale or degraded.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HomeScreen(
    activePlacement: String,
    shelves: List<RenderedShelf>,
    isAndroidTv: Boolean,
    pendingOfflineMutations: Int,
    status: String?,
    onRetry: () -> Unit,
    onSignOut: () -> Unit,
    onSelectPlacement: (String) -> Unit,
    onOpenMediaLibrary: (CanonicalMedia) -> Unit,
    onPlayMedia: (CanonicalMedia) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = if (isAndroidTv) 40.dp else 16.dp, vertical = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HOME_PLACEMENTS.forEach { (placement, label) ->
                FilterChip(
                    selected = placement == activePlacement,
                    onClick = { onSelectPlacement(placement) },
                    label = { Text(label) },
                )
            }
            if (pendingOfflineMutations > 0) {
                AssistChip(
                    onClick = onRetry,
                    label = { Text("Queued offline: $pendingOfflineMutations") },
                )
            }
            TextButton(onClick = onRetry) { Text("Refresh") }
            TextButton(onClick = onSignOut) { Text("Sign out") }
        }
        status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(24.dp),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            items(shelves, key = { it.shelfId }) { shelf ->
                ShelfSection(
                    shelf = shelf,
                    isAndroidTv = isAndroidTv,
                    onOpenMediaLibrary = onOpenMediaLibrary,
                    onPlayMedia = onPlayMedia,
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ShelfSection(
    shelf: RenderedShelf,
    isAndroidTv: Boolean,
    onOpenMediaLibrary: (CanonicalMedia) -> Unit,
    onPlayMedia: (CanonicalMedia) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = shelf.title,
                style = MaterialTheme.typography.titleLarge,
            )
            if (shelf.degraded) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = shelf.degradationReason.ifBlank { "Degraded shelf (cached data)" },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(shelf.items, key = { it.ref?.canonicalId ?: it.primaryTitle() }) { media ->
                val domainLabel = when (media.ref?.domain) {
                    MediaDomain.MEDIA_DOMAIN_ANIME -> "Anime"
                    MediaDomain.MEDIA_DOMAIN_SHOW -> "Show"
                    MediaDomain.MEDIA_DOMAIN_MOVIE -> "Movie"
                    else -> "Media"
                }
                val statusLabel = media.profileEntry?.status?.displayLabel

                if (isAndroidTv) {
                    TvCard(
                        onClick = { onPlayMedia(media) },
                        onLongClick = { onOpenMediaLibrary(media) },
                        modifier = Modifier
                            .width(220.dp)
                            .height(132.dp),
                    ) {
                        MediaCardBody(
                            title = media.primaryTitle(),
                            domainLabel = domainLabel,
                            statusLabel = statusLabel,
                        )
                    }
                } else {
                    ElevatedCard(
                        onClick = { onOpenMediaLibrary(media) },
                        modifier = Modifier
                            .width(180.dp)
                            .height(124.dp),
                    ) {
                        MediaCardBody(
                            title = media.primaryTitle(),
                            domainLabel = domainLabel,
                            statusLabel = statusLabel,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaCardBody(
    title: String,
    domainLabel: String,
    statusLabel: String?,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = domainLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
        )
        if (!statusLabel.isNullOrBlank()) {
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
    }
}
