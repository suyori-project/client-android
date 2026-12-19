package io.suyori.android.ui

import androidx.core.net.toUri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.suyori.android.session.ProfileSync
import io.suyori.bridge.LoginAttempt
import io.suyori.core.AuthProviderInfo
import io.suyori.core.BeginDeviceLoginRequest
import io.suyori.core.BeginDeviceLoginResponse
import io.suyori.core.BeginLoginRequest
import io.suyori.core.FinishLoginRequest
import io.suyori.core.PollDeviceLoginRequest
import io.suyori.core.SessionTokens
import io.suyori.core.SuyoriConnectClient
import io.suyori.core.UserAccount
import io.suyori.core.trustedHttpUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val REDIRECT = "suyori://callback"

class OidcCallback(val code: String?, val state: String?)

private class Pending(val provider: String, val state: String, val attempt: LoginAttempt)
private class Device(val provider: String, val login: BeginDeviceLoginResponse)

@Composable
fun LoginScreen(tv: Boolean, callback: OidcCallback?, consumeCallback: () -> Unit, onSignIn: (ProfileSync) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var endpoint by remember { mutableStateOf("") }
    var client by remember { mutableStateOf<SuyoriConnectClient?>(null) }
    var providers by remember { mutableStateOf<List<AuthProviderInfo>>(emptyList()) }
    var pending by remember { mutableStateOf<Pending?>(null) }
    var device by remember { mutableStateOf<Device?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun clearAttempt() {
        pending?.attempt?.close()
        pending = null
        device = null
    }

    DisposableEffect(Unit) {
        onDispose { clearAttempt() }
    }

    fun submit(block: suspend () -> Unit) {
        if (busy) return
        message = null
        busy = true
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: LinkageError) {
                message = "The installed app is missing a compatible native library."
            } catch (_: Exception) {
                message = "Sign-in failed. Check the HTTPS address and provider, then retry."
            } finally {
                busy = false
            }
        }
    }

    suspend fun complete(server: SuyoriConnectClient, tokens: SessionTokens?, user: UserAccount?) {
        val id = requireNotNull(user).userId
        val authenticated = server.withSession(requireNotNull(tokens), id)
        val profiles = withContext(Dispatchers.IO) { authenticated.profiles.listProfiles().profiles }
        val owned = profiles.filter { it.userId == id && it.profileId.isNotBlank() }
        val profile = owned.firstOrNull { it.isDefault } ?: owned.firstOrNull()
        if (profile == null) {
            message = "No profile is available for this account."
            return
        }
        onSignIn(ProfileSync(context, authenticated, id, profile.profileId))
    }

    LaunchedEffect(callback) {
        val result = callback ?: return@LaunchedEffect
        consumeCallback()
        val login = pending ?: return@LaunchedEffect
        val server = client ?: return@LaunchedEffect
        pending = null
        if (result.state != login.state || result.code.isNullOrBlank()) {
            login.attempt.close()
            message = "Sign-in canceled or expired. Start a new attempt."
            return@LaunchedEffect
        }
        submit {
            val response = login.attempt.use { pair ->
                val request = FinishLoginRequest(login.provider, result.code, login.state, REDIRECT, pair.verifier())
                withContext(Dispatchers.IO) { server.auth.finishLogin(request) }
            }
            complete(server, response.tokens, response.user)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(if (tv) 42.dp else 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(if (tv) "Suyori for Android TV" else "Sign in to Suyori", style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(
            value = endpoint,
            onValueChange = {
                clearAttempt()
                endpoint = it
                client = null
                providers = emptyList()
                message = null
            },
            singleLine = true,
            enabled = !busy,
            label = { Text("Server URL") },
            placeholder = { Text("https://media.example.org") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
            enabled = !busy && endpoint.isNotBlank(),
            onClick = {
                clearAttempt()
                submit {
                    val server = SuyoriConnectClient(endpoint)
                    providers = withContext(Dispatchers.IO) { server.auth.listAuthProviders().providers }
                    client = server
                    if (providers.isEmpty()) message = "No sign-in providers are available."
                }
            },
        ) { Text("Find providers") }

        val server = client
        val active = device
        if (server != null && active != null) {
            Text("Visit ${active.login.verificationUri}")
            Text(active.login.userCode, style = MaterialTheme.typography.headlineLarge)
            Button(enabled = !busy, onClick = {
                submit {
                    val poll = withContext(Dispatchers.IO) {
                        server.auth.pollDeviceLogin(PollDeviceLoginRequest(active.provider, active.login.deviceCode))
                    }
                    if (poll.pending) message = "Waiting for confirmation."
                    else complete(server, poll.tokens, poll.user)
                }
            }) { Text("Check sign-in status") }
            OutlinedButton(enabled = !busy, onClick = { device = null }) { Text("Cancel") }
        } else if (server != null) {
            providers.forEach { provider ->
                Text(provider.displayName)
                if (provider.supportsDeviceFlow) {
                    Button(enabled = !busy, onClick = {
                        clearAttempt()
                        submit {
                            val login = withContext(Dispatchers.IO) {
                                server.auth.beginDeviceLogin(BeginDeviceLoginRequest(provider.pluginId))
                            }
                            require(login.userCode.isNotBlank() && login.deviceCode.isNotBlank())
                            trustedHttpUrl(login.verificationUri)
                            device = Device(provider.pluginId, login)
                        }
                    }) { Text("Use device code") }
                }
                if (!tv && provider.supportsOidcPkce) {
                    Button(enabled = !busy, onClick = {
                        clearAttempt()
                        submit {
                            val pair = LoginAttempt()
                            try {
                                val request = BeginLoginRequest(provider.pluginId, REDIRECT, pair.challenge())
                                val begin = withContext(Dispatchers.IO) { server.auth.beginLogin(request) }
                                require(begin.state.isNotBlank())
                                val url = trustedHttpUrl(begin.authorizationUrl)
                                pending = Pending(provider.pluginId, begin.state, pair)
                                CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, url.toUri())
                            } catch (error: Throwable) {
                                pending = null
                                pair.close()
                                throw error
                            }
                        }
                    }) { Text("Sign in with ${provider.displayName}") }
                } else if (tv && !provider.supportsDeviceFlow) {
                    Text("This provider does not offer device code sign-in.")
                }
            }
        }
        message?.let { Text(it) }
    }
}
