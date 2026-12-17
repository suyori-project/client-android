package io.suyori.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant

/** Structured error returned by ConnectRPC JSON endpoints. */
class ConnectRpcException(
    val code: String,
    override val message: String,
    val httpStatus: Int,
) : RuntimeException("ConnectRPC [$code] (HTTP $httpStatus): $message")

@Serializable
private data class ConnectErrorBody(
    val code: String? = null,
    val message: String? = null,
)

/**
 * Typed ConnectRPC JSON client strictly scoped to the 7 Suyori Public API services
 * (`suyori.api.v1.*`). Contains zero `OpsService` or operational configuration calls.
 */
class SuyoriConnectClient(
    baseUrl: String,
    accessToken: String? = null,
    private val timeout: Duration = Duration.ofSeconds(15),
    private val httpClient: HttpClient = HttpClient.newBuilder().connectTimeout(timeout).build(),
) {
    private val normalizedBaseUrl: String = baseUrl.trim().trimEnd('/')

    @Volatile
    private var bearerToken: String? = accessToken?.trim()?.takeIf { it.isNotEmpty() }

    init {
        val uri = URI.create(normalizedBaseUrl)
        require(!uri.scheme.isNullOrBlank() && !uri.host.isNullOrBlank()) {
            "baseUrl must include scheme and host (e.g. http://127.0.0.1:8080)"
        }
    }

    /** Update or clear the active bearer access token. */
    fun setAccessToken(token: String?) {
        bearerToken = token?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** Return a cloned client configured with the provided bearer token. */
    fun withBearerToken(token: String): SuyoriConnectClient {
        require(token.isNotBlank()) { "bearer access token must not be empty" }
        return SuyoriConnectClient(
            baseUrl = normalizedBaseUrl,
            accessToken = token,
            timeout = timeout,
            httpClient = httpClient,
        )
    }

    /** Perform a unary ConnectRPC JSON call against one of the 7 public `suyori.api.v1.*` services. */
    fun <TReq, TRes> call(
        service: String,
        method: String,
        request: TReq,
        requestSerializer: KSerializer<TReq>,
        responseSerializer: KSerializer<TRes>,
    ): TRes {
        if (service !in PUBLIC_API_SERVICES) {
            throw ConnectRpcException(
                code = "permission_denied",
                message = "Service \"$service\" is outside the Public API boundary",
                httpStatus = 403,
            )
        }

        val url = URI.create("$normalizedBaseUrl/suyori.api.v1.$service/$method")
        val bodyJson = json.encodeToString(requestSerializer, request)
        val builder = HttpRequest.newBuilder(url)
            .timeout(timeout)
            .header("Content-Type", "application/json")
            .header("Connect-Protocol-Version", "1")
            .POST(HttpRequest.BodyPublishers.ofString(bodyJson))

        bearerToken?.let { token ->
            builder.header("Authorization", "Bearer $token")
        }

        val response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString())
        val rawBody = response.body().orEmpty()

        if (response.statusCode() !in 200..299) {
            val parsedError = runCatching {
                if (rawBody.isNotBlank()) json.decodeFromString(ConnectErrorBody.serializer(), rawBody) else null
            }.getOrNull()
            throw ConnectRpcException(
                code = parsedError?.code ?: "unknown",
                message = parsedError?.message ?: "HTTP ${response.statusCode()}: ${rawBody.take(200)}",
                httpStatus = response.statusCode(),
            )
        }

        val normalizedJson = rawBody.trim().ifEmpty { "{}" }
        return json.decodeFromString(responseSerializer, normalizedJson)
    }

    // 1. AuthService
    val auth = AuthServiceApi()

    inner class AuthServiceApi {
        fun listAuthProviders(): ListAuthProvidersResponse =
            call(
                "AuthService",
                "ListAuthProviders",
                ListAuthProvidersRequest(),
                ListAuthProvidersRequest.serializer(),
                ListAuthProvidersResponse.serializer(),
            )

        fun beginLogin(request: BeginLoginRequest): BeginLoginResponse =
            call(
                "AuthService",
                "BeginLogin",
                request,
                BeginLoginRequest.serializer(),
                BeginLoginResponse.serializer(),
            )

        fun finishLogin(request: FinishLoginRequest): FinishLoginResponse =
            call(
                "AuthService",
                "FinishLogin",
                request,
                FinishLoginRequest.serializer(),
                FinishLoginResponse.serializer(),
            )

        fun beginDeviceLogin(request: BeginDeviceLoginRequest): BeginDeviceLoginResponse =
            call(
                "AuthService",
                "BeginDeviceLogin",
                request,
                BeginDeviceLoginRequest.serializer(),
                BeginDeviceLoginResponse.serializer(),
            )

        fun pollDeviceLogin(request: PollDeviceLoginRequest): PollDeviceLoginResponse =
            call(
                "AuthService",
                "PollDeviceLogin",
                request,
                PollDeviceLoginRequest.serializer(),
                PollDeviceLoginResponse.serializer(),
            )
    }

    // 2. ProfileService
    val profiles = ProfileServiceApi()

    inner class ProfileServiceApi {
        fun listProfiles(): ListProfilesResponse =
            call(
                "ProfileService",
                "ListProfiles",
                ListProfilesRequest(),
                ListProfilesRequest.serializer(),
                ListProfilesResponse.serializer(),
            )

        fun createProfile(request: CreateProfileRequest): CreateProfileResponse =
            call(
                "ProfileService",
                "CreateProfile",
                request,
                CreateProfileRequest.serializer(),
                CreateProfileResponse.serializer(),
            )

        fun updatePlaybackPreferences(request: UpdatePlaybackPreferencesRequest): UpdatePlaybackPreferencesResponse =
            call(
                "ProfileService",
                "UpdatePlaybackPreferences",
                request,
                UpdatePlaybackPreferencesRequest.serializer(),
                UpdatePlaybackPreferencesResponse.serializer(),
            )

        fun startProfileTrackerOAuth(request: StartProfileTrackerOAuthRequest): StartProfileTrackerOAuthResponse =
            call(
                "ProfileService",
                "StartProfileTrackerOAuth",
                request,
                StartProfileTrackerOAuthRequest.serializer(),
                StartProfileTrackerOAuthResponse.serializer(),
            )

        fun completeProfileTrackerOAuth(request: CompleteProfileTrackerOAuthRequest): CompleteProfileTrackerOAuthResponse =
            call(
                "ProfileService",
                "CompleteProfileTrackerOAuth",
                request,
                CompleteProfileTrackerOAuthRequest.serializer(),
                CompleteProfileTrackerOAuthResponse.serializer(),
            )

        fun unlinkProfileTracker(request: UnlinkProfileTrackerRequest): UnlinkProfileTrackerResponse =
            call(
                "ProfileService",
                "UnlinkProfileTracker",
                request,
                UnlinkProfileTrackerRequest.serializer(),
                UnlinkProfileTrackerResponse.serializer(),
            )
    }

    // 3. LibraryService
    val library = LibraryServiceApi()

    inner class LibraryServiceApi {
        fun getLibraryEntry(request: GetLibraryEntryRequest): GetLibraryEntryResponse =
            call(
                "LibraryService",
                "GetLibraryEntry",
                request,
                GetLibraryEntryRequest.serializer(),
                GetLibraryEntryResponse.serializer(),
            )

        fun listLibraryEntries(request: ListLibraryEntriesRequest): ListLibraryEntriesResponse =
            call(
                "LibraryService",
                "ListLibraryEntries",
                request,
                ListLibraryEntriesRequest.serializer(),
                ListLibraryEntriesResponse.serializer(),
            )

        fun updateLibraryEntry(request: UpdateLibraryEntryRequest): UpdateLibraryEntryResponse =
            call(
                "LibraryService",
                "UpdateLibraryEntry",
                request,
                UpdateLibraryEntryRequest.serializer(),
                UpdateLibraryEntryResponse.serializer(),
            )

        fun markEpisodeWatched(request: MarkEpisodeWatchedRequest): MarkEpisodeWatchedResponse =
            call(
                "LibraryService",
                "MarkEpisodeWatched",
                request,
                MarkEpisodeWatchedRequest.serializer(),
                MarkEpisodeWatchedResponse.serializer(),
            )

        fun resolveSyncConflict(request: ResolveSyncConflictRequest): ResolveSyncConflictResponse =
            call(
                "LibraryService",
                "ResolveSyncConflict",
                request,
                ResolveSyncConflictRequest.serializer(),
                ResolveSyncConflictResponse.serializer(),
            )
    }

    // 4. MediaService
    val media = MediaServiceApi()

    inner class MediaServiceApi {
        fun getMedia(request: GetMediaRequest): GetMediaResponse =
            call(
                "MediaService",
                "GetMedia",
                request,
                GetMediaRequest.serializer(),
                GetMediaResponse.serializer(),
            )

        fun searchMedia(request: SearchMediaRequest): SearchMediaResponse =
            call(
                "MediaService",
                "SearchMedia",
                request,
                SearchMediaRequest.serializer(),
                SearchMediaResponse.serializer(),
            )
    }

    // 5. ViewService
    val views = ViewServiceApi()

    inner class ViewServiceApi {
        fun getLayout(request: GetLayoutRequest): GetLayoutResponse =
            call(
                "ViewService",
                "GetLayout",
                request,
                GetLayoutRequest.serializer(),
                GetLayoutResponse.serializer(),
            )

        fun evaluateSmartView(request: EvaluateSmartViewRequest): EvaluateSmartViewResponse =
            call(
                "ViewService",
                "EvaluateSmartView",
                request,
                EvaluateSmartViewRequest.serializer(),
                EvaluateSmartViewResponse.serializer(),
            )
    }

    // 6. PlaybackService
    val playback = PlaybackServiceApi()

    inner class PlaybackServiceApi {
        fun resolvePlayback(request: ResolvePlaybackRequest): ResolvePlaybackResponse =
            call(
                "PlaybackService",
                "ResolvePlayback",
                request,
                ResolvePlaybackRequest.serializer(),
                ResolvePlaybackResponse.serializer(),
            )

        fun reportPlaybackProgress(request: ReportPlaybackProgressRequest): ReportPlaybackProgressResponse =
            call(
                "PlaybackService",
                "ReportPlaybackProgress",
                request,
                ReportPlaybackProgressRequest.serializer(),
                ReportPlaybackProgressResponse.serializer(),
            )
    }

    // 7. WatchTogetherService
    val watchTogether = WatchTogetherServiceApi()

    inner class WatchTogetherServiceApi {
        fun createWatchTogetherRoom(request: CreateWatchTogetherRoomRequest): CreateWatchTogetherRoomResponse =
            call(
                "WatchTogetherService",
                "CreateWatchTogetherRoom",
                request,
                CreateWatchTogetherRoomRequest.serializer(),
                CreateWatchTogetherRoomResponse.serializer(),
            )

        fun joinWatchTogetherRoom(request: JoinWatchTogetherRoomRequest): JoinWatchTogetherRoomResponse =
            call(
                "WatchTogetherService",
                "JoinWatchTogetherRoom",
                request,
                JoinWatchTogetherRoomRequest.serializer(),
                JoinWatchTogetherRoomResponse.serializer(),
            )

        fun syncWatchTogetherState(request: SyncWatchTogetherStateRequest): SyncWatchTogetherStateResponse =
            call(
                "WatchTogetherService",
                "SyncWatchTogetherState",
                request,
                SyncWatchTogetherStateRequest.serializer(),
                SyncWatchTogetherStateResponse.serializer(),
            )

        fun leaveWatchTogetherRoom(request: LeaveWatchTogetherRoomRequest): LeaveWatchTogetherRoomResponse =
            call(
                "WatchTogetherService",
                "LeaveWatchTogetherRoom",
                request,
                LeaveWatchTogetherRoomRequest.serializer(),
                LeaveWatchTogetherRoomResponse.serializer(),
            )
    }

    /** Replay every ready mutation in an [OfflineProgressQueue] against `LibraryService`. */
    fun flushOfflineQueue(
        queue: OfflineProgressQueue,
        now: Instant = Instant.now(),
    ): DrainReport =
        queue.flushWith(now) { item ->
            runCatching {
                when (val payload = item.payload) {
                    is OfflineMutation.EpisodeProgress -> {
                        library.markEpisodeWatched(payload.toMarkEpisodeWatchedRequest(item.idempotencyKey))
                    }
                    is OfflineMutation.LibraryUpdate -> {
                        library.updateLibraryEntry(payload.toUpdateLibraryEntryRequest(item.idempotencyKey))
                    }
                }
            }.fold(
                onSuccess = { DrainAction.Ack },
                onFailure = { err -> DrainAction.Retry(err.message ?: err.javaClass.simpleName) },
            )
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

        internal val json: Json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }
    }
}
