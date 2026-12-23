package io.suyori.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import coil3.ImageLoader
import coil3.asImage
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.request.SuccessResult
import io.suyori.core.AnimeFormat
import io.suyori.core.Artwork
import io.suyori.core.AvailabilityState
import io.suyori.core.BeginDeviceLoginResponse
import io.suyori.core.CanonicalMedia
import io.suyori.core.CanonicalMediaRelation
import io.suyori.core.CanonicalRef
import io.suyori.core.ChapterMark
import io.suyori.core.DeliveryMode
import io.suyori.core.DolbyVisionProfile
import io.suyori.core.EpisodeMetadata
import io.suyori.core.EpisodeRef
import io.suyori.core.HdrProfile
import io.suyori.core.LibraryEntry
import io.suyori.core.LocalizedText
import io.suyori.core.MediaDomain
import io.suyori.core.MediaMetadata
import io.suyori.core.MediaSegment
import io.suyori.core.MediaSegmentKind
import io.suyori.core.RankedStreamOption
import io.suyori.core.RelationType
import io.suyori.core.ReleaseStatus
import io.suyori.core.RenderedShelf
import io.suyori.core.WatchStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/** Deterministic synthetic artwork & metadata fixtures for offline Compose screenshot tests. */
internal object ScreenshotFixtures {
    private val palettes = listOf(
        Triple(0xFF0F2942.toInt(), 0xFF1E5F74.toInt(), 0xFF38BDF8.toInt()),
        Triple(0xFF1D2D50.toInt(), 0xFF4C3A51.toInt(), 0xFFF59E0B.toInt()),
        Triple(0xFF102A2A.toInt(), 0xFF1F6F5C.toInt(), 0xFF34D399.toInt()),
        Triple(0xFF2B1B17.toInt(), 0xFF6B2D26.toInt(), 0xFFFB7185.toInt()),
        Triple(0xFF1A1F36.toInt(), 0xFF2F3E75.toInt(), 0xFF818CF8.toInt()),
        Triple(0xFF1C231E.toInt(), 0xFF3A5A40.toInt(), 0xFFA3E635.toInt()),
        Triple(0xFF241B2F.toInt(), 0xFF4A314D.toInt(), 0xFFC084FC.toInt()),
    )

