package io.suyori.android.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.ProfileViewCache
import io.suyori.android.session.ScrollPosition
import io.suyori.android.ui.components.ErrorRetryState
import io.suyori.android.ui.components.FrostedIconButton
import io.suyori.android.ui.components.TitleDetailsLoadingSkeleton
import io.suyori.android.ui.components.rememberDelayedLoading
import io.suyori.android.ui.library.LibraryEditorSheet
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.core.AnimeFormat
import io.suyori.core.CanonicalMedia
import io.suyori.core.CanonicalMediaRelation
import io.suyori.core.DeleteLibraryEntryRequest
import io.suyori.core.EpisodeMetadata
import io.suyori.core.EpisodeRef
import io.suyori.core.GetMediaRequest
import io.suyori.core.MediaDomain
import io.suyori.core.OfflineMutation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Separated Title Details screen.
 * Surface contract: calls ONLY `MediaService.GetMedia` on open — never `ResolvePlayback`.
 */
@Composable
fun TitleDetailsScreen(
    profile: ProfileSync,
    canonicalMediaId: String,
    refreshSignal: Int,
    onBack: () -> Unit,
    onPlay: (CanonicalMedia, EpisodeRef?, List<EpisodeMetadata>) -> Unit,
    onOpenVersions: (CanonicalMedia, EpisodeRef?, List<EpisodeMetadata>) -> Unit,
    onOpenRelated: (String) -> Unit,
    onToggleEpisodeWatched: (CanonicalMedia, EpisodeRef, Boolean) -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier,
    alwaysChooseStream: Boolean = false,
    viewCache: ProfileViewCache? = null,
) {
    val formFactor = LocalSuyoriFormFactor.current
    val scope = rememberCoroutineScope()
    val cached = remember(canonicalMediaId, viewCache) { viewCache?.getMediaDetail(canonicalMediaId) }
    var media by remember(canonicalMediaId) { mutableStateOf(cached?.media) }
    var episodes by remember(canonicalMediaId) { mutableStateOf(cached?.episodes.orEmpty()) }
    var relations by remember(canonicalMediaId) { mutableStateOf(cached?.relations.orEmpty()) }
    var loading by remember(canonicalMediaId) { mutableStateOf(cached == null) }
    var error by remember(canonicalMediaId) { mutableStateOf<String?>(null) }
    var retryToken by remember { mutableIntStateOf(0) }
    var requestGen by remember { mutableIntStateOf(0) }
    var showEditor by remember { mutableStateOf(false) }
    var expandSynopsis by remember(canonicalMediaId) { mutableStateOf(false) }
    val primaryFocus = remember { FocusRequester() }
    val initialScroll = remember(canonicalMediaId, viewCache) {
        viewCache?.getScrollPosition("detail:$canonicalMediaId") ?: ScrollPosition()
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialScroll.firstVisibleItemIndex,
        initialFirstVisibleItemScrollOffset = initialScroll.firstVisibleItemScrollOffset,
    )

    DisposableEffect(canonicalMediaId, viewCache) {
        onDispose {
            viewCache?.putScrollPosition(
                "detail:$canonicalMediaId",
                ScrollPosition(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset),
            )
        }
    }

    LaunchedEffect(canonicalMediaId, refreshSignal, retryToken) {
        val gen = ++requestGen
        loading = media == null
        error = null
        try {
            val detail = withContext(Dispatchers.IO) {
                profile.client.media.getMedia(GetMediaRequest(profile.profileId, canonicalMediaId))
            }
            if (gen != requestGen) return@LaunchedEffect
            viewCache?.putMediaDetail(canonicalMediaId, detail)
            media = detail.media
            episodes = detail.episodes
            relations = detail.relations
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (gen == requestGen && media == null) {
                error = "Check your connection and try again."
            }
        } finally {
            if (gen == requestGen) loading = false
        }
    }

    LaunchedEffect(formFactor.isTv, media?.ref?.canonicalId) {
        if (formFactor.isTv && media != null) {
            runCatching { primaryFocus.requestFocus() }
        }
    }

    TitleDetailsContent(
        media = media,
        episodes = episodes,
        relations = relations,
        loading = loading,
        error = error,
        expandSynopsis = expandSynopsis,
        primaryFocusRequester = if (formFactor.isTv) primaryFocus else null,
        alwaysChooseStream = alwaysChooseStream,
        listState = listState,
        onBack = onBack,
        onRetry = { retryToken++ },
        onToggleSynopsis = { expandSynopsis = !expandSynopsis },
        onPlay = { m, ep -> onPlay(m, ep, episodes) },
        onOpenVersions = { m, ep -> onOpenVersions(m, ep, episodes) },
        onEditLibrary = { showEditor = true },
        onOpenRelated = onOpenRelated,
        onToggleEpisodeWatched = onToggleEpisodeWatched,
        modifier = modifier,
    )

    val currentMedia = media
    if (showEditor && currentMedia != null) {
        LibraryEditorSheet(
            media = currentMedia,
            onSave = { status, progress, score, rewatch, notes, isPrivate ->
                profile.save(
                    OfflineMutation.LibraryUpdate(
                        profileId = profile.profileId,
                        canonicalMediaId = canonicalMediaId,
                        status = status,
                        progressCount = progress,
                        scoreNormalized = score,
                        rewatchCount = rewatch,
                        notes = notes,
                        isPrivate = isPrivate,
                    ),
                )
                showEditor = false
                onToast("Saved to ${status.displayLabel}")
            },
            onRemove = {
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            profile.client.library.deleteLibraryEntry(
                                DeleteLibraryEntryRequest(profile.profileId, canonicalMediaId),
                            )
                        }
                    }.onSuccess {
                        showEditor = false
                        onToast("Removed from library")
                        retryToken++
                    }
                }
            },
            onDismiss = { showEditor = false },
        )
    }
}

