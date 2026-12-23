package io.suyori.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Static provider-agnosticism guard for production Kotlin sources across all modules.
 *
 * Ensures non-test code never hardcodes concrete provider names, external API domains,
 * plugin ID prefixes, or direct-redirect assumptions.
 */
class ProviderAgnosticismTest {
    private val forbiddenTokens = listOf(
        "anilist",
        "anidb",
        "myanimelist",
        "tmdb",
        "thetvdb",
        "tvdb",
        "kitsu",
        "trakt",
        "simkl",
        "opensubtitles",
        "prowlarr",
        "jackett",
        "torznab",
        "newznab",
        "animetosho",
        "aniskip",
        "introdb",
        "webdav",
        "discord",
        "mal_id",
        "tmdb_id",
        "tvdb_id",
        "imdb_id",
        "anilist_id",
        "anidb_id",
        "storage_local",
        "source_nntp",
        "source_http",
        "metadata_anilist",
        "metadata_anidb",
        "metadata_tmdb",
        "library_anilist",
        "library_trakt",
        "api.themoviedb.org",
        "graphql.anilist.co",
        "api.anidb.net",
        "api.myanimelist.net",
        "api.trakt.tv",
        "api.simkl.com",
        "api.opensubtitles.com",
        "api.thetvdb.com",
        "supports_direct_redirect(true)",
        "supportsdirectredirect = true",
    )

    private val forbiddenPluginIdPrefixes = listOf(
        "metadata_",
        "library_",
        "indexer_",
        "source_",
        "storage_",
        "subtitles_",
        "enrichment_",
        "presence_",
        "recommendations_",
    )

    private val allowedNonPluginIds = setOf(
        "source_plugin_id",
        "source_tier",
        "presence_plugin_id",
        "library_entry",
        "library_update",
        "metadata_provider",
    )

    private val stringLiteral = Regex("\"((?:\\\\.|[^\"\\\\])*)\"")

    private fun scanContent(label: String, content: String): List<String> {
        val violations = mutableListOf<String>()
        content.lineSequence().forEachIndexed { idx, line ->
            val lineNo = idx + 1
            val lower = line.lowercase()
            for (token in forbiddenTokens) {
                if (token in lower) {
                    violations += "$label:$lineNo: forbidden provider/redirect token '$token'"
                }
            }
            for (match in stringLiteral.findAll(line)) {
                val literal = match.groupValues[1]
                if (literal !in allowedNonPluginIds &&
                    forbiddenPluginIdPrefixes.any { literal.startsWith(it) }
                ) {
                    violations += "$label:$lineNo: hardcoded plugin ID literal '$literal'"
                }
            }
        }
        return violations
    }

    private fun findRepoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).canonicalFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        error("Could not locate repository root from ${System.getProperty("user.dir")}")
    }

    @Test
    fun productionSourcesAreProviderAgnostic() {
        val root = findRepoRoot()
        val files = listOf("core-client/src/main", "bridge/src/main", "app/src/main")
            .map { File(root, it) }
            .filter { it.isDirectory }
            .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "kts", "java") }.toList() }
            .sortedBy { it.path }

        assertTrue(files.isNotEmpty(), "Expected production Kotlin/Java source files")
        val violations = files.flatMap { file ->
            scanContent(file.relativeTo(root).path, file.readText())
        }
        assertTrue(
            violations.isEmpty(),
            "Provider-agnosticism violations detected:\n${violations.joinToString("\n")}",
        )
    }

    @Test
    fun scannerRejectsHardcodedProvidersAndDirectRedirect() {
        val sample = """
            val id = "source_custom"
            val caps = ClientCapabilities("c", "android", "media3", supportsDirectRedirect = true)
            val url = "https://api.themoviedb.org/3"
        """.trimIndent()
        val violations = scanContent("fixture.kt", sample)
        assertEquals(3, violations.size, "Unexpected violations: $violations")
    }
}
