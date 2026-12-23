package io.suyori.android

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.ProfileViewCacheStore
import io.suyori.android.session.ScrollPosition
import io.suyori.android.ui.components.rememberDelayedLoading
import io.suyori.android.ui.details.TitleDetailsContent
import io.suyori.android.ui.navigation.AppCoordinator
import io.suyori.android.ui.streams.StreamSelectorContent
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriTheme
import io.suyori.core.CanonicalMedia
import io.suyori.core.CanonicalRef
import io.suyori.core.ClientCapabilities
import io.suyori.core.EpisodeRef
import io.suyori.core.LocalizedText
import io.suyori.core.MediaDomain
import io.suyori.core.MediaMetadata
import io.suyori.core.PlaybackPreferences
import io.suyori.core.Profile
import io.suyori.core.RenderedShelf
import io.suyori.core.StreamSelectionMode
import io.suyori.core.SuyoriConnectClient
import io.suyori.core.WatchStatus
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class VisualStabilityAndCacheTest {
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

    @Test
    fun profileViewCacheIsolatesProfilesAndRestoresScrollPosition() {
        val cacheA = ProfileViewCacheStore.forProfile("profile-a")
        val cacheB = ProfileViewCacheStore.forProfile("profile-b")
        cacheA.putHomeShelves("home", ScreenshotFixtures.homeShelves)
        cacheA.putScrollPosition("home:home", ScrollPosition(firstVisibleItemIndex = 2, firstVisibleItemScrollOffset = 48))
        cacheA.putLibraryPage(WatchStatus.WATCH_STATUS_WATCHING, MediaDomain.MEDIA_DOMAIN_ANIME, ScreenshotFixtures.sampleTitles)

        assertNotNull(cacheA.getHomeShelves("home"))
        assertNull(cacheB.getHomeShelves("home"))
        assertEquals(ScrollPosition(2, 48), cacheA.getScrollPosition("home:home"))
        assertEquals(ScrollPosition(0, 0), cacheB.getScrollPosition("home:home"))

        ProfileViewCacheStore.clearProfile("profile-a")
        assertNull(ProfileViewCacheStore.forProfile("profile-a").getHomeShelves("home"))
        assertEquals(ScrollPosition(0, 0), ProfileViewCacheStore.forProfile("profile-a").getScrollPosition("home:home"))
    }

    @Test
    fun skeletonIsSuppressedBelow150msAndShownAfterDelay() {
        var loading by mutableStateOf(true)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val showSkeleton = rememberDelayedLoading(loading, delayMs = 150L)
            Text(if (showSkeleton) "SKELETON" else "QUIET")
        }
        // Start LaunchedEffect on the initial frame, then stay quiet below 150ms.
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(100L)
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("QUIET").fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("SKELETON").fetchSemanticsNodes().isEmpty())

        // After 150ms elapses, skeleton becomes visible.
        rule.mainClock.advanceTimeBy(100L)
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("SKELETON").fetchSemanticsNodes().isNotEmpty())

        // Completing load hides skeleton immediately.
        rule.mainClock.autoAdvance = true
        rule.runOnIdle { loading = false }
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("QUIET").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp-hdpi")
    fun alwaysChooseModeHidesStandaloneVersionsAndOpensSelectorDirectly() {
        val played = mutableListOf<EpisodeRef?>()
        val openedVersions = mutableListOf<EpisodeRef?>()
        rule.setContent {
            SuyoriTheme(isTv = true) {
                TitleDetailsContent(
                    media = ScreenshotFixtures.detailMedia,
                    episodes = ScreenshotFixtures.detailEpisodes,
                    relations = ScreenshotFixtures.detailRelations,
                    loading = false,
                    error = null,
                    expandSynopsis = false,
                    primaryFocusRequester = null,
                    alwaysChooseStream = true,
                    onBack = {}, onRetry = {}, onToggleSynopsis = {},
                    onPlay = { _, ep -> played += ep },
                    onOpenVersions = { _, ep -> openedVersions += ep },
                    onEditLibrary = {}, onOpenRelated = {}, onToggleEpisodeWatched = { _, _, _ -> },
                )
            }
        }
        rule.waitForIdle()
        // No standalone Versions button or split chevron should exist in ALWAYS_CHOOSE mode.
        assertTrue(rule.onAllNodesWithContentDescription("Versions").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithContentDescription("Choose version").fetchSemanticsNodes().isEmpty())

        // Clicking hero Play opens Versions directly.
        rule.onNodeWithText("Resume S01E03").performClick()
        assertTrue(played.isEmpty())
        assertEquals(1, openedVersions.size)

        // Episode overflow menu retains Choose version in BOTH ALWAYS_CHOOSE and AUTO_PLAY modes.
        rule.onAllNodesWithContentDescription("Episode options")[0].performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("Choose version").fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("Mark unwatched").fetchSemanticsNodes().isNotEmpty() ||
            rule.onAllNodesWithText("Mark watched").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("Choose version").performClick()
        assertEquals(2, openedVersions.size)
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp-hdpi")
    fun autoPlayModeShowsSplitChevronAndEpisodeMenuChooseVersion() {
        val played = mutableListOf<EpisodeRef?>()
        val openedVersions = mutableListOf<EpisodeRef?>()
        rule.setContent {
            SuyoriTheme(isTv = true) {
                TitleDetailsContent(
                    media = ScreenshotFixtures.detailMedia,
                    episodes = ScreenshotFixtures.detailEpisodes,
                    relations = ScreenshotFixtures.detailRelations,
                    loading = false,
                    error = null,
                    expandSynopsis = false,
                    primaryFocusRequester = null,
                    alwaysChooseStream = false,
                    onBack = {}, onRetry = {}, onToggleSynopsis = {},
                    onPlay = { _, ep -> played += ep },
                    onOpenVersions = { _, ep -> openedVersions += ep },
                    onEditLibrary = {}, onOpenRelated = {}, onToggleEpisodeWatched = { _, _, _ -> },
                )
            }
        }
        rule.waitForIdle()
        // Hero shows compact split chevron, no standalone Versions icon button.
        assertTrue(rule.onAllNodesWithContentDescription("Versions").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithContentDescription("Choose version").performClick()
        assertEquals(1, openedVersions.size)
        assertTrue(played.isEmpty())

        // Primary hero Play click starts 1-click playback.
        rule.onNodeWithText("Resume S01E03").performClick()
        assertEquals(1, played.size)

        // Episode overflow menu exposes Choose version.
        rule.onAllNodesWithContentDescription("Episode options")[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Choose version").performClick()
        assertEquals(2, openedVersions.size)
    }

    private fun assertVersionsHeaderNonOverlapping(isTv: Boolean, isPhone: Boolean) {
        val longTitle = "Beyond the Northern Ridge: Extended Director's Edition Chronicle"
        rule.setContent {
            SuyoriTheme(isTv = isTv) {
                Box(Modifier.fillMaxSize().background(SuyoriPalette.ModalBackdrop), Alignment.Center) {
                    val modalMod = if (isPhone) {
                        Modifier.fillMaxWidth().heightIn(max = 680.dp)
                            .clip(RoundedCornerShape(topStart = SuyoriRadii.SheetTop, topEnd = SuyoriRadii.SheetTop))
                            .background(SuyoriPalette.SurfaceFrostedModal)
                    } else {
                        Modifier.width(if (isTv) 920.dp else 720.dp).fillMaxHeight(0.84f)
                            .clip(RoundedCornerShape(SuyoriRadii.Xl))
                            .background(SuyoriPalette.SurfaceFrostedModal)
                            .border(1.dp, SuyoriPalette.BorderDefault, RoundedCornerShape(SuyoriRadii.Xl))
                    }
                    Box(modalMod) {
                        StreamSelectorContent(
                            title = longTitle,
                            subtitle = "S01E03",
                            options = ScreenshotFixtures.streamOptions,
                            loading = false,
                            activeOptionId = "opt-1",
                            savedPositionSeconds = 540.0,
                            acquiringOptionId = null,
                            acquiringProgress = null,
                            onSelectOption = { _, _ -> },
                            onCancelAcquire = {},
                            onRefresh = {},
                            onDismiss = {},
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        val titleBounds = rule.onNodeWithTag("versions-title").getUnclippedBoundsInRoot()
        val refreshBounds = rule.onNodeWithTag("versions-refresh").getUnclippedBoundsInRoot()
        val closeBounds = rule.onNodeWithTag("versions-close").getUnclippedBoundsInRoot()

        assertFalse("Title overlaps Refresh ($titleBounds vs $refreshBounds)", titleBounds.right > refreshBounds.left)
        assertFalse("Refresh overlaps Close ($refreshBounds vs $closeBounds)", refreshBounds.right > closeBounds.left)
        assertTrue("Refresh button missing width", (refreshBounds.right - refreshBounds.left) >= 44.dp)
        assertTrue("Close button missing width", (closeBounds.right - closeBounds.left) >= 44.dp)
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi") fun versionsHeaderCleanOnPhone() =
        assertVersionsHeaderNonOverlapping(isTv = false, isPhone = true)

    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi") fun versionsHeaderCleanOnTablet() =
        assertVersionsHeaderNonOverlapping(isTv = false, isPhone = false)

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun versionsHeaderCleanOnTv() =
        assertVersionsHeaderNonOverlapping(isTv = true, isPhone = false)

    private class LoopbackServer(
        private val handler: (path: String, body: String) -> Pair<Int, String>,
    ) {
        private val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        private val executor: ExecutorService = Executors.newCachedThreadPool()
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
                    val s = buf.toString(Charsets.US_ASCII.name())
                    return s.removeSuffix("\r")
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

    private fun startLoopbackServer(handler: (path: String, body: String) -> Pair<Int, String>): LoopbackServer =
        LoopbackServer(handler)

    private fun stopLoopbackServer(server: LoopbackServer) {
        server.stop()
    }

    private fun multiShelfLayoutJson(prefix: String, count: Int = 6): String {
        val shelves = (0 until count).joinToString(",") { idx ->
            val items = (1..3).joinToString(",") { itemIdx ->
                """
                {
                  "ref": { "canonicalId": "$prefix-$idx-$itemIdx", "domain": "MEDIA_DOMAIN_ANIME" },
                  "metadata": {
                    "domain": "MEDIA_DOMAIN_ANIME",
                    "titles": [{ "language": "en", "value": "$prefix Title $idx-$itemIdx" }],
                    "releaseYear": 2025
                  }
                }
                """.trimIndent()
            }
            """{ "shelfId": "$prefix-shelf-$idx", "title": "$prefix Shelf $idx", "items": [$items] }"""
        }
        return """{ "shelves": [$shelves] }"""
    }

    private fun layoutJson(shelfId: String, shelfTitle: String, mediaId: String, mediaTitle: String): String = """
        {
          "shelves": [
            {
              "shelfId": "$shelfId",
              "title": "$shelfTitle",
              "items": [
                {
                  "ref": { "canonicalId": "$mediaId", "domain": "MEDIA_DOMAIN_ANIME" },
                  "metadata": {
                    "domain": "MEDIA_DOMAIN_ANIME",
                    "titles": [{ "language": "en", "value": "$mediaTitle" }],
                    "releaseYear": 2025,
                    "totalEpisodes": 12
                  }
                }
              ]
            }
          ]
        }
    """.trimIndent()

    private fun mediaDetailJson(mediaId: String, mediaTitle: String): String = """
        {
          "media": {
            "ref": { "canonicalId": "$mediaId", "domain": "MEDIA_DOMAIN_ANIME" },
            "metadata": {
              "domain": "MEDIA_DOMAIN_ANIME",
              "titles": [{ "language": "en", "value": "$mediaTitle" }],
              "releaseYear": 2025,
              "totalEpisodes": 2
            }
          },
          "episodes": [
            {
              "episodeRef": { "canonicalEpisodeId": "$mediaId-ep-1", "episodeNumber": 1, "seasonNumber": 1 },
              "titles": [{ "language": "en", "value": "Departure" }]
            },
            {
              "episodeRef": { "canonicalEpisodeId": "$mediaId-ep-2", "episodeNumber": 2, "seasonNumber": 1 },
              "titles": [{ "language": "en", "value": "Signal" }]
            }
          ]
        }
    """.trimIndent()

    private fun testProfile(
        server: LoopbackServer,
        profileId: String = "profile-l3",
        streamSelectionMode: StreamSelectionMode = StreamSelectionMode.STREAM_SELECTION_MODE_ALWAYS_CHOOSE,
    ): Pair<ProfileSync, Profile> {
        val port = server.port
        val client = SuyoriConnectClient(baseUrl = "http://127.0.0.1:$port", accessToken = "test-token")
        val sync = ProfileSync(RuntimeEnvironment.getApplication(), client, userId = "user-l3", profileId = profileId)
        val profile = Profile(
            profileId = profileId,
            userId = "user-l3",
            name = "Tester",
            isDefault = true,
            playbackPreferences = PlaybackPreferences(streamSelectionMode = streamSelectionMode),
        )
        return sync to profile
    }

    private fun syntheticShelf(prefix: String, index: Int): RenderedShelf = RenderedShelf(
        shelfId = "$prefix-shelf-$index",
        title = "$prefix Shelf $index",
        items = (1..3).map { itemIdx ->
            CanonicalMedia(
                ref = CanonicalRef(canonicalId = "$prefix-$index-$itemIdx", domain = MediaDomain.MEDIA_DOMAIN_ANIME),
                metadata = MediaMetadata(
                    domain = MediaDomain.MEDIA_DOMAIN_ANIME,
                    titles = listOf(LocalizedText("en", "$prefix Title $index-$itemIdx")),
                    releaseYear = 2025,
                ),
            )
        },
    )

    @Test
    @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun outOfOrderResponsesNeverOverwriteFreshContentOrShiftHeroControls() {
        val homeRequested = CountDownLatch(1)
        val releaseHome = CountDownLatch(1)
        val server = startLoopbackServer { path, body ->
            when {
                path == "/suyori.api.v1.ViewService/GetLayout" && body.contains("\"anime_home\"") ->
                    200 to layoutJson("anime-fresh", "Anime Shelf Fresh", "anime-1", "Fresh Anime Title")
                path == "/suyori.api.v1.ViewService/GetLayout" && body.contains("\"home\"") -> {
                    homeRequested.countDown()
                    releaseHome.await(5, TimeUnit.SECONDS)
                    200 to layoutJson("home-stale", "Stale Home Shelf", "home-1", "Stale Home Title")
                }
                else -> 200 to "{}"
            }
        }
        try {
            val (sync, profile) = testProfile(server, profileId = "profile-ooo")
            rule.setContent {
                SuyoriTheme(isTv = false) {
                    AppCoordinator(
                        profile = sync,
                        activeProfile = profile,
                        allProfiles = listOf(profile),
                        tv = false,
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
            assertTrue("Initial home layout request did not arrive", homeRequested.await(5, TimeUnit.SECONDS))

            // Switch to Anime before the slow home request finishes.
            rule.onNodeWithText("Anime").performClick()
            rule.waitUntil(timeoutMillis = 5_000L) {
                rule.onAllNodesWithText("Anime Shelf Fresh").fetchSemanticsNodes().isNotEmpty()
            }
            val detailsBoundsBefore = rule.onNodeWithContentDescription("Details").getUnclippedBoundsInRoot()

            // Release the delayed stale home response and verify it is ignored with zero displacement.
            releaseHome.countDown()
            Thread.sleep(250L)
            rule.waitForIdle()
            assertTrue(rule.onAllNodesWithText("Anime Shelf Fresh").fetchSemanticsNodes().isNotEmpty())
            assertTrue(rule.onAllNodesWithText("Stale Home Shelf").fetchSemanticsNodes().isEmpty())
            assertTrue(rule.onAllNodesWithText("Stale Home Title").fetchSemanticsNodes().isEmpty())

            val detailsBoundsAfter = rule.onNodeWithContentDescription("Details").getUnclippedBoundsInRoot()
            assertTrue(
                "Hero Details button shifted vertically ($detailsBoundsBefore -> $detailsBoundsAfter)",
                abs(detailsBoundsAfter.top.value - detailsBoundsBefore.top.value) <= 1f,
            )
        } finally {
            releaseHome.countDown()
            stopLoopbackServer(server)
        }
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun keyedTabSwitchAndBackNavigationRestoreScrollWithoutSkeletonFlash() {
        val homeShelves = (0..5).map { syntheticShelf("Home", it) }
        val animeShelves = (0..5).map { syntheticShelf("Anime", it) }
        val cache = ProfileViewCacheStore.forProfile("profile-scroll")
        cache.putHomeShelves("home", homeShelves)
        cache.putScrollPosition("home:home", ScrollPosition(firstVisibleItemIndex = 3, firstVisibleItemScrollOffset = 0))
        cache.putHomeShelves("anime_home", animeShelves)
        cache.putScrollPosition("home:anime_home", ScrollPosition(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 0))
        val targetMediaId = homeShelves[2].items.first().ref!!.canonicalId

        val server = startLoopbackServer { path, body ->
            when {
                path == "/suyori.api.v1.ViewService/GetLayout" && body.contains("\"anime_home\"") -> {
                    Thread.sleep(250L)
                    200 to multiShelfLayoutJson("Anime")
                }
                path == "/suyori.api.v1.ViewService/GetLayout" -> {
                    Thread.sleep(250L)
                    200 to multiShelfLayoutJson("Home")
                }
                path == "/suyori.api.v1.MediaService/GetMedia" ->
                    200 to mediaDetailJson(targetMediaId, "Home Title 2-1")
                else -> 200 to "{}"
            }
        }
        try {
            val (sync, profile) = testProfile(server, profileId = "profile-scroll")
            rule.setContent {
                SuyoriTheme(isTv = false) {
                    AppCoordinator(
                        profile = sync,
                        activeProfile = profile,
                        allProfiles = listOf(profile),
                        tv = false,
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
            rule.waitForIdle()
            // Cached home renders immediately at saved index 3 (Home Shelf 2 visible), not index 0.
            assertTrue(rule.onAllNodesWithText("Home Shelf 2").fetchSemanticsNodes().isNotEmpty())
            assertTrue(rule.onAllNodesWithText("Home Shelf 0").fetchSemanticsNodes().isEmpty())

            // Switching to Anime uses a separate keyed scroll state starting at index 0.
            rule.onNodeWithText("Anime").performClick()
            rule.waitForIdle()
            assertTrue(rule.onAllNodesWithText("Anime Shelf 0").fetchSemanticsNodes().isNotEmpty())

            // Switching back to All restores Home's saved scroll position without blanking.
            rule.onNodeWithText("All").performClick()
            rule.waitForIdle()
            assertTrue(rule.onAllNodesWithText("Home Shelf 2").fetchSemanticsNodes().isNotEmpty())

            // Opening Title Details from a poster card and pressing Back restores Home scroll immediately.
            rule.onAllNodes(hasText("Home Title 2-1") and hasClickAction())[0].performClick()
            rule.waitUntil(timeoutMillis = 5_000L) {
                rule.onAllNodesWithText("Play Episode 1").fetchSemanticsNodes().isNotEmpty()
            }
            rule.onNodeWithContentDescription("Back").performClick()
            rule.waitForIdle()
            assertTrue(rule.onAllNodesWithText("Home Shelf 2").fetchSemanticsNodes().isNotEmpty())
        } finally {
            stopLoopbackServer(server)
        }
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun cardClickOpensDetailsWithoutResolveAndStreamSelectorCallsOnlyListOptions() {
        val recordedPaths = CopyOnWriteArrayList<String>()
        val server = startLoopbackServer { path, _ ->
            recordedPaths.add(path)
            when (path) {
                "/suyori.api.v1.ViewService/GetLayout" ->
                    200 to layoutJson("trending", "Trending", "media-odyssey", "Test Odyssey")
                "/suyori.api.v1.MediaService/GetMedia" ->
                    200 to mediaDetailJson("media-odyssey", "Test Odyssey")
                "/suyori.api.v1.PlaybackService/ListPlaybackOptions" ->
                    200 to """
                        {
                          "options": [
                            {
                              "optionId": "opt-1",
                              "releaseTitle": "Test.Odyssey.S01E01.1080p.HEVC",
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
                "/suyori.api.v1.PlaybackService/ResolvePlayback" ->
                    500 to """{"code":"internal"}"""
                else -> 200 to "{}"
            }
        }
        try {
            val (sync, profile) = testProfile(
                server,
                profileId = "profile-rpc-boundary",
                streamSelectionMode = StreamSelectionMode.STREAM_SELECTION_MODE_ALWAYS_CHOOSE,
            )
            rule.setContent {
                SuyoriTheme(isTv = false) {
                    AppCoordinator(
                        profile = sync,
                        activeProfile = profile,
                        allProfiles = listOf(profile),
                        tv = false,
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
                rule.onAllNodes(hasText("Test Odyssey") and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
            }
            recordedPaths.clear()

            // Clicking a media card opens Title Details and triggers ONLY GetMedia.
            rule.onAllNodes(hasText("Test Odyssey") and hasClickAction())[0].performClick()
            rule.waitUntil(timeoutMillis = 5_000L) {
                rule.onAllNodesWithText("Play Episode 1").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(
                listOf("/suyori.api.v1.MediaService/GetMedia"),
                recordedPaths.filter { it.startsWith("/suyori.api.v1.") },
            )

            // Opening Versions in ALWAYS_CHOOSE mode calls ONLY ListPlaybackOptions (0 ResolvePlayback).
            recordedPaths.clear()
            rule.onNodeWithText("Play Episode 1").performClick()
            rule.waitUntil(timeoutMillis = 5_000L) {
                rule.onAllNodesWithTag("versions-header").fetchSemanticsNodes().isNotEmpty() &&
                    recordedPaths.contains("/suyori.api.v1.PlaybackService/ListPlaybackOptions")
            }
            rule.waitForIdle()
            assertEquals(
                listOf("/suyori.api.v1.PlaybackService/ListPlaybackOptions"),
                recordedPaths.filter { it.startsWith("/suyori.api.v1.") },
            )
        } finally {
            stopLoopbackServer(server)
        }
    }
}
