package io.suyori.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.PixelCopy
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.media3.ui.PlayerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.suyori.android.session.ProfileSync
import io.suyori.android.ui.LibraryRoute
import io.suyori.android.ui.LoginScreen
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class PlaybackTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var server: PlaybackServer

    @Before fun start() { server = PlaybackServer() }
    @After fun stop() { server.close() }

    private fun signIn() {
        ui.onNode(hasSetTextAction()).performTextInput(server.url)
        tap("Find providers")
        tap("Use device code")
        tap("Check sign-in status")
        await("library shelf") { ui.onAllNodesWithText("Signal test").fetchSemanticsNodes().size == 1 }
    }

    @Test
    fun tvDeviceCodeAndDpadOpenAPlayerThatCanFollowTheRoomHost() {
        ui.runOnUiThread {
            ui.activity.setContent {
                MaterialTheme {
                    var session by remember { mutableStateOf<ProfileSync?>(null) }
                    val active = session
                    if (active == null) {
                        LoginScreen(tv = true, callback = null, consumeCallback = {}, onSignIn = { session = it })
                    } else {
                        LibraryRoute(active, tv = true) { session = null }
                    }
                }
            }
        }
        signIn()
        // The shelf can be composed while the login keyboard is still going away.
        await("TV window ready for D-pad input") {
            ui.runOnUiThread {
                val window = ui.activity.window
                val insets = ViewCompat.getRootWindowInsets(window.decorView)
                window.decorView.hasWindowFocus() && insets?.isVisible(WindowInsetsCompat.Type.ime()) == false
            }
        }
        val keys = InstrumentationRegistry.getInstrumentation()
        // A real direction key leaves touch mode and enters the top row.
        ui.onNodeWithText("Home").assertIsDisplayed()
        keys.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
        awaitFocus("Home")
        keys.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
        awaitFocus("Signal test")
        keys.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
        await("TV title selection") { server.requests.any { it.endsWith("/GetMedia") } }
        await("TV video") { playingWith("Visible subtitle") }
        tap("Watch Together")
        ui.onNode(hasSetTextAction()).performTextInput("room")
        tap("Join room")
        await("host timeline") { position() in 15_900..16_100 }
        tap("Close")
        ui.onNodeWithText("+10s").assertIsNotEnabled()
        tap("Back")
        await("guest cleanup") { server.stops.get() == 1 && server.leaves.get() == 1 }
        assertEquals(0, server.roomUpdates.get())
    }

    @Test
    fun allLibraryStatusesAreReachableAndProgressIsNotStoredInNotes() {
        signIn()
        tap("Signal test")
        for (label in listOf("Watching", "Paused", "Completed", "Plan to Watch", "Dropped", "Rewatching")) {
            tap(label)
        }
        tap("+")
        tap("Save")
        await("library sync") { server.library.size == 1 }
        val body = server.library.single()
        assertEquals("WATCH_STATUS_REWATCHING", body["status"]?.jsonPrimitive?.content)
        assertEquals("1", body["progressCount"]?.jsonPrimitive?.content)
        assertFalse("notes" in body)
        assertTrue("progressCount" in body["updateMask"]?.jsonPrimitive?.content.orEmpty())
    }

    @Test
    fun rendersVideoAndBothCaptionSourcesReportsSeekAndTearsDown() {
        signIn()
        tap("Signal test")
        tap("Play")
        await("decoder and signed subtitle") { playingWith("Visible subtitle") }
        assertFramesAdvance()
        assertCaptionsDrawn()

        tap("Pause")
        val paused = position()
        tap("+10s")
        await("10-second seek") { position() >= paused + 9_500 }
        await("paused progress after seek") {
            server.progress.any { record ->
                record["canonicalMediaId"]?.jsonPrimitive?.content == "m" &&
                    record["canonicalEpisodeId"]?.jsonPrimitive?.content == "ep" &&
                    record["playbackSessionId"]?.jsonPrimitive?.content == "s" &&
                    record["profileId"]?.jsonPrimitive?.content == "p" &&
                    record["paused"]?.jsonPrimitive?.content == "true" &&
                    record["idempotencyKey"] != null &&
                    (record["positionSeconds"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: 0.0) >= 10.0
            }
        }

        tap("Subtitles")
        tap("RPC caption")
        tap("Play")
        await("ASS cue fetched via Connect") { playingWith("Cue from RPC") }
        assertCaptionsDrawn()
        tap("Watch Together")
        tap("Create room")
        await("authenticated subscription and host sync") { server.websocketOpens.get() > 0 && server.roomUpdates.get() > 0 }
        tap("Sync")
        await("manual room sync") { server.roomUpdates.get() >= 2 }
        tap("Close")

        server.connected = false
        tap("Back")
        await("session release and room leave during outage") { server.stops.get() == 1 && server.leaves.get() == 1 }
        val last = server.progress.last()
        assertEquals("true", last["paused"]?.jsonPrimitive?.content)
        server.connected = true
        await("durable retry of final sample", 35_000) { server.progress.count { it == last } >= 2 }
        assertEquals(1, server.stops.get())
        assertTrue(server.requestsToMedia.get() > 0)
        assertTrue(server.requests.none { it.contains("opaque-") })
        assertTrue(server.violations.joinToString(), server.violations.isEmpty())
        assertTrue(ui.runOnUiThread { playerView() == null })
    }

    private fun awaitFocus(label: String) {
        await("D-pad focus on $label") {
            ui.onAllNodes(hasText(label) and isFocused()).fetchSemanticsNodes().size == 1
        }
        ui.onNodeWithText(label).assertIsDisplayed().assertHasClickAction().assertIsFocused()
    }

    private fun playingWith(text: String): Boolean = ui.runOnUiThread {
        val player = playerView()?.player ?: return@runOnUiThread false
        player.isPlaying && player.currentCues.cues.any { it.text?.toString() == text }
    }

    private fun tap(label: String) {
        await("control $label") { ui.onAllNodesWithText(label).fetchSemanticsNodes().size == 1 }
        val control = ui.onNodeWithText(label)
        if (hasAnyAncestor(hasScrollAction()).matches(control.fetchSemanticsNode())) control.performScrollTo()
        control.performClick()
    }

    private fun position() = ui.runOnUiThread { requireNotNull(playerView()?.player).currentPosition }

    private fun playerView(): PlayerView? {
        fun walk(view: View): PlayerView? {
            if (view is PlayerView) return view
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))?.let { return it }
            }
            return null
        }
        return walk(ui.activity.window.decorView)
    }

    private fun assertFramesAdvance() {
        // PixelCopy can see the previous buffer after the playback clock moves.
        // Sample at distinct playback positions and still fail a frozen surface.
        val first = frame()
        try {
            var next = position() + 700
            await("advancing playback clock and different rendered frames", 10_000) {
                val now = position()
                if (now < next) return@await false
                next = now + 200
                val current = frame()
                try {
                    !first.sameAs(current)
                } finally {
                    current.recycle()
                }
            }
        } finally {
            first.recycle()
        }
    }

    private fun frame(): Bitmap {
        val image = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
        val code = AtomicInteger(-1)
        val latch = CountDownLatch(1)
        ui.runOnUiThread {
            val surface = requireNotNull(playerView()).videoSurfaceView as SurfaceView
            PixelCopy.request(surface, image, { code.set(it); latch.countDown() }, Handler(Looper.getMainLooper()))
        }
        assertTrue(latch.await(5, TimeUnit.SECONDS))
        assertEquals(PixelCopy.SUCCESS, code.get())
        val colors = (0 until image.width step 3).map { image.getPixel(it, image.height / 2) }
        assertTrue("video surface is empty", colors.distinct().size > 5)
        return image
    }

    private fun assertCaptionsDrawn() = ui.runOnUiThread {
        val view = requireNotNull(playerView()?.subtitleView)
        assertTrue(view.isShown)
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        assertTrue("subtitle layer is empty", pixels.count { it ushr 24 > 0 } > 50)
    }

    private fun await(label: String, timeout: Long = 20_000, predicate: () -> Boolean) {
        try {
            ui.waitUntil(timeout, predicate)
        } catch (e: Throwable) {
            val detail = ui.runOnUiThread {
                val player = playerView()?.player
                val selected = player?.currentTracks?.groups?.filter { it.isSelected }?.map { it.getTrackFormat(0).label }
                "$selected ${player?.currentCues?.cues?.size} playing=${player?.isPlaying}"
            }
            val calls = server.requests.map { it.substringAfterLast('/') }.groupingBy { it }.eachCount()
            val focused = ui.onAllNodes(isFocused()).fetchSemanticsNodes().map { node ->
                listOf("Home", "Anime", "Shows", "Movies", "Refresh", "Sign out", "Signal test")
                    .firstOrNull { hasText(it).matches(node) } ?: "other"
            }
            throw AssertionError("Waiting for $label ($detail, focused=$focused, $calls)", e)
        }
    }
}
