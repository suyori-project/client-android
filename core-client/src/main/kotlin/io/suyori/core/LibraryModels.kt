package io.suyori.core

import kotlinx.serialization.Serializable

// ---------------------------------------------------------------------------
// 3. LibraryService & 4. MediaService
// ---------------------------------------------------------------------------

@Serializable
data class LibraryEntry(
    val profileId: String = "",
    val media: CanonicalRef? = null,
    val status: WatchStatus = WatchStatus.WATCH_STATUS_UNSPECIFIED,
    val progressCount: Int = 0,
    val watchedEpisodeIds: List<String> = emptyList(),
    val rewatchCount: Int = 0,
    val scoreNormalized: Int? = null,
    val startedAt: String? = null,
    val completedAt: String? = null,
    val updatedAt: String? = null,
    val notes: String = "",
    val isPrivate: Boolean = false,
    val customLists: List<String> = emptyList(),
)

@Serializable
data class GetLibraryEntryRequest(
    val profileId: String,
    val canonicalMediaId: String,
)

@Serializable
data class GetLibraryEntryResponse(
    val entry: LibraryEntry? = null,
)

@Serializable
data class ListLibraryEntriesRequest(
    val profileId: String,
    val domain: MediaDomain? = null,
    val statuses: List<WatchStatus> = emptyList(),
    val page: PageRequest? = null,
)

@Serializable
data class ListLibraryEntriesResponse(
    val entries: List<LibraryEntry> = emptyList(),
    val page: PageResponse? = null,
)

@Serializable
data class UpdateLibraryEntryRequest(
    val profileId: String,
    val canonicalMediaId: String,
    val status: WatchStatus? = null,
    val scoreNormalized: Int? = null,
    val rewatchCount: Int? = null,
    val notes: String? = null,
    val isPrivate: Boolean? = null,
    val customLists: List<String> = emptyList(),
    val idempotencyKey: String,
    val progressCount: Int? = null,
    val updateMask: String? = null,
)

@Serializable
data class UpdateLibraryEntryResponse(
    val entry: LibraryEntry? = null,
)

@Serializable
data class MarkEpisodeWatchedRequest(
    val profileId: String,
    val canonicalMediaId: String,
    val canonicalEpisodeId: String,
    val watched: Boolean = false,
    val watchedAt: String? = null,
    val positionSeconds: Double? = null,
    val durationSeconds: Double? = null,
    val idempotencyKey: String,
)

@Serializable
data class MarkEpisodeWatchedResponse(
    val entry: LibraryEntry? = null,
)

@Serializable
data class ResolveSyncConflictRequest(
    val conflictId: String,
    val resolution: ConflictPolicy,
)

@Serializable
data class ResolveSyncConflictResponse(
    val entry: LibraryEntry? = null,
)

@Serializable
data class MediaMetadata(
    val domain: MediaDomain = MediaDomain.MEDIA_DOMAIN_UNSPECIFIED,
    val externalIds: List<ExternalId> = emptyList(),
    val animeFormat: AnimeFormat = AnimeFormat.ANIME_FORMAT_UNSPECIFIED,
    val releaseStatus: ReleaseStatus = ReleaseStatus.RELEASE_STATUS_UNSPECIFIED,
    val titles: List<LocalizedText> = emptyList(),
    val synopses: List<LocalizedText> = emptyList(),
    val releaseYear: Int? = null,
    val totalEpisodes: Int? = null,
    val runtimeSeconds: Int? = null,
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val studios: List<String> = emptyList(),
    val communityScore: Float? = null,
    val artwork: List<Artwork> = emptyList(),
    val isAdult: Boolean = false,
)

@Serializable
data class EpisodeMetadata(
    val episodeRef: EpisodeRef? = null,
    val titles: List<LocalizedText> = emptyList(),
    val synopses: List<LocalizedText> = emptyList(),
    val airedAt: String? = null,
    val runtimeSeconds: Int? = null,
    val artwork: List<Artwork> = emptyList(),
)

@Serializable
data class CanonicalMedia(
    val ref: CanonicalRef? = null,
    val metadata: MediaMetadata? = null,
    val profileEntry: LibraryEntry? = null,
) {
    fun primaryTitle(): String =
        metadata?.titles?.firstOrNull()?.value
            ?: ref?.canonicalId?.takeIf { it.isNotBlank() }
            ?: "Untitled"
}

@Serializable
data class GetMediaRequest(
    val profileId: String,
    val canonicalMediaId: String,
)

@Serializable
data class GetMediaResponse(
    val media: CanonicalMedia? = null,
    val episodes: List<EpisodeMetadata> = emptyList(),
)

@Serializable
data class SearchMediaRequest(
    val profileId: String,
    val domain: MediaDomain? = null,
    val query: String,
    val page: PageRequest? = null,
)

@Serializable
data class SearchMediaResponse(
    val items: List<CanonicalMedia> = emptyList(),
    val page: PageResponse? = null,
)

// ---------------------------------------------------------------------------
// 5. ViewService (suyori.api.v1.ViewService)
// ---------------------------------------------------------------------------

@Serializable
data class RenderedShelf(
    val shelfId: String = "",
    val title: String = "",
    val placement: String = "",
    val degraded: Boolean = false,
    val degradationReason: String = "",
    val items: List<CanonicalMedia> = emptyList(),
    val page: PageResponse? = null,
)

@Serializable
data class GetLayoutRequest(
    val profileId: String,
    val placement: String,
    val itemsPerShelf: Int = 20,
)

@Serializable
data class GetLayoutResponse(
    val shelves: List<RenderedShelf> = emptyList(),
    val profileCustomizationAllowed: Boolean = false,
)

@Serializable
data class EvaluateSmartViewRequest(
    val profileId: String,
    val viewId: String,
    val page: PageRequest? = null,
)

@Serializable
data class EvaluateSmartViewResponse(
    val viewId: String = "",
    val title: String = "",
    val degraded: Boolean = false,
    val items: List<CanonicalMedia> = emptyList(),
    val page: PageResponse? = null,
)
