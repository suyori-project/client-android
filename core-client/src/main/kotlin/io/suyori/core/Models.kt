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
enum class RelationType(val displayLabel: String) {
    RELATION_TYPE_UNSPECIFIED("Related"),
    RELATION_TYPE_PREQUEL("Prequel"),
    RELATION_TYPE_SEQUEL("Sequel"),
    RELATION_TYPE_SIDE_STORY("Side Story"),
    RELATION_TYPE_SPIN_OFF("Spin-off"),
    RELATION_TYPE_ADAPTATION("Adaptation"),
    RELATION_TYPE_PARENT("Parent"),
    RELATION_TYPE_SUMMARY("Summary"),
    RELATION_TYPE_ALTERNATIVE("Alternative"),
    RELATION_TYPE_COLLECTION("Collection"),
}

@Serializable
enum class DolbyVisionProfile {
    DOLBY_VISION_PROFILE_UNSPECIFIED,
    DOLBY_VISION_PROFILE_DV_ONLY,
    DOLBY_VISION_PROFILE_DV_HDR10,
}

@Serializable
enum class CacheState {
    CACHE_STATE_UNSPECIFIED,
    CACHE_STATE_QUEUED,
    CACHE_STATE_CACHING,
    CACHE_STATE_READY,
    CACHE_STATE_FAILED,
}

@Serializable
data class CacheProgress(
    val state: CacheState = CacheState.CACHE_STATE_UNSPECIFIED,
    val progressPercent: Int? = null,
    val retryAfterSeconds: Int = 0,
)

@Serializable
enum class StreamSelectionMode {
    STREAM_SELECTION_MODE_UNSPECIFIED,
    STREAM_SELECTION_MODE_AUTO_BEST,
    STREAM_SELECTION_MODE_ALWAYS_CHOOSE,
}

@Serializable
enum class PlaybackFailureReason {
    PLAYBACK_FAILURE_REASON_UNSPECIFIED,
    PLAYBACK_FAILURE_REASON_TRANSPORT,
    PLAYBACK_FAILURE_REASON_DECODE,
    PLAYBACK_FAILURE_REASON_UNSUPPORTED,
    PLAYBACK_FAILURE_REASON_TIMEOUT,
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
    @Deprecated("Server-mediated /media/ delivery replaces direct redirects (ADR-0011).")
    val supportsDirectRedirect: Boolean = false,
    val supportsCustomHeaders: Boolean = false,
    val maxBitDepth: Int = 8,
    val supportsWebgpu: Boolean = false,
    val supplementalVideoCodecs: List<String> = emptyList(),
    val supplementalAudioCodecs: List<String> = emptyList(),
    val supportedSubtitleRenderers: List<String> = emptyList(),
    val supportsToneMapping: Boolean = false,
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
