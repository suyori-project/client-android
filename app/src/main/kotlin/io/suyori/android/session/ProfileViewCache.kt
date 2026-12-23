package io.suyori.android.session

import io.suyori.core.AiringScheduleEntry
import io.suyori.core.CanonicalMedia
import io.suyori.core.GetMediaResponse
import io.suyori.core.MediaDomain
import io.suyori.core.RenderedShelf
import io.suyori.core.SyncConflict
import io.suyori.core.WatchStatus
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

data class ScrollPosition(
    val firstVisibleItemIndex: Int = 0,
    val firstVisibleItemScrollOffset: Int = 0,
)

/**
 * Per-profile in-memory view, detail, and scroll cache supporting stale-while-revalidate
 * navigation and instant back-navigation without skeleton flashes.
 *
 * Strictly isolated by `profileId`; callers clear entries on profile switch or sign-out.
 */
class ProfileViewCache(val profileId: String) {
    private val homeShelves = ConcurrentHashMap<String, List<RenderedShelf>>()
    private val mediaDetails = ConcurrentHashMap<String, GetMediaResponse>()
    private val libraryPages = ConcurrentHashMap<Pair<WatchStatus, MediaDomain?>, List<CanonicalMedia>>()
    private val scheduleEntries = ConcurrentHashMap<Pair<LocalDate, MediaDomain?>, List<AiringScheduleEntry>>()
    private val scrollPositions = ConcurrentHashMap<String, ScrollPosition>()
    @Volatile private var syncConflicts: List<SyncConflict>? = null

    fun getHomeShelves(placement: String): List<RenderedShelf>? = homeShelves[placement]
    fun putHomeShelves(placement: String, shelves: List<RenderedShelf>) {
        homeShelves[placement] = shelves
    }

    fun getMediaDetail(canonicalMediaId: String): GetMediaResponse? = mediaDetails[canonicalMediaId]
    fun putMediaDetail(canonicalMediaId: String, detail: GetMediaResponse) {
        mediaDetails[canonicalMediaId] = detail
    }

    fun getLibraryPage(status: WatchStatus, domain: MediaDomain?): List<CanonicalMedia>? =
        libraryPages[status to domain]
    fun putLibraryPage(status: WatchStatus, domain: MediaDomain?, items: List<CanonicalMedia>) {
        libraryPages[status to domain] = items
    }

    fun getSyncConflicts(): List<SyncConflict>? = syncConflicts
    fun putSyncConflicts(conflicts: List<SyncConflict>) {
        syncConflicts = conflicts
    }

    fun getScheduleWeek(weekStart: LocalDate, domain: MediaDomain?): List<AiringScheduleEntry>? =
        scheduleEntries[weekStart to domain]
    fun putScheduleWeek(weekStart: LocalDate, domain: MediaDomain?, entries: List<AiringScheduleEntry>) {
        scheduleEntries[weekStart to domain] = entries
    }

    fun getScrollPosition(key: String): ScrollPosition = scrollPositions[key] ?: ScrollPosition()
    fun putScrollPosition(key: String, position: ScrollPosition) {
        scrollPositions[key] = position
    }

    fun invalidateLibrary() {
        libraryPages.clear()
        homeShelves.clear()
        syncConflicts = null
    }

    fun clear() {
        homeShelves.clear()
        mediaDetails.clear()
        libraryPages.clear()
        scheduleEntries.clear()
        scrollPositions.clear()
        syncConflicts = null
    }
}

object ProfileViewCacheStore {
    private val caches = ConcurrentHashMap<String, ProfileViewCache>()

    fun forProfile(profileId: String): ProfileViewCache =
        caches.computeIfAbsent(profileId) { ProfileViewCache(it) }

    fun clearProfile(profileId: String) {
        caches.remove(profileId)?.clear()
    }

    fun clearAll() {
        caches.values.forEach(ProfileViewCache::clear)
        caches.clear()
    }
}
