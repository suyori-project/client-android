package io.suyori.android.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.ui.graphics.vector.ImageVector

enum class TopDestination(
    val label: String,
    val icon: ImageVector,
    val placement: String? = null,
) {
    HOME("Home", Icons.Outlined.Home, "home"),
    ANIME("Anime", Icons.Outlined.LiveTv, "anime_home"),
    SHOWS("Shows", Icons.Outlined.Tv, "shows_home"),
    MOVIES("Movies", Icons.Outlined.Movie, "movies_home"),
    CALENDAR("Calendar", Icons.Outlined.CalendarMonth),
    LIBRARY("Library", Icons.Outlined.Bookmarks),
    SEARCH("Search", Icons.Outlined.Search),
    PROFILE("Profile", Icons.Outlined.Person),
    ;

    companion object {
        val MOBILE_DESTINATIONS: List<TopDestination> = listOf(HOME, CALENDAR, SEARCH, LIBRARY, PROFILE)
        val RAIL_PRIMARY_DESTINATIONS: List<TopDestination> = listOf(HOME, ANIME, SHOWS, MOVIES, CALENDAR, LIBRARY, SEARCH)
    }
}

sealed interface AppRoute {
    data class Tab(val destination: TopDestination) : AppRoute
    data class TitleDetails(val canonicalMediaId: String) : AppRoute
}
