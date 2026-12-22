package io.suyori.android.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import io.suyori.android.session.ProfileSync
import io.suyori.android.ui.components.SuyoriToastBanner
import io.suyori.android.ui.details.TitleDetailsScreen
import io.suyori.android.ui.home.HomeScreen
import io.suyori.android.ui.library.LibraryScreen
import io.suyori.android.ui.library.ProfileSettingsScreen
import io.suyori.android.ui.library.SearchScreen
import io.suyori.android.ui.player.PlayerScreen
import io.suyori.android.ui.schedule.ScheduleScreen
import io.suyori.android.ui.streams.StreamSelectorSheet
import io.suyori.android.ui.theme.SuyoriMotion
import io.suyori.core.AvailabilityState
import io.suyori.core.CanonicalMedia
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
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val queueStatus by profile.status.collectAsState()

    var currentTab by remember { mutableStateOf(TopDestination.HOME) }
    val detailsStack = remember { mutableStateListOf<String>() }
    var homePlacement by remember { mutableStateOf("home") }
    var shelves by remember { mutableStateOf<List<RenderedShelf>>(emptyList()) }
    var homeLoading by remember { mutableStateOf(true) }
    var homeError by remember { mutableStateOf<String?>(null) }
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
        profile.libraryChanges.collect { refreshSignal++ }
    }

    LaunchedEffect(homePlacement, refreshSignal) {
        homeLoading = shelves.isEmpty()
        homeError = null
        try {
            shelves = withContext(Dispatchers.IO) {
                profile.client.views.getLayout(GetLayoutRequest(profile.profileId, homePlacement, 20)).shelves
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            homeError = "Check your connection and try again."
        } finally {
            homeLoading = false
        }
    }

    fun requestPlay(media: CanonicalMedia, episode: EpisodeRef?, episodes: List<EpisodeMetadata> = emptyList()) {
        val alwaysChoose = activeProfile.playbackPreferences?.streamSelectionMode ==
            StreamSelectionMode.STREAM_SELECTION_MODE_ALWAYS_CHOOSE
        if (alwaysChoose) {
            playback.openStreamSelector(media, episode, episodes)
        } else {
            val currentIdx = episode?.let { ep ->
                episodes.indexOfFirst { it.episodeRef?.canonicalEpisodeId == ep.canonicalEpisodeId }
            } ?: -1
            val nextRef = if (currentIdx >= 0) episodes.getOrNull(currentIdx + 1)?.episodeRef else null
            playback.launch(
                media, episode, episodes,
                onNaturalEnd = if (nextRef != null && autoNextEnabled) {
                    { requestPlay(media, nextRef, episodes) }
                } else null,
            )
        }
    }

    fun resumeFromCard(media: CanonicalMedia) {
        val mediaId = media.ref?.canonicalId ?: return
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) { profile.client.media.getMedia(GetMediaRequest(profile.profileId, mediaId)) }
            }.onSuccess { detail ->
                val full = detail.media ?: media
                val watched = full.profileEntry?.watchedEpisodeIds?.toSet().orEmpty()
                val nextEp = detail.episodes.firstOrNull { ep ->
                    val eid = ep.episodeRef?.canonicalEpisodeId ?: return@firstOrNull false
                    eid !in watched
                } ?: detail.episodes.firstOrNull()
                requestPlay(full, nextEp?.episodeRef, detail.episodes)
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
            val subtitle = picker.episode?.let { "Episode ${it.episodeNumber}" } ?: picker.media.metadata?.releaseYear?.toString()
            StreamSelectorSheet(
                title = picker.media.primaryTitle(),
                subtitle = subtitle,
                options = picker.options,
                loading = picker.loading,
                activeOptionId = picker.activeOptionId,
                savedPositionSeconds = picker.savedPositionSeconds,
                acquiringOptionId = acquireState.optionId,
                acquiringProgress = acquireState.progress,
                onSelectOption = { opt, resume ->
                    val seekTo = if (resume) picker.savedPositionSeconds else 0.0
                    val needsAcquire = opt.availability == AvailabilityState.AVAILABILITY_STATE_UNCACHED_DOWNLOAD_REQUIRED
                    if (needsAcquire && opt.acquisitionAllowed) {
                        playback.startAcquireAndPlay(picker.media, picker.episode, picker.episodes, opt)
                    } else {
                        playback.launch(picker.media, picker.episode, picker.episodes, preferredOptionId = opt.optionId, initialSeekSeconds = seekTo)
                    }
                },
                onCancelAcquire = playback::cancelAcquire,
                onRefresh = {
                    playback.openStreamSelector(
                        picker.media, picker.episode, picker.episodes,
                        bypassCache = true,
                        savedPositionSeconds = picker.savedPositionSeconds,
                        activeOptionId = picker.activeOptionId,
                    )
                },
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
                        shelves = emptyList()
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
                    onBack = { if (detailsStack.isNotEmpty()) detailsStack.removeAt(detailsStack.lastIndex) },
                    onPlay = { media, ep, eps -> requestPlay(media, ep, eps) },
                    onOpenVersions = { media, ep, eps -> playback.openStreamSelector(media, ep, eps) },
                    onOpenRelated = { relatedId -> detailsStack.add(relatedId) },
                    onToggleEpisodeWatched = { media, ep, watched ->
                        val mediaId = media.ref?.canonicalId ?: return@TitleDetailsScreen
                        profile.save(
                            OfflineMutation.LibraryUpdate(
                                profileId = profile.profileId,
                                canonicalMediaId = mediaId,
                                progressCount = if (watched) ep.episodeNumber else (ep.episodeNumber - 1).coerceAtLeast(0),
                            ),
                        )
                        showToast(if (watched) "Marked watched" else "Marked unwatched")
                    },
                    onToast = ::showToast,
                )
            } else {
                when (currentTab) {
                    TopDestination.HOME, TopDestination.ANIME, TopDestination.SHOWS, TopDestination.MOVIES -> HomeScreen(
                        activePlacement = homePlacement,
                        shelves = shelves,
                        loading = homeLoading,
                        error = homeError,
                        onSelectPlacement = { place ->
                            if (homePlacement != place) shelves = emptyList()
                            homePlacement = place
                        },
                        onOpenDetails = { media -> media.ref?.canonicalId?.takeIf { it.isNotBlank() }?.let(detailsStack::add) },
                        onResume = ::resumeFromCard,
                        onOpenSearch = { currentTab = TopDestination.SEARCH },
                        onRetry = { refreshSignal++ },
                    )
                    TopDestination.CALENDAR -> ScheduleScreen(
                        profile = profile,
                        onOpenDetails = { mediaId -> detailsStack.add(mediaId) },
                    )
                    TopDestination.LIBRARY -> LibraryScreen(
                        profile = profile,
                        pendingOfflineMutations = queueStatus.pending,
                        refreshSignal = refreshSignal,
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
                        onSwitchProfile = onSwitchProfile,
                        onProfileUpdated = onProfileUpdated,
                        onSignOut = onSignOut,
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
        val subtitle = picker.episode?.let { "Episode ${it.episodeNumber}" } ?: picker.media.metadata?.releaseYear?.toString()
        StreamSelectorSheet(
            title = picker.media.primaryTitle(),
            subtitle = subtitle,
            options = picker.options,
            loading = picker.loading,
            activeOptionId = picker.activeOptionId,
            savedPositionSeconds = picker.savedPositionSeconds,
            acquiringOptionId = acquireState.optionId,
            acquiringProgress = acquireState.progress,
            onSelectOption = { opt, resume ->
                val seekTo = if (resume) picker.savedPositionSeconds else 0.0
                val needsAcquire = opt.availability == AvailabilityState.AVAILABILITY_STATE_UNCACHED_DOWNLOAD_REQUIRED
                if (needsAcquire && opt.acquisitionAllowed) {
                    playback.startAcquireAndPlay(picker.media, picker.episode, picker.episodes, opt)
                } else {
                    playback.launch(picker.media, picker.episode, picker.episodes, preferredOptionId = opt.optionId, initialSeekSeconds = seekTo)
                }
            },
            onCancelAcquire = playback::cancelAcquire,
            onRefresh = {
                playback.openStreamSelector(
                    picker.media, picker.episode, picker.episodes,
                    bypassCache = true,
                    savedPositionSeconds = picker.savedPositionSeconds,
                    activeOptionId = picker.activeOptionId,
                )
            },
            onDismiss = {
                playback.cancelAcquire()
                streamPicker = null
            },
        )
    }
}
