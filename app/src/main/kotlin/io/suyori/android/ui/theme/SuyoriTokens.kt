package io.suyori.android.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Exact Dark Cinema design token values mapped 1:1 from `design/tokens.json` (schemaVersion 1.0.0). */
object SuyoriPalette {
    // Canvas
    val CanvasBase = Color(0xFF09090B)
    val CanvasSubtle = Color(0xFF0C0C0F)

    // Surfaces
    val SurfaceElevated = Color(0xFF121216)
    val SurfaceOverlay = Color(0xFF18181D)
    val SurfaceInteractive = Color(0xFF1F1F26)
    val SurfaceInteractiveHover = Color(0xFF282832)
    val SurfaceFrosted = Color(0xCC121216)
    val ArtworkFallback = Color(0xFF15151A)

    // Borders
    val BorderSubtle = Color(0x14FFFFFF)
    val BorderDefault = Color(0x24FFFFFF)
    val BorderStrong = Color(0x3DFFFFFF)

    // Text
    val TextPrimary = Color(0xFFF4F4F6)
    val TextSecondary = Color(0xFFA6A8B3)
    val TextTertiary = Color(0xFF8E909C)
    val TextDisabled = Color(0xFF5E606B)
    val TextInverse = Color(0xFF09090B)

    // Actions
    val PrimaryBg = Color(0xFFF4F4F6)
    val PrimaryBgHover = Color(0xFFFFFFFF)
    val PrimaryFg = Color(0xFF09090B)
    val SecondaryBg = Color(0x1AFFFFFF)
    val SecondaryBgHover = Color(0x29FFFFFF)
    val SecondaryFg = Color(0xFFF4F4F6)

    // Brand accent
    val Accent = Color(0xFF38BDF8)
    val AccentHover = Color(0xFF7DD3FC)
    val AccentMuted = Color(0x2438BDF8)
    val AccentFg = Color(0xFF06131C)

    // Focus
    val FocusRing = Color(0xFFF4F4F6)
    val FocusRingOffset = Color(0xFF09090B)

    // Watch statuses (6 native statuses preserved)
    val StatusWatching = Color(0xFF34D399)
    val StatusCompleted = Color(0xFF38BDF8)
    val StatusPlanToWatch = Color(0xFFA1A1AA)
    val StatusPaused = Color(0xFFFBBF24)
    val StatusDropped = Color(0xFFF87171)

    // Semantic feedback
    val Success = Color(0xFF34D399)
    val Warning = Color(0xFFFBBF24)
    val Error = Color(0xFFF87171)
    val Info = Color(0xFF38BDF8)

    // Player & Progress
    val ProgressTrack = Color(0x24FFFFFF)
    val ProgressBuffer = Color(0x47FFFFFF)
    val ProgressFill = Color(0xFFF4F4F6)
    val CardProgressFill = Color(0xFF38BDF8)
    val SkipSegment = Color(0xFFFBBF24)

    // Modal backdrop & overlays
    val ModalBackdrop = Color(0xD909090B)
    val SurfaceFrostedModal = Color(0xF5121216)
    val StickyHeaderBg = Color(0xFC121216)
    val RailOverlay = Color(0xF5121216)
    val Transparent = Color(0x00000000)
    val QrDark = Color(0xFF09090B)
    val PagerInactive = Color(0x55FFFFFF)
    val ChapterTick = Color(0xCCFFFFFF)
    val StatsOverlayBg = Color(0xD909090B)
}

@Immutable
data class BadgeStyle(
    val background: Color,
    val foreground: Color,
    val border: Color,
)

/** Semantic release & metadata badge tokens (`>= 4.5:1` contrast). */
object SuyoriBadges {
    val Hdr = BadgeStyle(Color(0x26F59E0B), Color(0xFFFCD34D), Color(0x4DF59E0B))
    val DolbyVision = BadgeStyle(Color(0x26818CF8), Color(0xFFC7D2FE), Color(0x4D818CF8))
    val Cached = BadgeStyle(Color(0x2610B981), Color(0xFF6EE7B7), Color(0x4D10B981))
    val Resolution4k = BadgeStyle(Color(0x26FBBF24), Color(0xFFFDE68A), Color(0x4DFBBF24))
    val Resolution1080p = BadgeStyle(Color(0x14FFFFFF), Color(0xFFE4E4E7), Color(0x24FFFFFF))
    val Ass = BadgeStyle(Color(0x2614B8A6), Color(0xFF5EEAD4), Color(0x4D14B8A6))
    val DualAudio = BadgeStyle(Color(0x2638BDF8), Color(0xFF7DD3FC), Color(0x4D38BDF8))
    val Remux = BadgeStyle(Color(0x26FB7185), Color(0xFFFDA4AF), Color(0x4DFB7185))
    val Filler = BadgeStyle(Color(0x1FF59E0B), Color(0xFFFBBF24), Color(0x3DF59E0B))
    val Neutral = BadgeStyle(Color(0x12FFFFFF), Color(0xFFD4D4D8), Color(0x1FFFFFFF))
}

/** Multi-stop gradient scrims dissolving hero artwork and player overlays into the obsidian canvas. */
object SuyoriScrims {
    val HeroBottom: Brush = Brush.verticalGradient(
        0.00f to Color(0x0009090B),
        0.48f to Color(0x7309090B),
        0.82f to Color(0xEB09090B),
        1.00f to Color(0xFF09090B),
    )

    val HeroLeft: Brush = Brush.horizontalGradient(
        0.00f to Color(0xEB09090B),
        0.45f to Color(0x9E09090B),
        1.00f to Color(0x0009090B),
    )

    val CardBottom: Brush = Brush.verticalGradient(
        0.40f to Color(0x0009090B),
        1.00f to Color(0xD109090B),
    )

    val PlayerTop: Brush = Brush.verticalGradient(
        0.00f to Color(0xD109090B),
        1.00f to Color(0x0009090B),
    )

    val PlayerBottom: Brush = Brush.verticalGradient(
        0.00f to Color(0x0009090B),
        1.00f to Color(0xE609090B),
    )

    val SeekRippleLeft: Brush = Brush.horizontalGradient(
        0.00f to Color(0x24FFFFFF),
        1.00f to Color(0x00FFFFFF),
    )

    val SeekRippleRight: Brush = Brush.horizontalGradient(
        0.00f to Color(0x00FFFFFF),
        1.00f to Color(0x24FFFFFF),
    )
}

object SuyoriRadii {
    val None = 0.dp
    val Xs = 4.dp
    val Sm = 6.dp
    val Md = 8.dp
    val Lg = 12.dp
    val Xl = 16.dp
    val SheetTop = 20.dp
    val Full = 9999.dp
}

object SuyoriSpacing {
    val RailWidth = 60.dp
    val RailExpandedWidth = 208.dp
    val MobileBottomBarHeight = 56.dp
    val MobileBottomBarMargin = 12.dp
    val MinTouchTarget = 44.dp
    val TvFocusRingWidth = 2.dp
    val TvFocusRingOffset = 2.dp
    val TvSafeHorizontal = 48.dp
    val TvSafeVertical = 27.dp
    val BottomScrollPaddingMobile = 92.dp
}

object SuyoriMotion {
    const val FastMs = 150
    const val NormalMs = 180
    const val SlowMs = 240
    const val ArtworkFadeMs = 180
    const val SkeletonDelayMs = 150L
    const val PlayerHudAutoHideMs = 2800L
    const val ToastDurationMs = 3000L
    val EasingStandard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}
