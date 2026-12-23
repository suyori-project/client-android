package io.suyori.android

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.media3.common.Player
import io.suyori.android.player.PlayerEngine
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.Target
import io.suyori.android.ui.auth.OidcCallback
import io.suyori.android.ui.library.LibraryScreen
import io.suyori.android.ui.library.ProfileSettingsScreen
import io.suyori.android.ui.navigation.liveAutoNextHandler
import io.suyori.android.ui.theme.SuyoriTheme
import io.suyori.core.EpisodeRef
import io.suyori.core.MediaStreamDescriptor
import io.suyori.core.Profile
import io.suyori.core.ResolvePlaybackResponse
import io.suyori.core.SessionTokens
import io.suyori.core.SuyoriConnectClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.BufferedInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private class TrackerTestServer(private val handler: (String, String) -> Pair<Int, String>) : AutoCloseable {
    private val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
    private val pool = Executors.newCachedThreadPool()
    val url: String = "http://127.0.0.1:${socket.localPort}"

    init {
        pool.execute {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                pool.execute {
                    client.use { conn ->
                        val input = BufferedInputStream(conn.getInputStream())
                        val headers = StringBuilder()
                        while (true) {
                            val b = input.read()
                            if (b < 0) return@use
                            headers.append(b.toChar())
                            if (headers.endsWith("\r\n\r\n")) break
                        }
                        val lines = headers.toString().split("\r\n")
                        val path = lines.firstOrNull()?.split(" ")?.getOrNull(1).orEmpty()
                        val contentLen = lines.firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                            ?.substringAfter(':')?.trim()?.toIntOrNull() ?: 0
                        val bodyBytes = ByteArray(contentLen)
                        var read = 0
                        while (read < contentLen) {
                            val n = input.read(bodyBytes, read, contentLen - read)
                            if (n <= 0) break
                            read += n
                        }
                        val (status, resp) = handler(path, String(bodyBytes, 0, read, Charsets.UTF_8))
                        val bytes = resp.toByteArray(Charsets.UTF_8)
                        val reason = if (status == 200) "OK" else "Service Unavailable"
                        val head = "HTTP/1.1 $status $reason\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                        conn.getOutputStream().apply {
                            write(head.toByteArray(Charsets.US_ASCII))
                            write(bytes)
                            flush()
                        }
                    }
                }
            }
        }
    }

    override fun close() {
        runCatching { socket.close() }
        pool.shutdownNow()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrackerAndResilienceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var server: TrackerTestServer
    private val requests = CopyOnWriteArrayList<String>()
    private val trackerLinked = AtomicBoolean(false)
    private val failCompletedTab = AtomicBoolean(false)

    @Before
    fun setUp() {
        requests.clear()
        trackerLinked.set(false)
        failCompletedTab.set(false)
        server = TrackerTestServer { path, body ->
            requests.add(path)
            when (path) {
                "/suyori.api.v1.ProfileService/ListProfiles" -> {
                    val linksJson = if (trackerLinked.get()) {
                        """[{"pluginId":"tr-1","accountHandle":"@viewer"}]"""
                    } else "[]"
                    200 to """{"profiles":[{"profileId":"p-1","userId":"u-1","name":"Main","isDefault":true,"trackerLinks":$linksJson}],"availableTrackers":[{"pluginId":"tr-1","displayName":"Tracker One"}]}"""
                }
                "/suyori.api.v1.ProfileService/StartProfileTrackerOAuth" ->
                    200 to """{"authorizationUrl":"https://tracker.example.org/auth","state":"st-tracker-1"}"""
                "/suyori.api.v1.ProfileService/CompleteProfileTrackerOAuth" -> {
                    trackerLinked.set(true)
                    200 to """{"link":{"pluginId":"tr-1","accountHandle":"@viewer"}}"""
                }
                "/suyori.api.v1.LibraryService/ListLibraryEntries" -> {
                    if (failCompletedTab.get() && body.contains("WATCH_STATUS_COMPLETED")) {
                        503 to """{"code":"unavailable","message":"offline"}"""
                    } else {
                        200 to """{"media":[{"ref":{"canonicalId":"m-1","domain":"MEDIA_DOMAIN_ANIME"},"metadata":{"titles":[{"language":"en","value":"Beyond the Northern Ridge"}]},"profileEntry":{"status":"WATCH_STATUS_WATCHING"}}]}"""
                    }
                }
                "/suyori.api.v1.LibraryService/ListSyncConflicts" -> 200 to """{"conflicts":[]}"""
                else -> 200 to "{}"
            }
        }
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun trackerOAuthCallbackCompletesAndRefreshesLinks() {
        val ctx = RuntimeEnvironment.getApplication()
        val client = SuyoriConnectClient(server.url).withSession(SessionTokens("tok-1"), "u-1")
        val sync = ProfileSync(ctx, client, "u-1", "p-1")
        val initial = Profile(profileId = "p-1", userId = "u-1", name = "Main", isDefault = true)
        var callback by mutableStateOf<OidcCallback?>(null)
        val toasts = CopyOnWriteArrayList<String>()
        val openedUrls = CopyOnWriteArrayList<String>()

        rule.setContent {
            SuyoriTheme(isTv = false) {
                ProfileSettingsScreen(
                    profile = sync,
                    activeProfile = initial,
                    allProfiles = listOf(initial),
                    pendingOfflineMutations = 0,
                    callback = callback,
                    consumeCallback = { callback = null },
                    onOpenBrowser = { openedUrls.add(it) },
                    onSwitchProfile = {},
                    onProfileUpdated = {},
                    onSignOut = {},
                    onToast = { toasts.add(it) },
                )
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Link").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("Link")[0].performScrollTo().performClick()
        rule.waitUntil(5_000) { openedUrls.isNotEmpty() }
        assertTrue(openedUrls.single() == "https://tracker.example.org/auth")

        // Deliver the redirect back from Custom Tabs.
        callback = OidcCallback(code = "auth-code-99", state = "st-tracker-1")
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("@viewer").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(requests.any { it.endsWith("/CompleteProfileTrackerOAuth") })
        assertTrue(toasts.any { it.contains("Connected Tracker One") })
    }

    @Test
    fun libraryTabSwitchFailureClearsStaleItemsAndShowsRetryState() {
        val ctx = RuntimeEnvironment.getApplication()
        val client = SuyoriConnectClient(server.url).withSession(SessionTokens("tok-1"), "u-1")
        val sync = ProfileSync(ctx, client, "u-1", "p-1")
        failCompletedTab.set(true)

        rule.setContent {
            SuyoriTheme(isTv = false) {
                LibraryScreen(
                    profile = sync,
                    pendingOfflineMutations = 0,
                    refreshSignal = 0,
                    onOpenDetails = {},
                    onOpenSearch = {},
                    onToast = {},
                )
            }
        }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("Beyond the Northern Ridge").fetchSemanticsNodes().isNotEmpty()
        }

        // Switch to Completed tab where backend returns 503: stale Watching title must disappear and error must render.
        rule.onAllNodesWithText("Completed")[0].performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("Couldn't load your library").fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodesWithText("Beyond the Northern Ridge").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun naturalPlaybackEndTeardownRunsUnlessAutoNextAdvances() {
        val ctx = RuntimeEnvironment.getApplication()
        val client = SuyoriConnectClient(server.url).withSession(SessionTokens("tok-1"), "u-1")
        val sync = ProfileSync(ctx, client, "u-1", "p-1")
        val media = ScreenshotFixtures.detailMedia
        val episodes = ScreenshotFixtures.detailEpisodes
        val ep1 = episodes[0].episodeRef!!
        val lastEp = episodes.last().episodeRef!!
        val resolved = ResolvePlaybackResponse(
            selectedOptionId = "opt-1",
            primaryStream = MediaStreamDescriptor(sessionId = "sess-end", streamUrl = "https://stream.example.org/ep.mp4"),
        )

        // 1. Auto Next enabled with next episode -> advances, does NOT call onFinish.
        val advanced = mutableListOf<EpisodeRef>()
        val finishes1 = mutableListOf<String?>()
        rule.runOnUiThread {
            val engine = PlayerEngine(
                context = ctx, profile = sync, target = Target("m-1", ep1.canonicalEpisodeId), resolved = resolved,
                onEnded = liveAutoNextHandler({ true }, media, ep1, episodes) { _, next, _ -> advanced.add(next) },
                onFinish = { finishes1.add(it) },
            )
            try {
                engine.onRenderedFirstFrame()
                engine.onPlaybackStateChanged(Player.STATE_ENDED)
            } finally {
                engine.release()
            }
        }
        assertEquals(listOf(episodes[1].episodeRef), advanced)
        assertTrue(finishes1.isEmpty())

        // 2. Auto Next disabled -> falls through to onFinish(null) for clean teardown.
        val finishes2 = mutableListOf<String?>()
        rule.runOnUiThread {
            val engine = PlayerEngine(
                context = ctx, profile = sync, target = Target("m-1", ep1.canonicalEpisodeId), resolved = resolved,
                onEnded = liveAutoNextHandler({ false }, media, ep1, episodes) { _, next, _ -> advanced.add(next) },
                onFinish = { finishes2.add(it) },
            )
            try {
                engine.onRenderedFirstFrame()
                engine.onPlaybackStateChanged(Player.STATE_ENDED)
            } finally {
                engine.release()
            }
        }
        assertEquals(listOf<String?>(null), finishes2)

        // 3. Auto Next enabled on final episode (or movie: episode == null) -> returns false and calls onFinish(null).
        val finishes3 = mutableListOf<String?>()
        val movieHandler = liveAutoNextHandler({ true }, media, null, emptyList()) { _, _, _ -> error("should not advance") }
        assertFalse(movieHandler())
        rule.runOnUiThread {
            val engine = PlayerEngine(
                context = ctx, profile = sync, target = Target("m-1", lastEp.canonicalEpisodeId), resolved = resolved,
                onEnded = liveAutoNextHandler({ true }, media, lastEp, episodes) { _, _, _ -> error("should not advance") },
                onFinish = { finishes3.add(it) },
            )
            try {
                engine.onRenderedFirstFrame()
                engine.onPlaybackStateChanged(Player.STATE_ENDED)
            } finally {
                engine.release()
            }
        }
        assertEquals(listOf<String?>(null), finishes3)
    }
}
