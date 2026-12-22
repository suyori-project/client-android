package io.suyori.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer
import okhttp3.OkHttpClient
import java.io.IOException
import java.time.Duration
import java.time.Instant

/** Unary Connect JSON methods restricted to the Suyori Public API. All requests are blocking. */
class SuyoriConnectClient(
    baseUrl: String,
    accessToken: String? = null,
    private val timeout: Duration = Duration.ofSeconds(15),
    private val httpClient: OkHttpClient = OkHttpClient(),
    private val userId: String? = null,
) {
    private val transport = ConnectTransport(
        baseUrl, timeout, accessToken?.takeIf { it.isNotBlank() }?.let { SessionTokens(it) }, userId, httpClient,
    )

    val endpoint: String get() = transport.origin

    fun withBearerToken(token: String): SuyoriConnectClient {
        require(token.isNotBlank())
        return SuyoriConnectClient(endpoint, token, timeout, httpClient)
    }

    fun withSession(tokens: SessionTokens, userId: String): SuyoriConnectClient {
        require(tokens.accessToken.isNotBlank() && userId.isNotBlank())
        return SuyoriConnectClient(endpoint, timeout = timeout, httpClient = httpClient, userId = userId)
            .also { it.transport.setSession(tokens) }
    }

    fun <TReq, TRes> call(
        service: String,
        method: String,
        request: TReq,
        requestSerializer: KSerializer<TReq>,
        responseSerializer: KSerializer<TRes>,
    ): TRes {
        val body = wireJson.encodeToString(requestSerializer, request)
        val response = transport.post(service, method, body)
        return wireJson.decodeFromString(responseSerializer, response)
    }

    private inline fun <reified Input, reified Output> rpc(service: String, method: String, value: Input): Output =
        call(service, method, value, serializer(), serializer())

    // 1. AuthService
    val auth = AuthServiceApi()

    inner class AuthServiceApi {
        fun logout() {
            try {
                rpc<LogoutRequest, LogoutResponse>("AuthService", "Logout", LogoutRequest())
            } finally {
                transport.setSession(null)
            }
        }

        fun listAuthProviders(): ListAuthProvidersResponse =
            rpc("AuthService", "ListAuthProviders", ListAuthProvidersRequest())

        fun beginLogin(request: BeginLoginRequest): BeginLoginResponse =
            rpc("AuthService", "BeginLogin", request)

        fun finishLogin(request: FinishLoginRequest): FinishLoginResponse =
            rpc("AuthService", "FinishLogin", request)

        fun beginDeviceLogin(request: BeginDeviceLoginRequest): BeginDeviceLoginResponse =
            rpc("AuthService", "BeginDeviceLogin", request)

        fun pollDeviceLogin(request: PollDeviceLoginRequest): PollDeviceLoginResponse =
            rpc("AuthService", "PollDeviceLogin", request)
    }

    // 2. ProfileService
    val profiles = ProfileServiceApi()

    inner class ProfileServiceApi {
        fun listProfiles(): ListProfilesResponse =
            rpc("ProfileService", "ListProfiles", ListProfilesRequest())

        fun createProfile(request: CreateProfileRequest): CreateProfileResponse =
            rpc("ProfileService", "CreateProfile", request)

        fun updateProfile(request: UpdateProfileRequest): UpdateProfileResponse =
            rpc("ProfileService", "UpdateProfile", request)

        fun deleteProfile(request: DeleteProfileRequest): DeleteProfileResponse =
            rpc("ProfileService", "DeleteProfile", request)

        fun updatePlaybackPreferences(request: UpdatePlaybackPreferencesRequest): UpdatePlaybackPreferencesResponse =
            rpc("ProfileService", "UpdatePlaybackPreferences", request)

        fun startProfileTrackerOAuth(request: StartProfileTrackerOAuthRequest): StartProfileTrackerOAuthResponse =
            rpc("ProfileService", "StartProfileTrackerOAuth", request)

        fun completeProfileTrackerOAuth(request: CompleteProfileTrackerOAuthRequest): CompleteProfileTrackerOAuthResponse =
            rpc("ProfileService", "CompleteProfileTrackerOAuth", request)

        fun unlinkProfileTracker(request: UnlinkProfileTrackerRequest): UnlinkProfileTrackerResponse =
            rpc("ProfileService", "UnlinkProfileTracker", request)
    }

    // 3. LibraryService
    val library = LibraryServiceApi()

    inner class LibraryServiceApi {
        fun getLibraryEntry(request: GetLibraryEntryRequest): GetLibraryEntryResponse =
            rpc("LibraryService", "GetLibraryEntry", request)

        fun listLibraryEntries(request: ListLibraryEntriesRequest): ListLibraryEntriesResponse =
            rpc("LibraryService", "ListLibraryEntries", request)

        fun updateLibraryEntry(request: UpdateLibraryEntryRequest): UpdateLibraryEntryResponse =
            rpc("LibraryService", "UpdateLibraryEntry", request)

        fun deleteLibraryEntry(request: DeleteLibraryEntryRequest): DeleteLibraryEntryResponse =
            rpc("LibraryService", "DeleteLibraryEntry", request)

        fun markEpisodeWatched(request: MarkEpisodeWatchedRequest): MarkEpisodeWatchedResponse =
            rpc("LibraryService", "MarkEpisodeWatched", request)

        fun listSyncConflicts(request: ListSyncConflictsRequest): ListSyncConflictsResponse =
            rpc("LibraryService", "ListSyncConflicts", request)

        fun resolveSyncConflict(request: ResolveSyncConflictRequest): ResolveSyncConflictResponse =
            rpc("LibraryService", "ResolveSyncConflict", request)

        fun triggerLibrarySync(request: TriggerLibrarySyncRequest): TriggerLibrarySyncResponse =
            rpc("LibraryService", "TriggerLibrarySync", request)
    }

    // 4. MediaService
    val media = MediaServiceApi()

    inner class MediaServiceApi {
        fun getAiringSchedule(request: GetAiringScheduleRequest): GetAiringScheduleResponse =
            rpc("MediaService", "GetAiringSchedule", request)

        fun getMedia(request: GetMediaRequest): GetMediaResponse =
            rpc("MediaService", "GetMedia", request)

        fun searchMedia(request: SearchMediaRequest): SearchMediaResponse =
            rpc("MediaService", "SearchMedia", request)
    }

    // 5. ViewService
    val views = ViewServiceApi()

    inner class ViewServiceApi {
        fun getLayout(request: GetLayoutRequest): GetLayoutResponse =
            rpc("ViewService", "GetLayout", request)

        fun evaluateSmartView(request: EvaluateSmartViewRequest): EvaluateSmartViewResponse =
            rpc("ViewService", "EvaluateSmartView", request)
    }

    // 6. PlaybackService
    val playback = PlaybackServiceApi()

    inner class PlaybackServiceApi {
        fun listPlaybackOptions(request: ListPlaybackOptionsRequest): ListPlaybackOptionsResponse =
            rpc("PlaybackService", "ListPlaybackOptions", request)

        fun reportPlaybackFailure(request: ReportPlaybackFailureRequest): ReportPlaybackFailureResponse =
            rpc("PlaybackService", "ReportPlaybackFailure", request)

        fun fetchSubtitle(request: FetchSubtitleRequest): FetchSubtitleResponse =
            rpc("PlaybackService", "FetchSubtitle", request)

        fun stopPlaybackSession(request: StopPlaybackSessionRequest): StopPlaybackSessionResponse =
            rpc("PlaybackService", "StopPlaybackSession", request)

        fun resolvePlayback(request: ResolvePlaybackRequest): ResolvePlaybackResponse =
            rpc("PlaybackService", "ResolvePlayback", request)

        fun reportPlaybackProgress(request: ReportPlaybackProgressRequest): ReportPlaybackProgressResponse =
            rpc("PlaybackService", "ReportPlaybackProgress", request)
    }

    // 7. WatchTogetherService
    val watchTogether = WatchTogetherServiceApi()

    inner class WatchTogetherServiceApi {
        fun getServerTime(): GetServerTimeResponse =
            rpc("WatchTogetherService", "GetServerTime", GetServerTimeRequest())

        fun subscribe(
            profileId: String,
            roomId: String,
            onEvent: (WatchTogetherEvent) -> Unit,
            onDisconnect: () -> Unit,
        ): AutoCloseable = transport.subscribe(profileId, roomId, onEvent, onDisconnect)

        fun createWatchTogetherRoom(request: CreateWatchTogetherRoomRequest): CreateWatchTogetherRoomResponse =
            rpc("WatchTogetherService", "CreateWatchTogetherRoom", request)

        fun joinWatchTogetherRoom(request: JoinWatchTogetherRoomRequest): JoinWatchTogetherRoomResponse =
            rpc("WatchTogetherService", "JoinWatchTogetherRoom", request)

        fun syncWatchTogetherState(request: SyncWatchTogetherStateRequest): SyncWatchTogetherStateResponse =
            rpc("WatchTogetherService", "SyncWatchTogetherState", request)

        fun leaveWatchTogetherRoom(request: LeaveWatchTogetherRoomRequest): LeaveWatchTogetherRoomResponse =
            rpc("WatchTogetherService", "LeaveWatchTogetherRoom", request)
    }

    /** Replay queued edits with their original idempotency keys. */
    fun flushOfflineQueue(
        queue: OfflineProgressQueue,
        now: Instant = Instant.now(),
    ): DrainReport =
        queue.flushWith(now) { item ->
            try {
                when (val payload = item.payload) {
                    is OfflineMutation.EpisodeProgress -> {
                        // Core auto-completes at 85%. Preserve explicit watched/unwatched toggles and late-seek states.
                        val duration = payload.durationSeconds ?: 0.0
                        val lateSeek = duration > 0.0 && (payload.positionSeconds ?: 0.0) >= duration * 0.85
                        val explicitToggle = payload.positionSeconds == null && payload.durationSeconds == null
                        if (payload.canonicalEpisodeId.isNotBlank() && (payload.watched || lateSeek || explicitToggle)) {
                            library.markEpisodeWatched(payload.toMarkEpisodeWatchedRequest(item.idempotencyKey))
                        } else {
                            val sample = payload.toReportPlaybackProgressRequest(item.idempotencyKey, item.updatedAt)
                                ?: return@flushWith DrainAction.Drop("missing progress")
                            playback.reportPlaybackProgress(sample)
                        }
                    }
                    is OfflineMutation.LibraryUpdate -> {
                        library.updateLibraryEntry(payload.toUpdateLibraryEntryRequest(item.idempotencyKey))
                    }
                }
                DrainAction.Ack
            } catch (e: IOException) {
                DrainAction.Retry("unavailable")
            } catch (e: ConnectRpcException) {
                when (e.code) {
                    "invalid_argument", "permission_denied", "not_found" -> DrainAction.Drop(e.code)
                    else -> DrainAction.Retry(e.code)
                }
            }
        }

    companion object {
        val PUBLIC_API_SERVICES: Set<String> = setOf(
            "AuthService",
            "ProfileService",
            "LibraryService",
            "MediaService",
            "ViewService",
            "PlaybackService",
            "WatchTogetherService",
        )
    }
}
