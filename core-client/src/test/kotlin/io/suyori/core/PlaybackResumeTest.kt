package io.suyori.core

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaybackResumeTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun decodesEpisodeProgressAndLibraryResumeFromJson() {
        val payload = """
            {
              "media": {
                "ref": {"canonicalId": "m-1", "domain": "MEDIA_DOMAIN_ANIME"},
                "profileEntry": {
                  "profileId": "p-1",
                  "status": "WATCH_STATUS_WATCHING",
                  "resume": {
                    "canonicalEpisodeId": "ep-1",
                    "positionSeconds": 312.5,
                    "durationSeconds": 1440.0,
                    "updatedAt": "2026-12-20T12:00:00Z"
                  }
                }
              },
              "episodeProgress": [
                {
                  "canonicalEpisodeId": "ep-1",
                  "positionSeconds": 240.0,
                  "durationSeconds": 1440.0,
                  "updatedAt": "2026-12-20T11:00:00Z"
                },
                {
                  "canonicalEpisodeId": "ep-2",
                  "positionSeconds": 615.0,
                  "durationSeconds": 1440.0,
                  "updatedAt": "2026-12-20T13:00:00Z"
                }
              ]
            }
        """.trimIndent()
        val response = json.decodeFromString<GetMediaResponse>(payload)
        assertEquals(2, response.episodeProgress.size)
        assertEquals(312.5, response.media?.profileEntry?.resume?.positionSeconds)

        // Newer LibraryEntry.resume supersedes older episodeProgress entry for ep-1.
        assertEquals(312.5, resolveResumeState(response.media, "ep-1", response.episodeProgress)?.positionSeconds)
        assertEquals(312.5, resolveInitialSeekSeconds(response.media, "ep-1", response.episodeProgress))

        // ep-2 resolves from episodeProgress.
        assertEquals(615.0, resolveInitialSeekSeconds(response.media, "ep-2", response.episodeProgress))

        // Movie / title-level query ignores episode-scoped entries.
        assertNull(resolveResumeState(response.media, null, response.episodeProgress))
        assertEquals(0.0, resolveInitialSeekSeconds(response.media, null, response.episodeProgress))
    }

    @Test
    fun filtersTrivialNearStartAndCompletedPositions() {
        val media = CanonicalMedia(ref = CanonicalRef(canonicalId = "m-1"))
        val progress = listOf(
            PlaybackResumeState("ep-early", positionSeconds = 8.0, durationSeconds = 1440.0),
            PlaybackResumeState("ep-done", positionSeconds = 1380.0, durationSeconds = 1440.0),
            PlaybackResumeState("ep-mid", positionSeconds = 420.0, durationSeconds = 1440.0),
            PlaybackResumeState("ep-invalid", positionSeconds = Double.NaN, durationSeconds = 1440.0),
            PlaybackResumeState(null, positionSeconds = 1800.0, durationSeconds = 7200.0),
        )
        assertEquals(0.0, resolveInitialSeekSeconds(media, "ep-early", progress))
        assertEquals(0.0, resolveInitialSeekSeconds(media, "ep-done", progress))
        assertEquals(420.0, resolveInitialSeekSeconds(media, "ep-mid", progress))
        assertEquals(0.0, resolveInitialSeekSeconds(media, "ep-invalid", progress))
        assertEquals(1800.0, resolveInitialSeekSeconds(media, null, progress))
    }
}
