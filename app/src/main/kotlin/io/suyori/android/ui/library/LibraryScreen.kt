package io.suyori.android.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.ProfileViewCache
import io.suyori.android.session.ScrollPosition
import io.suyori.android.ui.components.EmptyState
import io.suyori.android.ui.components.ErrorRetryState
import io.suyori.android.ui.components.FilterPillRow
import io.suyori.android.ui.components.FrostedIconButton
import io.suyori.android.ui.components.LibraryGridSkeleton
import io.suyori.android.ui.components.PosterCard
import io.suyori.android.ui.components.SuyoriSpinner
import io.suyori.android.ui.components.rememberDelayedLoading
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriBadges
import io.suyori.android.ui.theme.SuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriSpacing
import io.suyori.android.ui.theme.suyoriRingFocus
import io.suyori.android.ui.theme.tabular
import io.suyori.core.CanonicalMedia
import io.suyori.core.ConflictPolicy
import io.suyori.core.DeleteLibraryEntryRequest
import io.suyori.core.ListLibraryEntriesRequest
import io.suyori.core.ListSyncConflictsRequest
import io.suyori.core.MediaDomain
import io.suyori.core.OfflineMutation
import io.suyori.core.PageRequest
import io.suyori.core.ResolveSyncConflictRequest
import io.suyori.core.SyncConflict
import io.suyori.core.TriggerLibrarySyncRequest
import io.suyori.core.WatchStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val LIBRARY_DOMAINS: List<Pair<MediaDomain?, String>> = listOf(
    null to "All",
    MediaDomain.MEDIA_DOMAIN_ANIME to "Anime",
    MediaDomain.MEDIA_DOMAIN_SHOW to "Shows",
    MediaDomain.MEDIA_DOMAIN_MOVIE to "Movies",
)

/**
 * 6-status borderless 2:3 poster grid preserving Watching, Rewatching, Paused, Completed,
 * Plan to Watch, and Dropped. Sync conflicts appear ONLY when unresolved conflicts exist.
 */
