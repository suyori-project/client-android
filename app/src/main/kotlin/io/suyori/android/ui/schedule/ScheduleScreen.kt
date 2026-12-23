package io.suyori.android.ui.schedule

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.ProfileViewCache
import io.suyori.android.ui.components.EmptyState
import io.suyori.android.ui.components.ErrorRetryState
import io.suyori.android.ui.components.FilterPillRow
import io.suyori.android.ui.components.FrostedIconButton
import io.suyori.android.ui.components.ScheduleLoadingSkeleton
import io.suyori.android.ui.components.SecondaryActionPill
import io.suyori.android.ui.components.SuyoriFilterChip
import io.suyori.android.ui.components.rememberDelayedLoading
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.tabular
import io.suyori.core.AiringScheduleEntry
import io.suyori.core.GetAiringScheduleRequest
import io.suyori.core.MediaDomain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

private val rangeFormatter = DateTimeFormatter.ofPattern("MMM d")

data class LocalAiringItem(
    val entry: AiringScheduleEntry,
    val localDate: LocalDate,
    val localTimeLabel: String,
    val airedAlready: Boolean,
)

private val SCHEDULE_DOMAINS: List<Pair<MediaDomain?, String>> = listOf(
    null to "All",
    MediaDomain.MEDIA_DOMAIN_ANIME to "Anime",
    MediaDomain.MEDIA_DOMAIN_SHOW to "Shows",
)

/**
 * Adaptive Airing Schedule screen:
 * - Phone: horizontal 7-day strip + vertical day agenda
 * - Tablet & Android TV: 7-column Dark Cinema week grid + 10-foot preview bar
 */
