package io.suyori.core

import kotlinx.serialization.Serializable

/** Strict 3-domain separation: Anime, non-anime Show, non-anime Movie. */
@Serializable
enum class MediaDomain {
    MEDIA_DOMAIN_UNSPECIFIED,
    MEDIA_DOMAIN_ANIME,
    MEDIA_DOMAIN_SHOW,
    MEDIA_DOMAIN_MOVIE,
}

@Serializable
enum class AnimeFormat {
    ANIME_FORMAT_UNSPECIFIED,
    ANIME_FORMAT_TV,
    ANIME_FORMAT_MOVIE,
    ANIME_FORMAT_OVA,
    ANIME_FORMAT_ONA,
    ANIME_FORMAT_SPECIAL,
    ANIME_FORMAT_MUSIC,
}

@Serializable
enum class ReleaseStatus {
    RELEASE_STATUS_UNSPECIFIED,
    RELEASE_STATUS_RELEASING,
    RELEASE_STATUS_FINISHED,
    RELEASE_STATUS_NOT_YET_RELEASED,
    RELEASE_STATUS_CANCELLED,
    RELEASE_STATUS_HIATUS,
}

@Serializable
enum class EpisodeKind {
    EPISODE_KIND_UNSPECIFIED,
    EPISODE_KIND_REGULAR,
    EPISODE_KIND_SPECIAL,
    EPISODE_KIND_CREDIT,
    EPISODE_KIND_TRAILER,
    EPISODE_KIND_PARODY,
    EPISODE_KIND_OTHER,
}

/** Six native canonical watch statuses stored per profile in Suyori Core. */
@Serializable
enum class WatchStatus(val displayLabel: String) {
    WATCH_STATUS_UNSPECIFIED("Unspecified"),
    WATCH_STATUS_WATCHING("Watching"),
    WATCH_STATUS_REWATCHING("Rewatching"),
    WATCH_STATUS_PAUSED("Paused"),
    WATCH_STATUS_COMPLETED("Completed"),
    WATCH_STATUS_PLAN_TO_WATCH("Plan to Watch"),
    WATCH_STATUS_DROPPED("Dropped"),
    ;

    companion object {
        val NATIVE_STATUSES: List<WatchStatus> = listOf(
            WATCH_STATUS_WATCHING,
            WATCH_STATUS_REWATCHING,
            WATCH_STATUS_PAUSED,
            WATCH_STATUS_COMPLETED,
            WATCH_STATUS_PLAN_TO_WATCH,
            WATCH_STATUS_DROPPED,
        )
    }
}

@Serializable
enum class SyncRole {
    SYNC_ROLE_UNSPECIFIED,
    SYNC_ROLE_BIDIRECTIONAL,
    SYNC_ROLE_PUSH_ONLY,
    SYNC_ROLE_PULL_ONLY,
}

@Serializable
enum class ConflictPolicy {
    CONFLICT_POLICY_UNSPECIFIED,
    CONFLICT_POLICY_NON_REGRESSIVE_MERGE,
    CONFLICT_POLICY_PREFER_LOCAL,
    CONFLICT_POLICY_PREFER_REMOTE,
    CONFLICT_POLICY_MANUAL_REVIEW,
}

@Serializable
enum class DeliveryMode {
    DELIVERY_MODE_UNSPECIFIED,
    DELIVERY_MODE_DIRECT_REDIRECT,
    DELIVERY_MODE_DIRECT_STREAM,
    DELIVERY_MODE_LOSSLESS_REMUX,
    DELIVERY_MODE_AUDIO_TRANSCODE,
    DELIVERY_MODE_VIDEO_TRANSCODE,
}

@Serializable
enum class HdrProfile {
    HDR_PROFILE_UNSPECIFIED,
    HDR_PROFILE_SDR,
    HDR_PROFILE_HDR10,
    HDR_PROFILE_HDR10_PLUS,
    HDR_PROFILE_DOLBY_VISION,
    HDR_PROFILE_HLG,
}

@Serializable
enum class AvailabilityState {
    AVAILABILITY_STATE_UNSPECIFIED,
    AVAILABILITY_STATE_INSTANT_CACHED,
    AVAILABILITY_STATE_ON_DEMAND_STREAMABLE,
    AVAILABILITY_STATE_UNCACHED_DOWNLOAD_REQUIRED,
    AVAILABILITY_STATE_UNAVAILABLE,
}

