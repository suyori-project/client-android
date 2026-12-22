package io.suyori.android.ui.auth

import android.content.Context
import android.os.Build
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.suyori.android.session.ProfileSync
import io.suyori.android.ui.components.PrimaryActionPill
import io.suyori.android.ui.components.SecondaryActionPill
import io.suyori.android.ui.components.SuyoriBrandMark
import io.suyori.android.ui.components.SuyoriSpinner
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.bridge.LoginAttempt
import io.suyori.core.AuthProviderInfo
import io.suyori.core.BeginDeviceLoginRequest
import io.suyori.core.BeginDeviceLoginResponse
import io.suyori.core.BeginLoginRequest
import io.suyori.core.FinishLoginRequest
import io.suyori.core.PollDeviceLoginRequest
import io.suyori.core.Profile
import io.suyori.core.SessionTokens
import io.suyori.core.SuyoriConnectClient
import io.suyori.core.UserAccount
import io.suyori.core.trustedHttpUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val REDIRECT = "suyori://callback"
private const val PREFS_NAME = "suyori_prefs"
private const val KEY_SERVER_ADDRESS = "server_address"

class OidcCallback(val code: String?, val state: String?)
private class PendingOidc(val provider: String, val state: String, val attempt: LoginAttempt)
private class ActiveDeviceLogin(val provider: String, val login: BeginDeviceLoginResponse)
private class PendingProfileChoice(
    val server: SuyoriConnectClient,
    val userId: String,
    val profiles: List<Profile>,
)

