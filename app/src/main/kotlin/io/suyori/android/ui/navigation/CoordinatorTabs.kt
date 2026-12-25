package io.suyori.android.ui.navigation

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.ProfileViewCache
import io.suyori.android.session.ProfileViewCacheStore
import io.suyori.android.session.ScrollPosition
import io.suyori.android.ui.auth.OidcCallback
import io.suyori.android.ui.details.TitleDetailsScreen
import io.suyori.android.ui.home.HomeScreen
import io.suyori.android.ui.library.LibraryScreen
import io.suyori.android.ui.library.ProfileSettingsScreen
import io.suyori.android.ui.library.SearchScreen
import io.suyori.android.ui.schedule.ScheduleScreen
import io.suyori.core.CanonicalMedia
import io.suyori.core.EpisodeMetadata
import io.suyori.core.EpisodeRef
import io.suyori.core.OfflineMutation
import io.suyori.core.Profile
import io.suyori.core.RenderedShelf

@Composable
internal fun CoordinatorDetailHost(
    profile: ProfileSync,
    canonicalMediaId: String,
    refreshSignal: Int,
    alwaysChooseStream: Boolean,
    viewCache: ProfileViewCache,
    onBack: () -> Unit,
    onPlay: (CanonicalMedia, EpisodeRef?, List<EpisodeMetadata>) -> Unit,
    onOpenVersions: (CanonicalMedia, EpisodeRef?, List<EpisodeMetadata>) -> Unit,
    onOpenRelated: (String) -> Unit,
    onToast: (String) -> Unit,
) {
    TitleDetailsScreen(
        profile = profile,
        canonicalMediaId = canonicalMediaId,
        refreshSignal = refreshSignal,
        alwaysChooseStream = alwaysChooseStream,
        viewCache = viewCache,
        onBack = onBack,
        onPlay = onPlay,
        onOpenVersions = onOpenVersions,
        onOpenRelated = onOpenRelated,
        onToggleEpisodeWatched = { media, ep, watched ->
            val mediaId = media.ref?.canonicalId ?: return@TitleDetailsScreen
            val episodeId = ep.canonicalEpisodeId.takeIf { it.isNotBlank() } ?: return@TitleDetailsScreen
            profile.markEpisodeWatched(
                OfflineMutation.EpisodeProgress(profile.profileId, mediaId, episodeId, watched = watched),
            )
            onToast(if (watched) "Marked watched" else "Marked unwatched")
        },
        onToast = onToast,
    )
}

@Composable
internal fun CoordinatorTabHost(
    currentTab: TopDestination,
    homePlacement: String,
    shelves: List<RenderedShelf>,
    homeLoading: Boolean,
    homeError: String?,
    alwaysChooseStream: Boolean,
    profile: ProfileSync,
    activeProfile: Profile,
    allProfiles: List<Profile>,
    pendingOfflineMutations: Int,
    refreshSignal: Int,
    viewCache: ProfileViewCache,
    callback: OidcCallback?,
    consumeCallback: () -> Unit,
    onSelectPlacement: (String) -> Unit,
    onOpenDetails: (String) -> Unit,
    onResumeCard: (CanonicalMedia) -> Unit,
    onOpenVersionsCard: (CanonicalMedia) -> Unit,
    onOpenSearch: () -> Unit,
    onRetryHome: () -> Unit,
    onSwitchProfile: (Profile) -> Unit,
    onProfileUpdated: (Profile) -> Unit,
    onSignOut: () -> Unit,
    onToast: (String) -> Unit,
) {
    when (currentTab) {
        TopDestination.HOME, TopDestination.ANIME, TopDestination.SHOWS, TopDestination.MOVIES -> key(homePlacement) {
            val savedHomeScroll = remember(homePlacement, viewCache) {
                viewCache.getScrollPosition("home:$homePlacement")
            }
            val homeListState = rememberLazyListState(
                initialFirstVisibleItemIndex = savedHomeScroll.firstVisibleItemIndex,
                initialFirstVisibleItemScrollOffset = savedHomeScroll.firstVisibleItemScrollOffset,
            )
            DisposableEffect(homePlacement, viewCache) {
                onDispose {
                    viewCache.putScrollPosition(
                        "home:$homePlacement",
                        ScrollPosition(homeListState.firstVisibleItemIndex, homeListState.firstVisibleItemScrollOffset),
                    )
                }
            }
            HomeScreen(
                activePlacement = homePlacement,
                shelves = shelves,
                loading = homeLoading,
                error = homeError,
                alwaysChooseStream = alwaysChooseStream,
                listState = homeListState,
                onOpenVersions = onOpenVersionsCard,
                onSelectPlacement = onSelectPlacement,
                onOpenDetails = { media -> media.ref?.canonicalId?.takeIf { it.isNotBlank() }?.let(onOpenDetails) },
                onResume = onResumeCard,
                onOpenSearch = onOpenSearch,
                onRetry = onRetryHome,
            )
        }
        TopDestination.CALENDAR -> ScheduleScreen(
            profile = profile,
            viewCache = viewCache,
            onOpenDetails = onOpenDetails,
        )
        TopDestination.LIBRARY -> LibraryScreen(
            profile = profile,
            pendingOfflineMutations = pendingOfflineMutations,
            refreshSignal = refreshSignal,
            viewCache = viewCache,
            onOpenDetails = { media -> media.ref?.canonicalId?.takeIf { it.isNotBlank() }?.let(onOpenDetails) },
            onOpenSearch = onOpenSearch,
            onToast = onToast,
        )
        TopDestination.SEARCH -> SearchScreen(
            profile = profile,
            onOpenDetails = { media -> media.ref?.canonicalId?.takeIf { it.isNotBlank() }?.let(onOpenDetails) },
        )
        TopDestination.PROFILE -> ProfileSettingsScreen(
            profile = profile,
            activeProfile = activeProfile,
            allProfiles = allProfiles,
            pendingOfflineMutations = pendingOfflineMutations,
            callback = callback,
            consumeCallback = consumeCallback,
            onSwitchProfile = { next ->
                ProfileViewCacheStore.clearProfile(profile.profileId)
                onSwitchProfile(next)
            },
            onProfileUpdated = onProfileUpdated,
            onSignOut = {
                ProfileViewCacheStore.clearProfile(profile.profileId)
                onSignOut()
            },
            onToast = onToast,
        )
    }
}