@Serializable
enum class MediaSegmentKind {
    MEDIA_SEGMENT_KIND_UNSPECIFIED,
    MEDIA_SEGMENT_KIND_INTRO,
    MEDIA_SEGMENT_KIND_OUTRO,
    MEDIA_SEGMENT_KIND_RECAP,
    MEDIA_SEGMENT_KIND_PREVIEW,
    MEDIA_SEGMENT_KIND_CREDITS,
}

// ---------------------------------------------------------------------------
// Common Types (suyori.common.v1)
// ---------------------------------------------------------------------------

@Serializable
data class ExternalId(
    val provider: String = "",
    val domain: MediaDomain = MediaDomain.MEDIA_DOMAIN_UNSPECIFIED,
    val value: String = "",
    val confidence: Float = 0f,
    val sourcePluginId: String = "",
)

@Serializable
data class CanonicalRef(
    val canonicalId: String = "",
    val domain: MediaDomain = MediaDomain.MEDIA_DOMAIN_UNSPECIFIED,
    val externalIds: List<ExternalId> = emptyList(),
)

@Serializable
data class EpisodeRef(
    val canonicalEpisodeId: String = "",
    val canonicalMediaId: String = "",
    val kind: EpisodeKind = EpisodeKind.EPISODE_KIND_UNSPECIFIED,
    val seasonNumber: Int? = null,
    val episodeNumber: Int = 0,
    val absoluteNumber: Int? = null,
    val externalIds: List<ExternalId> = emptyList(),
)

@Serializable
data class LocalizedText(
    val language: String = "",
    val value: String = "",
)

@Serializable
data class Artwork(
    val kind: String = "",
    val url: String = "",
    val width: Int? = null,
    val height: Int? = null,
    val language: String = "",
    val sourcePluginId: String = "",
)

@Serializable
data class PageRequest(
    val pageSize: Int = 20,
    val pageToken: String = "",
)

@Serializable
data class PageResponse(
    val nextPageToken: String = "",
    val totalSize: Long? = null,
)

@Serializable
data class ClientCapabilities(
    val clientId: String,
    val platform: String,
    val playerEngine: String,
    val directContainers: List<String> = emptyList(),
    val videoCodecs: List<String> = emptyList(),
    val audioCodecs: List<String> = emptyList(),
    val subtitleFormats: List<String> = emptyList(),
    val hdrProfiles: List<HdrProfile> = emptyList(),
    val maxHeight: Int = 1080,
    val maxAudioChannels: Int = 2,
    val supportsEmbeddedFonts: Boolean = false,
    val supportsChapters: Boolean = true,
    val supportsDirectRedirect: Boolean = true,
)

@Serializable
data class FallbackDecision(
    val step: String = "",
    val candidateId: String = "",
    val outcome: String = "",
    val reason: String = "",
)

@Serializable
data class FallbackTrace(
    val traceId: String = "",
    val selectedMode: DeliveryMode = DeliveryMode.DELIVERY_MODE_UNSPECIFIED,
    val selectedSourcePluginId: String = "",
    val transformWorkerPluginId: String = "",
    val decisions: List<FallbackDecision> = emptyList(),
    val evaluatedAt: String? = null,
)

// ---------------------------------------------------------------------------
// 1. AuthService (suyori.api.v1.AuthService)
// ---------------------------------------------------------------------------

@Serializable
data class AuthProviderInfo(
    val pluginId: String = "",
    val displayName: String = "",
    val supportsOidcPkce: Boolean = false,
    val supportsDeviceFlow: Boolean = false,
)

@Serializable
class ListAuthProvidersRequest

@Serializable
data class ListAuthProvidersResponse(
    val providers: List<AuthProviderInfo> = emptyList(),
)

@Serializable
data class BeginLoginRequest(
    val pluginId: String,
    val redirectUri: String,
    val codeChallenge: String,
)

@Serializable
data class BeginLoginResponse(
    val authorizationUrl: String = "",
    val state: String = "",
)

@Serializable
data class FinishLoginRequest(
    val pluginId: String,
    val code: String,
    val state: String,
    val redirectUri: String,
    val codeVerifier: String,
)