    fun imageLoader(context: Context): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(
                    Interceptor { chain ->
                        val url = chain.request.data.toString()
                        val isWide = url.contains("wide") || url.contains("bg") || url.contains("ep")
                        val w = if (isWide) 640 else 320
                        val h = if (isWide) 360 else 480
                        val bitmap = synthesizeArtwork(url, w, h)
                        SuccessResult(
                            image = bitmap.asImage(),
                            request = chain.request,
                            dataSource = coil3.decode.DataSource.MEMORY,
                        ) as ImageResult
                    },
                )
            }
            .build()

    private fun synthesizeArtwork(seed: String, width: Int, height: Int): Bitmap {
        val hash = abs(seed.hashCode())
        val (c1, c2, accent) = palettes[hash % palettes.size]
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), c1, c2, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

        // Cinematic glow orb
        val cx = width * (0.28f + ((hash / 7) % 45) / 100f)
        val cy = height * (0.22f + ((hash / 13) % 35) / 100f)
        paint.shader = RadialGradient(
            cx, cy, maxOf(width, height) * 0.55f,
            Color.argb(120, Color.red(accent), Color.green(accent), Color.blue(accent)),
            Color.TRANSPARENT, Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

        // Subtle mountain / horizon silhouette for visual depth
        paint.shader = null
        paint.color = Color.argb(110, 9, 9, 11)
        val path = android.graphics.Path().apply {
            moveTo(0f, height.toFloat())
            lineTo(0f, height * 0.68f)
            lineTo(width * 0.35f, height * 0.54f)
            lineTo(width * 0.62f, height * 0.66f)
            lineTo(width * 0.88f, height * 0.50f)
            lineTo(width.toFloat(), height * 0.62f)
            lineTo(width.toFloat(), height.toFloat())
            close()
        }
        canvas.drawPath(path, paint)
        return bmp
    }

    private fun media(
        id: String,
        title: String,
        year: Int,
        domain: MediaDomain,
        total: Int?,
        progress: Int,
        score: Float,
        status: WatchStatus,
        synopsis: String = "A quiet expedition across uncharted borders uncovers forgotten signals and unexpected allies.",
        format: AnimeFormat = AnimeFormat.ANIME_FORMAT_TV,
    ) = CanonicalMedia(
        ref = CanonicalRef(id, domain),
        metadata = MediaMetadata(
            domain = domain,
            animeFormat = format,
            releaseStatus = ReleaseStatus.RELEASE_STATUS_RELEASING,
            titles = listOf(LocalizedText("en", title), LocalizedText("ja", "記録 • $title")),
            synopses = listOf(LocalizedText("en", synopsis)),
            releaseYear = year,
            totalEpisodes = total,
            runtimeSeconds = 1440,
            genres = listOf("Adventure", "Mystery", "Drama"),
            communityScore = score,
            artwork = listOf(Artwork("poster", "https://fixture.local/poster-$id")),
            backdropUrl = "https://fixture.local/wide-bg-$id",
        ),
        profileEntry = if (status != WatchStatus.WATCH_STATUS_UNSPECIFIED) {
            LibraryEntry(
                profileId = "p1",
                media = CanonicalRef(id, domain),
                status = status,
                progressCount = progress,
                watchedEpisodeIds = (1..progress).map { "$id-ep-$it" },
                scoreNormalized = (score * 10).toInt().takeIf { it > 0 },
            )
        } else null,
    )

    val sampleTitles: List<CanonicalMedia> = listOf(
        media("frieren", "Beyond the Northern Ridge", 2025, MediaDomain.MEDIA_DOMAIN_ANIME, 28, 12, 9.1f, WatchStatus.WATCH_STATUS_WATCHING),
        media("meridian", "Meridian Drift", 2024, MediaDomain.MEDIA_DOMAIN_SHOW, 10, 4, 8.6f, WatchStatus.WATCH_STATUS_WATCHING),
        media("kagura", "Winter Lanterns", 2025, MediaDomain.MEDIA_DOMAIN_ANIME, 12, 6, 8.4f, WatchStatus.WATCH_STATUS_PAUSED),
        media("horizon", "Glass Horizon", 2024, MediaDomain.MEDIA_DOMAIN_MOVIE, 1, 0, 8.9f, WatchStatus.WATCH_STATUS_PLAN_TO_WATCH, format = AnimeFormat.ANIME_FORMAT_UNSPECIFIED),
        media("echo", "Echoes of Ash", 2023, MediaDomain.MEDIA_DOMAIN_ANIME, 24, 24, 8.8f, WatchStatus.WATCH_STATUS_COMPLETED),
        media("atlas", "Harbor Atlas", 2025, MediaDomain.MEDIA_DOMAIN_SHOW, 8, 2, 8.2f, WatchStatus.WATCH_STATUS_REWATCHING),
        media("solstice", "Solstice Signal", 2022, MediaDomain.MEDIA_DOMAIN_ANIME, 13, 3, 7.8f, WatchStatus.WATCH_STATUS_DROPPED),
    )

    val watchingLibraryTitles: List<CanonicalMedia> = listOf(
        sampleTitles[0],
        sampleTitles[1],
        media("starlight", "Starlight Ferry", 2025, MediaDomain.MEDIA_DOMAIN_ANIME, 12, 5, 8.7f, WatchStatus.WATCH_STATUS_WATCHING),
        media("driftwood", "Driftwood Harbor", 2024, MediaDomain.MEDIA_DOMAIN_SHOW, 8, 3, 8.3f, WatchStatus.WATCH_STATUS_WATCHING),
        media("emberline", "Emberline Express", 2025, MediaDomain.MEDIA_DOMAIN_ANIME, 24, 9, 8.9f, WatchStatus.WATCH_STATUS_WATCHING),
        media("northwind", "Northwind Observatory", 2025, MediaDomain.MEDIA_DOMAIN_ANIME, 13, 7, 8.5f, WatchStatus.WATCH_STATUS_WATCHING),
    )

    val homeShelves: List<RenderedShelf> = listOf(
        RenderedShelf("continue_watching", "Continue Watching", "home", items = sampleTitles.take(4)),
        RenderedShelf("trending_now", "Trending Now", "home", items = sampleTitles),
        RenderedShelf("upcoming", "Recently Updated", "home", degraded = true, items = sampleTitles.reversed()),
    )

    val detailMedia: CanonicalMedia = media(
        "frieren", "Beyond the Northern Ridge", 2025,
        MediaDomain.MEDIA_DOMAIN_ANIME, 28, 2, 9.1f, WatchStatus.WATCH_STATUS_WATCHING,
    )

    val detailEpisodes: List<EpisodeMetadata> = (1..6).map { num ->
        EpisodeMetadata(
            episodeRef = EpisodeRef("frieren-ep-$num", "frieren", seasonNumber = 1, episodeNumber = num),
            titles = listOf(LocalizedText("en", listOf("Departure", "The Quiet Road", "Frostline", "Old Letters", "Harbor Lights", "First Watch")[num - 1])),
            synopses = listOf(LocalizedText("en", "Crossing the northern pass before winter closes the mountain road.")),
            airedAt = Instant.now().minusSeconds((7 - num) * 86400L * 7).toString(),
            runtimeSeconds = 1440,
            stillUrl = "https://fixture.local/wide-ep-$num",
            isFiller = num == 4,
            isRecap = false,
        )
    }

    val detailRelations: List<CanonicalMediaRelation> = listOf(
        CanonicalMediaRelation(RelationType.RELATION_TYPE_SEQUEL, CanonicalRef("seq1", MediaDomain.MEDIA_DOMAIN_ANIME), listOf(LocalizedText("en", "Beyond the Northern Ridge II"))),
        CanonicalMediaRelation(RelationType.RELATION_TYPE_SIDE_STORY, CanonicalRef("side1", MediaDomain.MEDIA_DOMAIN_ANIME), listOf(LocalizedText("en", "Winter Camp Chronicles"))),
    )

    val streamOptions: List<RankedStreamOption> = listOf(
        RankedStreamOption(
            optionId = "opt-1",
            releaseTitle = "Beyond.the.Northern.Ridge.S01E03.2160p.UHD.BluRay.REMUX.DV.HDR10.TrueHD.7.1.HEVC-GROUP.mkv",
            totalScore = 995,
            badges = listOf("4K", "DV", "ASS"),
            availability = AvailabilityState.AVAILABILITY_STATE_INSTANT_CACHED,
            predictedMode = DeliveryMode.DELIVERY_MODE_DIRECT_STREAM,
            sizeBytes = 6_400_000_000L,
            height = 2160,
            videoCodec = "hevc",
            audioCodec = "truehd",
            hdrProfile = HdrProfile.HDR_PROFILE_DOLBY_VISION,
            dolbyVisionProfile = DolbyVisionProfile.DOLBY_VISION_PROFILE_DV_HDR10,
            audioChannels = 8,
            dualAudio = true,
            audioLanguages = listOf("jpn", "eng"),
            releaseGroup = "EMBER",
            revisionTag = "v2",
            bitDepth = 10,
            sourceTier = "remux",
            bitrateKbps = 24800,
        ),
        RankedStreamOption(
            optionId = "opt-2",
            releaseTitle = "Beyond.the.Northern.Ridge.S01E03.1080p.WEB-DL.FLAC.2.0.HEVC-SUBS.mkv",
            totalScore = 880,
            badges = listOf("1080p", "ASS"),
            availability = AvailabilityState.AVAILABILITY_STATE_INSTANT_CACHED,
            predictedMode = DeliveryMode.DELIVERY_MODE_DIRECT_STREAM,
            sizeBytes = 1_450_000_000L,
            height = 1080,
            videoCodec = "hevc",
            audioCodec = "flac",
            hdrProfile = HdrProfile.HDR_PROFILE_HDR10,
            audioChannels = 2,
            dualAudio = false,
            audioLanguages = listOf("jpn"),
            releaseGroup = "SubsLab",
            bitDepth = 10,
            sourceTier = "web-dl",
            bitrateKbps = 8200,
        ),
        RankedStreamOption(
            optionId = "opt-3",
            releaseTitle = "Beyond.the.Northern.Ridge.S01E03.1080p.BluRay.x264.AAC-ARCHIVE.mkv",
            totalScore = 640,
            badges = listOf("1080p"),
            availability = AvailabilityState.AVAILABILITY_STATE_UNCACHED_DOWNLOAD_REQUIRED,
            predictedMode = DeliveryMode.DELIVERY_MODE_DIRECT_STREAM,
            sizeBytes = 1_120_000_000L,
            height = 1080,
            videoCodec = "h264",
            audioCodec = "aac",
            audioChannels = 2,
            releaseGroup = "Archive",
            sourceTier = "bluray",
            bitrateKbps = 6400,
            acquisitionAllowed = true,
        ),
    )

    val deviceLoginSample = BeginDeviceLoginResponse(
        deviceCode = "dev-code",
        userCode = "WXYZ-4829",
        verificationUri = "https://id.example.org/device",
        verificationUriComplete = "https://id.example.org/device?user_code=WXYZ-4829",
        expiresInSeconds = 600,
        pollIntervalSeconds = 5,
    )

    val sampleSegments = listOf(
        MediaSegment(MediaSegmentKind.MEDIA_SEGMENT_KIND_INTRO, 90.0, 180.0, "segments_test_a"),
        MediaSegment(MediaSegmentKind.MEDIA_SEGMENT_KIND_OUTRO, 1290.0, 1380.0, "segments_test_a"),
    )

    val sampleChapters = listOf(
        ChapterMark("Prologue", 0.0, 90.0),
        ChapterMark("Opening", 90.0, 180.0),
        ChapterMark("Act I", 180.0, 720.0),
        ChapterMark("Act II", 720.0, 1290.0),
        ChapterMark("Ending", 1290.0, 1440.0),
    )

    fun weekDays(): List<LocalDate> {
        val today = LocalDate.now(ZoneId.systemDefault())
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        return (0..6).map { monday.plusDays(it.toLong()) }
    }
}
