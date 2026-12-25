package io.suyori.android

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import io.suyori.android.player.PlaybackMedia
import io.suyori.android.player.PlayerEngine
import io.suyori.android.player.streamMimeType
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.Target
import io.suyori.android.ui.player.AutoSkipPolicy
import io.suyori.android.ui.player.AutoSkipTracker
import io.suyori.android.ui.player.PlayerBufferingOverlay
import io.suyori.android.ui.player.PlayerErrorRecoveryOverlay
import io.suyori.android.ui.player.PlayerKeyAction
import io.suyori.android.ui.player.PlayerScreen
import io.suyori.android.ui.player.SeekComboAccumulator
import io.suyori.android.ui.player.TapSeekZone
import io.suyori.android.ui.player.classifyTapSeekZone
import io.suyori.android.ui.player.formatPlayerClock
import io.suyori.android.ui.player.formatPlayerDuration
import io.suyori.android.ui.player.remainingWallSeconds
import io.suyori.android.ui.player.resolvePlayerKeyAction
import io.suyori.android.ui.theme.SuyoriTheme
import io.suyori.core.MediaSegment
import io.suyori.core.MediaSegmentKind
import io.suyori.core.MediaStreamDescriptor
import io.suyori.core.ResolvePlaybackResponse
import io.suyori.core.SessionTokens
import io.suyori.core.SuyoriConnectClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test
    fun hlsContainerAndM3u8UrlSetApplicationM3u8MimeTypeOnMediaItem() {
        val client = SuyoriConnectClient("https://media.example.org").withSession(SessionTokens("tok"), "u1")

        // Extensionless relay stream with container == "hls"
        assertEquals(MimeTypes.APPLICATION_M3U8, streamMimeType("hls", "/media/streams/ticket-abc"))
        assertEquals(MimeTypes.APPLICATION_M3U8, streamMimeType("HLS", "/media/streams/ticket-abc"))
        val hlsExtensionless = PlaybackMedia(
            stream = MediaStreamDescriptor(
                sessionId = "s-hls-1",
                streamUrl = "/media/streams/ticket-abc",
                container = "hls",
            ),
            subtitles = emptyList(),
            client = client,
            profileId = "p-1",
        )
        assertEquals(MimeTypes.APPLICATION_M3U8, hlsExtensionless.item.localConfiguration?.mimeType)

        // Playlist URL ending with .m3u8 (even when container is blank and query params exist)
        assertEquals(MimeTypes.APPLICATION_M3U8, streamMimeType("", "/media/streams/ticket-abc/index.m3u8?exp=99"))
        val hlsPlaylist = PlaybackMedia(
            stream = MediaStreamDescriptor(
                sessionId = "s-hls-2",
                streamUrl = "/media/streams/ticket-abc/index.m3u8",
                container = "",
            ),
            subtitles = emptyList(),
            client = client,
            profileId = "p-1",
        )
        assertEquals(MimeTypes.APPLICATION_M3U8, hlsPlaylist.item.localConfiguration?.mimeType)

        // Progressive MP4/MKV streams keep null MIME type so ExoPlayer sniffs container naturally
        assertNull(streamMimeType("mp4", "/media/streams/ticket-mp4"))
        val progressive = PlaybackMedia(
            stream = MediaStreamDescriptor(
                sessionId = "s-mp4",
                streamUrl = "/media/streams/ticket-mp4",
                container = "mp4",
            ),
            subtitles = emptyList(),
            client = client,
            profileId = "p-1",
        )
        assertNull(progressive.item.localConfiguration?.mimeType)
    }

    @Test
    fun touchZonesFollow33_34_33SplitAndComboStacksWithWindowExpiry() {
        assertEquals(TapSeekZone.REWIND, classifyTapSeekZone(0f, 1000f))
        assertEquals(TapSeekZone.REWIND, classifyTapSeekZone(329f, 1000f))
        assertEquals(TapSeekZone.CENTER, classifyTapSeekZone(330f, 1000f))
        assertEquals(TapSeekZone.CENTER, classifyTapSeekZone(500f, 1000f))
        assertEquals(TapSeekZone.CENTER, classifyTapSeekZone(670f, 1000f))
        assertEquals(TapSeekZone.FORWARD, classifyTapSeekZone(671f, 1000f))
        assertEquals(TapSeekZone.FORWARD, classifyTapSeekZone(1000f, 1000f))
        assertEquals(TapSeekZone.CENTER, classifyTapSeekZone(100f, 0f))

        // Center double-tap is ignored
        assertNull(SeekComboAccumulator.onDoubleTap(null, TapSeekZone.CENTER, 1_000L))

        // Forward double-tap -> +10s, follow-up tap -> +20s, double-tap -> +30s
        val c1 = SeekComboAccumulator.onDoubleTap(null, TapSeekZone.FORWARD, 1_000L)!!
        assertEquals("+10s", c1.badgeText)
        val c2 = SeekComboAccumulator.onFollowUpTap(c1, TapSeekZone.FORWARD, 1_400L)!!
        assertEquals("+20s", c2.badgeText)
        val c3 = SeekComboAccumulator.onDoubleTap(c2, TapSeekZone.FORWARD, 1_900L)!!
        assertEquals("+30s", c3.badgeText)

        // Switching side resets direction cleanly
        val c4 = SeekComboAccumulator.onDoubleTap(c3, TapSeekZone.REWIND, 2_100L)!!
        assertEquals("-10s", c4.badgeText)
        val c5 = SeekComboAccumulator.onFollowUpTap(c4, TapSeekZone.REWIND, 2_500L)!!
        assertEquals("-20s", c5.badgeText)

        // After window expires, follow-up tap returns null and next double-tap restarts at +10s
        assertNull(SeekComboAccumulator.onFollowUpTap(c5, TapSeekZone.REWIND, 2_500L + SeekComboAccumulator.COMBO_WINDOW_MS + 1))
        val c6 = SeekComboAccumulator.onDoubleTap(c5, TapSeekZone.REWIND, 2_500L + SeekComboAccumulator.COMBO_WINDOW_MS + 1)!!
        assertEquals("-10s", c6.badgeText)
    }

    @Test
    fun unknownDurationFormatsAsDashesAndEndsAtScalesWithPlaybackSpeed() {
        assertEquals("--:--", formatPlayerDuration(0.0))
        assertEquals("--:--", formatPlayerDuration(-5.0))
        assertEquals("--:--", formatPlayerDuration(Double.NaN))
        assertEquals("--:--", formatPlayerDuration(Double.POSITIVE_INFINITY))
        assertEquals("24:00", formatPlayerDuration(1440.0))
        assertEquals("1:01:01", formatPlayerDuration(3661.0))
        assertEquals("00:00", formatPlayerClock(0.0))
        assertEquals("02:12", formatPlayerClock(132.0))

        assertNull(remainingWallSeconds(0.0, 0.0, 1.0f))
        assertEquals(600L, remainingWallSeconds(1200.0, 600.0, 1.0f))
        assertEquals(300L, remainingWallSeconds(1200.0, 600.0, 2.0f))
        assertEquals(1200L, remainingWallSeconds(1200.0, 600.0, 0.5f))
    }

    @Test
    fun autoSkipSeparatesIntroAndOutroGuardsRewindLoopsAndResetsOnEpisodeChange() {
        val tracker = AutoSkipTracker()
        val intro = MediaSegment(MediaSegmentKind.MEDIA_SEGMENT_KIND_INTRO, 90.0, 180.0)
        val outro = MediaSegment(MediaSegmentKind.MEDIA_SEGMENT_KIND_OUTRO, 1320.0, 1410.0)
        val recap = MediaSegment(MediaSegmentKind.MEDIA_SEGMENT_KIND_RECAP, 0.0, 60.0)

        tracker.resetForEpisode("m-1:ep-1")

        // Only intro enabled -> skips intro once, ignores outro and recap
        val introOnly = AutoSkipPolicy(skipIntro = true, skipOutro = false)
        assertNull(tracker.consumeAutoSkipTarget(outro, 1325.0, introOnly))
        assertNull(tracker.consumeAutoSkipTarget(recap, 10.0, introOnly))
        assertEquals(180.0, tracker.consumeAutoSkipTarget(intro, 95.0, introOnly))

        // Rewinding back into the same intro on the same episode must NOT auto-skip again
        assertNull(tracker.consumeAutoSkipTarget(intro, 95.0, introOnly))

        // Re-evaluating with same episode key (e.g. stream failover) keeps skipped guard intact
        tracker.resetForEpisode("m-1:ep-1")
        assertNull(tracker.consumeAutoSkipTarget(intro, 95.0, introOnly))

        // Only outro enabled -> skips outro once, then blocks rewind re-skip
        val outroOnly = AutoSkipPolicy(skipIntro = false, skipOutro = true)
        assertEquals(1410.0, tracker.consumeAutoSkipTarget(outro, 1325.0, outroOnly))
        assertNull(tracker.consumeAutoSkipTarget(outro, 1325.0, outroOnly))

        // Episode change resets guard so next episode's intro and outro auto-skip again
        tracker.resetForEpisode("m-1:ep-2")
        val both = AutoSkipPolicy(skipIntro = true, skipOutro = true)
        assertEquals(180.0, tracker.consumeAutoSkipTarget(intro, 95.0, both))
        assertEquals(1410.0, tracker.consumeAutoSkipTarget(outro, 1325.0, both))
    }

    @Test
    fun tvRemoteMediaAndDpadKeycodesMapToExpectedActions() {
        fun resolve(code: Int, hud: Boolean = false, sheet: Boolean = false) =
            resolvePlayerKeyAction(code, hudVisible = hud, sheetOpen = sheet, canControl = true, hasActiveSkip = false, hasCaptions = false)

        assertEquals(PlayerKeyAction.Play, resolve(KeyEvent.KEYCODE_MEDIA_PLAY))
        assertEquals(PlayerKeyAction.Pause, resolve(KeyEvent.KEYCODE_MEDIA_PAUSE, hud = true))
        assertEquals(PlayerKeyAction.TogglePlayPause, resolve(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertEquals(PlayerKeyAction.SeekDelta(10.0), resolve(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, hud = true))
        assertEquals(PlayerKeyAction.SeekDelta(-10.0), resolve(KeyEvent.KEYCODE_MEDIA_REWIND))
        assertEquals(PlayerKeyAction.KeepHudPassThrough, resolve(KeyEvent.KEYCODE_DPAD_RIGHT, hud = true))
        assertEquals(PlayerKeyAction.SeekDelta(10.0), resolve(KeyEvent.KEYCODE_DPAD_RIGHT, hud = false))
        assertEquals(PlayerKeyAction.Ignore, resolve(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, hud = true, sheet = true))
    }

    @Test
    fun onStopPausesWithoutExitingAndOnStartCancelsReleaseTimer() {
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

            // Returning before timeout (ON_START) cancels the pending background release timer and reveals HUD.
            rule.mainClock.advanceTimeBy(2_000L)
            rule.runOnUiThread { fakeOwner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START) }
            rule.mainClock.advanceTimeBy(10_000L)
            rule.waitForIdle()
            assertEquals(0, backCalls.get())
            assertFalse(engine.isReleased)
            rule.onNodeWithContentDescription("Player settings").assertIsDisplayed()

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
                    message = "Playback stopped.",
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
    fun hudShowsUnknownDurationDashesBufferingSpinnerAndRekeysPointerInputOnEngineSwitch() {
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
            // Unknown duration formats as --:-- and mobile HUD renders exactly ONE Pause button
            rule.onNodeWithText("00:00 / --:--").assertIsDisplayed()
            assertEquals(1, rule.onAllNodesWithContentDescription("Pause").fetchSemanticsNodes().size)

            // Tapping top HUD bar absorbs tap and keeps HUD visible
            rule.onNodeWithText("Unknown Duration Test").performClick()
            rule.waitForIdle()
            rule.onNodeWithContentDescription("Player settings").assertIsDisplayed()

            // Swap engine and release old one: double-tap on right 33% zone must target engine2 without crashing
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
