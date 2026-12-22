package io.suyori.core

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.Collections
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ConnectClientTest {
    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    private val seenPaths = Collections.synchronizedList(mutableListOf<String>())
    private val seenAuthHeaders = Collections.synchronizedList(mutableListOf<String?>())
    private val seenProtocolVersions = Collections.synchronizedList(mutableListOf<String?>())
    private val seenMarkBodies = Collections.synchronizedList(mutableListOf<String>())

    @BeforeTest
    fun setUp() {
        seenPaths.clear()
        seenAuthHeaders.clear()
        seenProtocolVersions.clear()
        seenMarkBodies.clear()

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            seenPaths.add(path)
            seenAuthHeaders.add(exchange.requestHeaders.getFirst("Authorization"))
            seenProtocolVersions.add(exchange.requestHeaders.getFirst("Connect-Protocol-Version"))
            val reqBody = exchange.requestBody.readBytes().toString(StandardCharsets.UTF_8)
            exchange.requestBody.close()
            if (path == "/suyori.api.v1.LibraryService/MarkEpisodeWatched") {
                seenMarkBodies.add(reqBody)
            }

            val (status, responseBody) = when (path) {
                "/suyori.api.v1.AuthService/ListAuthProviders" -> 200 to """
                    {"providers":[{"pluginId":"identity_oidc","displayName":"OIDC","supportsOidcPkce":true,"supportsDeviceFlow":true}]}
                """.trimIndent()
                "/suyori.api.v1.AuthService/BeginLogin" -> 200 to """
                    {"authorizationUrl":"https://id.example.org/authorize?state=s1","state":"s1"}
                """.trimIndent()
                "/suyori.api.v1.AuthService/FinishLogin" -> 200 to """
                    {"tokens":{"accessToken":"android-token-123","refreshToken":"android-refresh","expiresAt":"2030-01-01T00:00:00Z"},"user":{"userId":"u1","username":"ren","displayName":"Ren","roles":["member"],"canManageMultipleProfiles":true}}
                """.trimIndent()
                "/suyori.api.v1.AuthService/BeginDeviceLogin" -> 200 to """
                    {"deviceCode":"dev-1","userCode":"WXYZ-1234","verificationUri":"https://id.example.org/device","expiresInSeconds":600,"pollIntervalSeconds":5}
                """.trimIndent()
                "/suyori.api.v1.ProfileService/ListProfiles" -> 200 to """
                    {"profiles":[{"profileId":"prof-1","userId":"u1","name":"Living Room TV","isDefault":true}]}
                """.trimIndent()
                "/suyori.api.v1.ViewService/GetLayout" -> 200 to """
                    {"shelves":[{"shelfId":"home_continue","title":"Continue Watching","placement":"home","degraded":true,"degradationReason":"Metadata cache warming"}],"profileCustomizationAllowed":true}
                """.trimIndent()
                "/suyori.api.v1.MediaService/GetMedia" -> 200 to """
                    {"media":{"ref":{"canonicalId":"media-01","domain":"MEDIA_DOMAIN_ANIME"},"metadata":{"domain":"MEDIA_DOMAIN_ANIME","titles":[{"language":"en","value":"Starlight Chronicle"}]}}}
                """.trimIndent()
                "/suyori.api.v1.PlaybackService/ResolvePlayback" -> {
                    val mode = "DELIVERY_MODE_DIRECT_STREAM"
                    200 to """
                        {
                          "primaryStream":{"sessionId":"s-1","deliveryMode":"$mode","streamUrl":"https://cdn.example.org/ep01.mkv","container":"mkv","videoCodec":"hevc","audioCodec":"aac","hdrProfile":"HDR_PROFILE_HDR10","width":3840,"height":2160},
                          "subtitles":[{"trackId":"sub-1","language":"en","label":"English ASS","format":"ass"}],
                          "segments":[{"kind":"MEDIA_SEGMENT_KIND_INTRO","startSeconds":90.0,"endSeconds":180.0,"sourcePluginId":"segments"}],
                          "trace":{"traceId":"trace-android-1","selectedMode":"$mode","selectedSourcePluginId":"source_http","decisions":[{"step":"capability_match","candidateId":"cand-1","outcome":"selected","reason":"Direct play supported"}]}
                        }
                    """.trimIndent()
                }
                "/suyori.api.v1.LibraryService/UpdateLibraryEntry" -> 200 to """
                    {"entry":{"profileId":"prof-1","status":"WATCH_STATUS_PAUSED","scoreNormalized":88}}
                """.trimIndent()
                "/suyori.api.v1.LibraryService/MarkEpisodeWatched" -> 200 to """
                    {"entry":{"profileId":"prof-1","progressCount":1,"watchedEpisodeIds":["ep-01"]}}
                """.trimIndent()
                "/suyori.api.v1.WatchTogetherService/CreateWatchTogetherRoom" -> 200 to """
                    {"room":{"roomId":"room-99","hostProfileId":"prof-1","playing":true,"positionSeconds":120.0,"playbackRate":1.0,"revision":1,"stateTimestamp":"2027-01-15T08:00:00Z","participantProfileIds":["prof-1"]}}
                """.trimIndent()
                "/suyori.api.v1.WatchTogetherService/LeaveWatchTogetherRoom" -> 200 to "{}"
                "/suyori.api.v1.MediaService/SearchMedia" -> 404 to """
                    {"code":"not_found","message":"no matching titles"}
                """.trimIndent()
                else -> 404 to """{"code":"unimplemented","message":"unknown path $path"}"""
            }

            val bytes = responseBody.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @AfterTest
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun exercisesAllSevenPublicServicesOfflineFlushAndErrorHandling() {
        val anonClient = SuyoriConnectClient(baseUrl)

        // 1. AuthService (PKCE + Device Code)
        val providers = anonClient.auth.listAuthProviders()
        assertEquals(1, providers.providers.size)
        assertTrue(providers.providers[0].supportsOidcPkce)
        assertTrue(providers.providers[0].supportsDeviceFlow)

        val pkce = PkcePair.generate()
        val begin = anonClient.auth.beginLogin(
            BeginLoginRequest("identity_oidc", "suyori://callback", pkce.codeChallenge),
        )
        assertEquals("s1", begin.state)

        val finish = anonClient.auth.finishLogin(
            FinishLoginRequest("identity_oidc", "auth-code", begin.state, "suyori://callback", pkce.codeVerifier),
        )
        val accessToken = assertNotNull(finish.tokens?.accessToken)
        assertEquals("android-token-123", accessToken)

        val device = anonClient.auth.beginDeviceLogin(BeginDeviceLoginRequest("identity_oidc"))
        assertEquals("WXYZ-1234", device.userCode)

        val client = anonClient.withBearerToken(accessToken)

        // 2. ProfileService
        val profiles = client.profiles.listProfiles()
        assertEquals("prof-1", profiles.profiles.first().profileId)

        // 3. ViewService (includes degraded shelf indicator)
        val layout = client.views.getLayout(GetLayoutRequest("prof-1", "home", 20))
        assertEquals("home_continue", layout.shelves.first().shelfId)
        assertTrue(layout.shelves.first().degraded)
        assertEquals("Metadata cache warming", layout.shelves.first().degradationReason)

        // 4. MediaService
        val media = client.media.getMedia(GetMediaRequest("prof-1", "media-01"))
        assertEquals("Starlight Chronicle", media.media?.primaryTitle())

        // 5. PlaybackService (Media3)
        val result = client.playback.resolvePlayback(
            ResolvePlaybackRequest(
                profileId = "prof-1",
                canonicalMediaId = "media-01",
                canonicalEpisodeId = "ep-01",
                client = ClientCapabilities("device", "android", "media3_exoplayer"),
            ),
        )
        assertEquals(DeliveryMode.DELIVERY_MODE_DIRECT_STREAM, result.trace?.selectedMode)
        assertEquals("ass", result.subtitles.first().format)
        assertEquals(MediaSegmentKind.MEDIA_SEGMENT_KIND_INTRO, result.segments.first().kind)

        // 6. LibraryService via OfflineProgressQueue.flushOfflineQueue
        val queue = OfflineProgressQueue()
        val now = Instant.parse("2027-01-15T08:00:00Z")
        queue.enqueueLibraryUpdate(
            OfflineMutation.LibraryUpdate(
                profileId = "prof-1",
                canonicalMediaId = "media-01",
                status = WatchStatus.WATCH_STATUS_PAUSED,
                scoreNormalized = 88,
            ),
            now = now,
        )
        queue.enqueueEpisodeProgress(
            OfflineMutation.EpisodeProgress(
                profileId = "prof-1",
                canonicalMediaId = "media-01",
                canonicalEpisodeId = "ep-01",
                watched = true,
                positionSeconds = 1380.0,
                durationSeconds = 1440.0,
            ),
            now = now,
        )
        val report = client.flushOfflineQueue(queue, now)
        assertEquals(2, report.acknowledged)
        assertEquals(0, report.retried)
        assertTrue(queue.isEmpty())

        // 7. WatchTogetherService
        val room = assertNotNull(
            client.watchTogether.createWatchTogetherRoom(
                CreateWatchTogetherRoomRequest("prof-1", "media-01", "ep-01"),
            ).room,
        )
        assertEquals("room-99", room.roomId)
        client.watchTogether.leaveWatchTogetherRoom(LeaveWatchTogetherRoomRequest("prof-1", room.roomId))

        // Structured ConnectRPC error parsing
        val err = assertFailsWith<ConnectRpcException> {
            client.media.searchMedia(SearchMediaRequest("prof-1", query = "nonexistent"))
        }
        assertEquals("not_found", err.code)
        assertEquals(404, err.httpStatus)

        // Public API boundary rejects OpsService
        val boundaryErr = assertFailsWith<ConnectRpcException> {
            client.call(
                service = "OpsService",
                method = "GetHealth",
                request = ListProfilesRequest(),
                requestSerializer = ListProfilesRequest.serializer(),
                responseSerializer = ListProfilesResponse.serializer(),
            )
        }
        assertEquals("permission_denied", boundaryErr.code)

        // Verify ConnectRPC protocol headers and bearer token propagation
        assertTrue(seenProtocolVersions.all { it == "1" })
        assertTrue(seenAuthHeaders.drop(4).all { it == "Bearer android-token-123" })
    }

    @Test
    fun flushOfflineQueueRoutesExplicitWatchedAndUnwatchedTogglesToMarkEpisodeWatched() {
        val client = SuyoriConnectClient(baseUrl = baseUrl, accessToken = "tok-toggle")
        val queue = OfflineProgressQueue()
        val now = Instant.parse("2027-01-15T09:00:00Z")
        queue.enqueueEpisodeProgress(
            OfflineMutation.EpisodeProgress(
                profileId = "prof-1",
                canonicalMediaId = "media-01",
                canonicalEpisodeId = "ep-01",
                watched = true,
            ),
            now = now,
        )
        queue.enqueueEpisodeProgress(
            OfflineMutation.EpisodeProgress(
                profileId = "prof-1",
                canonicalMediaId = "media-01",
                canonicalEpisodeId = "ep-02",
                watched = false,
            ),
            now = now.plusSeconds(1),
        )
        val report = client.flushOfflineQueue(queue, now.plusSeconds(2))
        assertEquals(2, report.acknowledged)
        assertEquals(0, report.dropped)
        assertEquals(0, report.retried)
        assertTrue(queue.isEmpty())
        assertEquals(2, seenMarkBodies.size)
        assertTrue(seenMarkBodies[0].contains("\"canonicalEpisodeId\":\"ep-01\""))
        assertTrue(seenMarkBodies[0].contains("\"watched\":true"))
        assertTrue(seenMarkBodies[1].contains("\"canonicalEpisodeId\":\"ep-02\""))
        assertTrue(!seenMarkBodies[1].contains("\"watched\":true"))
    }
}