/** Centered Dark Cinema sign-in gate with remembered server address, Custom Tabs OIDC, and TV QR auto-polling. */
@Composable
fun LoginScreen(
    tv: Boolean,
    callback: OidcCallback?,
    consumeCallback: () -> Unit,
    onSignIn: (ProfileSync, Profile, List<Profile>) -> Unit,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var serverAddress by remember { mutableStateOf(prefs.getString(KEY_SERVER_ADDRESS, "").orEmpty()) }
    var editingServer by remember { mutableStateOf(serverAddress.isBlank()) }
    var autoConnectAttempted by remember { mutableStateOf(false) }
    var client by remember { mutableStateOf<SuyoriConnectClient?>(null) }
    var providers by remember { mutableStateOf<List<AuthProviderInfo>>(emptyList()) }
    var pendingOidc by remember { mutableStateOf<PendingOidc?>(null) }
    var deviceLogin by remember { mutableStateOf<ActiveDeviceLogin?>(null) }
    var deviceSecondsLeft by remember { mutableIntStateOf(0) }
    var deviceExpired by remember { mutableStateOf(false) }
    var profileChoice by remember { mutableStateOf<PendingProfileChoice?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var connectGeneration by remember { mutableIntStateOf(0) }

    fun clearAttempt() {
        pendingOidc?.attempt?.close()
        pendingOidc = null; deviceLogin = null; deviceExpired = false
    }

    DisposableEffect(Unit) { onDispose { clearAttempt() } }

    fun finishWithProfiles(server: SuyoriConnectClient, userId: String, owned: List<Profile>) {
        if (owned.size == 1) onSignIn(ProfileSync(context, server, userId, owned.single().profileId), owned.single(), owned)
        else profileChoice = PendingProfileChoice(server, userId, owned)
    }

    suspend fun completeAuth(server: SuyoriConnectClient, tokens: SessionTokens?, user: UserAccount?) {
        val id = requireNotNull(user).userId
        val authenticated = server.withSession(requireNotNull(tokens), id)
        val owned = withContext(Dispatchers.IO) { authenticated.profiles.listProfiles() }.profiles
            .filter { it.userId == id && it.profileId.isNotBlank() }
        if (owned.isEmpty()) errorMessage = "No profile is available for this account."
        else finishWithProfiles(authenticated, id, owned)
    }

    fun runTask(generation: Int = connectGeneration, block: suspend () -> Unit) {
        if (busy) return
        errorMessage = null; busy = true
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: LinkageError) { if (generation == connectGeneration) errorMessage = "Missing a compatible native library in this build." }
            catch (_: Exception) { if (generation == connectGeneration) errorMessage = "Couldn't connect to that server. Check the HTTPS address and try again." }
            finally { if (generation == connectGeneration) busy = false }
        }
    }

    suspend fun beginDevice(server: SuyoriConnectClient, pluginId: String) {
        val login = withContext(Dispatchers.IO) { server.auth.beginDeviceLogin(BeginDeviceLoginRequest(pluginId)) }
        require(login.userCode.isNotBlank() && login.deviceCode.isNotBlank())
        trustedHttpUrl(login.verificationUri)
        deviceSecondsLeft = login.expiresInSeconds.coerceAtLeast(60)
        deviceExpired = false; deviceLogin = ActiveDeviceLogin(pluginId, login)
    }

    fun startDeviceFlow(server: SuyoriConnectClient, provider: AuthProviderInfo) {
        clearAttempt()
        runTask { beginDevice(server, provider.pluginId) }
    }

    fun connectServer(address: String) {
        clearAttempt()
        val trimmed = address.trim()
        if (trimmed.isBlank()) return
        keyboard?.hide()
        val generation = ++connectGeneration
        runTask(generation) {
            val server = SuyoriConnectClient(trimmed)
            val list = withContext(Dispatchers.IO) { server.auth.listAuthProviders().providers }
            if (generation != connectGeneration) return@runTask
            prefs.edit().putString(KEY_SERVER_ADDRESS, trimmed).apply()
            client = server
            providers = list
            editingServer = false
            if (list.isEmpty()) {
                errorMessage = "No sign-in methods are configured on this server."
            } else if (tv && list.size == 1 && list.single().supportsDeviceFlow) {
                beginDevice(server, list.single().pluginId)
            }
        }
    }

    // Auto-connect returning users to their remembered server without an extra Continue click.
    LaunchedEffect(Unit) {
        if (!editingServer && serverAddress.isNotBlank() && client == null && !autoConnectAttempted) {
            autoConnectAttempted = true
            connectServer(serverAddress)
        }
    }

    // Handle OIDC Custom Tabs redirect
    LaunchedEffect(callback) {
        val result = callback ?: return@LaunchedEffect
        consumeCallback()
        val login = pendingOidc ?: return@LaunchedEffect
        val server = client ?: return@LaunchedEffect
        pendingOidc = null
        if (result.state != login.state || result.code.isNullOrBlank()) {
            login.attempt.close()
            errorMessage = "Sign-in was canceled or expired. Please try again."
            return@LaunchedEffect
        }
        runTask {
            val response = login.attempt.use { pair ->
                withContext(Dispatchers.IO) {
                    server.auth.finishLogin(
                        FinishLoginRequest(login.provider, result.code, login.state, REDIRECT, pair.verifier()),
                    )
                }
            }
            completeAuth(server, response.tokens, response.user)
        }
    }

    // Automatic background polling for TV / device code flow
    LaunchedEffect(deviceLogin, deviceExpired) {
        val active = deviceLogin ?: return@LaunchedEffect
        val server = client ?: return@LaunchedEffect
        if (deviceExpired) return@LaunchedEffect
        val intervalMs = active.login.pollIntervalSeconds.coerceAtLeast(3) * 1000L
        var elapsedMs = 0L
        while (isActive && deviceSecondsLeft > 0) {
            delay(1_000L)
            deviceSecondsLeft = (deviceSecondsLeft - 1).coerceAtLeast(0)
            elapsedMs += 1_000L
            if (elapsedMs >= intervalMs) {
                elapsedMs = 0L
                val poll = runCatching {
                    withContext(Dispatchers.IO) {
                        server.auth.pollDeviceLogin(PollDeviceLoginRequest(active.provider, active.login.deviceCode))
                    }
                }.getOrNull()
                if (poll != null && !poll.pending) {
                    try {
                        completeAuth(server, poll.tokens, poll.user)
                        deviceLogin = null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        deviceLogin = null
                        errorMessage = "Sign-in failed. Please try again."
                    }
                    return@LaunchedEffect
                }
            }
        }
        if (deviceSecondsLeft <= 0) deviceExpired = true
    }

    // If account owns multiple profiles, show clean picker immediately after sign-in.
    profileChoice?.let { choice ->
        ProfilePickerScreen(
            profiles = choice.profiles,
            onSelect = { selected ->
                profileChoice = null
                onSignIn(ProfileSync(context, choice.server, choice.userId, selected.profileId), selected, choice.profiles)
            },
        )
        return
    }

    val activeDevice = deviceLogin
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(SuyoriPalette.ArtworkFallback, SuyoriPalette.CanvasBase),
                    radius = 900f,
                ),
            )
            .then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Modifier.imePadding() else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = if (activeDevice != null) 680.dp else if (tv) 520.dp else 420.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SuyoriBrandMark(size = 36.dp)
                Text(
                    text = "Suyori",
                    style = MaterialTheme.typography.headlineSmall,
                    color = SuyoriPalette.TextPrimary,
                )
            }

            if (activeDevice != null && client != null) {
                DeviceCodePanel(
                    login = activeDevice.login,
                    expired = deviceExpired,
                    secondsRemaining = deviceSecondsLeft,
                    onRequestNewCode = {
                        val srv = client
                        val provider = providers.firstOrNull { it.pluginId == activeDevice.provider }
                        if (srv != null && provider != null) startDeviceFlow(srv, provider)
                    },
                    onCancel = { deviceLogin = null },
                    onChangeServer = {
                        connectGeneration++
                        clearAttempt()
                        editingServer = true
                        client = null
                        providers = emptyList()
                    },
                )
            } else if (!editingServer && client == null && busy) {
                val hostLabel = serverAddress.removePrefix("https://").removePrefix("http://").trimEnd('/')
                Text("Connecting to $hostLabel…", style = MaterialTheme.typography.bodyMedium, color = SuyoriPalette.TextSecondary)
                SecondaryActionPill(
                    label = "Change server",
                    onClick = {
                        connectGeneration++
                        clearAttempt()
                        editingServer = true
                        busy = false
                        errorMessage = null
                    },
                )
            } else if (editingServer || client == null) {
                OutlinedTextField(
                    value = serverAddress,
                    onValueChange = { serverAddress = it; errorMessage = null },
                    singleLine = true,
                    enabled = !busy,
                    label = { Text("Server address") },
                    placeholder = { Text("https://media.example.org") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { connectServer(serverAddress) }),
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
                PrimaryActionPill(
                    label = if (busy) "Connecting…" else "Continue",
                    enabled = !busy && serverAddress.isNotBlank(),
                    onClick = { connectServer(serverAddress) },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                client?.let { server ->
                    LoginProvidersPanel(
                        serverAddress = serverAddress,
                        providers = providers,
                        tv = tv,
                        busy = busy,
                        onEditServer = {
                            connectGeneration++
                            clearAttempt()
                            editingServer = true
                        },
                        onStartOidc = { provider ->
                            clearAttempt()
                            runTask {
                                val pair = LoginAttempt()
                                try {
                                    val begin = withContext(Dispatchers.IO) {
                                        server.auth.beginLogin(BeginLoginRequest(provider.pluginId, REDIRECT, pair.challenge()))
                                    }
                                    require(begin.state.isNotBlank())
                                    val url = trustedHttpUrl(begin.authorizationUrl)
                                    pendingOidc = PendingOidc(provider.pluginId, begin.state, pair)
                                    val colors = CustomTabColorSchemeParams.Builder()
                                        .setToolbarColor(SuyoriPalette.CanvasBase.toArgb()).build()
                                    CustomTabsIntent.Builder().setDefaultColorSchemeParams(colors).setShowTitle(true)
                                        .build().launchUrl(context, url.toUri())
                                } catch (error: Throwable) {
                                    pendingOidc = null; pair.close(); throw error
                                }
                            }
                        },
                        onStartDeviceFlow = { provider -> startDeviceFlow(server, provider) },
                    )
                }
            }

            if (busy) SuyoriSpinner(size = 20.dp)
            errorMessage?.let { msg ->
                Text(text = msg, style = MaterialTheme.typography.bodyMedium, color = SuyoriPalette.Error)
            }
        }
    }
}
