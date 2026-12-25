package io.suyori.bridge

import com.sun.net.httpserver.HttpServer
import io.suyori.core.DecoderProbe
import io.suyori.core.HdrProfile
import io.suyori.core.PkcePair
import io.suyori.core.SuyoriConnectClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NativeBridgeTest {
    @Test
    fun runtimeProbeAndPkceRoundTripThroughTheNativeLibrary() {
        val probe = DecoderProbe(listOf("h264", "hevc"), listOf("aac"), 1080, 10, 2, tv = true)
        val caps = media3Capabilities(probe)
        assertEquals("android_tv", caps.platform)
        assertEquals("media3_exoplayer", caps.playerEngine)
        assertEquals(probe.videoCodecs, caps.videoCodecs)
        assertEquals(10, caps.maxBitDepth)
        assertEquals(probe.audioCodecs, caps.audioCodecs)
        assertEquals(2, caps.maxAudioChannels)
        assertEquals(1080, caps.maxHeight)
        assertEquals(listOf(HdrProfile.HDR_PROFILE_SDR), caps.hdrProfiles)
        assertTrue("mkv" in caps.directContainers)
        assertTrue("hls" in caps.directContainers)
        assertTrue("ass" in caps.subtitleFormats)
        assertTrue(caps.supportsCustomHeaders)
        assertFalse(caps.supportsEmbeddedFonts)
        @Suppress("DEPRECATION")
        assertFalse(caps.supportsDirectRedirect)
        assertEquals(
            "https://suyori.example.org/media/streams/abc",
            relayMediaUrl("https://suyori.example.org/api", "/media/streams/abc"),
        )
        assertFailsWith<org.suyori.client.core.BridgeException.Protocol> {
            relayMediaUrl("https://suyori.example.org", "https://cdn.example.org/media/abc")
        }

        LoginAttempt().use { pair ->
            assertTrue(PkcePair.fromVerifier(pair.verifier()).codeChallenge == pair.challenge())
        }
    }

    @Test
    fun nativeSnapshotPreservesLateSeeksAndSeparatesProfiles() {
        val seen = CopyOnWriteArrayList<Pair<String, JsonObject>>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val body = exchange.requestBody.bufferedReader().use { it.readText() }
            seen += exchange.requestURI.path.substringAfterLast('/') to Json.parseToJsonElement(body).jsonObject
            exchange.sendResponseHeaders(200, 2)
            exchange.responseBody.use { it.write("{}".toByteArray()) }
        }
        server.start()
        try {
            val client = SuyoriConnectClient("http://127.0.0.1:${server.address.port}", java.util.UUID.randomUUID().toString())
            val snapshot = NativeProgress("profile", null).use { queue ->
                queue.record("media", "a", "session", 3.0, 100.0, false, false)
                queue.record("media", "a", "session", 8.0, 100.0, false, false)
                queue.record("media", "b", "session", 95.0, 100.0, true, false)
                queue.record("film", null, "session", 100.0, 100.0, true, true)
                assertEquals(3, queue.size)
                queue.snapshot()
            }

            NativeProgress("other", snapshot).use { queue ->
                assertFailsWith<IllegalArgumentException> { queue.flush(client) }
            }
            assertTrue(seen.isEmpty())

            NativeProgress("profile", snapshot).use { queue ->
                assertEquals(3, queue.flush(client))
                assertEquals(0, queue.size)
            }
            assertEquals(listOf("ReportPlaybackProgress", "MarkEpisodeWatched", "ReportPlaybackProgress"), seen.map { it.first })
            assertEquals("8.0", seen[0].second["positionSeconds"]?.jsonPrimitive?.content)
            assertEquals("false", seen[1].second["watched"]?.jsonPrimitive?.content)
            assertFalse("canonicalEpisodeId" in seen[2].second)
            assertEquals(3, seen.mapNotNull { it.second["idempotencyKey"] }.distinct().size)
            assertTrue(seen.all { it.second["profileId"]?.jsonPrimitive?.content == "profile" })
        } finally {
            server.stop(0)
        }
    }
}
