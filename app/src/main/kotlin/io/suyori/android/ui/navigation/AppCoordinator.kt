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
import androidx.compose.runtime.rememberUpdatedState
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
import io.suyori.android.ui.auth.OidcCallback
import io.suyori.android.ui.components.SuyoriToastBanner
import io.suyori.android.ui.theme.SuyoriMotion
import io.suyori.core.CanonicalMedia
import io.suyori.core.ClientCapabilities
import io.suyori.core.EpisodeMetadata
import io.suyori.core.EpisodeRef
import io.suyori.core.GetLayoutRequest
import io.suyori.core.GetMediaRequest
import io.suyori.core.PlaybackPreferences
import io.suyori.core.Profile
import io.suyori.core.StreamSelectionMode
import io.suyori.core.UpdatePlaybackPreferencesRequest
import io.suyori.core.nextUnwatchedEpisode
import io.suyori.core.resolveInitialSeekSeconds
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
    var autoSkipIntro by remember(activeProfile.profileId, activeProfile.playbackPreferences?.autoSkipIntro) {
        mutableStateOf(activeProfile.playbackPreferences?.autoSkipIntro == true)
    }
    var autoSkipOutro by remember(activeProfile.profileId, activeProfile.playbackPreferences?.autoSkipOutro) {
        mutableStateOf(activeProfile.playbackPreferences?.autoSkipOutro == true)
    }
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

    fun persistAutoSkipPrefs(skipIntro: Boolean, skipOutro: Boolean) {
        val next = (activeProfile.playbackPreferences ?: PlaybackPreferences()).copy(autoSkipIntro = skipIntro, autoSkipOutro = skipOutro)
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    profile.client.profiles.updatePlaybackPreferences(UpdatePlaybackPreferencesRequest(profile.profileId, next))
                }
            }.onSuccess { it.profile?.let(onProfileUpdated) }
        }
    }

    fun savedResumeSeconds(media: CanonicalMedia, episode: EpisodeRef?): Double {
        val mediaId = media.ref?.canonicalId.orEmpty()
        val detailProgress = viewCache.getMediaDetail(mediaId)?.episodeProgress.orEmpty()
        return resolveInitialSeekSeconds(media, episode?.canonicalEpisodeId, detailProgress)
    }

    val latestPlaybackPreferences = rememberUpdatedState(activeProfile.playbackPreferences)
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
            onPlaybackError = { message ->
                activePlayer = activePlayer?.copy(playbackError = message, retrying = false)
            },
            capabilitiesProvider = capabilitiesProvider,
            playbackPreferencesProvider = { latestPlaybackPreferences.value },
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
        val resumeSeconds = savedResumeSeconds(media, episode)
        val alwaysChoose = activeProfile.playbackPreferences?.streamSelectionMode ==
            StreamSelectionMode.STREAM_SELECTION_MODE_ALWAYS_CHOOSE
        if (alwaysChoose) {
            playback.openStreamSelector(media, episode, episodes, savedPositionSeconds = resumeSeconds)
        } else {
            playback.launch(
                media,
                episode,
                episodes,
                initialSeekSeconds = resumeSeconds,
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
                val nextEp = nextUnwatchedEpisode(detail.episodes, full.profileEntry)
                val resumeSeconds = resolveInitialSeekSeconds(full, nextEp?.episodeRef?.canonicalEpisodeId, detail.episodeProgress)
                if (forceVersions) {
                    playback.openStreamSelector(full, nextEp?.episodeRef, detail.episodes, savedPositionSeconds = resumeSeconds)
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
        ActivePlayerHost(
            playing = playing,
            autoNextEnabled = autoNextEnabled,
            autoSkipIntroEnabled = autoSkipIntro,
            autoSkipOutroEnabled = autoSkipOutro,
            toastMessage = toast,
            streamPicker = streamPicker,
            acquireState = acquireState,
            playback = playback,
            buildOnNaturalEnd = ::buildOnNaturalEnd,
            onAutoNextChange = { autoNextEnabled = it },
            onAutoSkipIntroChange = { enabled ->
                autoSkipIntro = enabled
                persistAutoSkipPrefs(enabled, autoSkipOutro)
            },
            onAutoSkipOutroChange = { enabled ->
                autoSkipOutro = enabled
                persistAutoSkipPrefs(autoSkipIntro, enabled)
            },
            onPlayNextEpisode = { nextRef -> requestPlay(playing.media, nextRef, playing.episodes) },
            onRetryPlayback = {
                val current = activePlayer ?: return@ActivePlayerHost
                if (current.retrying) return@ActivePlayerHost
                activePlayer = current.copy(retrying = true)
                val continuation = current.engine.currentContinuation()
                val seekSeconds = continuation.positionSeconds.takeIf { it > 0.0 } ?: current.engine.initialSeekSeconds
                playback.launch(
                    media = current.media,
                    episode = current.episode,
                    episodes = current.episodes,
                    preferredOptionId = current.engine.resolved.selectedOptionId.takeIf { it.isNotBlank() },
                    initialSeekSeconds = seekSeconds,
                    initialContinuation = continuation,
                    onNaturalEnd = buildOnNaturalEnd(current.media, current.episode, current.episodes),
                )
            },
            onDismissStreamPicker = {
                playback.cancelAcquire()
                streamPicker = null
            },
            onBack = { releasePlayer() },
        )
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
                CoordinatorDetailHost(
                    profile = profile,
                    canonicalMediaId = activeDetailId,
                    refreshSignal = refreshSignal,
                    alwaysChooseStream = alwaysChooseStream,
                    viewCache = viewCache,
                    onBack = { if (detailsStack.isNotEmpty()) detailsStack.removeAt(detailsStack.lastIndex) },
                    onPlay = { media, ep, eps -> requestPlay(media, ep, eps) },
                    onOpenVersions = { media, ep, eps ->
                        playback.openStreamSelector(media, ep, eps, savedPositionSeconds = savedResumeSeconds(media, ep))
                    },
                    onOpenRelated = { relatedId -> detailsStack.add(relatedId) },
                    onToast = ::showToast,
                )
            } else {
                CoordinatorTabHost(
                    currentTab = currentTab,
                    homePlacement = homePlacement,
                    shelves = shelves,
                    homeLoading = homeLoading,
                    homeError = homeError,
                    alwaysChooseStream = alwaysChooseStream,
                    profile = profile,
                    activeProfile = activeProfile,
                    allProfiles = allProfiles,
                    pendingOfflineMutations = queueStatus.pending,
                    refreshSignal = refreshSignal,
                    viewCache = viewCache,
                    callback = callback,
                    consumeCallback = consumeCallback,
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
                    onOpenDetails = { mediaId -> detailsStack.add(mediaId) },
                    onResumeCard = { media -> resumeFromCard(media) },
                    onOpenVersionsCard = { media -> resumeFromCard(media, forceVersions = true) },
                    onOpenSearch = { currentTab = TopDestination.SEARCH },
                    onRetryHome = { refreshSignal++ },
                    onSwitchProfile = onSwitchProfile,
                    onProfileUpdated = onProfileUpdated,
                    onSignOut = onSignOut,
                    onToast = ::showToast,
                )
            }
        }

        SuyoriToastBanner(
            message = toast,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 12.dp).zIndex(20f),
        )
    }

    streamPicker?.let { picker ->
        StreamPickerOverlay(
            picker = picker,
            acquireState = acquireState,
            playback = playback,
            buildOnNaturalEnd = ::buildOnNaturalEnd,
            onDismiss = { playback.cancelAcquire(); streamPicker = null },
        )
    }
}