@Composable
fun ScheduleScreen(
    profile: ProfileSync,
    onOpenDetails: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewCache: ProfileViewCache? = null,
) {
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    var weekOffset by remember { mutableIntStateOf(0) }
    var selectedDomain by remember { mutableStateOf<MediaDomain?>(null) }
    var inLibraryOnly by remember { mutableStateOf(false) }
    var selectedDayIndex by remember { mutableIntStateOf(today.dayOfWeek.value - 1) }
    val weekStart = remember(today, weekOffset) {
        today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(weekOffset.toLong())
    }
    val weekDays = remember(weekStart) { (0..6).map { weekStart.plusDays(it.toLong()) } }
    val initialCached = remember(weekStart, selectedDomain, viewCache) {
        viewCache?.getScheduleWeek(weekStart, selectedDomain)
    }
    var entries by remember { mutableStateOf(initialCached.orEmpty()) }
    var loading by remember { mutableStateOf(initialCached == null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryToken by remember { mutableIntStateOf(0) }
    var requestGen by remember { mutableIntStateOf(0) }

    LaunchedEffect(weekStart, selectedDomain, retryToken) {
        val gen = ++requestGen
        val cachedWeek = viewCache?.getScheduleWeek(weekStart, selectedDomain)
        if (cachedWeek != null) {
            entries = cachedWeek
            loading = false
        } else {
            // Keep stale schedule entries visible during <150ms revalidation to avoid blanking flashes.
            loading = true
        }
        error = null
        try {
            val startInstant = weekStart.atStartOfDay(zone).toInstant()
            val endInstant = weekStart.plusDays(7).atStartOfDay(zone).toInstant()
            val resp = withContext(Dispatchers.IO) {
                profile.client.media.getAiringSchedule(
                    GetAiringScheduleRequest(
                        startAt = startInstant.toString(),
                        endAt = endInstant.toString(),
                        domain = selectedDomain,
                        profileId = profile.profileId,
                    ),
                )
            }
            if (gen != requestGen) return@LaunchedEffect
            viewCache?.putScheduleWeek(weekStart, selectedDomain, resp.entries)
            entries = resp.entries
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (gen == requestGen && (cachedWeek == null || entries.isEmpty())) {
                entries = emptyList()
                error = "Check your connection and try again."
            }
        } finally {
            if (gen == requestGen) loading = false
        }
    }

    val timeFormatter = remember { DateTimeFormatter.ofPattern("HH:mm") }
    val now = Instant.now()
    val itemsByDay = remember(entries, inLibraryOnly, zone) {
        entries
            .filter { !inLibraryOnly || it.media?.profileEntry != null }
            .mapNotNull { entry ->
                val rawTime = entry.episode?.airedAt ?: return@mapNotNull null
                val instant = runCatching { Instant.parse(rawTime) }.getOrNull() ?: return@mapNotNull null
                val zoned = instant.atZone(zone)
                LocalAiringItem(
                    entry = entry,
                    localDate = zoned.toLocalDate(),
                    localTimeLabel = zoned.format(timeFormatter),
                    airedAlready = instant.isBefore(now),
                )
            }
            .groupBy { it.localDate }
    }

    ScheduleScreenContent(
        weekStart = weekStart,
        weekDays = weekDays,
        today = today,
        selectedDomain = selectedDomain,
        inLibraryOnly = inLibraryOnly,
        selectedDayIndex = selectedDayIndex,
        itemsByDay = itemsByDay,
        loading = loading,
        error = error,
        onPrevWeek = { weekOffset-- },
        onToday = { weekOffset = 0; selectedDayIndex = today.dayOfWeek.value - 1 },
        onNextWeek = { weekOffset++ },
        onSelectDomain = { selectedDomain = it },
        onToggleInLibrary = { inLibraryOnly = !inLibraryOnly },
        onSelectDay = { selectedDayIndex = it },
        onRetry = { retryToken++ },
        onOpenDetails = onOpenDetails,
        modifier = modifier,
    )
}

@Composable
internal fun ScheduleScreenContent(
    weekStart: LocalDate,
    weekDays: List<LocalDate>,
    today: LocalDate,
    selectedDomain: MediaDomain?,
    inLibraryOnly: Boolean,
    selectedDayIndex: Int,
    itemsByDay: Map<LocalDate, List<LocalAiringItem>>,
    loading: Boolean,
    error: String?,
    onPrevWeek: () -> Unit,
    onToday: () -> Unit,
    onNextWeek: () -> Unit,
    onSelectDomain: (MediaDomain?) -> Unit,
    onToggleInLibrary: () -> Unit,
    onSelectDay: (Int) -> Unit,
    onRetry: () -> Unit,
    onOpenDetails: (String) -> Unit,
    modifier: Modifier = Modifier,
    initialFocusRequester: FocusRequester? = null,
) {
    val formFactor = LocalSuyoriFormFactor.current
    val horizontalPad = if (formFactor.isTv) 32.dp else 16.dp
    val showSkeleton = rememberDelayedLoading(loading && itemsByDay.isEmpty())
    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("Schedule", style = MaterialTheme.typography.headlineSmall, color = SuyoriPalette.TextPrimary)
                Text(
                    text = "${weekStart.format(rangeFormatter)} – ${weekStart.plusDays(6).format(rangeFormatter)}",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = SuyoriPalette.TextSecondary,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FrostedIconButton(
                    icon = Icons.Outlined.ChevronLeft,
                    contentDescription = "Previous week",
                    onClick = onPrevWeek,
                )
                SecondaryActionPill(
                    label = "Today",
                    onClick = onToday,
                )
                FrostedIconButton(
                    icon = Icons.Outlined.ChevronRight,
                    contentDescription = "Next week",
                    onClick = onNextWeek,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterPillRow(
                items = SCHEDULE_DOMAINS.map { it.first },
                selected = selectedDomain,
                labelOf = { dom -> SCHEDULE_DOMAINS.firstOrNull { it.first == dom }?.second ?: "All" },
                onSelect = onSelectDomain,
                contentPadding = PaddingValues(start = horizontalPad, end = 8.dp),
            )
            SuyoriFilterChip(
                label = "In library",
                selected = inLibraryOnly,
                accentActive = true,
                onClick = onToggleInLibrary,
            )
            Spacer(Modifier.weight(1f))
        }

        when {
            error != null -> ErrorRetryState(
                title = "Couldn't load the schedule",
                message = error,
                onRetry = onRetry,
            )
            showSkeleton && itemsByDay.isEmpty() -> ScheduleLoadingSkeleton(
                isCompactPhone = formFactor.isCompactPhone,
                horizontalPad = horizontalPad,
            )
            loading && itemsByDay.isEmpty() -> Box(Modifier.fillMaxSize())
            !loading && itemsByDay.isEmpty() -> EmptyState(
                icon = Icons.Outlined.CalendarMonth,
                title = if (inLibraryOnly) "Nothing airing from your library" else "No episodes scheduled",
                guidance = if (inLibraryOnly) {
                    "Try showing all titles or check another week."
                } else {
                    "Check the previous or next week for upcoming airings."
                },
            )
            formFactor.isCompactPhone -> ScheduleMobileAgenda(
                weekDays = weekDays,
                today = today,
                selectedDayIndex = selectedDayIndex,
                onSelectDay = onSelectDay,
                items = itemsByDay[weekDays[selectedDayIndex.coerceIn(0, 6)]].orEmpty(),
                onOpenDetails = onOpenDetails,
            )
            else -> ScheduleWeekGrid(
                weekDays = weekDays,
                today = today,
                itemsByDay = itemsByDay,
                onOpenDetails = onOpenDetails,
                initialFocusRequester = initialFocusRequester,
                modifier = Modifier.padding(horizontal = horizontalPad),
            )
        }
    }
}
