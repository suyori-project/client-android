package io.suyori.android

import android.app.UiModeManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.suyori.android.bridge.ClientCoreBridge
import io.suyori.android.player.LibmpvPlayerEngine
import io.suyori.android.player.Media3PlayerEngine
import io.suyori.android.player.PlaybackSnapshot
import io.suyori.android.player.PlayerEngine
import io.suyori.android.ui.HomeScreen
import io.suyori.android.ui.LibrarySheet
import io.suyori.android.ui.LoginScreen
import io.suyori.android.ui.PlayerScreen
import io.suyori.android.ui.launchOidcCustomTab
import io.suyori.core.AuthProviderInfo
import io.suyori.core.BeginDeviceLoginRequest
import io.suyori.core.BeginDeviceLoginResponse
import io.suyori.core.BeginLoginRequest
import io.suyori.core.CanonicalMedia
import io.suyori.core.FinishLoginRequest
import io.suyori.core.GetLayoutRequest
import io.suyori.core.LeaveWatchTogetherRoomRequest
import io.suyori.core.OfflineMutation
import io.suyori.core.PkcePair
import io.suyori.core.PollDeviceLoginRequest
import io.suyori.core.RenderedShelf
import io.suyori.core.ResolvePlaybackRequest
import io.suyori.core.ResolvePlaybackResponse
import io.suyori.core.SuyoriConnectClient
import io.suyori.core.SyncWatchTogetherStateRequest
import io.suyori.core.WatchStatus
import io.suyori.core.WatchTogetherRoom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

private const val OIDC_REDIRECT_URI = "suyori://callback"

/**
 * Single-activity entry point supporting both Android mobile/tablet and Android TV Leanback
 * form factors, OIDC PKCE Custom Tab redirects, and Media3 / optional `libmpv` playback.
 */
class MainActivity : ComponentActivity() {
    private var pendingCallbackCode by mutableStateOf<Pair<String, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractOidcCallback(intent)

        val isAndroidTv = detectAndroidTvFormFactor()
        val offlineQueue = ClientCoreBridge.newOfflineQueue()
        val clockSync = ClientCoreBridge.newWatchTogetherSync()

