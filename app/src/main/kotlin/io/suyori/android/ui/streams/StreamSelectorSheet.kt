package io.suyori.android.ui.streams

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.suyori.android.ui.components.EmptyState
import io.suyori.android.ui.components.FilterPillRow
import io.suyori.android.ui.components.FrostedIconButton
import io.suyori.android.ui.components.SecondaryActionPill
import io.suyori.android.ui.components.rememberDelayedLoading
import io.suyori.android.ui.components.rememberSkeletonColor
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.suyoriRingFocus
import io.suyori.android.ui.theme.tabular
import io.suyori.core.CacheProgress
import io.suyori.core.RankedStreamOption

/**
 * Translucent Stream Version Selector:
 * - Phone: tall ModalBottomSheet
 * - Tablet & Android TV: centered floating modal (`920dp` on TV) with focus landing directly on Row #1
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamSelectorSheet(
    title: String,
    subtitle: String?,
    options: List<RankedStreamOption>,
    loading: Boolean,
    activeOptionId: String?,
    savedPositionSeconds: Double,
    acquiringOptionId: String?,
    acquiringProgress: CacheProgress?,
    onSelectOption: (RankedStreamOption, resumeFromSaved: Boolean) -> Unit,
    onCancelAcquire: () -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    val formFactor = LocalSuyoriFormFactor.current
    val content: @Composable () -> Unit = {
        StreamSelectorContent(
            title = title,
            subtitle = subtitle,
            options = options,
            loading = loading,
            activeOptionId = activeOptionId,
            savedPositionSeconds = savedPositionSeconds,
            acquiringOptionId = acquiringOptionId,
            acquiringProgress = acquiringProgress,
            onSelectOption = onSelectOption,
            onCancelAcquire = onCancelAcquire,
            onRefresh = onRefresh,
            onDismiss = onDismiss,
        )
    }

    if (formFactor.isCompactPhone) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            containerColor = SuyoriPalette.SurfaceFrostedModal,
            contentColor = SuyoriPalette.TextPrimary,
            shape = RoundedCornerShape(topStart = SuyoriRadii.SheetTop, topEnd = SuyoriRadii.SheetTop),
        ) {
            Box(modifier = Modifier.heightIn(max = 680.dp)) { content() }
        }
    } else {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(SuyoriPalette.ModalBackdrop)
                    .pointerInput(Unit) { detectTapGestures { onDismiss() } },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(if (formFactor.isTv) 920.dp else 720.dp)
                        .fillMaxHeight(0.84f)
                        .clip(RoundedCornerShape(SuyoriRadii.Xl))
                        .background(SuyoriPalette.SurfaceFrostedModal)
                        .border(1.dp, SuyoriPalette.BorderDefault, RoundedCornerShape(SuyoriRadii.Xl))
                        .pointerInput(Unit) { detectTapGestures {} },
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
internal fun StreamSelectorContent(
    title: String,
    subtitle: String?,
    options: List<RankedStreamOption>,
    loading: Boolean,
    activeOptionId: String?,
    savedPositionSeconds: Double,
    acquiringOptionId: String?,
    acquiringProgress: CacheProgress?,
    onSelectOption: (RankedStreamOption, Boolean) -> Unit,
    onCancelAcquire: () -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
    initialFocusRequester: FocusRequester? = null,
) {
    val visible = remember(options) { StreamFilterLogic.visibleOptions(options) }
    val filters = remember(visible) { StreamFilterLogic.availableFilters(visible) }
    var selectedFilter by remember(filters) { mutableStateOf(StreamQuickFilter.ALL) }
    var resumeFromSaved by remember(savedPositionSeconds) { mutableStateOf(savedPositionSeconds > 10.0) }
    val filtered = remember(visible, selectedFilter) { StreamFilterLogic.apply(visible, selectedFilter) }
    val firstRowFocus = initialFocusRequester ?: remember { FocusRequester() }
    val showSkeleton = rememberDelayedLoading(loading)

    LaunchedEffect(loading, filtered.size) {
        if (!loading && filtered.isNotEmpty()) {
            runCatching { firstRowFocus.requestFocus() }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Crisp sticky frosted header — zero clipped header artwork seam, generous spacing.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(SuyoriPalette.StickyHeaderBg)
                .testTag("versions-header"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("versions-title"),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = SuyoriPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val countLabel = if (loading) "Finding streams…" else "${visible.size} ${if (visible.size == 1) "version" else "versions"}"
                    val meta = listOfNotNull(subtitle?.takeIf { it.isNotBlank() }, countLabel).joinToString(" · ")
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = SuyoriPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FrostedIconButton(
                        icon = Icons.Outlined.Refresh,
                        contentDescription = "Refresh streams",
                        onClick = onRefresh,
                        modifier = Modifier.testTag("versions-refresh"),
                    )
                    FrostedIconButton(
                        icon = Icons.Outlined.Close,
                        contentDescription = "Close",
                        onClick = onDismiss,
                        modifier = Modifier.testTag("versions-close"),
                    )
                }
            }
            HorizontalDivider(color = SuyoriPalette.BorderSubtle)
        }

        if (savedPositionSeconds > 10.0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(SuyoriRadii.Full))
                    .background(SuyoriPalette.SurfaceOverlay)
                    .padding(4.dp),
            ) {
                SegmentedResumeTab(
                    label = "Resume from ${formatResumeClock(savedPositionSeconds)}",
                    selected = resumeFromSaved,
                    onClick = { resumeFromSaved = true },
                    modifier = Modifier.weight(1f),
                )
                SegmentedResumeTab(
                    label = "From the start",
                    selected = !resumeFromSaved,
                    onClick = { resumeFromSaved = false },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (filters.size > 1) {
            FilterPillRow(
                items = filters,
                selected = selectedFilter,
                labelOf = { it.label },
                onSelect = { selectedFilter = it },
                contentPadding = PaddingValues(horizontal = 20.dp),
            )
        }

        when {
            showSkeleton -> {
                val skeletonColor = rememberSkeletonColor()
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    repeat(4) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                                .clip(RoundedCornerShape(SuyoriRadii.Lg))
                                .background(skeletonColor),
                        )
                    }
                }
            }
            loading -> Box(modifier = Modifier.fillMaxWidth().height(100.dp))
            visible.isEmpty() -> EmptyState(
                icon = Icons.Outlined.Refresh,
                title = "No compatible streams found",
                guidance = "Try refreshing to check for updated releases.",
                actionLabel = "Refresh",
                onAction = onRefresh,
            )
            filtered.isEmpty() -> Column(
                modifier = Modifier.fillMaxWidth().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("No versions match those filters.", style = MaterialTheme.typography.bodyMedium, color = SuyoriPalette.TextSecondary)
                SecondaryActionPill(label = "Clear filters", onClick = { selectedFilter = StreamQuickFilter.ALL })
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(filtered, key = { _, opt -> opt.optionId }) { index, option ->
                    StreamOptionRow(
                        option = option,
                        isActive = option.optionId == activeOptionId,
                        acquiringProgress = if (option.optionId == acquiringOptionId) acquiringProgress else null,
                        onSelect = { onSelectOption(option, resumeFromSaved) },
                        onCancelAcquire = if (option.optionId == acquiringOptionId) onCancelAcquire else null,
                        focusRequester = if (index == 0) firstRowFocus else null,
                    )
                }
            }
        }
    }
}

@Composable
private fun SegmentedResumeTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .suyoriRingFocus(shape = RoundedCornerShape(SuyoriRadii.Full))
            .clip(RoundedCornerShape(SuyoriRadii.Full))
            .background(if (selected) SuyoriPalette.PrimaryBg else SuyoriPalette.SurfaceOverlay)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.tabular(),
            color = if (selected) SuyoriPalette.PrimaryFg else SuyoriPalette.TextSecondary,
            maxLines = 1,
        )
    }
}

private fun formatResumeClock(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
