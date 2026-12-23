package io.suyori.android.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.suyori.android.session.ProfileSync
import io.suyori.android.ui.components.EmptyState
import io.suyori.android.ui.components.ErrorRetryState
import io.suyori.android.ui.components.FilterPillRow
import io.suyori.android.ui.components.PosterCard
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriSpacing
import io.suyori.core.CanonicalMedia
import io.suyori.core.MediaDomain
import io.suyori.core.PageRequest
import io.suyori.core.SearchMediaRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val SEARCH_DOMAINS: List<Pair<MediaDomain?, String>> = listOf(
    null to "All",
    MediaDomain.MEDIA_DOMAIN_ANIME to "Anime",
    MediaDomain.MEDIA_DOMAIN_SHOW to "Shows",
    MediaDomain.MEDIA_DOMAIN_MOVIE to "Movies",
)

@Composable
fun SearchScreen(
    profile: ProfileSync,
    onOpenDetails: (CanonicalMedia) -> Unit,
    modifier: Modifier = Modifier,
) {
    val formFactor = LocalSuyoriFormFactor.current
    var query by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf<MediaDomain?>(null) }
    var results by remember { mutableStateOf<List<CanonicalMedia>>(emptyList()) }
    var searched by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryToken by remember { mutableIntStateOf(0) }

    LaunchedEffect(query, domain, retryToken) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            results = emptyList()
            searched = false
            error = null
            return@LaunchedEffect
        }
        delay(280)
        error = null
        try {
            val resp = withContext(Dispatchers.IO) {
                profile.client.media.searchMedia(
                    SearchMediaRequest(
                        profileId = profile.profileId,
                        domain = domain,
                        query = trimmed,
                        page = PageRequest(pageSize = 36),
                    ),
                )
            }
            results = resp.items
            searched = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = "Check your connection and try again."
        }
    }

    val columns = when (formFactor) {
        SuyoriFormFactor.PhoneCompact -> 3
        SuyoriFormFactor.TabletMedium -> 4
        SuyoriFormFactor.TabletExpanded -> 6
        SuyoriFormFactor.Tv -> 6
    }
    val horizontalPad = if (formFactor.isTv) 32.dp else 16.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("Search anime, shows, and movies…") },
            leadingIcon = {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = SuyoriPalette.TextTertiary)
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Clear search", tint = SuyoriPalette.TextSecondary)
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { retryToken++ }),
            shape = RoundedCornerShape(SuyoriRadii.Lg),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = SuyoriPalette.SurfaceOverlay,
                unfocusedContainerColor = SuyoriPalette.SurfaceOverlay,
                focusedBorderColor = SuyoriPalette.TextPrimary,
                unfocusedBorderColor = SuyoriPalette.BorderDefault,
                focusedTextColor = SuyoriPalette.TextPrimary,
                unfocusedTextColor = SuyoriPalette.TextPrimary,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPad),
        )

        FilterPillRow(
            items = SEARCH_DOMAINS.map { it.first },
            selected = domain,
            labelOf = { dom -> SEARCH_DOMAINS.firstOrNull { it.first == dom }?.second ?: "All" },
            onSelect = { domain = it },
            contentPadding = PaddingValues(horizontal = horizontalPad),
        )

        when {
            error != null -> ErrorRetryState(
                title = "Couldn't complete search",
                message = error.orEmpty(),
                onRetry = { retryToken++ },
            )
            query.isBlank() -> EmptyState(
                icon = Icons.Outlined.Search,
                title = "Find something to watch",
                guidance = "Search across anime, shows, and movies.",
            )
            searched && results.isEmpty() -> EmptyState(
                icon = Icons.Outlined.Search,
                title = "No matches found",
                guidance = "Try a different title or switch to All.",
            )
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(if (formFactor.isTv) 18.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(if (formFactor.isTv) 20.dp else 16.dp),
                contentPadding = PaddingValues(
                    start = horizontalPad,
                    end = horizontalPad,
                    top = 6.dp,
                    bottom = if (formFactor.usesLeftRail) 40.dp else SuyoriSpacing.BottomScrollPaddingMobile,
                ),
            ) {
                items(results, key = { it.ref?.canonicalId ?: it.primaryTitle() }) { media ->
                    PosterCard(
                        media = media,
                        onClick = { onOpenDetails(media) },
                        showScoreBadge = true,
                    )
                }
            }
        }
    }
}
