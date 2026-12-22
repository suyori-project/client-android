package io.suyori.android.ui.streams

import io.suyori.core.AvailabilityState
import io.suyori.core.DolbyVisionProfile
import io.suyori.core.HdrProfile
import io.suyori.core.RankedStreamOption

enum class StreamQuickFilter(val label: String) {
    ALL("All"),
    UHD_4K("4K"),
    FHD_1080P("1080p"),
    CACHED("Cached"),
    HDR("HDR"),
    DV("DV"),
    ASS("ASS"),
    DUAL_AUDIO("Dual Audio"),
}

/** Pure Kotlin helper deriving only non-empty filter chips and filtering stream options. */
object StreamFilterLogic {
    fun visibleOptions(options: List<RankedStreamOption>): List<RankedStreamOption> =
        options.filter { opt ->
            opt.availability != AvailabilityState.AVAILABILITY_STATE_UNCACHED_DOWNLOAD_REQUIRED ||
                opt.acquisitionAllowed
        }

    fun availableFilters(options: List<RankedStreamOption>): List<StreamQuickFilter> {
        if (options.isEmpty()) return listOf(StreamQuickFilter.ALL)
        val present = mutableListOf(StreamQuickFilter.ALL)
        for (filter in StreamQuickFilter.entries) {
            if (filter == StreamQuickFilter.ALL) continue
            if (options.any { matches(it, filter) }) present.add(filter)
        }
        return present
    }

    fun apply(options: List<RankedStreamOption>, selected: StreamQuickFilter): List<RankedStreamOption> =
        if (selected == StreamQuickFilter.ALL) options else options.filter { matches(it, selected) }

    fun matches(option: RankedStreamOption, filter: StreamQuickFilter): Boolean = when (filter) {
        StreamQuickFilter.ALL -> true
        StreamQuickFilter.UHD_4K -> (option.height ?: 0) >= 2160 || option.badges.any { it.contains("4K", true) || it.contains("2160", true) }
        StreamQuickFilter.FHD_1080P -> (option.height ?: 0) in 1000..1150 || option.badges.any { it.contains("1080", true) }
        StreamQuickFilter.CACHED -> option.availability == AvailabilityState.AVAILABILITY_STATE_INSTANT_CACHED
        StreamQuickFilter.HDR -> option.hdrProfile in setOf(HdrProfile.HDR_PROFILE_HDR10, HdrProfile.HDR_PROFILE_HDR10_PLUS, HdrProfile.HDR_PROFILE_HLG) ||
            option.badges.any { it.contains("HDR", true) }
        StreamQuickFilter.DV -> option.hdrProfile == HdrProfile.HDR_PROFILE_DOLBY_VISION ||
            (option.dolbyVisionProfile != null && option.dolbyVisionProfile != DolbyVisionProfile.DOLBY_VISION_PROFILE_UNSPECIFIED) ||
            option.badges.any { it.equals("DV", true) || it.contains("Dolby Vision", true) }
        StreamQuickFilter.ASS -> option.badges.any { it.equals("ASS", true) || it.equals("SSA", true) } ||
            option.tags.any { it.equals("ass", true) || it.equals("ssa", true) }
        StreamQuickFilter.DUAL_AUDIO -> option.dualAudio == true ||
            option.audioLanguages.size >= 2 ||
            option.tags.any { it.equals("dual_audio", true) }
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val gib = bytes / (1024.0 * 1024.0 * 1024.0)
        return if (gib >= 1.0) "%.1f GB".format(gib) else "${(bytes / (1024 * 1024)).coerceAtLeast(1)} MB"
    }

    fun formatBitrate(kbps: Int?): String {
        val value = kbps?.takeIf { it > 0 } ?: return ""
        return if (value >= 1000) "%.1f Mbps".format(value / 1000.0) else "$value kbps"
    }

    fun formatChannels(channels: Int?): String? = when (channels) {
        8 -> "7.1"
        6 -> "5.1"
        2 -> "2.0"
        1 -> "1.0"
        else -> null
    }
}