@Composable
fun LibraryScreen(
    profile: ProfileSync,
    pendingOfflineMutations: Int,
    refreshSignal: Int,
    onOpenDetails: (CanonicalMedia) -> Unit,
    onOpenSearch: () -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewCache: ProfileViewCache? = null,
) {
    val scope = rememberCoroutineScope()
    var selectedStatus by remember { mutableStateOf(WatchStatus.WATCH_STATUS_WATCHING) }
    var selectedDomain by remember { mutableStateOf<MediaDomain?>(null) }
    val initialCached = remember(selectedStatus, selectedDomain, viewCache) {
        viewCache?.getLibraryPage(selectedStatus, selectedDomain)
    }
    var items by remember { mutableStateOf(initialCached.orEmpty()) }
    var conflicts by remember { mutableStateOf(viewCache?.getSyncConflicts().orEmpty()) }
    var showConflictsSheet by remember { mutableStateOf(false) }
    var editingMedia by remember { mutableStateOf<CanonicalMedia?>(null) }
    var loading by remember { mutableStateOf(initialCached == null) }
    var syncing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var localRefresh by remember { mutableIntStateOf(0) }
    var requestGen by remember { mutableIntStateOf(0) }
    val scrollKey = "library:${selectedStatus.name}:${selectedDomain?.name ?: "ALL"}"
    val gridState = key(scrollKey) {
        val initialScroll = remember(scrollKey, viewCache) {
            viewCache?.getScrollPosition(scrollKey) ?: ScrollPosition()
        }
        rememberLazyGridState(
            initialFirstVisibleItemIndex = initialScroll.firstVisibleItemIndex,
            initialFirstVisibleItemScrollOffset = initialScroll.firstVisibleItemScrollOffset,
        )
    }

    DisposableEffect(scrollKey, viewCache, gridState) {
        onDispose {
            viewCache?.putScrollPosition(
                scrollKey,
                ScrollPosition(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset),
            )
        }
    }

    LaunchedEffect(selectedStatus, selectedDomain, refreshSignal, localRefresh) {
        val gen = ++requestGen
        val cachedPage = viewCache?.getLibraryPage(selectedStatus, selectedDomain)
        if (cachedPage != null) {
            items = cachedPage
            loading = false
        } else {
            // Keep stale items visible during <150ms revalidation to avoid blanking flashes.
            loading = true
        }
        error = null
        try {
            val resp = withContext(Dispatchers.IO) {
                profile.client.library.listLibraryEntries(
                    ListLibraryEntriesRequest(
                        profileId = profile.profileId,
                        domain = selectedDomain,
                        statuses = listOf(selectedStatus),
                        page = PageRequest(pageSize = 60),
                        includeMedia = true,
                    ),
                )
            }
            if (gen != requestGen) return@LaunchedEffect
            val loaded = if (resp.media.isNotEmpty()) {
                resp.media
            } else {
                resp.entries.map { entry -> CanonicalMedia(ref = entry.media, profileEntry = entry) }
            }
            viewCache?.putLibraryPage(selectedStatus, selectedDomain, loaded)
            items = loaded
            val fetchedConflicts = runCatching {
                withContext(Dispatchers.IO) {
                    profile.client.library.listSyncConflicts(ListSyncConflictsRequest(profile.profileId)).conflicts
                }
            }.getOrNull()
            if (gen == requestGen && fetchedConflicts != null) {
                viewCache?.putSyncConflicts(fetchedConflicts)
                conflicts = fetchedConflicts
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (gen == requestGen && (cachedPage == null || items.isEmpty())) {
                items = emptyList()
                error = "Check your connection and try again."
            }
        } finally {
            if (gen == requestGen) loading = false
        }
    }

    LibraryScreenContent(
        selectedStatus = selectedStatus,
        selectedDomain = selectedDomain,
        items = items,
        conflictCount = conflicts.size,
        pendingOfflineMutations = pendingOfflineMutations,
        loading = loading,
        syncing = syncing,
        error = error,
        gridState = gridState,
        onSelectStatus = { selectedStatus = it },
        onSelectDomain = { selectedDomain = it },
        onOpenConflicts = { showConflictsSheet = true },
        onRetryPending = { profile.retry() },
        onSync = {
            syncing = true
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        profile.client.library.triggerLibrarySync(TriggerLibrarySyncRequest(profile.profileId))
                    }
                }.onSuccess {
                    onToast("Library synced")
                    localRefresh++
                }.onFailure {
                    onToast("Couldn't sync right now")
                }
                syncing = false
            }
        },
        onRetry = { localRefresh++ },
        onOpenDetails = onOpenDetails,
        onEditMedia = { editingMedia = it },
        onOpenSearch = onOpenSearch,
        modifier = modifier,
    )

    if (showConflictsSheet) {
        SyncConflictsSheet(
            conflicts = conflicts,
            onResolve = { conflict, keepMine ->
                scope.launch {
                    val policy = if (keepMine) ConflictPolicy.CONFLICT_POLICY_PREFER_LOCAL else ConflictPolicy.CONFLICT_POLICY_PREFER_REMOTE
                    runCatching {
                        withContext(Dispatchers.IO) {
                            profile.client.library.resolveSyncConflict(
                                ResolveSyncConflictRequest(conflict.conflictId, policy, profile.profileId),
                            )
                        }
                    }.onSuccess {
                        conflicts = conflicts.filterNot { it.conflictId == conflict.conflictId }
                        localRefresh++
                        onToast("Conflict resolved")
                    }.onFailure {
                        onToast("Couldn't resolve conflict")
                    }
                }
            },
            onDismiss = { showConflictsSheet = false },
        )
    }

    editingMedia?.let { media ->
        LibraryEditorSheet(
            media = media,
            onSave = { status, progress, score, rewatchCount, notes, isPrivate ->
                val mediaId = media.ref?.canonicalId ?: return@LibraryEditorSheet
                profile.save(
                    OfflineMutation.LibraryUpdate(
                        profileId = profile.profileId,
                        canonicalMediaId = mediaId,
                        status = status,
                        progressCount = progress,
                        scoreNormalized = score,
                        rewatchCount = rewatchCount,
                        notes = notes,
                        isPrivate = isPrivate,
                    ),
                )
                editingMedia = null
                onToast("Saved to ${status.displayLabel}")
                localRefresh++
            },
            onRemove = {
                val mediaId = media.ref?.canonicalId ?: return@LibraryEditorSheet
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            profile.client.library.deleteLibraryEntry(
                                DeleteLibraryEntryRequest(profile.profileId, mediaId),
                            )
                        }
                    }.onSuccess {
                        editingMedia = null
                        onToast("Removed from library")
                        localRefresh++
                    }.onFailure {
                        onToast("Couldn't remove title")
                    }
                }
            },
            onDismiss = { editingMedia = null },
        )
    }
}

