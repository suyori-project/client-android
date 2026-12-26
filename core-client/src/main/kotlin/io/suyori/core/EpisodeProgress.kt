package io.suyori.core

/**
 * Returns `true` for regular series episodes and `false` for specials, OVAs, credits, trailers,
 * parodies, extras, and Season 0 entries so `progressCount` never marks non-regular items watched.
 */
fun EpisodeRef.isRegularEpisode(): Boolean =
    (kind == EpisodeKind.EPISODE_KIND_REGULAR || kind == EpisodeKind.EPISODE_KIND_UNSPECIFIED) &&
        seasonNumber != 0

/** Resolved watch state for an episode within a canonical episode list. */
data class EpisodeWatchState(
    val episode: EpisodeMetadata,
    val canonicalIndex: Int?,
    val watched: Boolean,
)

private fun hasMultipleRegularSeasons(episodes: List<EpisodeMetadata>): Boolean =
    episodes.asSequence()
        .mapNotNull { it.episodeRef }
        .filter { it.isRegularEpisode() }
        .mapNotNull { it.seasonNumber?.takeIf { season -> season > 0 } }
        .distinct()
        .take(2)
        .count() > 1

/**
 * Return `true` when [episode] is watched according to [entry]:
 * - Explicitly listed in `entry.watchedEpisodeIds`, OR
 * - `entry.progressCount > 0`, [episode] is a regular episode, and either its positive
 *   `episodeNumber` is in `1..entry.progressCount` (single-season lists) or its 0-based
 *   [canonicalIndex] among regular episodes is `< entry.progressCount` (when episode numbers
 *   are absent or across multi-season lists).
 *
 * Non-regular episodes (specials/OVAs/Season 0) are never marked watched from `progressCount`.
 */
fun isEpisodeWatched(
    episode: EpisodeRef?,
    entry: LibraryEntry?,
    canonicalIndex: Int? = null,
    watchedIds: Set<String>? = null,
    preferCanonicalIndex: Boolean = false,
): Boolean {
    if (entry == null || episode == null) return false
    val id = episode.canonicalEpisodeId.trim()
    if (id.isNotEmpty()) {
        val explicitlyWatched = if (watchedIds != null) {
            id in watchedIds
        } else {
            entry.watchedEpisodeIds.any { it.trim() == id }
        }
        if (explicitlyWatched) return true
    }
    val progress = entry.progressCount
    if (progress <= 0 || !episode.isRegularEpisode()) return false
    if (preferCanonicalIndex && canonicalIndex != null) {
        return canonicalIndex in 0 until progress
    }
    val number = episode.episodeNumber
    if (number > 0) {
        return number in 1..progress
    }
    return canonicalIndex != null && canonicalIndex in 0 until progress
}

/** Overload accepting [EpisodeMetadata] directly. */
fun isEpisodeWatched(
    episode: EpisodeMetadata,
    entry: LibraryEntry?,
    canonicalIndex: Int? = null,
    watchedIds: Set<String>? = null,
    preferCanonicalIndex: Boolean = false,
): Boolean = isEpisodeWatched(
    episode = episode.episodeRef,
    entry = entry,
    canonicalIndex = canonicalIndex,
    watchedIds = watchedIds,
    preferCanonicalIndex = preferCanonicalIndex,
)

/** Resolve whether [episode] is watched within the full canonical [episodes] list. */
fun isEpisodeWatched(
    episode: EpisodeRef?,
    entry: LibraryEntry?,
    episodes: List<EpisodeMetadata>,
): Boolean {
    if (entry == null || episode == null) return false
    val states = resolveEpisodeWatchStates(episodes, entry)
    val id = episode.canonicalEpisodeId.trim()
    if (id.isNotEmpty()) {
        states.firstOrNull { it.episode.episodeRef?.canonicalEpisodeId?.trim() == id }?.let {
            return it.watched
        }
    }
    return isEpisodeWatched(episode = episode, entry = entry)
}

