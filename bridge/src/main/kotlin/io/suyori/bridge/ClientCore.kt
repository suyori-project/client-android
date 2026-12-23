package io.suyori.bridge

import io.suyori.core.ClientCapabilities
import io.suyori.core.DecoderProbe
import kotlinx.serialization.json.Json
import org.suyori.client.core.Pkce
import org.suyori.client.core.androidCapabilitiesJson
import org.suyori.client.core.resolveMediaUrl

/** Both the app and the host gate call this same native export. */
fun media3Capabilities(probe: DecoderProbe): ClientCapabilities {
    val json = androidCapabilitiesJson(
        if (probe.tv) "suyori-android-tv" else "suyori-android",
        probe.videoCodecs,
        probe.audioCodecs,
        probe.maxHeight.toUInt(),
        probe.maxBitDepth.toUInt(),
        probe.maxAudioChannels.toUInt(),
        supportsAss = true,
        supportsEmbeddedFonts = false,
    )
    val capabilities = Json.decodeFromString<ClientCapabilities>(json)
    return if (probe.tv) capabilities.copy(platform = "android_tv") else capabilities
}

/** Resolve a server-mediated `/media/...` URL via the pinned native client-core validator. */
fun relayMediaUrl(serverOrigin: String, url: String): String =
    resolveMediaUrl(serverOrigin, url)

/** Retain the verifier in native memory until the OIDC callback or cancellation. */
class LoginAttempt : AutoCloseable {
    private val pkce = Pkce()
    fun challenge(): String = pkce.challenge()
    fun verifier(): String = pkce.verifier()
    override fun close() = pkce.close()
}
