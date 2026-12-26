package io.suyori.android

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.ProfileViewCacheStore
import io.suyori.android.ui.details.TitleDetailsContent
import io.suyori.android.ui.navigation.AppCoordinator
import io.suyori.android.ui.theme.SuyoriTheme
import io.suyori.core.CanonicalMedia
import io.suyori.core.CanonicalRef
import io.suyori.core.ClientCapabilities
import io.suyori.core.EpisodeKind
import io.suyori.core.EpisodeMetadata
import io.suyori.core.EpisodeRef
import io.suyori.core.LibraryEntry
import io.suyori.core.LocalizedText
import io.suyori.core.MediaDomain
import io.suyori.core.MediaMetadata
import io.suyori.core.PlaybackPreferences
import io.suyori.core.Profile
import io.suyori.core.StreamSelectionMode
import io.suyori.core.SuyoriConnectClient
import io.suyori.core.WatchStatus
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class EpisodeWatchedProgressTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        ProfileViewCacheStore.clearAll()
        SingletonImageLoader.setUnsafe(ScreenshotFixtures.imageLoader(RuntimeEnvironment.getApplication()))
    }

    @After
    fun tearDown() {
        ProfileViewCacheStore.clearAll()
    }

    private fun testMedia(progressCount: Int, watchedEpisodeIds: List<String>): CanonicalMedia = CanonicalMedia(
        ref = CanonicalRef("series-1", MediaDomain.MEDIA_DOMAIN_ANIME),
        metadata = MediaMetadata(
            domain = MediaDomain.MEDIA_DOMAIN_ANIME,
            titles = listOf(LocalizedText("en", "Northern Horizon")),
            releaseYear = 2025,
            totalEpisodes = 10,
        ),
        profileEntry = LibraryEntry(
            profileId = "p-1",
            media = CanonicalRef("series-1", MediaDomain.MEDIA_DOMAIN_ANIME),
            status = WatchStatus.WATCH_STATUS_WATCHING,
            progressCount = progressCount,
            watchedEpisodeIds = watchedEpisodeIds,
        ),
    )

    private fun testEpisodes(includeSpecial: Boolean = false): List<EpisodeMetadata> {
        val special = if (includeSpecial) {
            listOf(
                EpisodeMetadata(
                    episodeRef = EpisodeRef(
                        canonicalEpisodeId = "series-1-sp-1",
                        canonicalMediaId = "series-1",
                        kind = EpisodeKind.EPISODE_KIND_SPECIAL,
                        episodeNumber = 1,
                    ),
                    titles = listOf(LocalizedText("en", "Bonus Special")),
                ),
            )
        } else {
            emptyList()
        }
        val regular = (1..10).map { num ->
            EpisodeMetadata(
                episodeRef = EpisodeRef(
                    canonicalEpisodeId = "series-1-ep-$num",
                    canonicalMediaId = "series-1",
                    kind = EpisodeKind.EPISODE_KIND_REGULAR,
                    episodeNumber = num,
                ),
                titles = listOf(LocalizedText("en", "Chapter $num")),
            )
        }
        return special + regular
    }

    @Test
    @Config(qualifiers = "w1280dp-h1400dp-hdpi")
    fun titleDetailsMarksEps1To7WatchedAndResumesEp8WhenProgress7AndWatchedHasOnlyEp1() {
        val played = mutableListOf<EpisodeRef?>()
        rule.setContent {
            SuyoriTheme(isTv = true) {
                TitleDetailsContent(
                    media = testMedia(progressCount = 7, watchedEpisodeIds = listOf("series-1-ep-1")),
                    episodes = testEpisodes(includeSpecial = true),
                    relations = emptyList(),
                    loading = false,
                    error = null,
                    expandSynopsis = false,
                    primaryFocusRequester = null,
                    onBack = {}, onRetry = {}, onToggleSynopsis = {},
                    onPlay = { _, ep -> played += ep },
                    onOpenVersions = { _, _ -> },
                    onEditLibrary = {}, onOpenRelated = {}, onToggleEpisodeWatched = { _, _, _ -> },
                )
            }
        }
        rule.waitForIdle()

        assertEquals(7, rule.onAllNodesWithContentDescription("Watched", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertTrue(rule.onAllNodesWithText("Up next", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("Resume Ep 8").performClick()
        assertEquals(listOf("series-1-ep-8"), played.map { it?.canonicalEpisodeId })
    }

    @Test
    @Config(qualifiers = "w1280dp-h1400dp-hdpi")
    fun titleDetailsMarksOnlyEp1WatchedAndResumesEp2WhenProgress0AndWatchedHasEp1() {
        val played = mutableListOf<EpisodeRef?>()
        rule.setContent {
            SuyoriTheme(isTv = true) {
                TitleDetailsContent(
                    media = testMedia(progressCount = 0, watchedEpisodeIds = listOf("series-1-ep-1")),
                    episodes = testEpisodes(),
                    relations = emptyList(),
                    loading = false,
                    error = null,
                    expandSynopsis = false,
                    primaryFocusRequester = null,
                    onBack = {}, onRetry = {}, onToggleSynopsis = {},
                    onPlay = { _, ep -> played += ep },
                    onOpenVersions = { _, _ -> },
                    onEditLibrary = {}, onOpenRelated = {}, onToggleEpisodeWatched = { _, _, _ -> },
                )
            }
        }
        rule.waitForIdle()

        assertEquals(1, rule.onAllNodesWithContentDescription("Watched", useUnmergedTree = true).fetchSemanticsNodes().size)
        rule.onNodeWithText("Resume Ep 2").performClick()
        assertEquals(listOf("series-1-ep-2"), played.map { it?.canonicalEpisodeId })
    }

    @Test
    @Config(qualifiers = "w1280dp-h1400dp-hdpi")
    fun titleDetailsMarksEps1To7WatchedAndResumesEp8WhenProgress7AndWatchedIdsEmpty() {
        val played = mutableListOf<EpisodeRef?>()
        rule.setContent {
            SuyoriTheme(isTv = true) {
                TitleDetailsContent(
                    media = testMedia(progressCount = 7, watchedEpisodeIds = emptyList()),
                    episodes = testEpisodes(includeSpecial = true),
                    relations = emptyList(),
                    loading = false,
                    error = null,
                    expandSynopsis = false,
                    primaryFocusRequester = null,
                    onBack = {}, onRetry = {}, onToggleSynopsis = {},
                    onPlay = { _, ep -> played += ep },
                    onOpenVersions = { _, _ -> },
                    onEditLibrary = {}, onOpenRelated = {}, onToggleEpisodeWatched = { _, _, _ -> },
                )
            }
        }
        rule.waitForIdle()

        assertEquals(7, rule.onAllNodesWithContentDescription("Watched", useUnmergedTree = true).fetchSemanticsNodes().size)
        rule.onNodeWithText("Resume Ep 8").performClick()
        assertEquals(listOf("series-1-ep-8"), played.map { it?.canonicalEpisodeId })
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp-hdpi")
    fun coordinatorResumeFromCardSelectsEp8WhenProgress7AndWatchedHasOnlyEp1() {
        val listOptionsBodies = CopyOnWriteArrayList<String>()
        val server = LoopbackServer { path, body ->
            when (path) {
                "/suyori.api.v1.ViewService/GetLayout" -> 200 to """
                    {
                      "shelves": [
                        {
                          "shelfId": "continue_watching",
                          "title": "Continue Watching",
                          "items": [
                            {
                              "ref": { "canonicalId": "series-1", "domain": "MEDIA_DOMAIN_ANIME" },
                              "metadata": {
                                "domain": "MEDIA_DOMAIN_ANIME",
                                "titles": [{ "language": "en", "value": "Northern Horizon" }],
                                "releaseYear": 2025,
                                "totalEpisodes": 10
                              },
                              "profileEntry": {
                                "profileId": "profile-progress",
                                "status": "WATCH_STATUS_WATCHING",
                                "progressCount": 7,
                                "watchedEpisodeIds": ["series-1-ep-1"]
                              }
                            }
                          ]
                        }
                      ]
                    }
                """.trimIndent()
                "/suyori.api.v1.MediaService/GetMedia" -> {
                    val epsJson = (1..10).joinToString(",") { num ->
                        """
                        {
                          "episodeRef": {
                            "canonicalEpisodeId": "series-1-ep-$num",
                            "canonicalMediaId": "series-1",
                            "kind": "EPISODE_KIND_REGULAR",
                            "episodeNumber": $num
                          },
                          "titles": [{ "language": "en", "value": "Chapter $num" }]
                        }
                        """.trimIndent()
                    }
                    200 to """
                        {
                          "media": {
                            "ref": { "canonicalId": "series-1", "domain": "MEDIA_DOMAIN_ANIME" },
                            "metadata": {
                              "domain": "MEDIA_DOMAIN_ANIME",
                              "titles": [{ "language": "en", "value": "Northern Horizon" }],
                              "releaseYear": 2025,
                              "totalEpisodes": 10
                            },
                            "profileEntry": {
                              "profileId": "profile-progress",
                              "status": "WATCH_STATUS_WATCHING",
                              "progressCount": 7,
                              "watchedEpisodeIds": ["series-1-ep-1"]
                            }
                          },
                          "episodes": [$epsJson]
                        }
                    """.trimIndent()
                }
                "/suyori.api.v1.PlaybackService/ListPlaybackOptions" -> {
                    listOptionsBodies.add(body)
                    200 to """
                        {
                          "options": [
                            {
                              "optionId": "opt-8",
                              "releaseTitle": "Northern.Horizon.08.1080p.HEVC",
                              "totalScore": 95,
                              "availability": "AVAILABILITY_STATE_INSTANT_CACHED",
                              "predictedMode": "DELIVERY_MODE_DIRECT_STREAM",
                              "height": 1080,
                              "videoCodec": "hevc",
                              "audioCodec": "aac"
                            }
                          ]
                        }
                    """.trimIndent()
                }
                else -> 200 to "{}"
            }
        }
        try {
            val client = SuyoriConnectClient(baseUrl = "http://127.0.0.1:${server.port}", accessToken = "test-token")
            val sync = ProfileSync(RuntimeEnvironment.getApplication(), client, userId = "u-1", profileId = "profile-progress")
            val profile = Profile(
                profileId = "profile-progress",
                userId = "u-1",
                name = "Tester",
                isDefault = true,
                playbackPreferences = PlaybackPreferences(
                    streamSelectionMode = StreamSelectionMode.STREAM_SELECTION_MODE_ALWAYS_CHOOSE,
                ),
            )
            rule.setContent {
                SuyoriTheme(isTv = true) {
                    AppCoordinator(
                        profile = sync,
                        activeProfile = profile,
                        allProfiles = listOf(profile),
                        tv = true,
                        onSwitchProfile = {},
                        onProfileUpdated = {},
                        onSignOut = {},
                        capabilitiesProvider = {
                            ClientCapabilities(
                                clientId = "suyori-android-test",
                                platform = "android",
                                playerEngine = "media3",
                                videoCodecs = listOf("hevc"),
                                audioCodecs = listOf("aac"),
                                maxHeight = 1080,
                                maxBitDepth = 10,
                                maxAudioChannels = 2,
                            )
                        },
                    )
                }
            }
            rule.waitUntil(timeoutMillis = 5_000L) {
                rule.onAllNodesWithText("Resume Ep 8").fetchSemanticsNodes().isNotEmpty()
            }
            rule.onNodeWithText("Resume Ep 8").performClick()
            rule.waitUntil(timeoutMillis = 5_000L) {
                rule.onAllNodesWithTag("versions-header").fetchSemanticsNodes().isNotEmpty() &&
                    listOptionsBodies.isNotEmpty()
            }
            assertTrue(
                "Expected ListPlaybackOptions to target series-1-ep-8, got: $listOptionsBodies",
                listOptionsBodies.any { it.contains("\"canonicalEpisodeId\":\"series-1-ep-8\"") },
            )
        } finally {
            server.stop()
        }
    }

    private class LoopbackServer(private val handler: (path: String, body: String) -> Pair<Int, String>) {
        private val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        private val executor = Executors.newCachedThreadPool()
        @Volatile private var running = true
        val port: Int get() = socket.localPort

        init {
            executor.execute {
                while (running) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    executor.execute { handleClient(client) }
                }
            }
        }

        private fun handleClient(client: Socket) {
            client.use { sock ->
                val input = BufferedInputStream(sock.getInputStream())
                val requestLine = readLine(input) ?: return
                val path = requestLine.split(" ").getOrNull(1)?.substringBefore('?') ?: "/"
                var contentLength = 0
                while (true) {
                    val header = readLine(input) ?: break
                    if (header.isEmpty()) break
                    if (header.startsWith("content-length:", ignoreCase = true)) {
                        contentLength = header.substringAfter(':').trim().toIntOrNull() ?: 0
                    }
                }
                val bodyBytes = ByteArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val n = input.read(bodyBytes, read, contentLength - read)
                    if (n <= 0) break
                    read += n
                }
                val body = String(bodyBytes, 0, read, Charsets.UTF_8)
                val (status, response) = handler(path, body)
                val payload = response.toByteArray(Charsets.UTF_8)
                val reason = if (status in 200..299) "OK" else "Error"
                val head = (
                    "HTTP/1.1 $status $reason\r\n" +
                        "Content-Type: application/json\r\n" +
                        "Content-Length: ${payload.size}\r\n" +
                        "Connection: close\r\n\r\n"
                    ).toByteArray(Charsets.US_ASCII)
                val out = sock.getOutputStream()
                out.write(head)
                out.write(payload)
                out.flush()
            }
        }

        private fun readLine(input: BufferedInputStream): String? {
            val buf = ByteArrayOutputStream()
            while (true) {
                val b = input.read()
                if (b == -1) return if (buf.size() == 0) null else buf.toString(Charsets.US_ASCII.name())
                if (b == '\n'.code) {
                    return buf.toString(Charsets.US_ASCII.name()).removeSuffix("\r")
                }
                buf.write(b)
            }
        }

        fun stop() {
            running = false
            runCatching { socket.close() }
            executor.shutdownNow()
        }
    }
}
