package io.suyori.android

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.suyori.android.player.PlayerEngine
import io.suyori.android.session.ProfileSync
import io.suyori.android.ui.auth.LoginScreen
import io.suyori.android.ui.navigation.AcquireUiState
import io.suyori.android.ui.navigation.ActivePlayerState
import io.suyori.android.ui.navigation.PlaybackController
import io.suyori.android.ui.navigation.StreamPickerState
import io.suyori.android.ui.navigation.liveAutoNextHandler
import io.suyori.android.ui.theme.SuyoriTheme
import io.suyori.core.AvailabilityState
import io.suyori.core.ClientCapabilities
import io.suyori.core.EpisodeRef
import io.suyori.core.PlaybackContinuation
import io.suyori.core.PlaybackFailureReason
import io.suyori.core.RankedStreamOption
import io.suyori.core.SessionTokens
import io.suyori.core.SuyoriConnectClient
import kotlinx.coroutines.CoroutineScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.BufferedInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

private class LoopbackConnectServer(private val handler: (String, String) -> String) : AutoCloseable {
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
                        var prev = -1
                        while (true) {
                            val b = input.read()
                            if (b < 0) return@use
                            headers.append(b.toChar())
                            if (headers.endsWith("\r\n\r\n")) break
                            prev = b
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
                        val respBytes = handler(path, String(bodyBytes, 0, read, Charsets.UTF_8)).toByteArray(Charsets.UTF_8)
                        val head = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${respBytes.size}\r\nConnection: close\r\n\r\n"
                        conn.getOutputStream().apply {
                            write(head.toByteArray(Charsets.US_ASCII))
                            write(respBytes)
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
class LoginAndPlaybackFlowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var server: LoopbackConnectServer
    private val requests = CopyOnWriteArrayList<String>()
    private val resolveCalls = AtomicInteger(0)

    @Before
    fun setUp() {
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("suyori_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        requests.clear()
        resolveCalls.set(0)
        server = LoopbackConnectServer { path, body ->
            requests.add(path)
            when (path) {
                "/suyori.api.v1.AuthService/ListAuthProviders" ->
                    """{"providers":[{"pluginId":"oidc","displayName":"Pocket ID","supportsOidcPkce":true,"supportsDeviceFlow":true}]}"""
                "/suyori.api.v1.AuthService/BeginDeviceLogin" ->
                    """{"deviceCode":"dev-1","userCode":"WXYZ-4829","verificationUri":"https://id.example.org/device","verificationUriComplete":"https://id.example.org/device?user_code=WXYZ-4829","expiresInSeconds":600,"pollIntervalSeconds":3}"""
                "/suyori.api.v1.AuthService/PollDeviceLogin" ->
                    """{"tokens":{"accessToken":"tok-device"},"user":{"userId":"u-1"}}"""
                "/suyori.api.v1.ProfileService/ListProfiles" ->
                    """{"profiles":[{"profileId":"p-1","userId":"u-1","name":"Main","isDefault":true}]}"""
                "/suyori.api.v1.PlaybackService/ResolvePlayback" -> {
                    val n = resolveCalls.incrementAndGet()
                    if (body.contains("\"acquireUncached\":true") && !body.contains("\"acquisitionSessionId\":\"acq-1\"")) {
                        """{"acquisitionSessionId":"acq-1","cacheProgress":{"state":"CACHE_STATE_QUEUED","progressPercent":35,"retryAfterSeconds":1}}"""
                    } else {
                        """{"selectedOptionId":"opt-$n","primaryStream":{"sessionId":"sess-$n","streamUrl":"/media/streams/ep-$n.mp4","mimeType":"video/mp4"}}"""
                    }
                }
                "/suyori.api.v1.PlaybackService/ReportPlaybackFailure" ->
                    """{"playback":{"selectedOptionId":"opt-failover","primaryStream":{"sessionId":"sess-failover","streamUrl":"/media/streams/failover.mp4","mimeType":"video/mp4"}}}"""
                else -> "{}"
            }
        }
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun saveServerAddress(url: String) {
        RuntimeEnvironment.getApplication()
            .getSharedPreferences("suyori_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("server_address", url)
            .commit()
    }

    @Test
    fun freshUserTypesServerAndTapsContinue() {
        rule.setContent {
            SuyoriTheme(isTv = false) {
                LoginScreen(tv = false, callback = null, consumeCallback = {}, onSignIn = { _, _, _ -> })
            }
        }
        rule.onNode(hasSetTextAction()).performTextInput(server.url)
        val control = rule.onAllNodesWithText("Continue")[0]
        control.fetchSemanticsNode()
        control.performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("Sign in with Pocket ID").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(requests.any { it.endsWith("/ListAuthProviders") })
    }

    @Test
    fun returningMobileUserAutoConnectsWithoutExtraContinueStep() {
        saveServerAddress(server.url)
        rule.setContent {
            SuyoriTheme(isTv = false) {
                LoginScreen(tv = false, callback = null, consumeCallback = {}, onSignIn = { _, _, _ -> })
            }
        }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("Sign in with Pocket ID").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(requests.any { it.endsWith("/ListAuthProviders") })
    }

    @Test
    fun returningTvUserAutoConnectsDirectlyToDeviceCode() {
        saveServerAddress(server.url)
        var signedInProfileId: String? = null
        rule.setContent {
            SuyoriTheme(isTv = true) {
                LoginScreen(
                    tv = true,
                    callback = null,
                    consumeCallback = {},
                    onSignIn = { _, selected, _ -> signedInProfileId = selected.profileId },
                )
            }
        }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("WXYZ-4829").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(requests.any { it.endsWith("/BeginDeviceLogin") })
        // Advance past the 3s poll interval and verify completeAuth finishes without self-cancelling.
        rule.waitUntil(8_000) {
            rule.mainClock.advanceTimeBy(1_000L)
            signedInProfileId != null
        }
        assertEquals("p-1", signedInProfileId)
        assertTrue(requests.any { it.endsWith("/PollDeviceLogin") })
        assertTrue(requests.any { it.endsWith("/ListProfiles") })
    }

    @Test
    fun unreachableSavedServerFallsBackToEditableServerFormWithError() {
        val dead = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val deadPort = dead.localPort
        dead.close()
        saveServerAddress("http://127.0.0.1:$deadPort")
        rule.setContent {
            SuyoriTheme(isTv = false) {
                LoginScreen(tv = false, callback = null, consumeCallback = {}, onSignIn = { _, _, _ -> })
            }
        }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("Continue").fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodesWithText("Couldn't connect to that server. Check the HTTPS address and try again.")
                    .fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun liveAutoNextToggleTakesEffectMidEpisode() {
        val media = ScreenshotFixtures.detailMedia
        val episodes = ScreenshotFixtures.detailEpisodes
        val ep1 = episodes[0].episodeRef!!
        var autoNextEnabled = false
        val advanced = mutableListOf<EpisodeRef>()

        val handler = liveAutoNextHandler(
            isAutoNextEnabled = { autoNextEnabled },
            media = media,
            episode = ep1,
            episodes = episodes,
            onAdvance = { _, nextRef, _ -> advanced.add(nextRef) },
        )

        assertTrue(!handler())
        assertTrue(advanced.isEmpty())

        autoNextEnabled = true
        assertTrue(handler())
        assertEquals(listOf(episodes[1].episodeRef), advanced)

        autoNextEnabled = false
        assertTrue(!handler())
        assertEquals(1, advanced.size)
    }

    @Test
    fun playbackControllerWiresLiveAutoNextAndSeekAcrossLaunchFailoverAndAcquire() {
        lateinit var scope: CoroutineScope
        rule.setContent { scope = rememberCoroutineScope() }
        rule.waitForIdle()
        val ctx = RuntimeEnvironment.getApplication()
        val client = SuyoriConnectClient(server.url).withSession(SessionTokens("tok-1"), "user-1")
        val profile = ProfileSync(ctx, client, "user-1", "p1")

        var activePlayer: ActivePlayerState? = null
        var picker: StreamPickerState? = null
        var acquire = AcquireUiState()
        val toasts = CopyOnWriteArrayList<String>()
        val recordedSeeks = mutableListOf<Double>()
        val recordedFailovers = mutableListOf<(PlaybackFailureReason) -> Boolean>()
        val recordedEndeds = mutableListOf<(() -> Boolean)?>()
        val createdEngines = mutableListOf<PlayerEngine>()

        val controller = PlaybackController(
            context = ctx,
            owner = rule.activity,
            scope = scope,
            profile = profile,
            tv = false,
            getActivePlayer = { activePlayer },
            setActivePlayer = { activePlayer = it },
            setStreamPicker = { picker = it },
            getAcquireState = { acquire },
            setAcquireState = { acquire = it },
            onToast = { toasts.add(it) },
            onReleasePlayer = { activePlayer?.engine?.release(); activePlayer = null },
            capabilitiesProvider = { ClientCapabilities("android-test", "android", "media3") },
            engineFactory = { target, resolved, continuation, preferredAudioLanguages, failover, ended ->
                recordedSeeks.add(continuation.positionSeconds)
                recordedFailovers.add(failover)
                recordedEndeds.add(ended)
                PlayerEngine(
                    context = ctx,
                    profile = profile,
                    target = target,
                    resolved = resolved,
                    initialSeekSeconds = continuation.positionSeconds,
                    initialContinuation = continuation,
                    preferredAudioLanguages = preferredAudioLanguages,
                    onFailover = failover,
                    onEnded = ended,
                ) {}.also(createdEngines::add)
            },
        )

        val media = ScreenshotFixtures.detailMedia
        val episodes = ScreenshotFixtures.detailEpisodes
        val ep1 = episodes[0].episodeRef!!
        var autoNextEnabled = false
        val advanced = mutableListOf<EpisodeRef>()
        val onNaturalEnd = liveAutoNextHandler(
            isAutoNextEnabled = { autoNextEnabled },
            media = media,
            episode = ep1,
            episodes = episodes,
            onAdvance = { _, next, _ -> advanced.add(next) },
        )

        try {
            // 1. Stream Selector cached launch passes initialSeekSeconds + live onNaturalEnd + onFailover.
            rule.runOnUiThread {
                controller.launch(
                    media = media,
                    episode = ep1,
                    episodes = episodes,
                    preferredOptionId = "opt-1",
                    initialSeekSeconds = 125.0,
                    onNaturalEnd = onNaturalEnd,
                )
            }
            rule.waitUntil(5_000) {
                ShadowLooper.idleMainLooper()
                if (toasts.isNotEmpty()) {
                    throw AssertionError("Unexpected toast=$toasts requests=$requests state=${rule.activity.lifecycle.currentState}")
                }
                createdEngines.size == 1
            }
            assertEquals(125.0, recordedSeeks[0], 0.01)
            assertNotNull(recordedEndeds[0])

            // 2. Failover preserves onNaturalEnd and wires recursive onFailover on replacement engine.
            rule.runOnUiThread { assertTrue(recordedFailovers[0].invoke(PlaybackFailureReason.PLAYBACK_FAILURE_REASON_DECODE)) }
            rule.waitUntil(5_000) {
                ShadowLooper.idleMainLooper()
                createdEngines.size == 2
            }
            assertEquals("sess-failover", activePlayer?.engine?.resolved?.primaryStream?.sessionId)
            assertNotNull(recordedEndeds[1])
            assertTrue(requests.any { it.endsWith("/ReportPlaybackFailure") })

            // Live Auto Next toggle after failover: disabled -> no advance; enabled -> advances to Ep 2.
            recordedEndeds[1]?.invoke()
            assertTrue(advanced.isEmpty())
            autoNextEnabled = true
            recordedEndeds[1]?.invoke()
            assertEquals(listOf(episodes[1].episodeRef), advanced)

            // 3. Guarded Cache & Play (startAcquireAndPlay) preserves initialSeekSeconds, onFailover, and onNaturalEnd.
            val uncachedOpt = RankedStreamOption(
                optionId = "opt-uncached",
                releaseTitle = "Title.S01E01.1080p.mkv",
                availability = AvailabilityState.AVAILABILITY_STATE_UNCACHED_DOWNLOAD_REQUIRED,
                acquisitionAllowed = true,
            )
            rule.runOnUiThread {
                controller.startAcquireAndPlay(
                    media = media,
                    episode = ep1,
                    episodes = episodes,
                    option = uncachedOpt,
                    initialSeekSeconds = 210.0,
                    onNaturalEnd = onNaturalEnd,
                )
            }
            rule.waitUntil(8_000) {
                ShadowLooper.idleMainLooper()
                rule.mainClock.advanceTimeBy(1_500L)
                createdEngines.size == 3
            }
            assertEquals(210.0, recordedSeeks[2], 0.01)
            assertNotNull(recordedEndeds[2])
            recordedEndeds[2]?.invoke()
            assertEquals(2, advanced.size)
            assertEquals(episodes[1].episodeRef, advanced[1])
        } finally {
            rule.runOnUiThread {
                controller.cancelAcquire()
                createdEngines.forEach { it.release() }
            }
        }
    }
}
