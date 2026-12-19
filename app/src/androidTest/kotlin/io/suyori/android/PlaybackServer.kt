package io.suyori.android

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import java.net.InetAddress
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.logging.Level
import java.util.logging.Logger

/** Loopback-only test fixture. No credential or media URL is written to test output. */
class PlaybackServer : AutoCloseable {
    private val server = MockWebServer()
    private val session = UUID.randomUUID().toString()
    private val streamHeader = UUID.randomUUID().toString()
    private val media = InstrumentationRegistry.getInstrumentation().context.assets.open("scene.mp4").use { it.readBytes() }
    val requests = CopyOnWriteArrayList<String>()
    val progress = CopyOnWriteArrayList<JsonObject>()
    val library = CopyOnWriteArrayList<JsonObject>()
    @Volatile private var guest = false
    val violations = CopyOnWriteArrayList<String>()
    val requestsToMedia = AtomicInteger()
    val stops = AtomicInteger()
    val websocketOpens = AtomicInteger()
    val roomUpdates = AtomicInteger()
    val leaves = AtomicInteger()
    val url get() = "http://127.0.0.1:${server.port}"
    @Volatile var connected = true

    init {
        Logger.getLogger(MockWebServer::class.java.name).level = Level.OFF
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = answer(request)
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)
    }

    override fun close() = server.shutdown()

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private fun answer(request: RecordedRequest): MockResponse {
        val path = request.requestUrl?.encodedPath ?: return MockResponse().setResponseCode(400)
        requests += path
        val auth = request.getHeader("Authorization")
        if (!path.startsWith("/suyori.") && !path.startsWith("/ws/") && auth != null) violations += "bearer in media request"
        if (path != "/stream" && request.getHeader("X-Source") != null) violations += "source header in unrelated request"
        when (path) {
            "/stream" -> {
                if (request.getHeader("X-Source") != streamHeader) violations += "missing source header"
                return MockResponse().setResponseCode(302).setHeader("Location", "$url/media.mp4")
            }
            "/media.mp4" -> return video(request)
            "/subtitles/en.vtt" -> return MockResponse()
                .setHeader("Content-Type", "text/vtt")
                .setBody("WEBVTT\n\n00:00:00.050 --> 00:00:59.900\nVisible subtitle\n\n")
            "/ws/watch-together/room" -> {
                if (auth != "Bearer $session" || request.requestUrl?.queryParameter("profile_id") != "p") {
                    violations += "invalid room subscription"
                }
                return MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        websocketOpens.incrementAndGet()
                        webSocket.send("""{"event":{"kind":"WATCH_TOGETHER_EVENT_KIND_SNAPSHOT","room":${room()}}}""")
                    }
                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(1000, null)
                    }
                })
            }
        }

        if (request.getHeader("Connect-Protocol-Version") != "1") violations += "missing Connect header"
        if (!path.startsWith("/suyori.api.v1.AuthService/") && auth != "Bearer $session") violations += "invalid RPC auth"
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        return when (path.substringAfterLast('/')) {
            "ListAuthProviders" -> json("""{"providers":[{"pluginId":"id","displayName":"Device","supportsDeviceFlow":true}]}""")
            "BeginDeviceLogin" -> json("""{"deviceCode":"device","userCode":"LOGIN","verificationUri":"https://example.org/device"}""")
            "PollDeviceLogin" -> json("""{"tokens":{"accessToken":"$session"},"user":{"userId":"u"}}""")
            "ListProfiles" -> json("""{"profiles":[{"profileId":"p","userId":"u","isDefault":true}]}""")
            "GetLayout" -> json("""{"shelves":[{"shelfId":"home","title":"Featured","items":[$title]}]}""")
            "UpdateLibraryEntry" -> {
                library += body
                json("""{"entry":{"status":"WATCH_STATUS_REWATCHING"}}""")
            }
            "GetMedia" -> json("""{"media":$title,"episodes":[{"episodeRef":{"canonicalMediaId":"m","canonicalEpisodeId":"ep","episodeNumber":1}}]}""")
            "ResolvePlayback" -> {
                val caps = requireNotNull(body["client"]).jsonObject
                if (caps["playerEngine"]?.jsonPrimitive?.content != "media3_exoplayer" ||
                    caps["supportsEmbeddedFonts"]?.jsonPrimitive?.content != "false"
                ) violations += "unsupported capabilities"
                json(
                    """{"primaryStream":{"sessionId":"s","deliveryMode":"DELIVERY_MODE_DIRECT_STREAM",
                    "streamUrl":"$url/stream","container":"mp4","requiredHeaders":{"X-Source":"$streamHeader"}},
                    "subtitles":[{"trackId":"opaque-1","format":"vtt","language":"en","url":"$url/subtitles/en.vtt","label":"Signed caption"},
                    {"trackId":"opaque-2","format":"ass","language":"fr","sourcePluginId":"subs","label":"RPC caption"}],
                    "chapters":[{"title":"Part two","startSeconds":20}]}""",
                )
            }
            "FetchSubtitle" -> {
                if (body["trackId"]?.jsonPrimitive?.content != "opaque-2") violations += "unexpected subtitle lookup"
                val bytes = Base64.getEncoder().encodeToString(ass.toByteArray())
                json("""{"format":"ass","payload":"$bytes"}""")
            }
            "ReportPlaybackProgress" -> {
                progress += body
                if (connected) json("{}") else json("""{"code":"unavailable"}""").setResponseCode(503)
            }
            "StopPlaybackSession" -> {
                if (body["playbackSessionId"]?.jsonPrimitive?.content != "s") violations += "incorrect session"
                stops.incrementAndGet()
                json("""{"released":true}""")
            }
            "GetServerTime" -> json("""{"serverTime":"2030-01-01T00:00:00Z"}""")
            "CreateWatchTogetherRoom" -> json("""{"room":${room()}}""")
            "JoinWatchTogetherRoom" -> {
                guest = true
                json("""{"room":${room()}}""")
            }
            "SyncWatchTogetherState" -> {
                roomUpdates.incrementAndGet()
                json("""{"room":${room()}}""")
            }
            "LeaveWatchTogetherRoom" -> {
                leaves.incrementAndGet()
                json("{}")
            }
            else -> {
                violations += "unexpected method"
                MockResponse().setResponseCode(404)
            }
        }
    }

    private fun room() = """{"roomId":"room","hostProfileId":"${if (guest) "host" else "p"}","media":{"canonicalId":"m"},
        "episode":{"canonicalEpisodeId":"ep"},"participantProfileIds":["p","host"],"playing":false,"positionSeconds":16.0,
        "revision":"${roomUpdates.get() + 1}","stateTimestamp":"2030-01-01T00:00:00Z"}"""

    private fun video(request: RecordedRequest): MockResponse {
        requestsToMedia.incrementAndGet()
        val offset = request.getHeader("Range")?.substringAfter("bytes=")?.substringBefore('-')?.toInt() ?: 0
        val result = MockResponse().setHeader("Content-Type", "video/mp4").setHeader("Accept-Ranges", "bytes")
        if (offset !in media.indices) return result.setResponseCode(416)
        if (offset > 0) {
            result.setResponseCode(206)
                .setHeader("Content-Range", "bytes $offset-${media.lastIndex}/${media.size}")
        }
        return result.setBody(Buffer().write(media, offset, media.size - offset))
    }

    private companion object {
        const val title = """{"ref":{"canonicalId":"m","domain":"MEDIA_DOMAIN_ANIME"},
            "metadata":{"titles":[{"value":"Signal test"}]}}"""
        const val ass = """[Script Info]
ScriptType: v4.00+
PlayResX: 320
PlayResY: 180

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, Bold, Italic, Alignment
Style: Default,Arial,14,&H00FFFFFF,0,0,2

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
Dialogue: 0,0:00:00.05,0:00:59.90,Default,,0,0,0,,Cue from RPC
"""
    }
}