@Composable
internal fun TitleDetailsContent(
    media: CanonicalMedia?,
    episodes: List<EpisodeMetadata>,
    relations: List<CanonicalMediaRelation>,
    loading: Boolean,
    error: String?,
    expandSynopsis: Boolean,
    primaryFocusRequester: FocusRequester?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onToggleSynopsis: () -> Unit,
    onPlay: (CanonicalMedia, EpisodeRef?) -> Unit,
    onOpenVersions: (CanonicalMedia, EpisodeRef?) -> Unit,
    onEditLibrary: () -> Unit,
    onOpenRelated: (String) -> Unit,
    onToggleEpisodeWatched: (CanonicalMedia, EpisodeRef, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    alwaysChooseStream: Boolean = false,
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
) {
    val formFactor = LocalSuyoriFormFactor.current
    val showSkeleton = rememberDelayedLoading(loading && media == null)
    Box(modifier = modifier.fillMaxSize().background(SuyoriPalette.CanvasBase)) {
        when {
            showSkeleton && media == null -> TitleDetailsLoadingSkeleton(
                isTv = formFactor.isTv,
                isCompactPhone = formFactor.isCompactPhone,
            )
            loading && media == null -> Box(Modifier.fillMaxSize())
            error != null && media == null -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                ErrorRetryState(
                    title = "Couldn't load this title",
                    message = error,
                    onRetry = onRetry,
                )
            }
            media != null -> {
                val domain = media.ref?.domain ?: media.metadata?.domain ?: MediaDomain.MEDIA_DOMAIN_UNSPECIFIED
                val watchedIds = media.profileEntry?.watchedEpisodeIds?.toSet().orEmpty()
                val nextEp = episodes.firstOrNull { ep ->
                    val epId = ep.episodeRef?.canonicalEpisodeId ?: return@firstOrNull false
                    epId !in watchedIds
                } ?: episodes.firstOrNull()
                val isStandaloneMovie = (domain == MediaDomain.MEDIA_DOMAIN_MOVIE ||
                    media.metadata?.animeFormat == AnimeFormat.ANIME_FORMAT_MOVIE) && episodes.size <= 1

                val primaryLabel = when {
                    isStandaloneMovie -> if ((media.profileEntry?.progressCount ?: 0) > 0) "Resume" else "Play"
                    nextEp != null && watchedIds.isNotEmpty() -> {
                        val s = nextEp.episodeRef?.seasonNumber?.let { "S%02d".format(it) }.orEmpty()
                        val e = nextEp.episodeRef?.episodeNumber ?: 1
                        if (s.isNotEmpty()) "Resume ${s}E%02d".format(e) else "Resume Ep $e"
                    }
                    else -> "Play Episode 1"
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 48.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    item(key = "hero") {
                        TitleHeroHeader(
                            media = media,
                            domain = domain,
                            primaryLabel = primaryLabel,
                            expandSynopsis = expandSynopsis,
                            onToggleSynopsis = onToggleSynopsis,
                            onPrimaryClick = {
                                if (alwaysChooseStream) {
                                    onOpenVersions(media, nextEp?.episodeRef)
                                } else {
                                    onPlay(media, nextEp?.episodeRef)
                                }
                            },
                            onOpenVersions = { onOpenVersions(media, nextEp?.episodeRef) },
                            onEditLibrary = onEditLibrary,
                            primaryFocusRequester = primaryFocusRequester,
                            alwaysChooseStream = alwaysChooseStream,
                        )
                    }

                    if (!isStandaloneMovie && episodes.isNotEmpty()) {
                        item(key = "episodes") {
                            EpisodeSection(
                                episodes = episodes,
                                domain = domain,
                                fallbackBackdropUrl = media.backdropUrl() ?: media.posterUrl(),
                                watchedIds = watchedIds,
                                nextEpisodeId = nextEp?.episodeRef?.canonicalEpisodeId,
                                onPlayEpisode = { ep ->
                                    if (alwaysChooseStream) onOpenVersions(media, ep) else onPlay(media, ep)
                                },
                                onOpenVersions = { ep -> onOpenVersions(media, ep) },
                                onToggleWatched = { ep, watched -> onToggleEpisodeWatched(media, ep, watched) },
                                alwaysChooseStream = alwaysChooseStream,
                                modifier = Modifier.padding(horizontal = if (formFactor.isTv) 32.dp else 16.dp),
                            )
                        }
                    }

                    if (relations.isNotEmpty()) {
                        item(key = "relations") {
                            RelationsRail(
                                relations = relations,
                                onOpenRelated = onOpenRelated,
                                horizontalPad = if (formFactor.isTv) 32.dp else 16.dp,
                            )
                        }
                    }
                }
            }
        }

        FrostedIconButton(
            icon = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 16.dp, top = 12.dp),
        )
    }
}
