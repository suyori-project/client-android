package io.suyori.android

import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import io.suyori.android.player.AudioTrackOption
import io.suyori.android.player.PlayerEngine
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.Target
import io.suyori.android.ui.navigation.AcquireUiState
import io.suyori.android.ui.navigation.ActivePlayerState
import io.suyori.android.ui.navigation.PlaybackController
import io.suyori.android.ui.navigation.StreamPickerState
import io.suyori.core.CanonicalMedia
import io.suyori.core.CanonicalRef
import io.suyori.core.ClientCapabilities
import io.suyori.core.LocalizedText
import io.suyori.core.MediaDomain
import io.suyori.core.MediaMetadata
import io.suyori.core.MediaStreamDescriptor
import io.suyori.core.PlaybackContinuation
import io.suyori.core.PlaybackPreferences
import io.suyori.core.ResolvePlaybackResponse
import io.suyori.core.SessionTokens
import io.suyori.core.SuyoriConnectClient
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PreferredAudioPlayerTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun testResolved(sessionId: String = "sess-audio", container: String = "hls"): ResolvePlaybackResponse =
        ResolvePlaybackResponse(
            selectedOptionId = "opt-1",
            primaryStream = MediaStreamDescriptor(
                sessionId = sessionId,
                streamUrl = if (container == "hls") "/media/streams/$sessionId/index.m3u8" else "/media/streams/$sessionId.$container",
                container = container,
            ),
        )

    private fun testProfileSync(endpoint: String = "http://127.0.0.1:9"): ProfileSync {
        val ctx = RuntimeEnvironment.getApplication()
        val client = SuyoriConnectClient(endpoint).withSession(SessionTokens("tok"), "u-1")
        return ProfileSync(ctx, client, "u-1", "p-1")
    }

    private fun audioGroup(id: String, language: String): Tracks.Group {
        val format = Format.Builder()
            .setId(id)
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setLanguage(language)
            .build()
        return Tracks.Group(
            TrackGroup(id, format),
            false,
            intArrayOf(C.FORMAT_HANDLED),
            booleanArrayOf(false),
        )
    }

    private fun textGroup(id: String, language: String): Tracks.Group {
        val format = Format.Builder()
            .setId(id)
            .setSampleMimeType(MimeTypes.TEXT_VTT)
            .setLanguage(language)
            .build()
        return Tracks.Group(
            TrackGroup(id, format),
            false,
            intArrayOf(C.FORMAT_HANDLED),
            booleanArrayOf(false),
        )
    }

    @Test
    fun startAppliesPreferredAudioLanguagesToExoPlayerParameters() {
        val ctx = RuntimeEnvironment.getApplication()
        val profile = testProfileSync()
        rule.runOnUiThread {
            val engineWithPrefs = PlayerEngine(
                context = ctx,
                profile = profile,
                target = Target("m-1", "ep-1"),
                resolved = testResolved("sess-pref", container = "hls"),
                preferredAudioLanguages = listOf("jpn", "eng"),
            ) {}
            val engineWithoutPrefs = PlayerEngine(
                context = ctx,
                profile = profile,
                target = Target("m-1", "ep-2"),
                resolved = testResolved("sess-default", container = "mp4"),
            ) {}
            try {
                engineWithPrefs.start()
                engineWithoutPrefs.start()
                assertEquals(
                    listOf("ja", "en"),
                    engineWithPrefs.player.trackSelectionParameters.preferredAudioLanguages,
                )
                assertTrue(
                    engineWithoutPrefs.player.trackSelectionParameters.preferredAudioLanguages.isEmpty(),
                )
            } finally {
                engineWithPrefs.release()
                engineWithoutPrefs.release()
            }
        }
    }

    @Test
    fun continuationMatchesIso639EquivalentsAndOverridesPreferredLanguages() {
        val ctx = RuntimeEnvironment.getApplication()
        val profile = testProfileSync()
        rule.runOnUiThread {
            val engine = PlayerEngine(
                context = ctx,
                profile = profile,
                target = Target("m-1", "ep-1"),
                resolved = testResolved("sess-cont", container = "mkv"),
                initialContinuation = PlaybackContinuation(
                    audioLanguage = "jpn",
                    subtitleLanguage = "eng",
                ),
                preferredAudioLanguages = listOf("en"),
            ) {}
            try {
                engine.start()
                assertEquals(
                    listOf("en"),
                    engine.player.trackSelectionParameters.preferredAudioLanguages,
                )
                val enAudio = audioGroup("audio-en", "en")
                val jaAudio = audioGroup("audio-ja", "ja")
                val enSub = textGroup("sub-en", "en")
                engine.onTracksChanged(Tracks(listOf(enAudio, jaAudio, enSub)))

                val overrides = engine.player.trackSelectionParameters.overrides
                val audioOverride = overrides[jaAudio.mediaTrackGroup]
                val subOverride = overrides[enSub.mediaTrackGroup]
                assertNotNull("Expected continuation override on Japanese audio track", audioOverride)
                assertEquals(listOf(0), audioOverride?.trackIndices)
                assertNotNull("Expected continuation override on English subtitle track", subOverride)
                assertEquals(listOf(0), subOverride?.trackIndices)

                // Explicit mid-session user selection supersedes continuation and preferred languages.
                engine.selectAudioTrack(AudioTrackOption("English", enAudio, 0, selected = false))
                val updatedOverrides = engine.player.trackSelectionParameters.overrides
                assertNotNull(updatedOverrides[enAudio.mediaTrackGroup])
                assertNull(updatedOverrides[jaAudio.mediaTrackGroup])
            } finally {
                engine.release()
            }
        }
    }

    @Test
    fun continuationMatchesRegionalSeparatorsLikePtBr() {
        val ctx = RuntimeEnvironment.getApplication()
        val profile = testProfileSync()
        rule.runOnUiThread {
            val engine = PlayerEngine(
                context = ctx,
                profile = profile,
                target = Target("m-1", "ep-1"),
                resolved = testResolved("sess-pt", container = "hls"),
                initialContinuation = PlaybackContinuation(audioLanguage = "pt_br"),
                preferredAudioLanguages = listOf("ja"),
            ) {}
            try {
                engine.start()
                val ptPt = audioGroup("audio-pt-pt", "pt-PT")
                val ptBr = audioGroup("audio-pt-br", "pt-BR")
                engine.onTracksChanged(Tracks(listOf(ptPt, ptBr)))

                val overrides = engine.player.trackSelectionParameters.overrides
                assertNotNull("Expected exact pt-BR match over pt-PT", overrides[ptBr.mediaTrackGroup])
                assertNull(overrides[ptPt.mediaTrackGroup])
            } finally {
                engine.release()
            }
        }
    }

    @Test
    fun playbackControllerWiresLiveProfilePreferencesAndAnimeFallbackIntoExoPlayer() {
        lateinit var scope: CoroutineScope
        rule.setContent { scope = rememberCoroutineScope() }
        rule.waitForIdle()

        val resolveSeq = AtomicInteger(0)
        val server = SimpleResolveServer { path ->
            if (path == "/suyori.api.v1.PlaybackService/ResolvePlayback") {
                val n = resolveSeq.incrementAndGet()
                """{"selectedOptionId":"opt-$n","primaryStream":{"sessionId":"sess-$n","streamUrl":"/media/streams/ep-$n.mp4","container":"mp4"}}"""
            } else {
                "{}"
            }
        }
        val ctx = RuntimeEnvironment.getApplication()
        val profile = testProfileSync(server.url)
        var activePlayer: ActivePlayerState? = null
        var picker: StreamPickerState? = null
        var acquire = AcquireUiState()
        val toasts = CopyOnWriteArrayList<String>()
        var currentPrefs: PlaybackPreferences? = PlaybackPreferences(
            preferredAudioLanguages = listOf("jpn", "eng"),
            preferOriginalAudio = false,
        )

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
            onPlaybackError = {},
            capabilitiesProvider = { ClientCapabilities("android-test", "android", "media3") },
            playbackPreferencesProvider = { currentPrefs },
        )

        val animeMedia = CanonicalMedia(
            ref = CanonicalRef("anime-1", MediaDomain.MEDIA_DOMAIN_ANIME),
            metadata = MediaMetadata(domain = MediaDomain.MEDIA_DOMAIN_ANIME, titles = listOf(LocalizedText("en", "Anime"))),
        )
        val showMedia = CanonicalMedia(
            ref = CanonicalRef("show-1", MediaDomain.MEDIA_DOMAIN_SHOW),
            metadata = MediaMetadata(domain = MediaDomain.MEDIA_DOMAIN_SHOW, titles = listOf(LocalizedText("en", "Show"))),
        )

        fun launchAndReadPreferredAudio(media: CanonicalMedia, expectedSessionId: String): List<String> {
            rule.runOnUiThread { controller.launch(media, null, emptyList()) }
            rule.waitUntil(5_000) {
                ShadowLooper.idleMainLooper()
                if (toasts.isNotEmpty()) {
                    throw AssertionError("Unexpected toast=$toasts")
                }
                activePlayer?.engine?.resolved?.primaryStream?.sessionId == expectedSessionId
            }
            var result: List<String> = emptyList()
            rule.runOnUiThread {
                val engine = requireNotNull(activePlayer).engine
                engine.start()
                result = engine.player.trackSelectionParameters.preferredAudioLanguages.toList()
                engine.release()
                activePlayer = null
            }
            return result
        }

        try {
            // 1. Explicit profile preferences ["jpn", "eng"] -> ["ja", "en"] on ExoPlayer.
            assertEquals(listOf("ja", "en"), launchAndReadPreferredAudio(animeMedia, "sess-1"))

            // 2. Live profile update to empty + preferOriginalAudio=true -> ["ja"] for anime, [] for non-anime.
            currentPrefs = PlaybackPreferences(preferredAudioLanguages = emptyList(), preferOriginalAudio = true)
            assertEquals(listOf("ja"), launchAndReadPreferredAudio(animeMedia, "sess-2"))
            assertEquals(emptyList<String>(), launchAndReadPreferredAudio(showMedia, "sess-3"))

            // 3. Live profile update to empty + preferOriginalAudio=false -> [] even for anime.
            currentPrefs = PlaybackPreferences(preferredAudioLanguages = emptyList(), preferOriginalAudio = false)
            assertEquals(emptyList<String>(), launchAndReadPreferredAudio(animeMedia, "sess-4"))
        } finally {
            rule.runOnUiThread {
                controller.cancelAcquire()
                activePlayer?.engine?.release()
                activePlayer = null
            }
            server.close()
        }
    }

    private class SimpleResolveServer(private val handler: (String) -> String) : AutoCloseable {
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
                            val respBytes = handler(path).toByteArray(Charsets.UTF_8)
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
}
