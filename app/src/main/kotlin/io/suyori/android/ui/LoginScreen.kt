package io.suyori.android.ui

import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.suyori.core.AuthProviderInfo
import io.suyori.core.BeginDeviceLoginResponse

/** Launches an OIDC Authorization Code + PKCE URL inside Android Custom Tabs. */
fun launchOidcCustomTab(context: Context, authorizationUrl: String) {
    val customTabsIntent = CustomTabsIntent.Builder()
        .setShowTitle(true)
        .build()
    customTabsIntent.launchUrl(context, Uri.parse(authorizationUrl))
}

/**
 * Adaptive sign-in screen:
 * - Phone / Tablet: OIDC Authorization Code + PKCE (S256) launched in Custom Tabs (`suyori://callback`).
 * - Android TV: RFC 8628 Device Code authorization flow with D-pad focusable controls.
 */
@Composable
fun LoginScreen(
    serverUrl: String,
    onServerUrlChange: (String) -> Unit,
    isAndroidTv: Boolean,
    providers: List<AuthProviderInfo>,
    deviceCodeSession: BeginDeviceLoginResponse?,
    statusMessage: String?,
    onRefreshProviders: () -> Unit,
    onStartOidcPkce: (pluginId: String) -> Unit,
    onStartDeviceLogin: (pluginId: String) -> Unit,
    onPollDeviceLogin: (pluginId: String, deviceCode: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val primaryProvider = providers.firstOrNull()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(if (isAndroidTv) 48.dp else 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = if (isAndroidTv) "Suyori for Android TV" else "Sign in to Suyori",
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(modifier = Modifier.height(16.dp))

        OutlinedTextField(
            value = serverUrl,
            onValueChange = onServerUrlChange,
            label = { Text("Suyori Server URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(if (isAndroidTv) 0.6f else 1f),
        )
        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(onClick = onRefreshProviders) {
            Text("Discover Auth Providers")
        }

        Spacer(modifier = Modifier.height(20.dp))

        if (isAndroidTv) {
            // Android TV: Device Code flow (RFC 8628)
            if (deviceCodeSession != null && primaryProvider != null) {
                Card(modifier = Modifier.fillMaxWidth(0.6f)) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "Visit ${deviceCodeSession.verificationUri}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = deviceCodeSession.userCode,
                            style = MaterialTheme.typography.displaySmall,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = {
                                onPollDeviceLogin(primaryProvider.pluginId, deviceCodeSession.deviceCode)
                            },
                        ) {
                            Text("Check Sign-In Status")
                        }
                    }
                }
            } else {
                Button(
                    enabled = primaryProvider != null,
                    onClick = {
                        primaryProvider?.let { onStartDeviceLogin(it.pluginId) }
                    },
                ) {
                    Text("Sign In with TV Device Code")
                }
            }
        } else {
            // Phone / Tablet: OIDC PKCE via Custom Tabs, with optional Device Code fallback
            Button(
                enabled = primaryProvider?.supportsOidcPkce == true,
                onClick = {
                    primaryProvider?.let { onStartOidcPkce(it.pluginId) }
                },
            ) {
                Text("Sign In with ${primaryProvider?.displayName ?: "OIDC"} (Custom Tab)")
            }

            if (primaryProvider?.supportsDeviceFlow == true) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = { onStartDeviceLogin(primaryProvider.pluginId) }) {
                    Text("Use Device Code Instead")
                }
            }
        }

        if (!statusMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = statusMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
    }
}
