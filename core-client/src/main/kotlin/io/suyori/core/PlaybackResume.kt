package io.suyori.core

import java.time.Instant

private const val RESUME_MIN_POSITION_SECONDS = 10.0
private const val RESUME_COMPLETED_RATIO = 0.95

private fun PlaybackResumeState.isValid(): Boolean {
    if (!positionSeconds.isFinite() || positionSeconds <= 0.0) return false
    if (!durationSeconds.isFinite() || durationSeconds < 0.0) return false
    if (canonicalEpisodeId != null && canonicalEpisodeId.trim().isEmpty()) return false
    return true
}

private fun parseResumeTimestamp(iso: String?): Long? {
    val raw = iso?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return runCatching { Instant.parse(raw).toEpochMilli() }.getOrNull()
}

private fun isNewerOrEqual(candidateTs: Long?, currentTs: Long?): Boolean = when {
    candidateTs != null && currentTs != null -> candidateTs >= currentTs
    candidateTs != null && currentTs == null -> true
    candidateTs == null && currentTs != null -> false
    else -> true
}

private fun isStrictlyNewer(candidateTs: Long?, currentTs: Long?): Boolean = when {
    candidateTs != null && currentTs != null -> candidateTs > currentTs
    candidateTs != null && currentTs == null -> true
    else -> false
}

/**
 * Resolve the latest valid [PlaybackResumeState] for [episodeId] (or title-level when `null`),
 * combining [episodeProgress] with `media.profileEntry.resume` using the same precedence as
 * `client-core`'s resume resolver.
 */
fun resolveResumeState(
    media: CanonicalMedia?,
    episodeId: String?,
    episodeProgress: List<PlaybackResumeState> = emptyList(),
): PlaybackResumeState? {
    val target = episodeId?.trim()?.takeIf { it.isNotEmpty() }
    fun matches(state: PlaybackResumeState): Boolean =
        if (target == null) state.canonicalEpisodeId == null else state.canonicalEpisodeId?.trim() == target

    var best: PlaybackResumeState? = null
    var bestTs: Long? = null

    for (candidate in episodeProgress) {
        if (!candidate.isValid() || !matches(candidate)) continue
        val ts = parseResumeTimestamp(candidate.updatedAt)
        if (best == null || isNewerOrEqual(ts, bestTs)) {
            best = candidate
            bestTs = ts
        }
    }

    val fallback = media?.profileEntry?.resume
    if (fallback != null && fallback.isValid() && matches(fallback)) {
        val ts = parseResumeTimestamp(fallback.updatedAt)
        if (best == null || isStrictlyNewer(ts, bestTs)) {
            best = fallback
        }
    }

    return best
}

/**
 * Return the saved initial seek position in seconds, or `0.0` when there is no resumable progress
 * (below the 10-second threshold or already >= 95% complete).
 */
fun resolveInitialSeekSeconds(
    media: CanonicalMedia?,
    episodeId: String?,
    episodeProgress: List<PlaybackResumeState> = emptyList(),
): Double {
    val state = resolveResumeState(media, episodeId, episodeProgress) ?: return 0.0
    if (state.positionSeconds <= RESUME_MIN_POSITION_SECONDS) return 0.0
    if (state.durationSeconds > 0.0 && state.positionSeconds >= state.durationSeconds * RESUME_COMPLETED_RATIO) {
        return 0.0
    }
    return state.positionSeconds
}
