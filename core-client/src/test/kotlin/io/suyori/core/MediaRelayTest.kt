package io.suyori.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MediaRelayTest {
    @Test
    fun resolvesRelativeAndSameOriginMediaUrls() {
        assertEquals(
            "https://suyori.example.org:8443/media/streams/ticket?exp=123",
            resolveMediaUrl("https://suyori.example.org:8443/api/", "/media/streams/ticket?exp=123"),
        )
        assertEquals(
            "https://SUYORI.EXAMPLE.ORG:443/media/assets/sub.ass",
            resolveMediaUrl("https://suyori.example.org", "https://SUYORI.EXAMPLE.ORG:443/media/assets/sub.ass"),
        )
        assertEquals(
            "http://[::1]:8080/media/streams/main",
            resolveMediaUrl("http://[::1]:8080", "/media/streams/main"),
        )
        assertTrue(isRelativeMediaPath("/media/streams/a"))
        assertFalse(isRelativeMediaPath("/other/stream"))
    }

    @Test
    fun rejectsCrossOriginNonMediaAndTraversalUrlsWithoutLeakingInput() {
        val origin = "https://suyori.example.org"
        val badUrls = listOf(
            "",
            "//cdn.example.org/media/stream",
            "https://cdn.example.org/media/stream",
            "http://suyori.example.org/media/stream",
            "https://suyori.example.org/other/stream",
            "/other/stream",
            "/media/",
            "/media/../secrets",
            "/media/./stream",
            "/media/%2e%2e/secrets",
            "/media/stream\\bad",
            "/media/stream with space",
            "javascript:alert(1)",
            "file:///media/local.mkv",
            "stream.mkv",
        )
        for (bad in badUrls) {
            val err = assertFailsWith<InvalidMediaUrlException> {
                resolveMediaUrl(origin, bad)
            }
            if (bad.isNotEmpty()) {
                assertFalse(err.message.orEmpty().contains(bad))
            }
        }
    }

    @Test
    fun resolvesAllPlaybackResponseMediaUrlsAtomically() {
        val response = ResolvePlaybackResponse(
            primaryStream = MediaStreamDescriptor(sessionId = "s1", streamUrl = "/media/streams/main"),
            fontUrls = listOf("/media/assets/font-1.ttf"),
            subtitles = listOf(
                SubtitleTrack(
                    trackId = "t1",
                    url = "/media/assets/sub-1.ass",
                    fontUrls = listOf("/media/assets/font-2.otf"),
                ),
            ),
            trickplay = TrickplaySheet(
                spriteUrls = listOf("/media/assets/sprite-0.jpg"),
                vttUrl = "/media/assets/index.vtt",
            ),
        )
        val resolved = resolvePlaybackMediaUrls("https://suyori.example.org", response)
        assertEquals("https://suyori.example.org/media/streams/main", resolved.primaryStream?.streamUrl)
        assertEquals(listOf("https://suyori.example.org/media/assets/font-1.ttf"), resolved.fontUrls)
        assertEquals("https://suyori.example.org/media/assets/sub-1.ass", resolved.subtitles[0].url)
        assertEquals(listOf("https://suyori.example.org/media/assets/font-2.otf"), resolved.subtitles[0].fontUrls)
        assertEquals(listOf("https://suyori.example.org/media/assets/sprite-0.jpg"), resolved.trickplay?.spriteUrls)
        assertEquals("https://suyori.example.org/media/assets/index.vtt", resolved.trickplay?.vttUrl)

        val leaked = response.copy(
            subtitles = listOf(SubtitleTrack(trackId = "t1", url = "https://cdn.example.org/leaked.ass")),
        )
        assertFailsWith<InvalidMediaUrlException> {
            resolvePlaybackMediaUrls("https://suyori.example.org", leaked)
        }
    }

    @Test
    fun playbackContinuationNormalizesAndValidatesPosition() {
        val normalized = PlaybackContinuation(
            positionSeconds = 123.5,
            audioLanguage = "  jpn ",
            subtitleLanguage = "   ",
            subtitleTrackId = " sub-1 ",
        ).normalized()
        assertEquals(123.5, normalized.positionSeconds)
        assertEquals("jpn", normalized.audioLanguage)
        assertEquals(null, normalized.subtitleLanguage)
        assertEquals("sub-1", normalized.subtitleTrackId)
        assertFailsWith<IllegalArgumentException> { PlaybackContinuation(positionSeconds = -1.0) }
        assertFailsWith<IllegalArgumentException> { PlaybackContinuation(positionSeconds = Double.NaN) }
    }

    @Test
    fun pluginDisplayNamePrefersHumanLabelAndFallsBackToPluginId() {
        assertEquals(
            "Custom Tracker",
            TrackerLinkSummary(pluginId = "tracker_a", pluginDisplayName = " Custom Tracker ").displayName(),
        )
        assertEquals(
            "tracker_a",
            TrackerLinkSummary(pluginId = "tracker_a", pluginDisplayName = "  ").displayName(),
        )
        assertEquals(
            "Custom Tracker",
            SyncConflict(pluginId = "tracker_a", pluginDisplayName = "Custom Tracker").displayName(),
        )
        assertEquals(
            "tracker_a",
            SyncConflict(pluginId = "tracker_a").displayName(),
        )
    }

    @Test
    fun clientCapabilitiesDefaultDisablesDirectRedirect() {
        val caps = ClientCapabilities("c", "android", "media3_exoplayer")
        @Suppress("DEPRECATION")
        assertFalse(caps.supportsDirectRedirect)
    }
}
