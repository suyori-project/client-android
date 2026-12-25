package io.suyori.android

import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import io.suyori.android.player.PlayerEngine
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.Target
import io.suyori.android.ui.player.PlayerBufferingOverlay
import io.suyori.android.ui.player.PlayerErrorRecoveryOverlay
import io.suyori.android.ui.player.PlayerScreen
import io.suyori.android.ui.theme.SuyoriTheme
import io.suyori.core.MediaStreamDescriptor
import io.suyori.core.ResolvePlaybackResponse
import io.suyori.core.SessionTokens
import io.suyori.core.SuyoriConnectClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerM17Test {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @kotlin.OptIn(ExperimentalTestApi::class)
    @Test
    fun tvConsecutiveDpadRightFromHiddenHudAccumulatesWithoutRevealingHud() {
        val ctx = RuntimeEnvironment.getApplication()
        val client = SuyoriConnectClient("http://127.0.0.1:9").withSession(SessionTokens("tok"), "u1")
        val profile = ProfileSync(ctx, client, "u1", "p1")
        val resolved = ResolvePlaybackResponse(
            selectedOptionId = "opt-1",
            primaryStream = MediaStreamDescriptor(sessionId = "sess-dpad", streamUrl = "/media/streams/ep.mp4", container = "mp4"),
        )
        lateinit var engine: PlayerEngine
        rule.runOnUiThread { engine = PlayerEngine(ctx, profile, Target("m-1", "ep-1"), resolved) {} }
        try {
            rule.setContent {
                SuyoriTheme(isTv = true) {
                    PlayerScreen(
                        engine = engine, title = "TV Test", subtitle = "Ep 1", nextEpisode = null,
                        autoNextEnabled = false, autoSkipIntroEnabled = false, autoSkipOutroEnabled = false,
                        toastMessage = null, onAutoNextChange = {}, onAutoSkipIntroChange = {},
                        onAutoSkipOutroChange = {}, onOpenVersions = {}, onPlayNextEpisode = {}, onBack = {},
                        initialHudVisible = false,
                    )
                }
            }
            rule.waitForIdle()
            rule.runOnUiThread {
                rule.activity.window.decorView.rootView.apply {
                    isFocusableInTouchMode = true
                    requestFocus()
                }
            }
            rule.waitForIdle()
            assertTrue(rule.onAllNodesWithContentDescription("Player settings").fetchSemanticsNodes().isEmpty())

            repeat(3) {
                rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
                rule.waitForIdle()
            }
            assertTrue(rule.onAllNodesWithContentDescription("Player settings").fetchSemanticsNodes().isEmpty())
            assertTrue(rule.onAllNodesWithText("+30s").fetchSemanticsNodes().isNotEmpty())
        } finally {
            rule.runOnUiThread { engine.release() }
        }
    }

    @Test
    fun onStopPausesWithoutExitingAndOnStartCancelsReleaseTimerAndRevealsHud() {
        val ctx = RuntimeEnvironment.getApplication()
        val client = SuyoriConnectClient("http://127.0.0.1:9").withSession(SessionTokens("tok"), "u1")
        val profile = ProfileSync(ctx, client, "u1", "p1")
        val resolved = ResolvePlaybackResponse(
            selectedOptionId = "opt-1",
            primaryStream = MediaStreamDescriptor(sessionId = "sess-life", streamUrl = "/media/streams/ep.mp4", container = "mp4"),
        )
        val backCalls = AtomicInteger(0)
        lateinit var engine: PlayerEngine
        val fakeOwner = object : androidx.lifecycle.LifecycleOwner {
            val registry = LifecycleRegistry(this)
            override val lifecycle: Lifecycle get() = registry
        }

        rule.runOnUiThread {
            fakeOwner.registry.currentState = Lifecycle.State.RESUMED
            engine = PlayerEngine(ctx, profile, Target("m-1", "ep-1"), resolved) {}
        }

        try {
            rule.setContent {
                SuyoriTheme(isTv = false) {
                    CompositionLocalProvider(LocalLifecycleOwner provides fakeOwner) {
                        PlayerScreen(
                            engine = engine,
                            title = "Test Title",
                            subtitle = "Episode 1",
                            nextEpisode = null,
                            autoNextEnabled = false,
                            autoSkipIntroEnabled = false,
                            autoSkipOutroEnabled = false,
                            toastMessage = null,
                            onAutoNextChange = {},
                            onAutoSkipIntroChange = {},
                            onAutoSkipOutroChange = {},
                            onOpenVersions = {},
                            onPlayNextEpisode = {},
                            onBack = { backCalls.incrementAndGet() },
                            backgroundReleaseTimeoutMs = 5_000L,
                            initialHudVisible = false,
                        )
                    }
                }
            }
            rule.waitForIdle()
            assertTrue(rule.runOnUiThread { engine.player.playWhenReady })

            // Backgrounding (ON_STOP) pauses ExoPlayer without calling onBack or releasing engine.
            rule.runOnUiThread { fakeOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP) }
            rule.waitForIdle()
            assertFalse(rule.runOnUiThread { engine.player.playWhenReady })
            assertEquals(0, backCalls.get())
            assertFalse(engine.isReleased)

            // Returning before timeout (ON_START) cancels release timer and reveals HUD with Play control.
            rule.mainClock.advanceTimeBy(2_000L)
            rule.runOnUiThread { fakeOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START) }
            rule.mainClock.advanceTimeBy(10_000L)
            rule.waitForIdle()
            assertEquals(0, backCalls.get())
            assertFalse(engine.isReleased)
            rule.onNodeWithContentDescription("Player settings").assertIsDisplayed()
            rule.onNodeWithContentDescription("Play").assertIsDisplayed()

            // Staying stopped past timeout cleanly triggers onBack to avoid leaked sessions.
            rule.runOnUiThread { fakeOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP) }
            rule.mainClock.advanceTimeBy(6_000L)
            rule.waitForIdle()
            assertEquals(1, backCalls.get())
        } finally {
            rule.runOnUiThread { engine.release() }
        }
    }

    @Test
    fun playerRecoveryOverlayAndRetryingStateDedupeClicks() {
        var retries = 0
        var versions = 0
        var backs = 0
        var retrying by mutableStateOf(false)
        rule.setContent {
            SuyoriTheme(isTv = false) {
                PlayerErrorRecoveryOverlay(
                    message = "Playback couldn't continue. Retry or choose another version.",
                    onRetry = { retries++; retrying = true },
                    onChooseVersion = { versions++ },
                    onBack = { backs++ },
                    retrying = retrying,
                )
            }
        }
        rule.onNodeWithText("Playback couldn't continue").assertIsDisplayed()
        rule.onNodeWithText("Choose version").performClick()
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithText("Retry").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Retrying…").assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText("Retry").fetchSemanticsNodes().isEmpty())
        assertEquals(1, retries)
        assertEquals(1, versions)
        assertEquals(1, backs)
    }

    @Test
    @Config(qualifiers = "w844dp-h390dp-xhdpi")
    fun hudShowsUnknownDurationDashesSingleMobilePauseAndRekeysPointerInputOnEngineSwitch() {
        val ctx = RuntimeEnvironment.getApplication()
        val client = SuyoriConnectClient("http://127.0.0.1:9").withSession(SessionTokens("tok"), "u1")
        val profile = ProfileSync(ctx, client, "u1", "p1")
        val resolved1 = ResolvePlaybackResponse(
            selectedOptionId = "opt-1",
            primaryStream = MediaStreamDescriptor(sessionId = "sess-1", streamUrl = "/media/streams/ep1.mp4", container = "mp4"),
        )
        val resolved2 = ResolvePlaybackResponse(
            selectedOptionId = "opt-2",
            primaryStream = MediaStreamDescriptor(sessionId = "sess-2", streamUrl = "/media/streams/ep2.mp4", container = "mp4"),
        )
        lateinit var engine1: PlayerEngine
        lateinit var engine2: PlayerEngine
        rule.runOnUiThread {
            engine1 = PlayerEngine(ctx, profile, Target("m-1", "ep-1"), resolved1) {}
            engine2 = PlayerEngine(ctx, profile, Target("m-1", "ep-2"), resolved2) {}
        }
        var currentEngine by mutableStateOf(engine1)

        try {
            rule.setContent {
                SuyoriTheme(isTv = false) {
                    PlayerScreen(
                        engine = currentEngine,
                        title = "Unknown Duration Test",
                        subtitle = "Episode 1",
                        nextEpisode = null,
                        autoNextEnabled = false,
                        autoSkipIntroEnabled = false,
                        autoSkipOutroEnabled = false,
                        toastMessage = null,
                        onAutoNextChange = {},
                        onAutoSkipIntroChange = {},
                        onAutoSkipOutroChange = {},
                        onOpenVersions = {},
                        onPlayNextEpisode = {},
                        onBack = {},
                    )
                }
            }
            rule.waitForIdle()
            rule.onNodeWithText("00:00 / --:--").assertIsDisplayed()
            assertEquals(1, rule.onAllNodesWithContentDescription("Pause").fetchSemanticsNodes().size)

            rule.onNodeWithText("Unknown Duration Test").performClick()
            rule.waitForIdle()
            rule.onNodeWithContentDescription("Player settings").assertIsDisplayed()

            rule.runOnUiThread {
                currentEngine = engine2
                engine1.release()
            }
            rule.waitForIdle()
            rule.onRoot().performTouchInput {
                doubleClick(Offset(width * 0.85f, height * 0.5f))
            }
            rule.waitForIdle()
            assertTrue(rule.onAllNodesWithText("+10s").fetchSemanticsNodes().isNotEmpty())
            assertTrue(rule.runOnUiThread { engine2.player.playWhenReady })
        } finally {
            rule.runOnUiThread {
                engine1.release()
                engine2.release()
            }
        }
    }

    @Test
    fun bufferingOverlayShowsAccessibleIndicatorWhenVisible() {
        rule.setContent { SuyoriTheme(isTv = false) { PlayerBufferingOverlay(visible = true) } }
        assertTrue(rule.onAllNodesWithContentDescription("Buffering").fetchSemanticsNodes().isNotEmpty())
    }
}
