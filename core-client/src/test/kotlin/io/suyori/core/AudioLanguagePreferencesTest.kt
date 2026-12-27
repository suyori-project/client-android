package io.suyori.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AudioLanguagePreferencesTest {
    @Test
    fun resolvesExplicitPreferredAudioLanguagesInOrder() {
        val prefs = PlaybackPreferences(
            preferredAudioLanguages = listOf("ja", "en"),
            preferOriginalAudio = false,
        )
        assertEquals(listOf("ja", "en"), resolvePreferredAudioLanguages(prefs, isAnime = true))
        assertEquals(listOf("ja", "en"), resolvePreferredAudioLanguages(prefs, isAnime = false))
    }

    @Test
    fun normalizesIso639Part2CodesAndDeduplicatesPreservingPriority() {
        val singleJpn = PlaybackPreferences(preferredAudioLanguages = listOf("jpn"))
        assertEquals(listOf("ja"), resolvePreferredAudioLanguages(singleJpn, isAnime = true))

        val mixed = PlaybackPreferences(
            preferredAudioLanguages = listOf("  JPN  ", "ja", "eng", "fre", "ger", "dut", "chi", "en", "pt_BR", "por-br"),
        )
        assertEquals(
            listOf("ja", "en", "fr", "de", "nl", "zh", "pt-br"),
            resolvePreferredAudioLanguages(mixed, isAnime = false),
        )
    }

    @Test
    fun animeFallbackAppliesOnlyWhenListEmptyAndPreferOriginalAudioEnabled() {
        val originalOn = PlaybackPreferences(
            preferredAudioLanguages = emptyList(),
            preferOriginalAudio = true,
        )
        assertEquals(listOf("ja"), resolvePreferredAudioLanguages(originalOn, isAnime = true))
        assertEquals(emptyList(), resolvePreferredAudioLanguages(originalOn, isAnime = false))

        val originalOff = PlaybackPreferences(
            preferredAudioLanguages = emptyList(),
            preferOriginalAudio = false,
        )
        assertEquals(emptyList(), resolvePreferredAudioLanguages(originalOff, isAnime = true))
        assertEquals(emptyList(), resolvePreferredAudioLanguages(originalOff, isAnime = false))

        // Explicit profile preferences always take precedence over the anime fallback.
        val explicitDub = PlaybackPreferences(
            preferredAudioLanguages = listOf("eng"),
            preferOriginalAudio = true,
        )
        assertEquals(listOf("en"), resolvePreferredAudioLanguages(explicitDub, isAnime = true))

        // Null preferences produce an empty list.
        assertEquals(emptyList(), resolvePreferredAudioLanguages(null, isAnime = true))
        assertEquals(emptyList(), resolvePreferredAudioLanguages(null, isAnime = false))
    }

    @Test
    fun filtersBlankControlCharAndMalformedEntries() {
        val noisy = PlaybackPreferences(
            preferredAudioLanguages = listOf(
                "",
                "   ",
                "\t",
                "\n",
                "ja\u0000",
                "en\r\n",
                "fr\u0007",
                "bad tag",
                "-ja",
                "ja-",
                "ja--jp",
                "ja;drop",
                "  pt_BR ",
                "JPN",
            ),
            preferOriginalAudio = false,
        )
        assertEquals(listOf("pt-br", "ja"), resolvePreferredAudioLanguages(noisy, isAnime = false))

        // When all entries are filtered out, anime original-audio fallback still applies.
        val onlyInvalid = PlaybackPreferences(
            preferredAudioLanguages = listOf("", "   ", "ja\u0000", "\n"),
            preferOriginalAudio = true,
        )
        assertEquals(listOf("ja"), resolvePreferredAudioLanguages(onlyInvalid, isAnime = true))
        assertEquals(emptyList(), resolvePreferredAudioLanguages(onlyInvalid, isAnime = false))
    }

    @Test
    fun languageEquivalenceMatchesAcrossIso639AndSeparators() {
        assertTrue(languageTagsMatch("ja", "jpn"))
        assertTrue(languageTagsMatch("jpn", "ja"))
        assertTrue(languageTagsMatch("JA", "JPN"))
        assertTrue(languageTagsMatch("en", "eng"))
        assertTrue(languageTagsMatch("eng", "en"))
        assertTrue(languageTagsMatch("fr", "fre"))
        assertTrue(languageTagsMatch("fre", "fra"))
        assertTrue(languageTagsMatch("de", "ger"))
        assertTrue(languageTagsMatch("ger", "deu"))
        assertTrue(languageTagsMatch("zh", "chi"))
        assertTrue(languageTagsMatch("chi", "zho"))
        assertTrue(languageTagsMatch("he", "heb"))
        assertTrue(languageTagsMatch("iw", "he"))
        assertTrue(languageTagsMatch("id", "ind"))
        assertTrue(languageTagsMatch("in", "id"))
        assertTrue(languageTagsMatch("pt-BR", "pt_br"))
        assertTrue(languageTagsMatch("pt-BR", "por_BR"))
        assertTrue(languageTagsMatch("zh-Hant-TW", "chi_hant_tw"))

        assertFalse(languageTagsMatch("ja", "en"))
        assertFalse(languageTagsMatch("pt-BR", "pt-PT"))
        assertFalse(languageTagsMatch(null, "ja"))
        assertFalse(languageTagsMatch("ja", null))
        assertFalse(languageTagsMatch("", ""))
        assertFalse(languageTagsMatch("ja\u0000", "ja"))

        assertEquals("pt", primaryLanguageCode("pt-BR"))
        assertEquals("pt", primaryLanguageCode("por_br"))
        assertEquals("ja", primaryLanguageCode("jpn-JP"))
        assertNull(primaryLanguageCode("   "))
        assertNull(primaryLanguageCode("en\n"))
    }

    @Test
    fun canonicalMediaIsAnimeChecksRefThenMetadataDomain() {
        val fromRef = CanonicalMedia(ref = CanonicalRef("m-1", MediaDomain.MEDIA_DOMAIN_ANIME))
        assertTrue(fromRef.isAnime())

        val fromMetadataWhenRefUnspecified = CanonicalMedia(
            ref = CanonicalRef("m-2", MediaDomain.MEDIA_DOMAIN_UNSPECIFIED),
            metadata = MediaMetadata(domain = MediaDomain.MEDIA_DOMAIN_ANIME),
        )
        assertTrue(fromMetadataWhenRefUnspecified.isAnime())

        val show = CanonicalMedia(
            ref = CanonicalRef("m-3", MediaDomain.MEDIA_DOMAIN_SHOW),
            metadata = MediaMetadata(domain = MediaDomain.MEDIA_DOMAIN_SHOW),
        )
        assertFalse(show.isAnime())

        val movie = CanonicalMedia(ref = CanonicalRef("m-4", MediaDomain.MEDIA_DOMAIN_MOVIE))
        assertFalse(movie.isAnime())

        val unspecified = CanonicalMedia()
        assertFalse(unspecified.isAnime())
    }
}
