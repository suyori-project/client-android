package io.suyori.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.MessageQueue
import android.os.SystemClock
import android.view.KeyEvent
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.activity.compose.setContent
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.media3.ui.PlayerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.suyori.android.session.ProfileSync
import io.suyori.android.ui.auth.LoginScreen
import io.suyori.android.ui.components.PrimaryActionPill
import io.suyori.android.ui.components.SuyoriBrandMark
import io.suyori.android.ui.navigation.AppCoordinator
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.suyori.core.Profile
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class PlaybackTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private lateinit var server: PlaybackServer
    @Volatile private var stage = "init"

    @Before fun start() {
        clearSavedServer()
        server = PlaybackServer()
    }
    @After fun stop() {
        clearSavedServer()
        server.close()
    }

    private fun runWithWatchdog(name: String, timeoutSeconds: Long = 20, block: () -> Unit) {
        val testThread = Thread.currentThread()
        val done = AtomicBoolean(false)
        val diag = AtomicReference<String?>(null)
        val watchdog = Thread {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds)
            while (!done.get() && System.nanoTime() < deadline) {
                try { Thread.sleep(250) } catch (_: InterruptedException) { return@Thread }
            }
            if (!done.get()) {
                val suFrames = testThread.stackTrace
                    .filter { it.className.startsWith("io.suyori.") }
                    .take(6)
                    .joinToString(" <- ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
                val uiFrames = testThread.stackTrace
                    .filter { it.className.startsWith("androidx.compose.ui.test.") }
                    .take(10)
                    .joinToString(" <- ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
                val idlingInfo = inspectIdling()
                val queueInfo = inspectMainQueue()
                val calls = server.requests.map { it.substringAfterLast('/') }.groupingBy { it }.eachCount()
                diag.set("$name hung >${timeoutSeconds}s at stage=$stage calls=$calls | suyori=[$suFrames] | test=[$uiFrames] | idling=[$idlingInfo] | queue=[$queueInfo]")
                testThread.interrupt()
            }
        }.apply { isDaemon = true; start() }
        try {
            block()
        } catch (t: Throwable) {
            diag.get()?.let { throw AssertionError(it, t) }
            throw t
        } finally {
            done.set(true)
            watchdog.interrupt()
        }
        diag.get()?.let { throw AssertionError(it) }
    }

    private fun inspectIdling(): String = runCatching {
        val regCls = Class.forName("androidx.test.espresso.IdlingRegistry")
        val reg = regCls.getMethod("getInstance").invoke(null)
        val resources = regCls.getMethod("getResources").invoke(reg) as Collection<*>
        resources.joinToString("; ") { r ->
            if (r == null) return@joinToString "null"
            val name = runCatching { r.javaClass.getMethod("getName").invoke(r)?.toString() }.getOrDefault(r.javaClass.simpleName)
            val extra = runCatching {
                val registry = r.javaClass.getDeclaredField("registry").apply { isAccessible = true }.get(r)
                val busySet = registry.javaClass.getDeclaredField("busyResources").apply { isAccessible = true }.get(registry) as Collection<*>
                busySet.joinToString(",") { res ->
                    if (res == null) return@joinToString "null"
                    val fields = res.javaClass.declaredFields.filter {
                        it.name.startsWith("had") || it.name == "mainRecomposer" || it.name == "clock"
                    }.map { f ->
                        f.isAccessible = true
                        val v = f.get(res)
                        val desc = when (f.name) {
                            "mainRecomposer" -> "hasWork=" + runCatching { v?.javaClass?.getMethod("getHasPendingWork")?.invoke(v) }.getOrNull()
                            "clock" -> "awaiters=" + runCatching { v?.javaClass?.getMethod("getHasAwaiters")?.invoke(v) }.getOrNull()
                            else -> v.toString()
                        }
                        "${f.name}=$desc"
                    }.joinToString(",")
                    "${res.javaClass.simpleName}($fields)"
                }
            }.getOrElse { "err:${it.javaClass.simpleName}:${it.message}" }
            "$name:[$extra]"
        }
    }.getOrElse { "err:${it.javaClass.simpleName}:${it.message}" }

    private fun inspectMainQueue(): String = runCatching {
        val q = Looper.getMainLooper().queue
        val fMsg = MessageQueue::class.java.getDeclaredField("mMessages").apply { isAccessible = true }
        val fNext = Message::class.java.getDeclaredField("next").apply { isAccessible = true }
        val fWhen = Message::class.java.getDeclaredField("when").apply { isAccessible = true }
        val now = SystemClock.uptimeMillis()
        val parts = mutableListOf<String>()
        var m = fMsg.get(q) as? Message
        var count = 0
        while (m != null && count < 4) {
            val dt = (fWhen.getLong(m) - now)
            val tgt = m.target?.javaClass?.name?.substringAfterLast('.') ?: "BARRIER"
            val cb = m.callback
            val cbInfo = if (cb != null) {
                val fields = runCatching {
                    cb.javaClass.declaredFields.mapNotNull { f ->
                        f.isAccessible = true
                        f.get(cb)?.toString()?.take(100)
                    }.joinToString(",")
                }.getOrDefault("")
                "${cb.javaClass.name.substringAfterLast('.')}[$fields]"
            } else "what=${m.what}"
            parts += "$tgt/$cbInfo@${dt}ms"
            m = fNext.get(m) as? Message
            count++
        }
        parts.joinToString(" | ")
    }.getOrElse { "err:${it.javaClass.simpleName}" }

    private fun clearSavedServer() {
        InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("suyori_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    private fun ensureHudVisible() {
        if (ui.onAllNodesWithContentDescription("Player settings").fetchSemanticsNodes().isEmpty()) {
            ui.onRoot().performTouchInput { click(center) }
        }
    }

    private fun signIn(tv: Boolean = false) {
        stage = "signIn:input"
        ui.onNode(hasSetTextAction()).performTextInput(server.url)
        stage = "signIn:continue"
        tap("Continue")
        if (!tv) {
            stage = "signIn:use-code"
            tap("Use a code instead")
        }
        // Device code panel polls automatically.
        stage = "signIn:wait-home"
        await("home screen", timeout = 25_000) {
            ui.onAllNodesWithText("Signal test").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun bisect6_boxCenter_styledField() = runWithWatchdog("bisect6", 8) {
        ui.runOnUiThread {
            ui.activity.setContent {
                SuyoriTheme(isTv = false) {
                    var v by remember { mutableStateOf("") }
                    Box(
                        Modifier.fillMaxSize().background(Brush.radialGradient(listOf(SuyoriPalette.ArtworkFallback, SuyoriPalette.CanvasBase), radius = 900f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            Modifier.widthIn(max = 420.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp, 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                SuyoriBrandMark(size = 36.dp)
                                Text("Suyori", style = MaterialTheme.typography.headlineSmall, color = SuyoriPalette.TextPrimary)
                            }
                            OutlinedTextField(
                                value = v, onValueChange = { v = it }, singleLine = true,
                                label = { Text("Server address") }, placeholder = { Text("https://media.example.org") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = {}),
                                shape = RoundedCornerShape(SuyoriRadii.Lg),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = SuyoriPalette.SurfaceOverlay,
                                    unfocusedContainerColor = SuyoriPalette.SurfaceOverlay,
                                    focusedBorderColor = SuyoriPalette.TextPrimary,
                                    unfocusedBorderColor = SuyoriPalette.BorderDefault,
                                    focusedTextColor = SuyoriPalette.TextPrimary,
                                    unfocusedTextColor = SuyoriPalette.TextPrimary,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedButton(enabled = v.isNotBlank(), onClick = {}) { Text("Continue") }
                        }
                    }
                }
            }
        }
        stage = "b6:input"; ui.onNode(hasSetTextAction()).performTextInput(server.url)
        stage = "b6:tap"; tap("Continue")
    }

    @Test
    fun bisect7_boxCenter_primaryPill() = runWithWatchdog("bisect7", 8) {
        ui.runOnUiThread {
            ui.activity.setContent {
                SuyoriTheme(isTv = false) {
                    var v by remember { mutableStateOf("") }
                    Box(
                        Modifier.fillMaxSize().background(Brush.radialGradient(listOf(SuyoriPalette.ArtworkFallback, SuyoriPalette.CanvasBase), radius = 900f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            Modifier.widthIn(max = 420.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp, 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                SuyoriBrandMark(size = 36.dp)
                                Text("Suyori", style = MaterialTheme.typography.headlineSmall, color = SuyoriPalette.TextPrimary)
                            }
                            OutlinedTextField(value = v, onValueChange = { v = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            PrimaryActionPill(label = "Continue", enabled = v.isNotBlank(), onClick = {}, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
        stage = "b7:input"; ui.onNode(hasSetTextAction()).performTextInput(server.url)
        stage = "b7:tap"; tap("Continue")
    }

    @Test
    fun bisect8_styledField_primaryPill() = runWithWatchdog("bisect8", 8) {
        ui.runOnUiThread {
            ui.activity.setContent {
                SuyoriTheme(isTv = false) {
                    var v by remember { mutableStateOf("") }
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
                        OutlinedTextField(
                            value = v, onValueChange = { v = it }, singleLine = true,
                            label = { Text("Server address") }, placeholder = { Text("https://media.example.org") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = {}),
                            shape = RoundedCornerShape(SuyoriRadii.Lg),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = SuyoriPalette.SurfaceOverlay,
                                unfocusedContainerColor = SuyoriPalette.SurfaceOverlay,
                                focusedBorderColor = SuyoriPalette.TextPrimary,
                                unfocusedBorderColor = SuyoriPalette.BorderDefault,
                                focusedTextColor = SuyoriPalette.TextPrimary,
                                unfocusedTextColor = SuyoriPalette.TextPrimary,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        PrimaryActionPill(label = "Continue", enabled = v.isNotBlank(), onClick = {}, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
        stage = "b8:input"; ui.onNode(hasSetTextAction()).performTextInput(server.url)
        stage = "b8:tap"; tap("Continue")
    }

    @Test
    fun bisect9_allThree_combined() = runWithWatchdog("bisect9", 8) {
        ui.runOnUiThread {
            ui.activity.setContent {
                SuyoriTheme(isTv = false) {
                    var v by remember { mutableStateOf("") }
                    Box(
                        Modifier.fillMaxSize().background(Brush.radialGradient(listOf(SuyoriPalette.ArtworkFallback, SuyoriPalette.CanvasBase), radius = 900f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            Modifier.widthIn(max = 420.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp, 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                SuyoriBrandMark(size = 36.dp)
                                Text("Suyori", style = MaterialTheme.typography.headlineSmall, color = SuyoriPalette.TextPrimary)
                            }
                            OutlinedTextField(
                                value = v, onValueChange = { v = it }, singleLine = true,
                                label = { Text("Server address") }, placeholder = { Text("https://media.example.org") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = {}),
                                shape = RoundedCornerShape(SuyoriRadii.Lg),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = SuyoriPalette.SurfaceOverlay,
                                    unfocusedContainerColor = SuyoriPalette.SurfaceOverlay,
                                    focusedBorderColor = SuyoriPalette.TextPrimary,
                                    unfocusedBorderColor = SuyoriPalette.BorderDefault,
                                    focusedTextColor = SuyoriPalette.TextPrimary,
                                    unfocusedTextColor = SuyoriPalette.TextPrimary,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            PrimaryActionPill(label = "Continue", enabled = v.isNotBlank(), onClick = {}, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
        stage = "b9:input"; ui.onNode(hasSetTextAction()).performTextInput(server.url)
        stage = "b9:tap"; tap("Continue")
    }

    @Test
    fun bisect10_loginScreen_direct() = runWithWatchdog("bisect10", 8) {
        ui.runOnUiThread {
            ui.activity.setContent {
                SuyoriTheme(isTv = false) {
                    LoginScreen(tv = false, callback = null, consumeCallback = {}, onSignIn = { _, _, _ -> })
                }
            }
        }
        stage = "b10:input"; ui.onNode(hasSetTextAction()).performTextInput(server.url)
        stage = "b10:tap"; tap("Continue")
    }

    @Test
    fun tvDeviceCodeAndDpadOpenTitleDetailsThenPlayer() = runWithWatchdog("tvDeviceCode") {
        clearSavedServer()
        stage = "tv:setContent"
        ui.runOnUiThread {
            ui.activity.setContent {
                SuyoriTheme(isTv = true) {
                    var session by remember { mutableStateOf<ProfileSync?>(null) }
                    var activeProfile by remember { mutableStateOf<Profile?>(null) }
                    var profiles by remember { mutableStateOf<List<Profile>>(emptyList()) }
                    val active = session
                    val current = activeProfile
                    if (active == null || current == null) {
                        LoginScreen(
                            tv = true,
                            callback = null,
                            consumeCallback = {},
                            onSignIn = { sync, selected, owned ->
                                session = sync
                                activeProfile = selected
                                profiles = owned
                            },
                        )
                    } else {
                        AppCoordinator(
                            profile = active,
                            activeProfile = current,
                            allProfiles = profiles,
                            tv = true,
                            onSwitchProfile = { activeProfile = it },
                            onProfileUpdated = { activeProfile = it },
                            onSignOut = { session = null; activeProfile = null },
                        )
                    }
                }
            }
        }
        signIn(tv = true)
        val keys = InstrumentationRegistry.getInstrumentation()
        // Clicking Details or opening Title Details calls ONLY GetMedia (never auto-plays).
        stage = "tv:tap-details"
        tap("Details")
        await("TV title details") { server.requests.any { it.endsWith("/GetMedia") } }
        assertTrue(server.requests.none { it.endsWith("/ResolvePlayback") })
        stage = "tv:focus-play"
        await("TV Play CTA") { ui.onAllNodesWithText("Play Episode 1").fetchSemanticsNodes().isNotEmpty() }
        keys.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
        ui.onNodeWithText("Play Episode 1").requestFocus()
        await("TV Play CTA focused") {
            ui.onAllNodes(hasText("Play Episode 1") and isFocused()).fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithText("Play Episode 1").assertIsDisplayed().assertIsFocused()
        stage = "tv:dpad-play"
        keys.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
        await("TV video") { playingWith("Visible subtitle") }
        stage = "tv:together"
        ensureHudVisible()
        tapDesc("Player settings")
        tap("Watch Together")
        ui.onNode(hasSetTextAction()).performTextInput("room")
        tap("Join room")
        await("host timeline") { position() in 15_900..16_100 }
        tapDesc("Close")
        ensureHudVisible()
        tapDesc("Back")
        await("guest cleanup") { server.stops.get() == 1 && server.leaves.get() == 1 }
        assertEquals(0, server.roomUpdates.get())
    }

    @Test
    fun allLibraryStatusesAreReachableAndProgressIsNotStoredInNotes() = runWithWatchdog("libraryStatuses") {
        signIn()
        stage = "lib:details"
        tapDetails()
        stage = "lib:add"
        tap("Add to library")
        for (label in listOf("Watching", "Paused", "Completed", "Plan to Watch", "Dropped", "Rewatching")) {
            stage = "lib:status:$label"
            tap(label)
        }
        stage = "lib:inc-progress"
        tapDesc("Increase progress")
        stage = "lib:save"
        tap("Save")
        stage = "lib:sync"
        await("library sync") { server.library.size == 1 }
        val body = server.library.single()
        assertEquals("WATCH_STATUS_REWATCHING", body["status"]?.jsonPrimitive?.content)
        assertEquals("1", body["progressCount"]?.jsonPrimitive?.content)
        assertFalse("notes" in body)
        assertTrue("progressCount" in body["updateMask"]?.jsonPrimitive?.content.orEmpty())
    }

    @Test
    fun rendersVideoAndBothCaptionSourcesReportsSeekAndTearsDown() = runWithWatchdog("rendersVideo") {
        signIn()
        stage = "vid:details"
        tapDetails()
        stage = "vid:play"
        tap("Play Episode 1")
        stage = "vid:wait-subtitle"
        await("decoder and signed subtitle") { playingWith("Visible subtitle") }
        stage = "vid:frames"
        assertFramesAdvance()
        stage = "vid:captions"
        assertCaptionsDrawn()

        stage = "vid:pause-seek"
        ensureHudVisible()
        tapDesc("Pause")
        val paused = position()
        tapDesc("Forward 10 seconds")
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

        stage = "vid:rpc-caption"
        ensureHudVisible()
        tapDesc("Subtitles")
        tap("RPC caption")
        ensureHudVisible()
        tapDesc("Play")
        await("ASS cue fetched via Connect") { playingWith("Cue from RPC") }
        assertCaptionsDrawn()
        stage = "vid:together"
        ensureHudVisible()
        tapDesc("Player settings")
        tap("Watch Together")
        tap("Create room")
        await("authenticated subscription and host sync") { server.websocketOpens.get() > 0 && server.roomUpdates.get() > 0 }
        tap("Sync")
        await("manual room sync") { server.roomUpdates.get() >= 2 }
        tapDesc("Close")

        stage = "vid:outage-back"
        server.connected = false
        ensureHudVisible()
        tapDesc("Back")
        await("session release and room leave during outage") { server.stops.get() == 1 && server.leaves.get() == 1 }
        val last = server.progress.last()
        assertEquals("true", last["paused"]?.jsonPrimitive?.content)
        server.connected = true
        stage = "vid:retry"
        await("durable retry of final sample", 35_000) { server.progress.count { it == last } >= 2 }
        assertEquals(1, server.stops.get())
        assertTrue(server.requestsToMedia.get() > 0)
        assertTrue(server.requests.none { it.contains("opaque-") })
        assertTrue(server.violations.joinToString(), server.violations.isEmpty())
        assertTrue(ui.runOnUiThread { playerView() == null })
    }

    private fun playingWith(text: String): Boolean = ui.runOnUiThread {
        val player = playerView()?.player ?: return@runOnUiThread false
        player.isPlaying && player.currentCues.cues.any { it.text?.toString() == text }
    }

    private fun tap(label: String) {
        await("control $label") { ui.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        val control = ui.onAllNodesWithText(label)[0]
        if (hasAnyAncestor(hasScrollAction()).matches(control.fetchSemanticsNode())) control.performScrollTo()
        control.performClick()
    }

    private fun tapDetails() {
        await("Details control") {
            ui.onAllNodesWithText("Details").fetchSemanticsNodes().isNotEmpty() ||
                ui.onAllNodesWithContentDescription("Details").fetchSemanticsNodes().isNotEmpty()
        }
        val byText = ui.onAllNodesWithText("Details").fetchSemanticsNodes()
        if (byText.isNotEmpty()) {
            ui.onAllNodesWithText("Details")[0].performClick()
        } else {
            ui.onAllNodes(hasContentDescription("Details"))[0].performClick()
        }
    }

    private fun tapDesc(description: String) {
        await("control desc $description") { ui.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
        val control = ui.onAllNodes(hasContentDescription(description))[0]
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
            val calls = server.requests.map { it.substringAfterLast('/') }.groupingBy { it }.eachCount()
            throw AssertionError("Waiting for $label ($calls)", e)
        }
    }
}
