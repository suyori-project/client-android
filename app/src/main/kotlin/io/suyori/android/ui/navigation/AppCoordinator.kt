package io.suyori.android.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.suyori.android.bridge.deviceCapabilities
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.ProfileViewCacheStore
import io.suyori.android.session.ScrollPosition
import io.suyori.android.ui.auth.OidcCallback
import io.suyori.android.ui.components.SuyoriToastBanner
import io.suyori.android.ui.details.TitleDetailsScreen
import io.suyori.android.ui.home.HomeScreen
import io.suyori.android.ui.library.LibraryScreen
import io.suyori.android.ui.library.ProfileSettingsScreen
import io.suyori.android.ui.library.SearchScreen
import io.suyori.android.ui.player.PlayerScreen
import io.suyori.android.ui.schedule.ScheduleScreen
import io.suyori.android.ui.theme.SuyoriMotion
import io.suyori.core.CanonicalMedia
import io.suyori.core.ClientCapabilities
import io.suyori.core.EpisodeMetadata
import io.suyori.core.EpisodeRef
import io.suyori.core.GetLayoutRequest
import io.suyori.core.GetMediaRequest
import io.suyori.core.OfflineMutation
import io.suyori.core.Profile
import io.suyori.core.RenderedShelf
import io.suyori.core.StreamSelectionMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Authenticated app host managing navigation, surface contracts, Stream Selector, and player handoff. */
@Composable
fun AppCoordinator(
    profile: ProfileSync,
    activeProfile: Profile,
    allProfiles: List<Profile>,
    tv: Boolean,
    onSwitchProfile: (Profile) -> Unit,
    onProfileUpdated: (Profile) -> Unit,
    onSignOut: () -> Unit,
    callback: OidcCallback? = null,
    consumeCallback: () -> Unit = {},
    capabilitiesProvider: () -> ClientCapabilities = { deviceCapabilities(tv) },
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val queueStatus by profile.status.collectAsState()
    val viewCache = remember(profile.profileId) { ProfileViewCacheStore.forProfile(profile.profileId) }
    val alwaysChooseStream = activeProfile.playbackPreferences?.streamSelectionMode ==
        StreamSelectionMode.STREAM_SELECTION_MODE_ALWAYS_CHOOSE

    var currentTab by remember { mutableStateOf(TopDestination.HOME) }
    val detailsStack = remember { mutableStateListOf<String>() }
    var homePlacement by remember { mutableStateOf("home") }
    var shelves by remember { mutableStateOf(viewCache.getHomeShelves("home").orEmpty()) }
    var homeLoading by remember { mutableStateOf(shelves.isEmpty()) }
    var homeError by remember { mutableStateOf<String?>(null) }
    var homeRequestGen by remember { mutableIntStateOf(0) }
    var refreshSignal by remember { mutableIntStateOf(0) }
    var toast by remember { mutableStateOf<String?>(null) }
    var autoNextEnabled by remember { mutableStateOf(true) }
    var streamPicker by remember { mutableStateOf<StreamPickerState?>(null) }
    var activePlayer by remember { mutableStateOf<ActivePlayerState?>(null) }
    var acquireState by remember { mutableStateOf(AcquireUiState()) }

    fun showToast(message: String) { toast = message }

    fun releasePlayer(reason: String? = null) {
        val current = activePlayer ?: return
        activePlayer = null
        current.engine.release()
        if (!reason.isNullOrBlank()) showToast(reason)
        refreshSignal++
    }

    val playback = remember(profile, tv) {
        PlaybackController(
            context = context,
            owner = owner,
            scope = scope,
            profile = profile,
            tv = tv,
            getActivePlayer = { activePlayer },
            setActivePlayer = { activePlayer = it },
            setStreamPicker = { streamPicker = it },
            getAcquireState = { acquireState },
            setAcquireState = { acquireState = it },
            onToast = ::showToast,
            onReleasePlayer = ::releasePlayer,
            capabilitiesProvider = capabilitiesProvider,
        )
    }

    LaunchedEffect(toast) {
        if (toast != null) {
            delay(SuyoriMotion.ToastDurationMs)
            toast = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            playback.cancelAcquire()
            activePlayer?.engine?.release()
        }
    }

    LaunchedEffect(profile) {
        profile.retry()
        while (isActive) {
            delay(10_000)
            if (profile.status.value.pending > 0) profile.retry()
        }
    }

    LaunchedEffect(profile) {
        profile.libraryChanges.collect {
            viewCache.invalidateLibrary()
            refreshSignal++
        }
    }

    LaunchedEffect(homePlacement, refreshSignal) {
        val gen = ++homeRequestGen
        val cachedShelves = viewCache.getHomeShelves(homePlacement)
        if (cachedShelves != null) {
            shelves = cachedShelves
            homeLoading = false
        } else {
            homeLoading = shelves.isEmpty()
        }
        homeError = null
        try {
            val loaded = withContext(Dispatchers.IO) {
                profile.client.views.getLayout(GetLayoutRequest(profile.profileId, homePlacement, 20)).shelves
            }
            if (gen != homeRequestGen) return@LaunchedEffect
            viewCache.putHomeShelves(homePlacement, loaded)
            shelves = loaded
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (gen == homeRequestGen && (cachedShelves == null || shelves.isEmpty())) {
                shelves = emptyList()
                homeError = "Check your connection and try again."
            }
        } finally {
            if (gen == homeRequestGen) homeLoading = false
        }
    }

    lateinit var requestPlay: (CanonicalMedia, EpisodeRef?, List<EpisodeMetadata>) -> Unit

    fun buildOnNaturalEnd(
        media: CanonicalMedia,
        episode: EpisodeRef?,
        episodes: List<EpisodeMetadata>,
    ): () -> Boolean = liveAutoNextHandler(
        isAutoNextEnabled = { autoNextEnabled },
        media = media,
        episode = episode,
        episodes = episodes,
        onAdvance = { m, nextRef, eps -> requestPlay(m, nextRef, eps) },
    )

    requestPlay = { media, episode, episodes ->
        val alwaysChoose = activeProfile.playbackPreferences?.streamSelectionMode ==
            StreamSelectionMode.STREAM_SELECTION_MODE_ALWAYS_CHOOSE
        if (alwaysChoose) {
            playback.openStreamSelector(media, episode, episodes)
        } else {
            playback.launch(
                media,
                episode,
                episodes,
                onNaturalEnd = buildOnNaturalEnd(media, episode, episodes),
            )
        }
    }

    fun resumeFromCard(media: CanonicalMedia, forceVersions: Boolean = false) {
        val mediaId = media.ref?.canonicalId ?: return
        scope.launch {
            runCatching {
                viewCache.getMediaDetail(mediaId) ?: withContext(Dispatchers.IO) {
                    profile.client.media.getMedia(GetMediaRequest(profile.profileId, mediaId))
                }.also { viewCache.putMediaDetail(mediaId, it) }
            }.onSuccess { detail ->
                val full = detail.media ?: media
                val watched = full.profileEntry?.watchedEpisodeIds?.toSet().orEmpty()
                val nextEp = detail.episodes.firstOrNull { ep ->
                    val eid = ep.episodeRef?.canonicalEpisodeId ?: return@firstOrNull false
                    eid !in watched
                } ?: detail.episodes.firstOrNull()
                if (forceVersions) {
                    playback.openStreamSelector(full, nextEp?.episodeRef, detail.episodes)
                } else {
                    requestPlay(full, nextEp?.episodeRef, detail.episodes)
                }
            }.onFailure {
                showToast("Couldn't open title")
            }
        }
    }

    val playing = activePlayer
    if (playing != null) {
        val currentEpIdx = playing.episode?.let { ep ->
            playing.episodes.indexOfFirst { it.episodeRef?.canonicalEpisodeId == ep.canonicalEpisodeId }
        } ?: -1
        val nextEpisode = if (currentEpIdx >= 0) playing.episodes.getOrNull(currentEpIdx + 1) else null
        val epSubtitle = playing.episode?.let { ep ->
            val match = playing.episodes.firstOrNull { it.episodeRef?.canonicalEpisodeId == ep.canonicalEpisodeId }
            match?.primaryTitle()?.let { "Episode ${ep.episodeNumber} · $it" } ?: "Episode ${ep.episodeNumber}"
        }
        val autoSkip = activeProfile.playbackPreferences?.autoSkipIntro == true ||
            activeProfile.playbackPreferences?.autoSkipOutro == true

        PlayerScreen(
            engine = playing.engine,
            title = playing.media.primaryTitle(),
            subtitle = epSubtitle,
            nextEpisode = nextEpisode,
            autoNextEnabled = autoNextEnabled,
            autoSkipEnabled = autoSkip,
            toastMessage = toast,
            onAutoNextChange = { autoNextEnabled = it },
            onOpenVersions = { pos ->
                playback.openStreamSelector(
                    playing.media, playing.episode, playing.episodes,
                    savedPositionSeconds = pos,
                    activeOptionId = playing.engine.resolved.selectedOptionId,
                )
            },
            onPlayNextEpisode = {
                val nextRef = nextEpisode?.episodeRef ?: return@PlayerScreen
                requestPlay(playing.media, nextRef, playing.episodes)
            },
            onBack = { releasePlayer() },
        )
        streamPicker?.let { picker ->
            StreamPickerOverlay(
                picker = picker,
                acquireState = acquireState,
                playback = playback,
                buildOnNaturalEnd = ::buildOnNaturalEnd,
                onDismiss = {
                    playback.cancelAcquire()
                    streamPicker = null
                },
            )
        }
        return
    }

    BackHandler(enabled = detailsStack.isNotEmpty()) {
        detailsStack.removeAt(detailsStack.lastIndex)
    }

    val activeDetailId = detailsStack.lastOrNull()
    Box(modifier = Modifier.fillMaxSize()) {
        AdaptiveShell(
            activeDestination = currentTab,
            hideMobileBottomBar = activeDetailId != null,
            onSelect = { dest ->
                detailsStack.clear()
                currentTab = dest
                dest.placement?.let { place ->
                    if (homePlacement != place) {
                        val cachedPlace = viewCache.getHomeShelves(place)
                        if (cachedPlace != null) {
                            shelves = cachedPlace
                            homeLoading = false
                        } else {
                            homeLoading = true
                        }
                        homePlacement = place
                    }
                }
            },
        ) {
            if (activeDetailId != null) {
                TitleDetailsScreen(
                    profile = profile,
                    canonicalMediaId = activeDetailId,
                    refreshSignal = refreshSignal,
                    alwaysChooseStream = alwaysChooseStream,
                    viewCache = viewCache,
                    onBack = { if (detailsStack.isNotEmpty()) detailsStack.removeAt(detailsStack.lastIndex) },
                    onPlay = { media, ep, eps -> requestPlay(media, ep, eps) },
                    onOpenVersions = { media, ep, eps -> playback.openStreamSelector(media, ep, eps) },
                    onOpenRelated = { relatedId -> detailsStack.add(relatedId) },
                    onToggleEpisodeWatched = { media, ep, watched ->
                        val mediaId = media.ref?.canonicalId ?: return@TitleDetailsScreen
                        val episodeId = ep.canonicalEpisodeId.takeIf { it.isNotBlank() } ?: return@TitleDetailsScreen
                        profile.markEpisodeWatched(
                            OfflineMutation.EpisodeProgress(
                                profileId = profile.profileId,
                                canonicalMediaId = mediaId,
                                canonicalEpisodeId = episodeId,
                                watched = watched,
                            ),
                        )
                        showToast(if (watched) "Marked watched" else "Marked unwatched")
                    },
                    onToast = ::showToast,
                )
            } else {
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
                            onOpenVersions = { media -> resumeFromCard(media, forceVersions = true) },
                            onSelectPlacement = { place ->
                                if (homePlacement != place) {
                                    val cachedPlace = viewCache.getHomeShelves(place)
                                    if (cachedPlace != null) {
                                        shelves = cachedPlace
                                        homeLoading = false
                                    } else {
                                        homeLoading = true
                                    }
                                }
                                homePlacement = place
                            },
                            onOpenDetails = { media -> media.ref?.canonicalId?.takeIf { it.isNotBlank() }?.let(detailsStack::add) },
                            onResume = { media -> resumeFromCard(media) },
                            onOpenSearch = { currentTab = TopDestination.SEARCH },
                            onRetry = { refreshSignal++ },
                        )
                    }
                    TopDestination.CALENDAR -> ScheduleScreen(
                        profile = profile,
                        viewCache = viewCache,
                        onOpenDetails = { mediaId -> detailsStack.add(mediaId) },
                    )
                    TopDestination.LIBRARY -> LibraryScreen(
                        profile = profile,
                        pendingOfflineMutations = queueStatus.pending,
                        refreshSignal = refreshSignal,
                        viewCache = viewCache,
                        onOpenDetails = { media -> media.ref?.canonicalId?.takeIf { it.isNotBlank() }?.let(detailsStack::add) },
                        onOpenSearch = { currentTab = TopDestination.SEARCH },
                        onToast = ::showToast,
                    )
                    TopDestination.SEARCH -> SearchScreen(
                        profile = profile,
                        onOpenDetails = { media -> media.ref?.canonicalId?.takeIf { it.isNotBlank() }?.let(detailsStack::add) },
                    )
                    TopDestination.PROFILE -> ProfileSettingsScreen(
                        profile = profile,
                        activeProfile = activeProfile,
                        allProfiles = allProfiles,
                        pendingOfflineMutations = queueStatus.pending,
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
                        onToast = ::showToast,
                    )
                }
            }
        }

        SuyoriToastBanner(
            message = toast,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 12.dp)
                .zIndex(20f),
        )
    }

    streamPicker?.let { picker ->
        StreamPickerOverlay(
            picker = picker,
            acquireState = acquireState,
            playback = playback,
            buildOnNaturalEnd = ::buildOnNaturalEnd,
            onDismiss = {
                playback.cancelAcquire()
                streamPicker = null
            },
        )
    }
}