/** Compute canonical regular-episode indices and watched flags for every episode in [episodes]. */
fun resolveEpisodeWatchStates(
    episodes: List<EpisodeMetadata>,
    entry: LibraryEntry?,
): List<EpisodeWatchState> {
    val watchedIds = entry?.watchedEpisodeIds
        ?.mapNotNull { id -> id.trim().takeIf { it.isNotEmpty() } }
        ?.toSet()
        .orEmpty()
    val multiSeason = hasMultipleRegularSeasons(episodes)
    var regularIndex = 0
    return episodes.map { episode ->
        val ref = episode.episodeRef
        val index = if (ref?.isRegularEpisode() == true) regularIndex++ else null
        EpisodeWatchState(
            episode = episode,
            canonicalIndex = index,
            watched = isEpisodeWatched(
                episode = ref,
                entry = entry,
                canonicalIndex = index,
                watchedIds = watchedIds,
                preferCanonicalIndex = multiSeason,
            ),
        )
    }
}

/**
 * Pick the next unwatched episode combining `watchedEpisodeIds` and `progressCount`.
 * Prefers regular episodes so unwatched specials/Season 0 do not hijack primary playback,
 * falling back to the first regular episode when all regular episodes are watched (or the
 * first unwatched / first episode when only non-regular episodes exist).
 */
fun nextUnwatchedEpisode(
    episodes: List<EpisodeMetadata>,
    entry: LibraryEntry?,
): EpisodeMetadata? {
    if (episodes.isEmpty()) return null
    val states = resolveEpisodeWatchStates(episodes, entry)
    val regularStates = states.filter { it.episode.episodeRef?.isRegularEpisode() == true }
    if (regularStates.isNotEmpty()) {
        return regularStates.firstOrNull { !it.watched }?.episode ?: regularStates.first().episode
    }
    return states.firstOrNull { !it.watched }?.episode ?: states.first().episode
}

private fun fallbackEpisodeOrdinal(
    episodes: List<EpisodeMetadata>,
    target: EpisodeMetadata,
): Int {
    val targetId = target.episodeRef?.canonicalEpisodeId?.trim()?.takeIf { it.isNotEmpty() }
    val regularEpisodes = episodes.filter { it.episodeRef?.isRegularEpisode() == true }
    val searchPool = if (target.episodeRef?.isRegularEpisode() == true && regularEpisodes.isNotEmpty()) {
        regularEpisodes
    } else {
        episodes
    }
    val idx = searchPool.indexOfFirst { candidate ->
        candidate === target ||
            (targetId != null && candidate.episodeRef?.canonicalEpisodeId?.trim() == targetId)
    }
    return if (idx >= 0) idx + 1 else 1
}

/**
 * Format the primary Play/Resume CTA label for Title Details, combining `watchedEpisodeIds`
 * and `progressCount` consistently with [nextUnwatchedEpisode].
 */
fun titleDetailsPrimaryLabel(
    media: CanonicalMedia,
    episodes: List<EpisodeMetadata>,
    nextEpisode: EpisodeMetadata? = nextUnwatchedEpisode(episodes, media.profileEntry),
): String {
    val domain = media.ref?.domain ?: media.metadata?.domain ?: MediaDomain.MEDIA_DOMAIN_UNSPECIFIED
    val entry = media.profileEntry
    val hasWatchedProgress = (entry?.progressCount ?: 0) > 0 ||
        entry?.watchedEpisodeIds?.any { it.isNotBlank() } == true
    val isStandaloneMovie = (domain == MediaDomain.MEDIA_DOMAIN_MOVIE ||
        media.metadata?.animeFormat == AnimeFormat.ANIME_FORMAT_MOVIE) && episodes.size <= 1

    return when {
        isStandaloneMovie -> if (hasWatchedProgress) "Resume" else "Play"
        nextEpisode != null && hasWatchedProgress -> {
            val ref = nextEpisode.episodeRef
            val season = ref?.seasonNumber?.takeIf { it > 0 }
            val episodeNumber = ref?.episodeNumber?.takeIf { it > 0 }
                ?: fallbackEpisodeOrdinal(episodes, nextEpisode)
            if (season != null) {
                "Resume S${season.toString().padStart(2, '0')}E${episodeNumber.toString().padStart(2, '0')}"
            } else {
                "Resume Ep $episodeNumber"
            }
        }
        else -> "Play Episode 1"
    }
}
