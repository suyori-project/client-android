package io.suyori.android.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.components.ContinueWatchingCard
import io.suyori.android.ui.components.EmptyState
import io.suyori.android.ui.components.ErrorRetryState
import io.suyori.android.ui.components.FilterPillRow
import io.suyori.android.ui.components.HomeLoadingSkeleton
import io.suyori.android.ui.components.PosterCard
import io.suyori.android.ui.components.rememberDelayedLoading
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriSpacing
import io.suyori.core.CanonicalMedia
import io.suyori.core.RenderedShelf

val HOME_DOMAIN_PLACEMENTS: List<Pair<String, String>> = listOf(
    "home" to "All",
    "anime_home" to "Anime",
    "shows_home" to "Shows",
    "movies_home" to "Movies",
)

/**
 * Artwork-first Home screen with Hero Spotlight, 16:9 Continue Watching row,
 * and borderless 2:3 poster shelves.
 * Surface contract: poster taps ALWAYS open Title Details (never auto-play).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HomeScreen(
    activePlacement: String,
    shelves: List<RenderedShelf>,
    loading: Boolean,
    error: String?,
    onSelectPlacement: (String) -> Unit,
    onOpenDetails: (CanonicalMedia) -> Unit,
    onResume: (CanonicalMedia) -> Unit,
    onOpenSearch: () -> Unit,
    onRetry: () -> Unit,
    primaryFocusRequester: FocusRequester? = null,
    alwaysChooseStream: Boolean = false,
    onOpenVersions: ((CanonicalMedia) -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier,
) {
    val formFactor = LocalSuyoriFormFactor.current
    val showSkeleton = rememberDelayedLoading(loading && shelves.isEmpty())
    val horizontalPad = if (formFactor.isTv) 32.dp else 16.dp
    val posterWidth = when {
        formFactor.isTv -> 160.dp
        formFactor.isCompactPhone -> 110.dp
        else -> 136.dp
    }
    val continueWidth = if (formFactor.isTv) 276.dp else 238.dp
    val heroFocus = primaryFocusRequester ?: remember { FocusRequester() }

    val heroItems = remember(shelves) {
        shelves.flatMap { it.items }
            .distinctBy { it.ref?.canonicalId ?: it.primaryTitle() }
            .take(5)
    }
    var heroIndex by remember(activePlacement) { mutableIntStateOf(0) }

    LaunchedEffect(formFactor.isTv, heroItems.isNotEmpty()) {
        if (formFactor.isTv && heroItems.isNotEmpty()) {
            runCatching { heroFocus.requestFocus() }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        when {
            showSkeleton && shelves.isEmpty() -> HomeLoadingSkeleton(isTv = formFactor.isTv)
            loading && shelves.isEmpty() -> Box(Modifier.fillMaxSize())
            error != null && shelves.isEmpty() -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                ErrorRetryState(
                    title = "Couldn't load your home screen",
                    message = error,
                    onRetry = onRetry,
                )
            }
            shelves.isEmpty() -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                EmptyState(
                    icon = Icons.Outlined.Search,
                    title = "Your home screen is empty",
                    guidance = "Search for titles or link a tracker in Profile to populate your lists.",
                    actionLabel = "Search titles",
                    onAction = onOpenSearch,
                )
            }
            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().focusRestorer(),
                verticalArrangement = Arrangement.spacedBy(26.dp),
                contentPadding = PaddingValues(
                    bottom = if (formFactor.usesLeftRail) 40.dp else SuyoriSpacing.BottomScrollPaddingMobile,
                ),
            ) {
                if (heroItems.isNotEmpty()) {
                    item(key = "hero_spotlight") {
                        HeroSpotlight(
                            items = heroItems,
                            selectedIndex = heroIndex.coerceIn(0, (heroItems.size - 1).coerceAtLeast(0)),
                            onSelectIndex = { heroIndex = it },
                            onPlay = onResume,
                            onOpenDetails = onOpenDetails,
                            primaryFocusRequester = if (formFactor.isTv) heroFocus else null,
                            alwaysChooseStream = alwaysChooseStream,
                            onOpenVersions = onOpenVersions,
                        )
                    }
                }

                items(shelves, key = { it.shelfId.ifBlank { it.title } }) { shelf ->
                    val isContinue = shelf.shelfId.contains("continue", ignoreCase = true) ||
                        shelf.title.contains("continue watching", ignoreCase = true)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = horizontalPad),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = shelf.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = SuyoriPalette.TextPrimary,
                            )
                            if (shelf.degraded) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CloudOff,
                                        contentDescription = null,
                                        tint = SuyoriPalette.TextTertiary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = "Saved list",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SuyoriPalette.TextTertiary,
                                    )
                                }
                            }
                        }

                        LazyRow(
                            modifier = Modifier.focusRestorer(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(horizontal = horizontalPad),
                        ) {
                            items(
                                items = shelf.items,
                                key = { it.ref?.canonicalId ?: it.primaryTitle() },
                            ) { media ->
                                if (isContinue) {
                                    ContinueWatchingCard(
                                        media = media,
                                        width = continueWidth,
                                        onResume = { onResume(media) },
                                        onOpenDetails = { onOpenDetails(media) },
                                    )
                                } else {
                                    PosterCard(
                                        media = media,
                                        width = posterWidth,
                                        onClick = { onOpenDetails(media) },
                                        showProgressBar = (media.profileEntry?.progressCount ?: 0) > 0,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Compact floating domain pills on Phone / Medium Tablet (Left Rail replaces this on TV/Expanded).
        if (!formFactor.usesLeftRail) {
            FilterPillRow(
                items = HOME_DOMAIN_PLACEMENTS.map { it.first },
                selected = activePlacement,
                labelOf = { key -> HOME_DOMAIN_PLACEMENTS.firstOrNull { it.first == key }?.second ?: key },
                onSelect = onSelectPlacement,
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(top = 10.dp),
            )
        }
    }
}
