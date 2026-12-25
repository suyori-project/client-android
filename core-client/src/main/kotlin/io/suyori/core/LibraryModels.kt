package io.suyori.core

import kotlinx.serialization.Serializable

// ---------------------------------------------------------------------------
// 3. LibraryService & 4. MediaService
// ---------------------------------------------------------------------------

@Serializable
data class PlaybackResumeState(
    val canonicalEpisodeId: String? = null,
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double = 0.0,
    val updatedAt: String? = null,
)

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
    val resume: PlaybackResumeState? = null,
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
    val includeMedia: Boolean = false,
)

@Serializable
data class ListLibraryEntriesResponse(
    val entries: List<LibraryEntry> = emptyList(),
    val page: PageResponse? = null,
    val media: List<CanonicalMedia> = emptyList(),
)

@Serializable
data class DeleteLibraryEntryRequest(
    val profileId: String,
    val canonicalMediaId: String,
)

@Serializable
data class DeleteLibraryEntryResponse(
    val deleted: Boolean = false,
)

@Serializable
data class SyncConflict(
    val conflictId: String = "",
    val profileId: String = "",
    val media: CanonicalRef? = null,
    val pluginId: String = "",
    val pluginDisplayName: String = "",
    val fieldName: String = "",
    val localValue: String = "",
    val remoteValue: String = "",
    val detectedAt: String? = null,
) {
    fun displayName(): String = pluginDisplayName.trim().ifEmpty { pluginId.trim() }
}

@Serializable
data class ListSyncConflictsRequest(
    val profileId: String,
    val page: PageRequest? = null,
)

@Serializable
data class ListSyncConflictsResponse(
    val conflicts: List<SyncConflict> = emptyList(),
    val page: PageResponse? = null,
)

@Serializable
data class TriggerLibrarySyncRequest(
    val profileId: String,
    val pluginId: String? = null,
    val pullRemote: Boolean = true,
    val pushLocal: Boolean = true,
)

@Serializable
data class TriggerLibrarySyncResponse(
    val importedEntries: Int = 0,
    val updatedEntries: Int = 0,
    val deletedEntries: Int = 0,
    val pushedEntries: Int = 0,
    val openConflicts: Int = 0,
    val syncedAt: String? = null,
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
    val profileId: String = "",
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
    val backdropUrl: String? = null,
    val nextAiringEpisode: Int? = null,
    val nextAiringAt: String? = null,
) {
    fun posterUrl(): String? = artwork.firstOrNull {
        it.kind.lowercase() in setOf("poster", "cover", "portrait") && it.url.isNotBlank()
    }?.url ?: artwork.firstOrNull {
        it.kind.lowercase() !in setOf("backdrop", "banner", "fanart", "background") && it.url.isNotBlank()
    }?.url

    fun resolvedBackdropUrl(): String? = backdropUrl?.takeIf { it.isNotBlank() }
        ?: artwork.firstOrNull {
            it.kind.lowercase() in setOf("backdrop", "banner", "fanart", "background") && it.url.isNotBlank()
        }?.url
}

@Serializable
data class EpisodeMetadata(
    val episodeRef: EpisodeRef? = null,
    val titles: List<LocalizedText> = emptyList(),
    val synopses: List<LocalizedText> = emptyList(),
    val airedAt: String? = null,
    val runtimeSeconds: Int? = null,
    val artwork: List<Artwork> = emptyList(),
    val stillUrl: String? = null,
    val isFiller: Boolean? = null,
    val isRecap: Boolean? = null,
) {
    fun primaryTitle(): String? = titles.firstOrNull { it.value.isNotBlank() }?.value
    fun primarySynopsis(): String? = synopses.firstOrNull { it.value.isNotBlank() }?.value
    fun resolvedStillUrl(): String? = stillUrl?.takeIf { it.isNotBlank() }
        ?: artwork.firstOrNull { it.url.isNotBlank() }?.url
}

@Serializable
data class CanonicalMedia(
    val ref: CanonicalRef? = null,
    val metadata: MediaMetadata? = null,
    val profileEntry: LibraryEntry? = null,
) {
    fun primaryTitle(): String =
        metadata?.titles?.firstOrNull { it.value.isNotBlank() }?.value
            ?: ref?.canonicalId?.takeIf { it.isNotBlank() }
            ?: "Untitled"

    fun secondaryTitle(): String? {
        val primary = primaryTitle()
        return metadata?.titles?.firstOrNull { it.value.isNotBlank() && it.value != primary }?.value
    }

    fun primarySynopsis(): String? = metadata?.synopses?.firstOrNull { it.value.isNotBlank() }?.value
    fun posterUrl(): String? = metadata?.posterUrl()
    fun backdropUrl(): String? = metadata?.resolvedBackdropUrl()
}

@Serializable
data class CanonicalMediaRelation(
    val relationType: RelationType = RelationType.RELATION_TYPE_UNSPECIFIED,
    val target: CanonicalRef? = null,
    val titles: List<LocalizedText> = emptyList(),
) {
    fun primaryTitle(): String =
        titles.firstOrNull { it.value.isNotBlank() }?.value
            ?: target?.canonicalId?.takeIf { it.isNotBlank() }
            ?: "Related title"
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
    val relations: List<CanonicalMediaRelation> = emptyList(),
    val episodeProgress: List<PlaybackResumeState> = emptyList(),
)

@Serializable
data class AiringScheduleEntry(
    val media: CanonicalMedia? = null,
    val episode: EpisodeMetadata? = null,
)

@Serializable
data class GetAiringScheduleRequest(
    val startAt: String,
    val endAt: String,
    val domain: MediaDomain? = null,
    val profileId: String? = null,
    val page: PageRequest? = null,
)

@Serializable
data class GetAiringScheduleResponse(
    val entries: List<AiringScheduleEntry> = emptyList(),
    val page: PageResponse? = null,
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
