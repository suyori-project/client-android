package io.suyori.core

import kotlinx.serialization.Serializable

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
) {
    override fun toString(): String = "MediaStreamDescriptor($deliveryMode, $container)"
}

@Serializable
data class RankedStreamOption(
    val optionId: String = "",
    val releaseTitle: String = "",
    val totalScore: Int = 0,
    val badges: List<String> = emptyList(),
    val availability: AvailabilityState = AvailabilityState.AVAILABILITY_STATE_UNSPECIFIED,
    val predictedMode: DeliveryMode = DeliveryMode.DELIVERY_MODE_UNSPECIFIED,
    val sizeBytes: Long = 0,
    val height: Int? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val hdrProfile: HdrProfile? = null,
    val audioChannels: Int? = null,
    val dualAudio: Boolean? = null,
    val audioLanguages: List<String> = emptyList(),
    val subtitleLanguages: List<String> = emptyList(),
    val releaseGroup: String? = null,
    val revisionTag: String? = null,
    val dolbyVisionProfile: DolbyVisionProfile? = null,
    val perEpisodeSizeBytes: Long? = null,
    val isSeasonPack: Boolean? = null,
    val mergedIndexerIds: List<String> = emptyList(),
    val contentIdentity: String? = null,
    val bitDepth: Int? = null,
    val sourceTier: String? = null,
    val bitrateKbps: Int? = null,
    val tags: List<String> = emptyList(),
    val cacheProgress: CacheProgress? = null,
    val acquisitionAllowed: Boolean = false,
)

@Serializable
data class ListPlaybackOptionsRequest(
    val profileId: String,
    val canonicalMediaId: String,
    val canonicalEpisodeId: String? = null,
    val client: ClientCapabilities,
    val bypassDiscoveryCache: Boolean = false,
)

@Serializable
data class ListPlaybackOptionsResponse(
    val options: List<RankedStreamOption> = emptyList(),
    val trace: FallbackTrace? = null,
)

@Serializable
data class ReportPlaybackFailureRequest(
    val profileId: String,
    val playbackSessionId: String,
    val reason: PlaybackFailureReason,
    val excludeOptionIds: List<String> = emptyList(),
)

@Serializable
data class ReportPlaybackFailureResponse(
    val playback: ResolvePlaybackResponse? = null,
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
    val url: String? = null,
    val fontUrls: List<String> = emptyList(),
) {
    override fun toString(): String = "SubtitleTrack($language, $format)"
}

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
    val vttUrl: String? = null,
)

@Serializable
data class ResolvePlaybackRequest(
    val profileId: String,
    val canonicalMediaId: String,
    val canonicalEpisodeId: String? = null,
    val client: ClientCapabilities,
    val preferredOptionId: String? = null,
    val excludeOptionIds: List<String> = emptyList(),
    val bypassDiscoveryCache: Boolean = false,
    val acquireUncached: Boolean = false,
    val acquisitionSessionId: String? = null,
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
    val fontUrls: List<String> = emptyList(),
    val alternativeOptions: List<RankedStreamOption> = emptyList(),
    val selectedOptionId: String = "",
    val cacheProgress: CacheProgress? = null,
    val acquisitionSessionId: String? = null,
    val acquisitionExpiresAt: String? = null,
)

@Serializable
data class ReportPlaybackProgressRequest(
    val profileId: String,
    val canonicalMediaId: String,
    val canonicalEpisodeId: String? = null,
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double = 0.0,
    val paused: Boolean = false,
    val playbackSessionId: String,
    val idempotencyKey: String,
    val recordedAt: String? = null,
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

@Serializable
data class FetchSubtitleRequest(val profileId: String, val sourcePluginId: String, val trackId: String)

@Serializable
data class FetchSubtitleResponse(val format: String = "", val contentType: String = "", val payload: String = "") {
    override fun toString(): String = "FetchSubtitleResponse($format)"
}

@Serializable
data class StopPlaybackSessionRequest(val profileId: String, val playbackSessionId: String)

@Serializable
data class StopPlaybackSessionResponse(val released: Boolean = false)

@Serializable
class GetServerTimeRequest

@Serializable
data class GetServerTimeResponse(val serverTime: String)

@Serializable
data class WatchTogetherEnvelope(val event: WatchTogetherEvent)

@Serializable
data class WatchTogetherEvent(val kind: String, val room: WatchTogetherRoom? = null)
