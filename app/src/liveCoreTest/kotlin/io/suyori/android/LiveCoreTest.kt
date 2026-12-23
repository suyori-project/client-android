package io.suyori.android

import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.media3.ui.PlayerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.suyori.android.bridge.deviceCapabilities
import io.suyori.android.player.PlayerEngine
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.Target
import io.suyori.bridge.LoginAttempt
import io.suyori.core.BeginLoginRequest
import io.suyori.core.CompleteProfileTrackerOAuthRequest
import io.suyori.core.ConnectRpcException
import io.suyori.core.DeliveryMode
import io.suyori.core.FinishLoginRequest
import io.suyori.core.GetLayoutRequest
import io.suyori.core.GetMediaRequest
import io.suyori.core.ResolvePlaybackRequest
import io.suyori.core.StartProfileTrackerOAuthRequest
import io.suyori.core.SuyoriConnectClient
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** Optional end-to-end probe targeting the public deploy test fixtures. Never included in an application APK. */
@RunWith(AndroidJUnit4::class)
class LiveCoreTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val passed = CopyOnWriteArrayList<String>()
    private val args = InstrumentationRegistry.getArguments()
    private val redirect = "suyori://callback"
    private val tracker = "library_anilist"

    @Test
    fun tlsPkceTrackerRealPlaybackAndTeardown() {
        try {
            val http = connection()
            val port = requireNotNull(args.getString("corePort")).toInt()
            val raw = SuyoriConnectClient("https://127.0.0.1:$port", httpClient = http)
            val plugin = raw.auth.listAuthProviders().providers.single { it.supportsOidcPkce }.pluginId
            val login = LoginAttempt().use { pair ->
                val auth = raw.auth.beginLogin(BeginLoginRequest(plugin, redirect, pair.challenge()))
                val code = authorize(http, auth.authorizationUrl, auth.state)
                raw.auth.finishLogin(FinishLoginRequest(plugin, code, auth.state, redirect, pair.verifier()))
            }
            val id = requireNotNull(login.user).userId
            val client = raw.withSession(requireNotNull(login.tokens), id)
            try {
                val profile = client.profiles.listProfiles().profiles.first { it.userId == id }
                linkAndPull(http, client, profile.profileId)
                play(ProfileSync(ui.activity, client, id, profile.profileId))
            } finally {
                client.auth.logout()
            }
        } catch (error: Throwable) {
            // Keep HTTP failures, OIDC responses and playback resource URLs out of runner reports.
            val code = (error as? ConnectRpcException)?.code
            throw AssertionError("Live Core test failed with ${error.javaClass.simpleName} ($code). RPCs completed: $passed")
        }
    }

    private fun play(profile: ProfileSync) {
        val client = profile.client
        val id = profile.profileId
        val shelves = client.views.getLayout(GetLayoutRequest(id, "home")).shelves
        val title = shelves.flatMap { it.items }.first { it.primaryTitle().contains("Frieren") }
        val mediaId = requireNotNull(title.ref).canonicalId
        val episodes = client.media.getMedia(GetMediaRequest(id, mediaId)).episodes
        val episode = episodes.mapNotNull { it.episodeRef }.first { it.episodeNumber == 1 && it.canonicalMediaId == mediaId }
        val result = client.playback.resolvePlayback(
            ResolvePlaybackRequest(id, mediaId, episode.canonicalEpisodeId, deviceCapabilities(false)),
        )
        val stream = requireNotNull(result.primaryStream)
        val errors = CopyOnWriteArrayList<String>()
        val (engine, view) = ui.runOnUiThread {
            val player = PlayerEngine(ui.activity, profile, Target(mediaId, episode.canonicalEpisodeId), result) {
                errors.add(it ?: "finished")
            }
            val playerView = PlayerView(ui.activity).apply { useController = false }
            playerView.player = player.player
            ui.activity.setContentView(playerView)
            player.start()
            player to playerView
        }
        try {
            check(stream.deliveryMode == DeliveryMode.DELIVERY_MODE_DIRECT_STREAM)
            check(stream.streamUrl.startsWith("/media/") || stream.streamUrl.contains("/media/"))
            check(result.trace?.transformWorkerPluginId.isNullOrBlank())
            ui.waitUntil(15_000) {
                ui.runOnUiThread { engine.player.isPlaying && engine.player.currentPosition > 300 } || errors.isNotEmpty()
            }
            check(errors.isEmpty())
            val first = frame(view)
            val pos = ui.runOnUiThread { engine.player.currentPosition }
            ui.waitUntil(5_000) { ui.runOnUiThread { engine.player.currentPosition > pos + 750 } }
            check(!first.sameAs(frame(view)))
            ui.waitUntil(5_000) { ui.runOnUiThread { engine.player.currentCues.cues.isNotEmpty() } }
            ui.runOnUiThread {
                engine.seek(5.0)
                engine.toggle()
            }
            ui.waitUntil(8_000) { passed.contains("ReportPlaybackProgress") }
            ui.runOnUiThread { engine.together.enter() }
            ui.waitUntil(8_000) { passed.contains("SyncWatchTogetherState") }
            check(ui.runOnUiThread { engine.tick().position >= 4.9 })
        } finally {
            ui.runOnUiThread { engine.release() }
        }
        ui.waitUntil(8_000) { passed.contains("StopPlaybackSession") && passed.contains("LeaveWatchTogetherRoom") }
        check("FetchSubtitle" in passed)
    }

    private fun linkAndPull(http: OkHttpClient, client: SuyoriConnectClient, id: String) {
        val start = client.profiles.startProfileTrackerOAuth(StartProfileTrackerOAuthRequest(id, tracker, redirect))
        val code = authorize(http, start.authorizationUrl, start.state)
        client.profiles.completeProfileTrackerOAuth(CompleteProfileTrackerOAuthRequest(id, tracker, code, start.state, redirect))
        val pull = buildJsonObject {
            put("profileId", id)
            put("pullRemote", true)
        }
        client.call("LibraryService", "TriggerLibrarySync", pull, JsonObject.serializer(), JsonObject.serializer())
    }

    private fun authorize(http: OkHttpClient, url: String, state: String): String {
        val target = Uri.parse(url)
        check(target.path in setOf("/oidc/authorize", "/anilist/authorize"))
        val port = requireNotNull(args.getString("fixturePort")).toInt()
        val body = (target.encodedQuery + "&user=alice").toRequestBody("application/x-www-form-urlencoded".toMediaType())
        val request = Request.Builder().url("http://127.0.0.1:$port${target.path}").post(body).build()
        http.newCall(request).execute().use { response ->
            check(response.code == 302)
            val next = Uri.parse(response.header("Location"))
            check(next.getQueryParameter("state") == state)
            return requireNotNull(next.getQueryParameter("code"))
        }
    }

    private fun connection(): OkHttpClient {
        val cert = InstrumentationRegistry.getInstrumentation().context.assets.open("fixture-ca.crt").use {
            CertificateFactory.getInstance("X.509").generateCertificate(it)
        }
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("fixture", cert)
        }
        val manager = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).run {
            init(store)
            trustManagers.filterIsInstance<X509TrustManager>().single()
        }
        val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(manager), null) }
        return OkHttpClient.Builder()
            .sslSocketFactory(tls.socketFactory, manager)
            .followRedirects(false)
            .addInterceptor { chain ->
                val response = chain.proceed(chain.request())
                if (response.isSuccessful) passed.add(chain.request().url.encodedPath.substringAfterLast("/"))
                response
            }.build()
    }

    private fun frame(view: PlayerView): Bitmap {
        val image = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
        val latch = CountDownLatch(1)
        ui.runOnUiThread {
            PixelCopy.request(
                view.videoSurfaceView as SurfaceView, image,
                { if (it == PixelCopy.SUCCESS) latch.countDown() },
                Handler(Looper.getMainLooper()),
            )
        }
        check(latch.await(4, TimeUnit.SECONDS))
        check((0 until image.width).map { image.getPixel(it, image.height / 2) }.distinct().size > 5)
        return image
    }
}
