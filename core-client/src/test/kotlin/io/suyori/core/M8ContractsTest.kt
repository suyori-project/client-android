package io.suyori.core

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.Collections
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class M8ContractsTest {
    private lateinit var server: HttpServer
    private lateinit var baseUrl: String
    private val seenBodies = Collections.synchronizedMap(mutableMapOf<String, String>())

    @BeforeTest
    fun setUp() {
        seenBodies.clear()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            seenBodies[path] = exchange.requestBody.readBytes().toString(StandardCharsets.UTF_8)
            val responseBody = when (path) {
                "/suyori.api.v1.ProfileService/ListProfiles" -> """
                    {
                      "profiles": [{
                        "profileId": "p1", "userId": "u1", "name": "Main", "isDefault": true,
                        "playbackPreferences": {"streamSelectionMode": "STREAM_SELECTION_MODE_ALWAYS_CHOOSE", "autoSkipIntro": true},
                        "defaultDomain": "MEDIA_DOMAIN_ANIME"
                      }],
                      "availableTrackers": [{"pluginId": "tracker_test_a", "displayName": "Example Tracker", "domains": ["MEDIA_DOMAIN_ANIME"]}]
                    }
                """.trimIndent()
                "/suyori.api.v1.ProfileService/UpdateProfile" -> """{"profile":{"profileId":"p1","userId":"u1","name":"Renamed","isDefault":true}}"""
                "/suyori.api.v1.ProfileService/DeleteProfile" -> "{}"
                "/suyori.api.v1.MediaService/GetAiringSchedule" -> """
                    {
                      "entries": [{
                        "media": {
                          "ref": {"canonicalId": "m1", "domain": "MEDIA_DOMAIN_ANIME"},
                          "metadata": {
                            "titles": [{"language": "en", "value": "Horizon"}],
                            "artwork": [{"kind": "poster", "url": "https://img.example.org/p.jpg"}],
                            "backdropUrl": "https://img.example.org/bg.jpg",
                            "nextAiringEpisode": 4
                          },
                          "profileEntry": {"profileId": "p1", "status": "WATCH_STATUS_WATCHING", "progressCount": 3}
                        },
                        "episode": {
                          "episodeRef": {"canonicalEpisodeId": "e4", "canonicalMediaId": "m1", "episodeNumber": 4},
                          "titles": [{"language": "en", "value": "Dawn"}],
                          "airedAt": "2026-12-22T15:00:00Z",
                          "stillUrl": "https://img.example.org/e4.jpg",
                          "isFiller": true
                        }
                      }]
                    }
                """.trimIndent()
                "/suyori.api.v1.MediaService/GetMedia" -> """
                    {
                      "media": {"ref": {"canonicalId": "m1", "domain": "MEDIA_DOMAIN_ANIME"}, "metadata": {"titles": [{"language": "en", "value": "Horizon"}]}},
                      "episodes": [],
                      "relations": [{"relationType": "RELATION_TYPE_SEQUEL", "target": {"canonicalId": "m2", "domain": "MEDIA_DOMAIN_ANIME"}, "titles": [{"language": "en", "value": "Horizon II"}]}]
                    }
                """.trimIndent()
                "/suyori.api.v1.PlaybackService/ListPlaybackOptions" -> """
                    {
                      "options": [{
                        "optionId": "opt-1",
                        "releaseTitle": "Horizon.S01E04.2160p.DV.HDR10.TrueHD.mkv",
                        "totalScore": 980,
                        "badges": ["4K", "HDR"],
                        "availability": "AVAILABILITY_STATE_INSTANT_CACHED",
                        "predictedMode": "DELIVERY_MODE_DIRECT_STREAM",
                        "sizeBytes": 4200000000,
                        "height": 2160,
                        "videoCodec": "hevc",
                        "audioCodec": "truehd",
                        "hdrProfile": "HDR_PROFILE_DOLBY_VISION",
                        "dolbyVisionProfile": "DOLBY_VISION_PROFILE_DV_HDR10",
                        "audioChannels": 8,
                        "dualAudio": true,
                        "audioLanguages": ["jpn", "eng"],
                        "subtitleLanguages": ["eng"],
                        "releaseGroup": "SubsPlease",
                        "revisionTag": "v2",
                        "bitDepth": 10,
                        "sourceTier": "remux",
                        "bitrateKbps": 22500,
                        "acquisitionAllowed": false
                      }]
                    }
                """.trimIndent()
                "/suyori.api.v1.PlaybackService/ReportPlaybackFailure" -> """
                    {"playback":{"primaryStream":{"sessionId":"s-2","deliveryMode":"DELIVERY_MODE_DIRECT_STREAM","streamUrl":"/media/streams/2.mkv"},"selectedOptionId":"opt-2"}}
                """.trimIndent()
                "/suyori.api.v1.LibraryService/ListSyncConflicts" -> """
                    {"conflicts":[{"conflictId":"c1","profileId":"p1","pluginId":"tracker_test_a","pluginDisplayName":"Example Tracker","fieldName":"progress","localValue":"5","remoteValue":"3"}]}
                """.trimIndent()
                "/suyori.api.v1.LibraryService/TriggerLibrarySync" -> """{"importedEntries":2,"updatedEntries":1,"openConflicts":1}"""
                "/suyori.api.v1.LibraryService/DeleteLibraryEntry" -> """{"deleted":true}"""
                else -> "{}"
            }
            val bytes = responseBody.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @AfterTest
    fun tearDown() = server.stop(0)

    @Test
    fun decodesAndSendsM8DiscoveryScheduleLibraryAndProfileContracts() {
        val client = SuyoriConnectClient(baseUrl).withBearerToken("tok")

        val profiles = client.profiles.listProfiles()
        assertEquals(
            StreamSelectionMode.STREAM_SELECTION_MODE_ALWAYS_CHOOSE,
            profiles.profiles.single().playbackPreferences?.streamSelectionMode,
        )
        assertEquals("Example Tracker", profiles.availableTrackers.single().displayName)
        assertEquals("Renamed", client.profiles.updateProfile(UpdateProfileRequest("p1", name = "Renamed")).profile?.name)
        client.profiles.deleteProfile(DeleteProfileRequest("p2"))

        val schedule = client.media.getAiringSchedule(
            GetAiringScheduleRequest("2026-12-21T00:00:00Z", "2026-12-28T00:00:00Z", MediaDomain.MEDIA_DOMAIN_ANIME, "p1"),
        )
        val entry = schedule.entries.single()
        assertEquals("https://img.example.org/p.jpg", entry.media?.posterUrl())
        assertEquals("https://img.example.org/bg.jpg", entry.media?.backdropUrl())
        assertEquals("https://img.example.org/e4.jpg", entry.episode?.resolvedStillUrl())
        assertEquals(true, entry.episode?.isFiller)
        assertNull(entry.episode?.isRecap)

        val detail = client.media.getMedia(GetMediaRequest("p1", "m1"))
        assertEquals(RelationType.RELATION_TYPE_SEQUEL, detail.relations.single().relationType)
        assertEquals("Horizon II", detail.relations.single().primaryTitle())

        val options = client.playback.listPlaybackOptions(
            ListPlaybackOptionsRequest(
                "p1", "m1", "e4",
                ClientCapabilities("c", "android", "media3"),
                bypassDiscoveryCache = true,
            ),
        )
        val opt = options.options.single()
        assertEquals(2160, opt.height)
        assertEquals(DolbyVisionProfile.DOLBY_VISION_PROFILE_DV_HDR10, opt.dolbyVisionProfile)
        assertEquals(true, opt.dualAudio)
        assertEquals("SubsPlease", opt.releaseGroup)
        assertEquals("remux", opt.sourceTier)
        assertEquals(22500, opt.bitrateKbps)

        val retry = client.playback.reportPlaybackFailure(
            ReportPlaybackFailureRequest("p1", "s-1", PlaybackFailureReason.PLAYBACK_FAILURE_REASON_DECODE, listOf("opt-0")),
        )
        assertEquals("s-2", retry.playback?.primaryStream?.sessionId)
        assertEquals("opt-2", retry.playback?.selectedOptionId)

        val conflicts = client.library.listSyncConflicts(ListSyncConflictsRequest("p1"))
        assertEquals("c1", conflicts.conflicts.single().conflictId)
        assertEquals("Example Tracker", conflicts.conflicts.single().displayName())
        val sync = client.library.triggerLibrarySync(TriggerLibrarySyncRequest("p1"))
        assertEquals(1, sync.openConflicts)
        assertTrue(client.library.deleteLibraryEntry(DeleteLibraryEntryRequest("p1", "m1")).deleted)

        val deleteBody = assertNotNull(seenBodies["/suyori.api.v1.LibraryService/DeleteLibraryEntry"])
        assertTrue(deleteBody.contains("m1"))
    }
}
