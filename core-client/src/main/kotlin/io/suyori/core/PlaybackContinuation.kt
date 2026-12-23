package io.suyori.core

import kotlinx.serialization.Serializable

/** Position and selected track context preserved when failing over or switching streams. */
@Serializable
data class PlaybackContinuation(
    val positionSeconds: Double = 0.0,
    val audioLanguage: String? = null,
    val subtitleLanguage: String? = null,
    val subtitleTrackId: String? = null,
) {
    init {
        require(positionSeconds.isFinite() && positionSeconds >= 0.0) {
            "Playback position must be finite and non-negative"
        }
    }

    /** Return a normalized copy with blank track tags collapsed to null. */
    fun normalized(): PlaybackContinuation = copy(
        audioLanguage = audioLanguage?.trim()?.takeIf { it.isNotEmpty() },
        subtitleLanguage = subtitleLanguage?.trim()?.takeIf { it.isNotEmpty() },
        subtitleTrackId = subtitleTrackId?.trim()?.takeIf { it.isNotEmpty() },
    )
}
