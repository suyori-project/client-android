package io.suyori.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EpisodeProgressTest {
    private fun regularEpisodes(
        count: Int,
        mediaId: String = "m-1",
        seasonNumber: Int? = null,
        numbered: Boolean = true,
    ): List<EpisodeMetadata> = (1..count).map { num ->
        EpisodeMetadata(
            episodeRef = EpisodeRef(
                canonicalEpisodeId = "$mediaId-ep-$num",
                canonicalMediaId = mediaId,
                kind = EpisodeKind.EPISODE_KIND_REGULAR,
                seasonNumber = seasonNumber,
                episodeNumber = if (numbered) num else 0,
            ),
            titles = listOf(LocalizedText("en", "Episode $num")),
        )
    }

    private fun mediaWithEntry(
        entry: LibraryEntry?,
        mediaId: String = "m-1",
        domain: MediaDomain = MediaDomain.MEDIA_DOMAIN_ANIME,
        animeFormat: AnimeFormat = AnimeFormat.ANIME_FORMAT_TV,
    ): CanonicalMedia = CanonicalMedia(
        ref = CanonicalRef(canonicalId = mediaId, domain = domain),
        metadata = MediaMetadata(
            domain = domain,
            animeFormat = animeFormat,
            titles = listOf(LocalizedText("en", "Northern Ridge")),
        ),
        profileEntry = entry,
    )

    @Test
    fun progressCountCombinedWithSingleWatchedIdMarksEps1To7AndPicksEp8() {
        val episodes = regularEpisodes(12)
        val entry = LibraryEntry(
            profileId = "p-1",
            progressCount = 7,
            watchedEpisodeIds = listOf("m-1-ep-1"),
        )
        val states = resolveEpisodeWatchStates(episodes, entry)
        assertEquals((1..7).map { "m-1-ep-$it" }, states.filter { it.watched }.map { it.episode.episodeRef?.canonicalEpisodeId })
        assertEquals((8..12).map { "m-1-ep-$it" }, states.filterNot { it.watched }.map { it.episode.episodeRef?.canonicalEpisodeId })

        val next = nextUnwatchedEpisode(episodes, entry)
        assertEquals("m-1-ep-8", next?.episodeRef?.canonicalEpisodeId)
        assertEquals("Resume Ep 8", titleDetailsPrimaryLabel(mediaWithEntry(entry), episodes, next))
        assertTrue(isEpisodeWatched(episodes[6].episodeRef, entry, episodes))
        assertFalse(isEpisodeWatched(episodes[7].episodeRef, entry, episodes))
    }

    @Test
    fun zeroProgressCountWithWatchedEp1MarksOnlyEp1AndPicksEp2() {
        val episodes = regularEpisodes(12)
        val entry = LibraryEntry(
            profileId = "p-1",
            progressCount = 0,
            watchedEpisodeIds = listOf("m-1-ep-1"),
        )
        val states = resolveEpisodeWatchStates(episodes, entry)
        assertEquals(listOf("m-1-ep-1"), states.filter { it.watched }.map { it.episode.episodeRef?.canonicalEpisodeId })

        val next = nextUnwatchedEpisode(episodes, entry)
        assertEquals("m-1-ep-2", next?.episodeRef?.canonicalEpisodeId)
        assertEquals("Resume Ep 2", titleDetailsPrimaryLabel(mediaWithEntry(entry), episodes, next))
    }

    @Test
    fun progressCountWithEmptyWatchedIdsMarksEps1To7AndPicksEp8() {
        val episodes = regularEpisodes(12)
        val entry = LibraryEntry(
            profileId = "p-1",
            progressCount = 7,
            watchedEpisodeIds = emptyList(),
        )
        val states = resolveEpisodeWatchStates(episodes, entry)
        assertEquals((1..7).map { "m-1-ep-$it" }, states.filter { it.watched }.map { it.episode.episodeRef?.canonicalEpisodeId })

        val next = nextUnwatchedEpisode(episodes, entry)
        assertEquals("m-1-ep-8", next?.episodeRef?.canonicalEpisodeId)
        assertEquals("Resume Ep 8", titleDetailsPrimaryLabel(mediaWithEntry(entry), episodes, next))
    }

    @Test
    fun noProgressShowsPlayEpisode1() {
        val episodes = regularEpisodes(12)
        val entry = LibraryEntry(profileId = "p-1", progressCount = 0, watchedEpisodeIds = emptyList())
        assertTrue(resolveEpisodeWatchStates(episodes, entry).none { it.watched })
        assertEquals("m-1-ep-1", nextUnwatchedEpisode(episodes, entry)?.episodeRef?.canonicalEpisodeId)
        assertEquals("Play Episode 1", titleDetailsPrimaryLabel(mediaWithEntry(entry), episodes))
        assertEquals("Play Episode 1", titleDetailsPrimaryLabel(mediaWithEntry(null), episodes))
        assertNull(nextUnwatchedEpisode(emptyList(), entry))
    }

    @Test
    fun specialsAndSeasonZeroAreNotMarkedWatchedFromProgressCountAndDoNotHijackNextEpisode() {
        val special = EpisodeMetadata(
            episodeRef = EpisodeRef(
                canonicalEpisodeId = "m-1-sp-1",
                canonicalMediaId = "m-1",
                kind = EpisodeKind.EPISODE_KIND_SPECIAL,
                seasonNumber = 0,
                episodeNumber = 1,
            ),
        )
        val seasonZeroUnspecified = EpisodeMetadata(
            episodeRef = EpisodeRef(
                canonicalEpisodeId = "m-1-s0-2",
                canonicalMediaId = "m-1",
                kind = EpisodeKind.EPISODE_KIND_UNSPECIFIED,
                seasonNumber = 0,
                episodeNumber = 2,
            ),
        )
        val credit = EpisodeMetadata(
            episodeRef = EpisodeRef(
                canonicalEpisodeId = "m-1-op-1",
                canonicalMediaId = "m-1",
                kind = EpisodeKind.EPISODE_KIND_CREDIT,
                seasonNumber = 1,
                episodeNumber = 1,
            ),
        )
        val episodes = listOf(special, seasonZeroUnspecified, credit) + regularEpisodes(10, seasonNumber = 1)
        val entry = LibraryEntry(
            profileId = "p-1",
            progressCount = 7,
            watchedEpisodeIds = listOf("m-1-ep-1"),
        )

        val states = resolveEpisodeWatchStates(episodes, entry)
        assertFalse(states[0].watched)
        assertFalse(states[1].watched)
        assertFalse(states[2].watched)
        assertEquals((1..7).map { "m-1-ep-$it" }, states.filter { it.watched }.map { it.episode.episodeRef?.canonicalEpisodeId })

        val next = nextUnwatchedEpisode(episodes, entry)
        assertEquals("m-1-ep-8", next?.episodeRef?.canonicalEpisodeId)
        assertEquals("Resume S01E08", titleDetailsPrimaryLabel(mediaWithEntry(entry), episodes, next))

        // Explicit watchedEpisodeIds still marks a special watched.
        val explicitSpecialEntry = entry.copy(watchedEpisodeIds = listOf("m-1-sp-1"))
        assertTrue(isEpisodeWatched(special, explicitSpecialEntry))
        assertFalse(isEpisodeWatched(seasonZeroUnspecified, explicitSpecialEntry))
    }

    @Test
    fun unnumberedRegularEpisodesFallBackToCanonicalRegularIndex() {
        val special = EpisodeMetadata(
            episodeRef = EpisodeRef(
                canonicalEpisodeId = "m-1-sp-1",
                canonicalMediaId = "m-1",
                kind = EpisodeKind.EPISODE_KIND_SPECIAL,
                episodeNumber = 0,
            ),
        )
        val episodes = listOf(special) + regularEpisodes(10, numbered = false)
        val entry = LibraryEntry(profileId = "p-1", progressCount = 7, watchedEpisodeIds = emptyList())

        val states = resolveEpisodeWatchStates(episodes, entry)
        assertFalse(states[0].watched)
        assertEquals((1..7).map { "m-1-ep-$it" }, states.filter { it.watched }.map { it.episode.episodeRef?.canonicalEpisodeId })

        val next = nextUnwatchedEpisode(episodes, entry)
        assertEquals("m-1-ep-8", next?.episodeRef?.canonicalEpisodeId)
        assertEquals("Resume Ep 8", titleDetailsPrimaryLabel(mediaWithEntry(entry), episodes, next))
    }

    @Test
    fun multiSeasonShowsUseCumulativeRegularIndexWithoutMarkingLaterSeasons() {
        val season1 = (1..10).map { num ->
            EpisodeMetadata(
                episodeRef = EpisodeRef("s-1-e-$num", "show-1", EpisodeKind.EPISODE_KIND_REGULAR, seasonNumber = 1, episodeNumber = num),
            )
        }
        val season2 = (1..10).map { num ->
            EpisodeMetadata(
                episodeRef = EpisodeRef("s-2-e-$num", "show-1", EpisodeKind.EPISODE_KIND_REGULAR, seasonNumber = 2, episodeNumber = num),
            )
        }
        val episodes = season1 + season2

        val entry7 = LibraryEntry(profileId = "p-1", progressCount = 7)
        val states7 = resolveEpisodeWatchStates(episodes, entry7)
        assertEquals((1..7).map { "s-1-e-$it" }, states7.filter { it.watched }.map { it.episode.episodeRef?.canonicalEpisodeId })
        assertEquals("s-1-e-8", nextUnwatchedEpisode(episodes, entry7)?.episodeRef?.canonicalEpisodeId)

        val entry12 = LibraryEntry(profileId = "p-1", progressCount = 12)
        val states12 = resolveEpisodeWatchStates(episodes, entry12)
        assertEquals(12, states12.count { it.watched })
        assertTrue(states12[10].watched)
        assertTrue(states12[11].watched)
        assertFalse(states12[12].watched)
        assertEquals("s-2-e-3", nextUnwatchedEpisode(episodes, entry12)?.episodeRef?.canonicalEpisodeId)
        assertEquals(
            "Resume S02E03",
            titleDetailsPrimaryLabel(mediaWithEntry(entry12, mediaId = "show-1", domain = MediaDomain.MEDIA_DOMAIN_SHOW), episodes),
        )
    }

    @Test
    fun outOfOrderExplicitWatchAndAllWatchedAndMoviesBehaveConsistently() {
        val episodes = regularEpisodes(10)
        val skippedEntry = LibraryEntry(
            profileId = "p-1",
            progressCount = 7,
            watchedEpisodeIds = listOf("m-1-ep-1", "m-1-ep-9"),
        )
        val states = resolveEpisodeWatchStates(episodes, skippedEntry)
        assertTrue(states[8].watched)
        assertFalse(states[7].watched)
        assertEquals("m-1-ep-8", nextUnwatchedEpisode(episodes, skippedEntry)?.episodeRef?.canonicalEpisodeId)

        val allWatched = LibraryEntry(profileId = "p-1", progressCount = 10)
        assertEquals("m-1-ep-1", nextUnwatchedEpisode(episodes, allWatched)?.episodeRef?.canonicalEpisodeId)

        val movieNoProgress = mediaWithEntry(null, domain = MediaDomain.MEDIA_DOMAIN_MOVIE, animeFormat = AnimeFormat.ANIME_FORMAT_UNSPECIFIED)
        assertEquals("Play", titleDetailsPrimaryLabel(movieNoProgress, emptyList()))
        val movieInProgress = mediaWithEntry(
            LibraryEntry(profileId = "p-1", progressCount = 1),
            domain = MediaDomain.MEDIA_DOMAIN_MOVIE,
            animeFormat = AnimeFormat.ANIME_FORMAT_UNSPECIFIED,
        )
        assertEquals("Resume", titleDetailsPrimaryLabel(movieInProgress, emptyList()))
    }
}
