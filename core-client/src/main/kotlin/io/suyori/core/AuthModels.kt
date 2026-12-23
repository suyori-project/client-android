package io.suyori.core

import kotlinx.serialization.Serializable

// ---------------------------------------------------------------------------
// 1. AuthService (suyori.api.v1.AuthService)
// ---------------------------------------------------------------------------

@Serializable
data class AuthProviderInfo(
    val pluginId: String = "",
    val displayName: String = "",
    val supportsOidcPkce: Boolean = false,
    val supportsDeviceFlow: Boolean = false,
)

@Serializable
class ListAuthProvidersRequest

@Serializable
data class ListAuthProvidersResponse(
    val providers: List<AuthProviderInfo> = emptyList(),
)

@Serializable
data class BeginLoginRequest(
    val pluginId: String,
    val redirectUri: String,
    val codeChallenge: String,
    val codeChallengeMethod: String = "S256",
)

@Serializable
data class BeginLoginResponse(
    val authorizationUrl: String = "",
    val state: String = "",
) {
    override fun toString(): String = "BeginLoginResponse([redacted])"
}

@Serializable
data class FinishLoginRequest(
    val pluginId: String,
    val code: String,
    val state: String,
    val redirectUri: String,
    val codeVerifier: String,
) {
    override fun toString(): String = "FinishLoginRequest([redacted])"
}

@Serializable
data class SessionTokens(
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAt: String? = null,
) {
    override fun toString(): String =
        "SessionTokens(accessToken=[REDACTED], refreshToken=${if (refreshToken.isNotEmpty()) "[REDACTED]" else "null"}, expiresAt=$expiresAt)"
}

@Serializable
data class UserAccount(
    val userId: String = "",
    val username: String = "",
    val displayName: String = "",
    val roles: List<String> = emptyList(),
    val canManageMultipleProfiles: Boolean = false,
)

@Serializable
data class FinishLoginResponse(
    val tokens: SessionTokens? = null,
    val user: UserAccount? = null,
)

@Serializable
data class BeginDeviceLoginRequest(
    val pluginId: String,
)

@Serializable
data class BeginDeviceLoginResponse(
    val deviceCode: String = "",
    val userCode: String = "",
    val verificationUri: String = "",
    val verificationUriComplete: String = "",
    val expiresInSeconds: Int = 600,
    val pollIntervalSeconds: Int = 5,
) {
    override fun toString(): String = "BeginDeviceLoginResponse([redacted])"
}

@Serializable
data class PollDeviceLoginRequest(
    val pluginId: String,
    val deviceCode: String,
) {
    override fun toString(): String = "PollDeviceLoginRequest([redacted])"
}

@Serializable
data class PollDeviceLoginResponse(
    val pending: Boolean = false,
    val tokens: SessionTokens? = null,
    val user: UserAccount? = null,
)

// ---------------------------------------------------------------------------
// 2. ProfileService (suyori.api.v1.ProfileService)
// ---------------------------------------------------------------------------

@Serializable
data class PlaybackPreferences(
    val preferredAudioLanguages: List<String> = emptyList(),
    val preferredSubtitleLanguages: List<String> = emptyList(),
    val autoSkipIntro: Boolean = false,
    val autoSkipOutro: Boolean = false,
    val preferOriginalAudio: Boolean = true,
    val presencePluginId: String? = null,
    val streamSelectionMode: StreamSelectionMode? = null,
)

@Serializable
data class TrackerLinkSummary(
    val pluginId: String = "",
    val pluginDisplayName: String = "",
    val accountHandle: String = "",
    val syncRole: SyncRole = SyncRole.SYNC_ROLE_UNSPECIFIED,
    val domains: List<MediaDomain> = emptyList(),
    val declarativelyManaged: Boolean = false,
    val lastSyncedAt: String? = null,
) {
    fun displayName(): String = pluginDisplayName.trim().ifEmpty { pluginId.trim() }
}

@Serializable
data class Profile(
    val profileId: String = "",
    val userId: String = "",
    val name: String = "",
    val isDefault: Boolean = false,
    val playbackPreferences: PlaybackPreferences? = null,
    val trackerLinks: List<TrackerLinkSummary> = emptyList(),
    val defaultDomain: MediaDomain? = null,
    val availablePresencePluginIds: List<String> = emptyList(),
)

@Serializable
data class TrackerProvider(
    val pluginId: String = "",
    val displayName: String = "",
    val domains: List<MediaDomain> = emptyList(),
)

@Serializable
class ListProfilesRequest

@Serializable
data class ListProfilesResponse(
    val profiles: List<Profile> = emptyList(),
    val availableTrackers: List<TrackerProvider> = emptyList(),
)

@Serializable
data class UpdateProfileRequest(
    val profileId: String,
    val name: String? = null,
    val makeDefault: Boolean = false,
    val playbackPreferences: PlaybackPreferences? = null,
    val defaultDomain: MediaDomain? = null,
)

@Serializable
data class UpdateProfileResponse(
    val profile: Profile? = null,
)

@Serializable
data class DeleteProfileRequest(
    val profileId: String,
)

@Serializable
class DeleteProfileResponse

@Serializable
data class CreateProfileRequest(
    val name: String,
)

@Serializable
data class CreateProfileResponse(
    val profile: Profile? = null,
)

@Serializable
data class UpdatePlaybackPreferencesRequest(
    val profileId: String,
    val preferences: PlaybackPreferences,
)

@Serializable
data class UpdatePlaybackPreferencesResponse(
    val profile: Profile? = null,
)

@Serializable
data class StartProfileTrackerOAuthRequest(
    val profileId: String,
    val pluginId: String,
    val redirectUri: String,
)

@Serializable
data class StartProfileTrackerOAuthResponse(
    val authorizationUrl: String = "",
    val state: String = "",
) {
    override fun toString(): String = "StartProfileTrackerOAuthResponse([redacted])"
}

@Serializable
data class CompleteProfileTrackerOAuthRequest(
    val profileId: String,
    val pluginId: String,
    val code: String,
    val state: String,
    val redirectUri: String,
) {
    override fun toString(): String = "CompleteProfileTrackerOAuthRequest([redacted])"
}

@Serializable
data class CompleteProfileTrackerOAuthResponse(
    val link: TrackerLinkSummary? = null,
)

@Serializable
data class UnlinkProfileTrackerRequest(
    val profileId: String,
    val pluginId: String,
)

@Serializable
class UnlinkProfileTrackerResponse

@Serializable
data class RefreshSessionRequest(val refreshToken: String) {
    override fun toString(): String = "RefreshSessionRequest([redacted])"
}

@Serializable
data class RefreshSessionResponse(val tokens: SessionTokens? = null, val user: UserAccount? = null)

@Serializable
class LogoutRequest

@Serializable
class LogoutResponse
