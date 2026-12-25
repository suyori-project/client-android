package io.suyori.android.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.theme.BadgeStyle
import io.suyori.android.ui.theme.SuyoriBadges
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriSpacing
import io.suyori.android.ui.theme.suyoriFocusable
import io.suyori.android.ui.theme.suyoriRingFocus
import io.suyori.android.ui.theme.tabular

/** Single dominant high-contrast white CTA pill (`#F4F4F6` bg / `#09090B` ink). */
@Composable
fun PrimaryActionPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .height(46.dp)
            .suyoriFocusable(
                shape = CircleShape,
                scaleOnFocus = 1.04f,
                drawOutward = true,
            )
            .clip(CircleShape)
            .background(if (enabled) SuyoriPalette.PrimaryBg else SuyoriPalette.SurfaceInteractive)
            .semantics { role = Role.Button }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) SuyoriPalette.PrimaryFg else SuyoriPalette.TextDisabled,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.tabular(),
            color = if (enabled) SuyoriPalette.PrimaryFg else SuyoriPalette.TextDisabled,
            maxLines = 1,
        )
    }
}

/**
 * Compact split Play pill for `AUTO_PLAY` mode: primary half launches 1-click best-ranked
 * playback, trailing chevron opens the Versions selector.
 */
@Composable
fun SplitPrimaryPlayPill(
    label: String,
    icon: ImageVector,
    onPlayClick: () -> Unit,
    onVersionsClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val bg = if (enabled) SuyoriPalette.PrimaryBg else SuyoriPalette.SurfaceInteractive
    val leftShape = RoundedCornerShape(topStart = 23.dp, bottomStart = 23.dp, topEnd = 0.dp, bottomEnd = 0.dp)
    val rightShape = RoundedCornerShape(topStart = 0.dp, bottomStart = 0.dp, topEnd = 23.dp, bottomEnd = 23.dp)
    Row(
        modifier = Modifier.height(46.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = modifier
                .fillMaxHeight()
                .suyoriFocusable(
                    shape = leftShape,
                    scaleOnFocus = 1.03f,
                    drawOutward = true,
                )
                .clip(leftShape)
                .background(bg)
                .semantics { role = Role.Button }
                .clickable(enabled = enabled, onClick = onPlayClick)
                .padding(start = 20.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) SuyoriPalette.PrimaryFg else SuyoriPalette.TextDisabled,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = if (enabled) SuyoriPalette.PrimaryFg else SuyoriPalette.TextDisabled,
                maxLines = 1,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(1.dp)
                .background(bg),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(22.dp)
                    .background(SuyoriPalette.PrimaryFg.copy(alpha = 0.22f)),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(42.dp)
                .suyoriFocusable(
                    shape = rightShape,
                    scaleOnFocus = 1.03f,
                    drawOutward = true,
                )
                .clip(rightShape)
                .background(bg)
                .semantics { role = Role.Button }
                .clickable(enabled = enabled, onClick = onVersionsClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Choose version",
                tint = if (enabled) SuyoriPalette.PrimaryFg else SuyoriPalette.TextDisabled,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Translucent secondary action pill for Details, Change server, Cancel, etc. */
@Composable
fun SecondaryActionPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    containerColor: Color = SuyoriPalette.SecondaryBg,
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .suyoriRingFocus(shape = RoundedCornerShape(SuyoriRadii.Full))
            .clip(RoundedCornerShape(SuyoriRadii.Full))
            .background(if (enabled) containerColor else SuyoriPalette.SurfaceOverlay)
            .border(1.dp, SuyoriPalette.BorderSubtle, RoundedCornerShape(SuyoriRadii.Full))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) SuyoriPalette.SecondaryFg else SuyoriPalette.TextDisabled,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.tabular(),
            color = if (enabled) SuyoriPalette.SecondaryFg else SuyoriPalette.TextDisabled,
            maxLines = 1,
        )
    }
}

/** Circular 44dp frosted icon action button (Back, Versions, Info). */
@Composable
fun FrostedIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = SuyoriPalette.SurfaceFrosted,
    tint: Color = SuyoriPalette.TextPrimary,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .size(SuyoriSpacing.MinTouchTarget)
            .suyoriRingFocus(shape = CircleShape)
            .clip(CircleShape)
            .background(containerColor)
            .border(1.dp, SuyoriPalette.BorderSubtle, CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else SuyoriPalette.TextDisabled,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Compact high-contrast semantic pill badge (`>= 4.5:1`). */
@Composable
fun SemanticBadge(
    text: String,
    modifier: Modifier = Modifier,
    style: BadgeStyle = SuyoriBadges.Neutral,
    icon: ImageVector? = null,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(SuyoriRadii.Xs))
            .background(style.background)
            .border(1.dp, style.border, RoundedCornerShape(SuyoriRadii.Xs))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = style.foreground,
                modifier = Modifier.size(12.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold).tabular(),
            color = style.foreground,
            maxLines = 1,
        )
    }
}

/** Single compact filter pill with active state highlight and TV focus ring. */
@Composable
fun SuyoriFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentActive: Boolean = false,
) {
    val bg = when {
        selected && accentActive -> SuyoriPalette.AccentMuted
        selected -> SuyoriPalette.PrimaryBg
        else -> SuyoriPalette.SecondaryBg
    }
    val fg = when {
        selected && accentActive -> SuyoriPalette.AccentHover
        selected -> SuyoriPalette.PrimaryFg
        else -> SuyoriPalette.TextSecondary
    }
    val borderColor = when {
        selected && accentActive -> SuyoriPalette.Accent.copy(alpha = 0.45f)
        selected -> SuyoriPalette.PrimaryBg
        else -> SuyoriPalette.BorderSubtle
    }
    Box(
        modifier = modifier
            .height(34.dp)
            .suyoriRingFocus(shape = RoundedCornerShape(SuyoriRadii.Full))
            .clip(RoundedCornerShape(SuyoriRadii.Full))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(SuyoriRadii.Full))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.tabular(),
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
fun <T> FilterPillRow(
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
) {
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            SuyoriFilterChip(
                label = labelOf(item),
                selected = item == selected,
                onClick = { onSelect(item) },
            )
        }
    }
}

@Composable
fun SuyoriToastBanner(
    message: String?,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(SuyoriRadii.Full))
                .background(SuyoriPalette.SurfaceFrosted)
                .border(1.dp, SuyoriPalette.BorderDefault, RoundedCornerShape(SuyoriRadii.Full))
                .padding(horizontal = 18.dp, vertical = 10.dp),
        ) {
            Text(
                text = message.orEmpty(),
                style = MaterialTheme.typography.labelLarge,
                color = SuyoriPalette.TextPrimary,
            )
        }
    }
}
