package io.suyori.core

import java.util.Locale

private val ISO_LANGUAGE_REPLACEMENTS: Map<String, String> = buildMap {
    for (iso1 in Locale.getISOLanguages()) {
        val normalizedIso1 = iso1.lowercase(Locale.ROOT)
        val iso3 = runCatching { Locale.forLanguageTag(normalizedIso1).isO3Language }
            .getOrNull()
            ?.lowercase(Locale.ROOT)
            .orEmpty()
        if (iso3.isNotEmpty() && iso3 != normalizedIso1) {
            put(iso3, normalizedIso1)
        }
    }
    // Canonical modern ISO-639-1 codes override legacy Java Locale aliases (iw/in/ji).
    put("heb", "he")
    put("ind", "id")
    put("yid", "yi")
    put("iw", "he")
    put("in", "id")
    put("ji", "yi")
    put("jw", "jv")
    put("mo", "ro")
    // ISO-639-2/B bibliographic codes commonly emitted by Matroska/MKV containers.
    put("alb", "sq")
    put("arm", "hy")
    put("baq", "eu")
    put("bur", "my")
    put("chi", "zh")
    put("cze", "cs")
    put("dut", "nl")
    put("fre", "fr")
    put("geo", "ka")
    put("ger", "de")
    put("gre", "el")
    put("ice", "is")
    put("mac", "mk")
    put("mao", "mi")
    put("may", "ms")
    put("per", "fa")
    put("rum", "ro")
    put("slo", "sk")
    put("tib", "bo")
    put("wel", "cy")
}

private fun isAsciiAlphanumeric(ch: Char): Boolean =
    ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9'

/**
 * Normalize a BCP-47 / ISO-639-1 / ISO-639-2 language tag into canonical lowercase BCP-47 form
 * compatible with Media3's `Util.normalizeLanguageCode`:
 * - Rejects null, blank, control-character, or malformed non-alphanumeric entries.
 * - Normalizes `_` separators to `-` and lowercases ASCII characters.
 * - Maps ISO-639-2/T and ISO-639-2/B primary language subtags (e.g. `jpn` -> `ja`, `eng` -> `en`,
 *   `fre` -> `fr`, `ger` -> `de`, `por_BR` -> `pt-br`) to canonical ISO-639-1 codes while
 *   preserving script/region subtags.
 */
fun normalizeLanguageTag(raw: String?): String? {
    if (raw == null) return null
    if (raw.any { it.isISOControl() }) return null
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null

    val hyphenated = trimmed.replace('_', '-').lowercase(Locale.ROOT)
    val subtags = hyphenated.split('-')
    if (subtags.any { tag -> tag.isEmpty() || !tag.all(::isAsciiAlphanumeric) }) {
        return null
    }

    val primary = subtags[0]
    val canonicalPrimary = ISO_LANGUAGE_REPLACEMENTS[primary] ?: primary
    return if (subtags.size == 1) {
        canonicalPrimary
    } else {
        buildString {
            append(canonicalPrimary)
            for (index in 1 until subtags.size) {
                append('-')
                append(subtags[index])
            }
        }
    }
}

/** Return the canonical primary language subtag (e.g. `pt-BR` -> `pt`, `jpn-JP` -> `ja`). */
fun primaryLanguageCode(raw: String?): String? =
    normalizeLanguageTag(raw)?.substringBefore('-')

/**
 * Return `true` when [first] and [second] refer to the same canonical BCP-47 language tag
 * across ISO-639-1/2 and separator/casing differences (e.g. `ja` <-> `jpn`, `en` <-> `eng`,
 * `pt-BR` <-> `pt_br`).
 */
fun languageTagsMatch(first: String?, second: String?): Boolean {
    val normalizedFirst = normalizeLanguageTag(first) ?: return false
    val normalizedSecond = normalizeLanguageTag(second) ?: return false
    return normalizedFirst == normalizedSecond
}

/** Return the effective [MediaDomain] for [CanonicalMedia], falling back to metadata when ref is unspecified. */
fun CanonicalMedia.effectiveDomain(): MediaDomain =
    ref?.domain?.takeIf { it != MediaDomain.MEDIA_DOMAIN_UNSPECIFIED }
        ?: metadata?.domain
        ?: MediaDomain.MEDIA_DOMAIN_UNSPECIFIED

/** Return `true` when this media belongs to the anime domain. */
fun CanonicalMedia.isAnime(): Boolean =
    effectiveDomain() == MediaDomain.MEDIA_DOMAIN_ANIME

/**
 * Resolve ordered canonical BCP-47 preferred audio languages for Media3 ExoPlayer from the active
 * profile's [PlaybackPreferences].
 *
 * - Trims, filters blank/control-char/malformed entries, normalizes `_` to `-`, converts
 *   ISO-639-2 codes to ISO-639-1 (`jpn` -> `ja`, `eng` -> `en`, etc.), and deduplicates while
 *   preserving priority order.
 * - When the resolved list is empty and `prefs?.preferOriginalAudio == true && isAnime`, defaults
 *   to `listOf("ja")`.
 */
fun resolvePreferredAudioLanguages(
    prefs: PlaybackPreferences?,
    isAnime: Boolean,
): List<String> {
    val resolved = LinkedHashSet<String>()
    prefs?.preferredAudioLanguages?.forEach { entry ->
        normalizeLanguageTag(entry)?.let(resolved::add)
    }
    if (resolved.isNotEmpty()) {
        return resolved.toList()
    }
    if (prefs?.preferOriginalAudio == true && isAnime) {
        return listOf("ja")
    }
    return emptyList()
}