@Serializable
data class SessionTokens(
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAt: String? = null,
) {
    override fun toString(): String =
        "SessionTokens(accessToken=[REDACTED], refreshToken=${if (refreshToken.isNotEmpty()) "[REDACTED]" else "null"}, expiresAt=$expiresAt)"
}

@Serializable
data class UserAccount(
    val userId: String = "",
    val username: String = "",
    val displayName: String = "",
    val roles: List<String> = emptyList(),
    val canManageMultipleProfiles: Boolean = false,
)

@Serializable
data class FinishLoginResponse(
    val tokens: SessionTokens? = null,
    val user: UserAccount? = null,
)

@Serializable
data class BeginDeviceLoginRequest(
    val pluginId: String,
)

@Serializable
data class BeginDeviceLoginResponse(
    val deviceCode: String = "",
    val userCode: String = "",
    val verificationUri: String = "",
    val verificationUriComplete: String = "",
    val expiresInSeconds: Int = 600,
    val pollIntervalSeconds: Int = 5,
)

@Serializable
data class PollDeviceLoginRequest(
    val pluginId: String,
    val deviceCode: String,
)

@Serializable
data class PollDeviceLoginResponse(
    val pending: Boolean = false,
    val tokens: SessionTokens? = null,
    val user: UserAccount? = null,
)

// ---------------------------------------------------------------------------
// 2. ProfileService (suyori.api.v1.ProfileService)
// ---------------------------------------------------------------------------

@Serializable
data class PlaybackPreferences(
    val preferredAudioLanguages: List<String> = emptyList(),
    val preferredSubtitleLanguages: List<String> = emptyList(),
    val autoSkipIntro: Boolean = false,
    val autoSkipOutro: Boolean = false,
    val preferOriginalAudio: Boolean = true,
)

@Serializable
data class TrackerLinkSummary(
    val pluginId: String = "",
    val accountHandle: String = "",
    val syncRole: SyncRole = SyncRole.SYNC_ROLE_UNSPECIFIED,
    val domains: List<MediaDomain> = emptyList(),
    val declarativelyManaged: Boolean = false,
    val lastSyncedAt: String? = null,
)

@Serializable
data class Profile(
    val profileId: String = "",
    val userId: String = "",
    val name: String = "",
    val isDefault: Boolean = false,
    val playbackPreferences: PlaybackPreferences? = null,
    val trackerLinks: List<TrackerLinkSummary> = emptyList(),
)

@Serializable
class ListProfilesRequest

@Serializable
data class ListProfilesResponse(
    val profiles: List<Profile> = emptyList(),
)

@Serializable
data class CreateProfileRequest(
    val name: String,
)

@Serializable
data class CreateProfileResponse(
    val profile: Profile? = null,
)

@Serializable
data class UpdatePlaybackPreferencesRequest(
    val profileId: String,
    val preferences: PlaybackPreferences,
)

@Serializable
data class UpdatePlaybackPreferencesResponse(
    val profile: Profile? = null,
)

@Serializable
data class StartProfileTrackerOAuthRequest(
    val profileId: String,
    val pluginId: String,
    val redirectUri: String,
)

@Serializable
data class StartProfileTrackerOAuthResponse(
    val authorizationUrl: String = "",
    val state: String = "",
)

@Serializable
data class CompleteProfileTrackerOAuthRequest(
    val profileId: String,
    val pluginId: String,
    val code: String,
    val state: String,
    val redirectUri: String,
)

@Serializable
data class CompleteProfileTrackerOAuthResponse(
    val link: TrackerLinkSummary? = null,
)

@Serializable
data class UnlinkProfileTrackerRequest(
    val profileId: String,
    val pluginId: String,
)

@Serializable
class UnlinkProfileTrackerResponse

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
    val watched: Boolean,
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

// ---------------------------------------------------------------------------
// 6. PlaybackService & 7. WatchTogetherService
// ---------------------------------------------------------------------------

@Serializable
data class MediaStreamDescriptor(
    val sessionId: String = "",
    val deliveryMode: DeliveryMode = DeliveryMode.DELIVERY_MODE_UNSPECIFIED,
    val streamUrl: String = "",
    val requiredHeaders: Map<String, String> = emptyMap(),
    val container: String = "",
    val videoCodec: String = "",
    val audioCodec: String = "",
    val hdrProfile: HdrProfile = HdrProfile.HDR_PROFILE_UNSPECIFIED,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0,
    val supportsByteRange: Boolean = false,
    val expiresAt: String? = null,
)

