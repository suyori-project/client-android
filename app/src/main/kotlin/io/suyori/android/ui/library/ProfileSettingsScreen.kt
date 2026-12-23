package io.suyori.android.ui.library

import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.suyori.android.session.ProfileSync
import io.suyori.android.ui.auth.OidcCallback
import io.suyori.android.ui.components.SecondaryActionPill
import io.suyori.android.ui.components.SuyoriFilterChip
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriSpacing
import io.suyori.android.ui.theme.tabular
import io.suyori.core.CompleteProfileTrackerOAuthRequest
import io.suyori.core.PlaybackPreferences
import io.suyori.core.Profile
import io.suyori.core.StartProfileTrackerOAuthRequest
import io.suyori.core.StreamSelectionMode
import io.suyori.core.TrackerProvider
import io.suyori.core.UnlinkProfileTrackerRequest
import io.suyori.core.UpdatePlaybackPreferencesRequest
import io.suyori.core.trustedHttpUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TRACKER_REDIRECT = "suyori://callback"

private class PendingTrackerOAuth(val pluginId: String, val displayName: String, val state: String)

@Composable
fun ProfileSettingsScreen(
    profile: ProfileSync,
    activeProfile: Profile,
    allProfiles: List<Profile>,
    pendingOfflineMutations: Int,
    onSwitchProfile: (Profile) -> Unit,
    onProfileUpdated: (Profile) -> Unit,
    onSignOut: () -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier,
    callback: OidcCallback? = null,
    consumeCallback: () -> Unit = {},
    onOpenBrowser: ((String) -> Unit)? = null,
) {
    val formFactor = LocalSuyoriFormFactor.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var prefs by remember(activeProfile) {
        mutableStateOf(activeProfile.playbackPreferences ?: PlaybackPreferences())
    }
    var availableTrackers by remember { mutableStateOf<List<TrackerProvider>>(emptyList()) }
    var links by remember(activeProfile) { mutableStateOf(activeProfile.trackerLinks) }
    var pendingTracker by remember(profile.profileId) { mutableStateOf<PendingTrackerOAuth?>(null) }

    suspend fun refreshProfileState() {
        runCatching {
            withContext(Dispatchers.IO) { profile.client.profiles.listProfiles() }
        }.onSuccess { resp ->
            availableTrackers = resp.availableTrackers
            resp.profiles.firstOrNull { it.profileId == activeProfile.profileId }?.let {
                links = it.trackerLinks
                prefs = it.playbackPreferences ?: PlaybackPreferences()
                onProfileUpdated(it)
            }
        }
    }

    LaunchedEffect(profile.profileId) { refreshProfileState() }

    LaunchedEffect(callback, pendingTracker) {
        val result = callback ?: return@LaunchedEffect
        val pending = pendingTracker ?: return@LaunchedEffect
        consumeCallback()
        pendingTracker = null
        if (result.state != pending.state || result.code.isNullOrBlank()) {
            onToast("${pending.displayName} sign-in was canceled or expired.")
            return@LaunchedEffect
        }
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    profile.client.profiles.completeProfileTrackerOAuth(
                        CompleteProfileTrackerOAuthRequest(
                            profileId = profile.profileId,
                            pluginId = pending.pluginId,
                            code = result.code,
                            state = pending.state,
                            redirectUri = TRACKER_REDIRECT,
                        ),
                    )
                }
            }.onSuccess { resp ->
                resp.link?.let { linked ->
                    links = links.filterNot { it.pluginId == linked.pluginId } + linked
                }
                refreshProfileState()
                onToast("Connected ${pending.displayName}")
            }.onFailure {
                onToast("Couldn't finish connecting ${pending.displayName}")
            }
        }
    }

    fun savePrefs(next: PlaybackPreferences) {
        prefs = next
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    profile.client.profiles.updatePlaybackPreferences(
                        UpdatePlaybackPreferencesRequest(profile.profileId, next),
                    )
                }
            }.onSuccess { resp ->
                resp.profile?.let(onProfileUpdated)
                onToast("Preferences updated")
            }.onFailure {
                onToast("Couldn't save preferences")
            }
        }
    }

    val horizontalPad = if (formFactor.isTv) 32.dp else 16.dp
    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(
                start = horizontalPad,
                end = horizontalPad,
                top = 16.dp,
                bottom = if (formFactor.usesLeftRail) 40.dp else SuyoriSpacing.BottomScrollPaddingMobile,
            ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text("Profile", style = MaterialTheme.typography.headlineSmall, color = SuyoriPalette.TextPrimary)

        // Active profile card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(SuyoriRadii.Lg))
                .background(SuyoriPalette.SurfaceElevated)
                .border(1.dp, SuyoriPalette.BorderSubtle, RoundedCornerShape(SuyoriRadii.Lg))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.Person, contentDescription = null, tint = SuyoriPalette.TextPrimary)
                Column {
                    Text(activeProfile.name.ifBlank { "Profile" }, style = MaterialTheme.typography.titleMedium, color = SuyoriPalette.TextPrimary)
                    Text(
                        text = profile.client.endpoint.removePrefix("https://").removePrefix("http://"),
                        style = MaterialTheme.typography.bodySmall,
                        color = SuyoriPalette.TextTertiary,
                    )
                }
            }
            if (allProfiles.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    allProfiles.forEach { candidate ->
                        SuyoriFilterChip(
                            label = candidate.name.ifBlank { "Profile" },
                            selected = candidate.profileId == activeProfile.profileId,
                            onClick = { onSwitchProfile(candidate) },
                        )
                    }
                }
            }
        }

        // Playback Preferences
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(SuyoriRadii.Lg))
                .background(SuyoriPalette.SurfaceElevated)
                .border(1.dp, SuyoriPalette.BorderSubtle, RoundedCornerShape(SuyoriRadii.Lg))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Playback", style = MaterialTheme.typography.titleMedium, color = SuyoriPalette.TextPrimary)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Stream selection", style = MaterialTheme.typography.bodyMedium, color = SuyoriPalette.TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val isAlways = prefs.streamSelectionMode == StreamSelectionMode.STREAM_SELECTION_MODE_ALWAYS_CHOOSE
                    SuyoriFilterChip(
                        label = "Auto-pick best",
                        selected = !isAlways,
                        onClick = { savePrefs(prefs.copy(streamSelectionMode = StreamSelectionMode.STREAM_SELECTION_MODE_AUTO_BEST)) },
                    )
                    SuyoriFilterChip(
                        label = "Always ask me",
                        selected = isAlways,
                        onClick = { savePrefs(prefs.copy(streamSelectionMode = StreamSelectionMode.STREAM_SELECTION_MODE_ALWAYS_CHOOSE)) },
                    )
                }
            }

            PreferenceSwitch("Auto-skip intro", prefs.autoSkipIntro) {
                savePrefs(prefs.copy(autoSkipIntro = it))
            }
            PreferenceSwitch("Auto-skip outro", prefs.autoSkipOutro) {
                savePrefs(prefs.copy(autoSkipOutro = it))
            }
            PreferenceSwitch("Prefer original audio", prefs.preferOriginalAudio) {
                savePrefs(prefs.copy(preferOriginalAudio = it))
            }
        }

        // Connected Trackers
        if (availableTrackers.isNotEmpty() || links.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(SuyoriRadii.Lg))
                    .background(SuyoriPalette.SurfaceElevated)
                    .border(1.dp, SuyoriPalette.BorderSubtle, RoundedCornerShape(SuyoriRadii.Lg))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Connected trackers", style = MaterialTheme.typography.titleMedium, color = SuyoriPalette.TextPrimary)
                val providers = availableTrackers.ifEmpty {
                    links.map { TrackerProvider(pluginId = it.pluginId, displayName = it.displayName()) }
                }
                providers.forEach { tracker ->
                    val existing = links.firstOrNull { it.pluginId == tracker.pluginId }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tracker.displayName, style = MaterialTheme.typography.titleSmall, color = SuyoriPalette.TextPrimary)
                            Text(
                                text = existing?.accountHandle?.ifBlank { "Connected" } ?: "Not connected",
                                style = MaterialTheme.typography.bodySmall,
                                color = SuyoriPalette.TextTertiary,
                            )
                        }
                        if (existing != null) {
                            TextButton(onClick = {
                                scope.launch {
                                    runCatching {
                                        withContext(Dispatchers.IO) {
                                            profile.client.profiles.unlinkProfileTracker(
                                                UnlinkProfileTrackerRequest(profile.profileId, tracker.pluginId),
                                            )
                                        }
                                    }.onSuccess {
                                        links = links.filterNot { it.pluginId == tracker.pluginId }
                                        onToast("Tracker unlinked")
                                    }
                                }
                            }) {
                                Text("Unlink", color = SuyoriPalette.Error)
                            }
                        } else if (!formFactor.isTv) {
                            SecondaryActionPill(
                                label = "Link",
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            val resp = withContext(Dispatchers.IO) {
                                                profile.client.profiles.startProfileTrackerOAuth(
                                                    StartProfileTrackerOAuthRequest(profile.profileId, tracker.pluginId, TRACKER_REDIRECT),
                                                )
                                            }
                                            require(resp.state.isNotBlank())
                                            val safeUrl = trustedHttpUrl(resp.authorizationUrl)
                                            pendingTracker = PendingTrackerOAuth(tracker.pluginId, tracker.displayName, resp.state)
                                            if (onOpenBrowser != null) {
                                                onOpenBrowser(safeUrl)
                                            } else {
                                                CustomTabsIntent.Builder().build().launchUrl(context, safeUrl.toUri())
                                            }
                                        }.onFailure {
                                            pendingTracker = null
                                            onToast("Couldn't start tracker sign-in")
                                        }
                                    }
                                },
                            )
                        }
                    }
                    HorizontalDivider(color = SuyoriPalette.BorderSubtle)
                }
            }
        }

        // Offline sync retry & Sign out
        if (pendingOfflineMutations > 0) {
            SecondaryActionPill(
                label = "Sync $pendingOfflineMutations pending changes",
                onClick = {
                    profile.retry()
                    onToast("Syncing pending changes…")
                },
            )
        }

        SecondaryActionPill(
            label = "Sign out",
            icon = Icons.AutoMirrored.Outlined.Logout,
            onClick = onSignOut,
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PreferenceSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = SuyoriPalette.TextPrimary)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = SuyoriPalette.PrimaryFg,
                checkedTrackColor = SuyoriPalette.Accent,
            ),
        )
    }
}