@Composable
internal fun LibraryScreenContent(
    selectedStatus: WatchStatus,
    selectedDomain: MediaDomain?,
    items: List<CanonicalMedia>,
    conflictCount: Int,
    pendingOfflineMutations: Int,
    loading: Boolean,
    syncing: Boolean,
    error: String?,
    onSelectStatus: (WatchStatus) -> Unit,
    onSelectDomain: (MediaDomain?) -> Unit,
    onOpenConflicts: () -> Unit,
    onRetryPending: () -> Unit,
    onSync: () -> Unit,
    onRetry: () -> Unit,
    onOpenDetails: (CanonicalMedia) -> Unit,
    onEditMedia: (CanonicalMedia) -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState = rememberLazyGridState(),
) {
    val formFactor = LocalSuyoriFormFactor.current
    val showSkeleton = rememberDelayedLoading(loading && items.isEmpty())
    val columns = when (formFactor) {
        SuyoriFormFactor.PhoneCompact -> 3
        SuyoriFormFactor.TabletMedium -> 4
        SuyoriFormFactor.TabletExpanded -> 6
        SuyoriFormFactor.Tv -> 6
    }
    val horizontalPad = if (formFactor.isTv) 32.dp else 16.dp
    val gridSpacing = if (formFactor.isTv) 18.dp else 12.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(horizontal = horizontalPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Library", style = MaterialTheme.typography.headlineSmall, color = SuyoriPalette.TextPrimary)
                if (conflictCount > 0) {
                    Row(
                        modifier = Modifier
                            .suyoriRingFocus(shape = RoundedCornerShape(SuyoriRadii.Full))
                            .clip(RoundedCornerShape(SuyoriRadii.Full))
                            .background(SuyoriBadges.Filler.background)
                            .border(1.dp, SuyoriBadges.Filler.border, RoundedCornerShape(SuyoriRadii.Full))
                            .clickable(onClick = onOpenConflicts)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = SuyoriBadges.Filler.foreground,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "$conflictCount ${if (conflictCount == 1) "conflict" else "conflicts"}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = SuyoriBadges.Filler.foreground,
                        )
                    }
                }
                if (pendingOfflineMutations > 0) {
                    Text(
                        text = "$pendingOfflineMutations waiting to sync",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = SuyoriPalette.TextTertiary,
                        modifier = Modifier.clickable(onClick = onRetryPending),
                    )
                }
            }

            if (syncing) {
                SuyoriSpinner(size = 22.dp)
            } else {
                FrostedIconButton(
                    icon = Icons.Outlined.Sync,
                    contentDescription = "Sync library",
                    onClick = onSync,
                )
            }
        }

        FilterPillRow(
            items = WatchStatus.NATIVE_STATUSES,
            selected = selectedStatus,
            labelOf = { it.displayLabel },
            onSelect = onSelectStatus,
            contentPadding = PaddingValues(horizontal = horizontalPad),
        )

        FilterPillRow(
            items = LIBRARY_DOMAINS.map { it.first },
            selected = selectedDomain,
            labelOf = { dom -> LIBRARY_DOMAINS.firstOrNull { it.first == dom }?.second ?: "All" },
            onSelect = onSelectDomain,
            contentPadding = PaddingValues(horizontal = horizontalPad),
        )

        when {
            error != null -> ErrorRetryState(
                title = "Couldn't load your library",
                message = error,
                onRetry = onRetry,
            )
            showSkeleton && items.isEmpty() -> LibraryGridSkeleton(
                columns = columns,
                horizontalPad = horizontalPad,
                spacing = gridSpacing,
            )
            loading && items.isEmpty() -> Box(Modifier.fillMaxSize())
            !loading && items.isEmpty() -> EmptyState(
                icon = Icons.Outlined.Bookmarks,
                title = "Nothing in ${selectedStatus.displayLabel}",
                guidance = "Titles you add or watch with this status will show up here.",
                actionLabel = "Search titles",
                onAction = onOpenSearch,
            )
            else -> LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(columns),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(gridSpacing),
                verticalArrangement = Arrangement.spacedBy(if (formFactor.isTv) 20.dp else 16.dp),
                contentPadding = PaddingValues(
                    start = horizontalPad,
                    end = horizontalPad,
                    top = 6.dp,
                    bottom = if (formFactor.usesLeftRail) 40.dp else SuyoriSpacing.BottomScrollPaddingMobile,
                ),
            ) {
                items(items, key = { it.ref?.canonicalId ?: it.primaryTitle() }) { media ->
                    PosterCard(
                        media = media,
                        onClick = { onOpenDetails(media) },
                        onLongClick = { onEditMedia(media) },
                        showProgressBar = true,
                        showScoreBadge = true,
                    )
                }
            }
        }
    }
}