@Serializable
data class RankedStreamOption(
    val optionId: String = "",
    val releaseTitle: String = "",
    val totalScore: Int = 0,
    val badges: List<String> = emptyList(),
    val availability: AvailabilityState = AvailabilityState.AVAILABILITY_STATE_UNSPECIFIED,
    val predictedMode: DeliveryMode = DeliveryMode.DELIVERY_MODE_UNSPECIFIED,
    val sizeBytes: Long = 0,
)

@Serializable
data class SubtitleTrack(
    val trackId: String = "",
    val language: String = "",
    val label: String = "",
    val format: String = "",
    val hearingImpaired: Boolean = false,
    val forced: Boolean = false,
    val sourcePluginId: String = "",
    val matchConfidence: Float? = null,
)

@Serializable
data class MediaSegment(
    val kind: MediaSegmentKind = MediaSegmentKind.MEDIA_SEGMENT_KIND_UNSPECIFIED,
    val startSeconds: Double = 0.0,
    val endSeconds: Double = 0.0,
    val sourcePluginId: String = "",
)

@Serializable
data class ChapterMark(
    val title: String = "",
    val startSeconds: Double = 0.0,
    val endSeconds: Double = 0.0,
)

@Serializable
data class TrickplaySheet(
    val intervalSeconds: Int = 0,
    val tileWidth: Int = 0,
    val tileHeight: Int = 0,
    val columns: Int = 0,
    val rows: Int = 0,
    val spriteUrls: List<String> = emptyList(),
)

@Serializable
data class ResolvePlaybackRequest(
    val profileId: String,
    val canonicalMediaId: String,
    val canonicalEpisodeId: String? = null,
    val client: ClientCapabilities,
    val preferredOptionId: String? = null,
)

@Serializable
data class ResolvePlaybackResponse(
    val primaryStream: MediaStreamDescriptor? = null,
    val fallbackOptions: List<RankedStreamOption> = emptyList(),
    val subtitles: List<SubtitleTrack> = emptyList(),
    val segments: List<MediaSegment> = emptyList(),
    val chapters: List<ChapterMark> = emptyList(),
    val trickplay: TrickplaySheet? = null,
    val trace: FallbackTrace? = null,
)

@Serializable
data class ReportPlaybackProgressRequest(
    val profileId: String,
    val canonicalMediaId: String,
    val canonicalEpisodeId: String? = null,
    val positionSeconds: Double,
    val durationSeconds: Double,
    val paused: Boolean,
    val playbackSessionId: String,
)

@Serializable
data class ReportPlaybackProgressResponse(
    val autoMarkedWatched: Boolean = false,
)

@Serializable
data class WatchTogetherRoom(
    val roomId: String = "",
    val hostProfileId: String = "",
    val media: CanonicalRef? = null,
    val episode: EpisodeRef? = null,
    val playing: Boolean = false,
    val positionSeconds: Double = 0.0,
    val playbackRate: Double = 1.0,
    val revision: Long = 0,
    val stateTimestamp: String? = null,
    val participantProfileIds: List<String> = emptyList(),
)

@Serializable
data class CreateWatchTogetherRoomRequest(
    val profileId: String,
    val canonicalMediaId: String,
    val canonicalEpisodeId: String? = null,
)

@Serializable
data class CreateWatchTogetherRoomResponse(
    val room: WatchTogetherRoom? = null,
)

@Serializable
data class JoinWatchTogetherRoomRequest(
    val profileId: String,
    val roomId: String,
)

@Serializable
data class JoinWatchTogetherRoomResponse(
    val room: WatchTogetherRoom? = null,
)

@Serializable
data class SyncWatchTogetherStateRequest(
    val profileId: String,
    val roomId: String,
    val playing: Boolean,
    val positionSeconds: Double,
    val playbackRate: Double,
    val expectedRevision: Long,
)

@Serializable
data class SyncWatchTogetherStateResponse(
    val room: WatchTogetherRoom? = null,
)

@Serializable
data class LeaveWatchTogetherRoomRequest(
    val profileId: String,
    val roomId: String,
)

@Serializable
class LeaveWatchTogetherRoomResponse
