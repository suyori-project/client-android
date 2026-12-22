package io.suyori.android.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.suyori.android.ui.components.SuyoriBrandMark
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriSpacing
import io.suyori.android.ui.theme.suyoriRingFocus

/**
 * Adaptive navigation shell:
 * - Phone / Medium Tablet: floating frosted 56dp bottom pill (max 5 targets, hidden on Title Details)
 * - Expanded Tablet / Android TV: slim 60dp left icon rail with non-reflowing focus-expand label overlay
 */
@Composable
fun AdaptiveShell(
    activeDestination: TopDestination,
    hideMobileBottomBar: Boolean,
    onSelect: (TopDestination) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val formFactor = LocalSuyoriFormFactor.current
    if (formFactor.usesLeftRail) {
        Box(modifier = modifier.fillMaxSize().background(SuyoriPalette.CanvasBase)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = SuyoriSpacing.RailWidth),
            ) {
                content()
            }
            LeftIconRail(
                active = activeDestination,
                onSelect = onSelect,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .zIndex(10f),
            )
        }
    } else {
        Box(modifier = modifier.fillMaxSize().background(SuyoriPalette.CanvasBase)) {
            content()
            if (!hideMobileBottomBar) {
                FloatingBottomPill(
                    active = activeDestination,
                    onSelect = onSelect,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(
                            horizontal = SuyoriSpacing.MobileBottomBarMargin,
                            vertical = SuyoriSpacing.MobileBottomBarMargin,
                        )
                        .zIndex(10f),
                )
            }
        }
    }
}

@Composable
private fun FloatingBottomPill(
    active: TopDestination,
    onSelect: (TopDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val effectiveActive = when (active) {
        TopDestination.ANIME, TopDestination.SHOWS, TopDestination.MOVIES -> TopDestination.HOME
        else -> active
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(SuyoriSpacing.MobileBottomBarHeight)
            .clip(RoundedCornerShape(SuyoriRadii.Full))
            .background(SuyoriPalette.SurfaceFrosted)
            .border(1.dp, SuyoriPalette.BorderSubtle, RoundedCornerShape(SuyoriRadii.Full))
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TopDestination.MOBILE_DESTINATIONS.forEach { dest ->
            val selected = dest == effectiveActive
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(44.dp)
                    .suyoriRingFocus(shape = RoundedCornerShape(SuyoriRadii.Full))
                    .clip(RoundedCornerShape(SuyoriRadii.Full))
                    .background(if (selected) SuyoriPalette.SecondaryBg else SuyoriPalette.CanvasBase.copy(alpha = 0f))
                    .clickable { onSelect(dest) }
                    .semantics { contentDescription = dest.label },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = dest.icon,
                    contentDescription = dest.label,
                    tint = if (selected) SuyoriPalette.TextPrimary else SuyoriPalette.TextTertiary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun LeftIconRail(
    active: TopDestination,
    onSelect: (TopDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxHeight()) {
        // Non-reflowing translucent label overlay shown only while the rail holds focus.
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .width(SuyoriSpacing.RailExpandedWidth)
                    .fillMaxHeight()
                    .background(SuyoriPalette.RailOverlay)
                    .border(1.dp, SuyoriPalette.BorderSubtle),
            )
        }

        Column(
            modifier = Modifier
                .width(if (expanded) SuyoriSpacing.RailExpandedWidth else SuyoriSpacing.RailWidth)
                .fillMaxHeight()
                .background(if (expanded) SuyoriPalette.Transparent else SuyoriPalette.CanvasSubtle)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(vertical = 20.dp, horizontal = 8.dp)
                .onFocusChanged { expanded = it.hasFocus }
                .focusRestorer(),
            horizontalAlignment = if (expanded) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                SuyoriBrandMark(size = 28.dp)
                if (expanded) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Suyori",
                        style = MaterialTheme.typography.titleMedium,
                        color = SuyoriPalette.TextPrimary,
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TopDestination.RAIL_PRIMARY_DESTINATIONS.forEach { dest ->
                    RailItem(
                        destination = dest,
                        selected = dest == active,
                        expanded = expanded,
                        onClick = { onSelect(dest) },
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            RailItem(
                destination = TopDestination.PROFILE,
                selected = active == TopDestination.PROFILE,
                expanded = expanded,
                onClick = { onSelect(TopDestination.PROFILE) },
            )
        }
    }
}

@Composable
private fun RailItem(
    destination: TopDestination,
    selected: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val shape = if (expanded) RoundedCornerShape(SuyoriRadii.Lg) else CircleShape
    Row(
        modifier = Modifier
            .then(if (expanded) Modifier.fillMaxWidth() else Modifier.size(44.dp))
            .height(44.dp)
            .suyoriRingFocus(shape = shape, scaleOnFocus = 1.03f)
            .clip(shape)
            .background(if (selected) SuyoriPalette.SecondaryBg else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = if (expanded) 12.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
    ) {
        Icon(
            imageVector = destination.icon,
            contentDescription = destination.label,
            tint = if (selected) SuyoriPalette.TextPrimary else SuyoriPalette.TextTertiary,
            modifier = Modifier.size(21.dp),
        )
        if (expanded) {
            Spacer(Modifier.width(12.dp))
            Text(
                text = destination.label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) SuyoriPalette.TextPrimary else SuyoriPalette.TextSecondary,
                maxLines = 1,
            )
        }
    }
}