        setContent {
            val scope = rememberCoroutineScope()
            var serverUrl by remember { mutableStateOf("http://10.0.2.2:8080") }
            var client by remember { mutableStateOf<SuyoriConnectClient?>(null) }
            var isAuthenticated by remember { mutableStateOf(false) }
            var activeProfileId by remember { mutableStateOf<String?>(null) }
            var providers by remember { mutableStateOf<List<AuthProviderInfo>>(emptyList()) }
            var pendingPkce by remember { mutableStateOf<Triple<String, String, PkcePair>?>(null) }
            var deviceSession by remember { mutableStateOf<BeginDeviceLoginResponse?>(null) }
            var statusMessage by remember { mutableStateOf<String?>(null) }

            var activePlacement by remember { mutableStateOf("home") }
            var shelves by remember { mutableStateOf<List<RenderedShelf>>(emptyList()) }
            var pendingQueueCount by remember { mutableIntStateOf(0) }
            var selectedMediaForLibrary by remember { mutableStateOf<CanonicalMedia?>(null) }

            var activePlayback by remember { mutableStateOf<ResolvePlaybackResponse?>(null) }
            var activeWatchTogetherRoom by remember { mutableStateOf<WatchTogetherRoom?>(null) }
            var activeDriftSeconds by remember { mutableStateOf<Double?>(null) }
            var preferLibmpv by remember { mutableStateOf(false) }

            val playerEngine: PlayerEngine = remember(preferLibmpv) {
                if (preferLibmpv) LibmpvPlayerEngine() else Media3PlayerEngine(this@MainActivity)
            }
            var playbackSnapshot by remember { mutableStateOf(PlaybackSnapshot(playerEngine.engineName)) }

            fun loadInitialSessionData(authedClient: SuyoriConnectClient) {
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            val profiles = authedClient.profiles.listProfiles().profiles
                            val chosen = profiles.firstOrNull { it.isDefault } ?: profiles.firstOrNull()
                            val layout = chosen?.let {
                                authedClient.views.getLayout(GetLayoutRequest(it.profileId, activePlacement, 20))
                            }
                            chosen?.profileId to (layout?.shelves ?: emptyList())
                        }
                    }.onSuccess { (profileId, loadedShelves) ->
                        activeProfileId = profileId
                        shelves = loadedShelves
                        isAuthenticated = true
                    }.onFailure { err ->
                        statusMessage = err.message
                    }
                }
            }

            // Complete Custom Tabs OIDC PKCE callback when `suyori://callback` arrives
            LaunchedEffect(pendingCallbackCode) {
                val callback = pendingCallbackCode ?: return@LaunchedEffect
                val pending = pendingPkce ?: return@LaunchedEffect
                val activeClient = client ?: return@LaunchedEffect
                val (code, returnedState) = callback
                val (pluginId, expectedState, pkce) = pending
                if (returnedState != expectedState) {
                    statusMessage = "OIDC state mismatch; please retry sign-in."
                    pendingCallbackCode = null
                    return@LaunchedEffect
                }
                runCatching {
                    withContext(Dispatchers.IO) {
                        activeClient.auth.finishLogin(
                            FinishLoginRequest(
                                pluginId = pluginId,
                                code = code,
                                state = returnedState,
                                redirectUri = OIDC_REDIRECT_URI,
                                codeVerifier = pkce.codeVerifier,
                            ),
                        )
                    }
                }.onSuccess { res ->
                    val token = res.tokens?.accessToken
                    if (!token.isNullOrBlank()) {
                        val authed = activeClient.withBearerToken(token)
                        client = authed
                        loadInitialSessionData(authed)
                    }
                }.onFailure { err ->
                    statusMessage = err.message
                }
                pendingCallbackCode = null
            }

            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    when {
                        !isAuthenticated -> {
                            LoginScreen(
                                serverUrl = serverUrl,
                                onServerUrlChange = { serverUrl = it },
                                isAndroidTv = isAndroidTv,
                                providers = providers,
                                deviceCodeSession = deviceSession,
                                statusMessage = statusMessage,
                                onRefreshProviders = {
                                    scope.launch {
                                        runCatching {
                                            withContext(Dispatchers.IO) {
                                                val c = SuyoriConnectClient(serverUrl)
                                                c to c.auth.listAuthProviders().providers
                                            }
                                        }.onSuccess { (c, list) ->
                                            client = c
                                            providers = list
                                            statusMessage = "Found ${list.size} identity provider(s)."
                                        }.onFailure { err ->
                                            statusMessage = err.message
                                        }
                                    }
                                },
                                onStartOidcPkce = { pluginId ->
                                    val c = client ?: SuyoriConnectClient(serverUrl).also { client = it }
                                    scope.launch {
                                        val pkce = ClientCoreBridge.newPkcePair()
                                        runCatching {
                                            withContext(Dispatchers.IO) {
                                                c.auth.beginLogin(
                                                    BeginLoginRequest(pluginId, OIDC_REDIRECT_URI, pkce.codeChallenge),
                                                )
                                            }
                                        }.onSuccess { begin ->
                                            pendingPkce = Triple(pluginId, begin.state, pkce)
                                            launchOidcCustomTab(this@MainActivity, begin.authorizationUrl)
                                        }.onFailure { err ->
                                            statusMessage = err.message
                                        }
                                    }
                                },
                                onStartDeviceLogin = { pluginId ->
                                    val c = client ?: SuyoriConnectClient(serverUrl).also { client = it }
                                    scope.launch {
                                        runCatching {
                                            withContext(Dispatchers.IO) {
                                                c.auth.beginDeviceLogin(BeginDeviceLoginRequest(pluginId))
                                            }
                                        }.onSuccess { dev ->
                                            deviceSession = dev
                                        }.onFailure { err ->
                                            statusMessage = err.message
                                        }
                                    }
                                },
                                onPollDeviceLogin = { pluginId, deviceCode ->
                                    val c = client ?: return@LoginScreen
                                    scope.launch {
                                        runCatching {
                                            withContext(Dispatchers.IO) {
                                                c.auth.pollDeviceLogin(PollDeviceLoginRequest(pluginId, deviceCode))
                                            }
                                        }.onSuccess { poll ->
                                            if (poll.pending) {
                                                statusMessage = "Waiting for confirmation on your browser..."
                                            } else {
                                                val token = poll.tokens?.accessToken
                                                if (!token.isNullOrBlank()) {
                                                    val authed = c.withBearerToken(token)
                                                    client = authed
                                                    loadInitialSessionData(authed)
                                                }
                                            }
                                        }.onFailure { err ->
                                            statusMessage = err.message
                                        }
                                    }
                                },
                            )
                        }
                        activePlayback != null -> {
                            PlayerScreen(
                                engine = playerEngine,
                                snapshot = playbackSnapshot,
                                fallbackTrace = activePlayback?.trace,
                                watchTogetherRoom = activeWatchTogetherRoom,
                                watchTogetherDriftSeconds = activeDriftSeconds,
                                onTogglePlayPause = {
                                    if (playerEngine.snapshot().isPlaying) playerEngine.pause() else playerEngine.play()
                                    playbackSnapshot = playerEngine.snapshot()
                                },
                                onSkipSegment = { seg ->
                                    playerEngine.skipSegment(seg)
                                    playbackSnapshot = playerEngine.snapshot()
                                },
                                onSyncWatchTogether = {
                                    val c = client ?: return@PlayerScreen
                                    val profileId = activeProfileId ?: return@PlayerScreen
                                    val room = activeWatchTogetherRoom ?: return@PlayerScreen
                                    val snap = playerEngine.snapshot()
                                    scope.launch {
                                        runCatching {
                                            withContext(Dispatchers.IO) {
                                                c.watchTogether.syncWatchTogetherState(
                                                    SyncWatchTogetherStateRequest(
                                                        profileId = profileId,
                                                        roomId = room.roomId,
                                                        playing = snap.isPlaying,
                                                        positionSeconds = snap.positionSeconds,
                                                        playbackRate = snap.playbackRate.toDouble(),
                                                        expectedRevision = room.revision,
                                                    ),
                                                )
                                            }
                                        }.onSuccess { res ->
                                            val updated = res.room ?: return@onSuccess
                                            activeWatchTogetherRoom = updated
                                            val decision = clockSync.evaluate(
                                                updated,
                                                localPlaying = snap.isPlaying,
                                                localPositionSeconds = snap.positionSeconds,
                                                localNow = Instant.now(),
                                            )
                                            activeDriftSeconds = decision.driftSeconds
                                            playerEngine.applyWatchTogetherAction(decision.action)
                                            playbackSnapshot = playerEngine.snapshot()
                                        }
                                    }
                                },
                                onLeaveWatchTogether = {
                                    val c = client ?: return@PlayerScreen
                                    val profileId = activeProfileId ?: return@PlayerScreen
                                    val room = activeWatchTogetherRoom ?: return@PlayerScreen
                                    scope.launch {
                                        runCatching {
                                            withContext(Dispatchers.IO) {
                                                c.watchTogether.leaveWatchTogetherRoom(
                                                    LeaveWatchTogetherRoomRequest(profileId, room.roomId),
                                                )
                                            }
                                        }
                                        activeWatchTogetherRoom = null
                                        activeDriftSeconds = null
                                    }
                                },
                                onBack = {
                                    playerEngine.pause()
                                    activePlayback = null
                                },
                            )
                        }
                        else -> {
                            Box(modifier = Modifier.fillMaxSize()) {
                                HomeScreen(
                                    activePlacement = activePlacement,
                                    shelves = shelves,
                                    isAndroidTv = isAndroidTv,
                                    pendingOfflineMutations = pendingQueueCount,
                                    onSelectPlacement = { placement ->
                                        activePlacement = placement
                                        val c = client ?: return@HomeScreen
                                        val profileId = activeProfileId ?: return@HomeScreen
                                        scope.launch {
                                            runCatching {
                                                withContext(Dispatchers.IO) {
                                                    c.views.getLayout(GetLayoutRequest(profileId, placement, 20)).shelves
                                                }
                                            }.onSuccess { shelves = it }
                                        }
                                    },
                                    onOpenMediaLibrary = { media -> selectedMediaForLibrary = media },
                                    onPlayMedia = { media ->
                                        val c = client ?: return@HomeScreen
                                        val profileId = activeProfileId ?: return@HomeScreen
                                        val mediaId = media.ref?.canonicalId ?: return@HomeScreen
                                        val caps = ClientCoreBridge.capabilitiesForDevice(
                                            clientId = if (isAndroidTv) "android-tv" else "android-mobile",
                                            isAndroidTv = isAndroidTv,
                                            preferLibmpv = preferLibmpv,
                                        )
                                        scope.launch {
                                            runCatching {
                                                withContext(Dispatchers.IO) {
                                                    c.playback.resolvePlayback(
                                                        ResolvePlaybackRequest(
                                                            profileId = profileId,
                                                            canonicalMediaId = mediaId,
                                                            client = caps,
                                                        ),
                                                    )
                                                }
                                            }.onSuccess { resolved ->
                                                val stream = resolved.primaryStream ?: return@onSuccess
                                                playerEngine.load(stream, resolved.subtitles, resolved.segments)
                                                activePlayback = resolved
                                                playbackSnapshot = playerEngine.snapshot()
                                            }
                                        }
                                    },
                                )

                                selectedMediaForLibrary?.let { media ->
                                    LibrarySheet(
                                        media = media,
                                        onSave = { status: WatchStatus, progress: Int, score: Int ->
                                            val c = client
                                            val profileId = activeProfileId ?: return@LibrarySheet
                                            val mediaId = media.ref?.canonicalId ?: return@LibrarySheet
                                            offlineQueue.enqueueLibraryUpdate(
                                                OfflineMutation.LibraryUpdate(
                                                    profileId = profileId,
                                                    canonicalMediaId = mediaId,
                                                    status = status,
                                                    scoreNormalized = score,
                                                    notes = "Progress: $progress",
                                                ),
                                            )
                                            pendingQueueCount = offlineQueue.size
                                            selectedMediaForLibrary = null
                                            if (c != null) {
                                                scope.launch {
                                                    withContext(Dispatchers.IO) {
                                                        c.flushOfflineQueue(offlineQueue)
                                                    }
                                                    pendingQueueCount = offlineQueue.size
                                                }
                                            }
                                        },
                                        onPlay = {
                                            val target = media
                                            selectedMediaForLibrary = null
                                            val c = client ?: return@LibrarySheet
                                            val profileId = activeProfileId ?: return@LibrarySheet
                                            val mediaId = target.ref?.canonicalId ?: return@LibrarySheet
                                            val caps = ClientCoreBridge.capabilitiesForDevice(
                                                clientId = if (isAndroidTv) "android-tv" else "android-mobile",
                                                isAndroidTv = isAndroidTv,
                                                preferLibmpv = preferLibmpv,
                                            )
                                            scope.launch {
                                                runCatching {
                                                    withContext(Dispatchers.IO) {
                                                        c.playback.resolvePlayback(
                                                            ResolvePlaybackRequest(
                                                                profileId = profileId,
                                                                canonicalMediaId = mediaId,
                                                                client = caps,
                                                            ),
                                                        )
                                                    }
                                                }.onSuccess { resolved ->
                                                    val stream = resolved.primaryStream ?: return@onSuccess
                                                    playerEngine.load(stream, resolved.subtitles, resolved.segments)
                                                    activePlayback = resolved
                                                    playbackSnapshot = playerEngine.snapshot()
                                                }
                                            }
                                        },
                                        onDismiss = { selectedMediaForLibrary = null },
                                        modifier = Modifier.align(Alignment.BottomCenter),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        extractOidcCallback(intent)
    }

    private fun extractOidcCallback(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "suyori" && data.host == "callback") {
            val code = data.getQueryParameter("code")
            val state = data.getQueryParameter("state")
            if (!code.isNullOrBlank() && !state.isNullOrBlank()) {
                pendingCallbackCode = code to state
            }
        }
    }

    private fun detectAndroidTvFormFactor(): Boolean {
        val uiModeManager = getSystemService(UI_MODE_SERVICE) as? UiModeManager
        val isTvUiMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        val hasLeanback = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        return isTvUiMode || hasLeanback
    }
}
