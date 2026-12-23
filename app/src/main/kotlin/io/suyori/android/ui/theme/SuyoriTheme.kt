package io.suyori.android.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import io.suyori.core.WatchStatus

enum class SuyoriFormFactor {
    PhoneCompact,
    TabletMedium,
    TabletExpanded,
    Tv,
    ;

    val isTv: Boolean get() = this == Tv
    val usesLeftRail: Boolean get() = this == Tv || this == TabletExpanded
    val isCompactPhone: Boolean get() = this == PhoneCompact
}

val LocalSuyoriFormFactor = staticCompositionLocalOf { SuyoriFormFactor.PhoneCompact }

private val SuyoriDarkColorScheme = darkColorScheme(
    background = SuyoriPalette.CanvasBase,
    onBackground = SuyoriPalette.TextPrimary,
    surface = SuyoriPalette.SurfaceElevated,
    onSurface = SuyoriPalette.TextPrimary,
    surfaceVariant = SuyoriPalette.SurfaceOverlay,
    onSurfaceVariant = SuyoriPalette.TextSecondary,
    primary = SuyoriPalette.PrimaryBg,
    onPrimary = SuyoriPalette.PrimaryFg,
    secondary = SuyoriPalette.Accent,
    onSecondary = SuyoriPalette.AccentFg,
    outline = SuyoriPalette.BorderDefault,
    outlineVariant = SuyoriPalette.BorderSubtle,
    error = SuyoriPalette.Error,
    onError = SuyoriPalette.TextInverse,
)

private val SuyoriShapes = Shapes(
    extraSmall = RoundedCornerShape(SuyoriRadii.Xs),
    small = RoundedCornerShape(SuyoriRadii.Sm),
    medium = RoundedCornerShape(SuyoriRadii.Md),
    large = RoundedCornerShape(SuyoriRadii.Lg),
    extraLarge = RoundedCornerShape(SuyoriRadii.Xl),
)

@Composable
fun detectFormFactor(isTv: Boolean): SuyoriFormFactor {
    if (isTv) return SuyoriFormFactor.Tv
    val widthDp = LocalConfiguration.current.screenWidthDp
    return when {
        widthDp < 600 -> SuyoriFormFactor.PhoneCompact
        widthDp < 840 -> SuyoriFormFactor.TabletMedium
        else -> SuyoriFormFactor.TabletExpanded
    }
}

@Composable
fun SuyoriTheme(
    isTv: Boolean = false,
    content: @Composable () -> Unit,
) {
    val formFactor = detectFormFactor(isTv)
    CompositionLocalProvider(LocalSuyoriFormFactor provides formFactor) {
        MaterialTheme(
            colorScheme = SuyoriDarkColorScheme,
            typography = SuyoriTypography,
            shapes = SuyoriShapes,
            content = content,
        )
    }
}

fun watchStatusColor(status: WatchStatus): Color = when (status) {
    WatchStatus.WATCH_STATUS_WATCHING -> SuyoriPalette.StatusWatching
    WatchStatus.WATCH_STATUS_REWATCHING -> SuyoriPalette.StatusWatching
    WatchStatus.WATCH_STATUS_PAUSED -> SuyoriPalette.StatusPaused
    WatchStatus.WATCH_STATUS_COMPLETED -> SuyoriPalette.StatusCompleted
    WatchStatus.WATCH_STATUS_PLAN_TO_WATCH -> SuyoriPalette.StatusPlanToWatch
    WatchStatus.WATCH_STATUS_DROPPED -> SuyoriPalette.StatusDropped
    WatchStatus.WATCH_STATUS_UNSPECIFIED -> SuyoriPalette.TextDisabled
}
