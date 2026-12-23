package io.suyori.core

/** Required path prefix for server-mediated playback and asset URLs (ADR-0011). */
const val RELAY_MEDIA_PREFIX: String = "/media/"

/** Thrown when a playback or asset URL violates the same-origin `/media/` relay contract. */
class InvalidMediaUrlException : IllegalArgumentException("Invalid server-mediated media URL")

/** Return true if [url] is a safe relative `/media/...` path on the server origin. */
fun isRelativeMediaPath(url: String): Boolean {
    if (!url.startsWith(RELAY_MEDIA_PREFIX) || hasUnsafeChars(url)) return false
    val path = url.substringBefore('?').substringBefore('#')
    return path.length > RELAY_MEDIA_PREFIX.length && hasSafePathSegments(path)
}

/** Extract the canonical `scheme://authority` origin from an http or https base URL. */
fun serverOrigin(baseUrl: String): String {
    val trimmed = baseUrl.trim()
    if (trimmed.isEmpty() || hasUnsafeChars(trimmed)) {
        throw IllegalArgumentException("Expected an http or https server origin")
    }
    val (scheme, rest) = splitSchemeAndRest(trimmed)
        ?: throw IllegalArgumentException("Expected an http or https server origin")
    val (authority, tail) = splitAuthorityAndTail(rest)
    if (authority.isEmpty() || '@' in authority || '?' in tail || '#' in tail || !hasValidHost(authority)) {
        throw IllegalArgumentException("Expected an http or https server origin")
    }
    return "$scheme://$authority"
}

/**
 * Resolve a server-mediated `/media/...` URL against [serverBaseUrl].
 *
 * Accepts relative `/media/...` paths and absolute same-origin `http`/`https` `/media/...` URLs.
 * Rejects cross-origin URLs, non-`/media/` paths, protocol-relative URLs, path traversal,
 * backslashes, whitespace, and control characters without echoing the raw URL.
 */
fun resolveMediaUrl(serverBaseUrl: String, url: String): String {
    val origin = serverOrigin(serverBaseUrl)
    if (url.isEmpty() || hasUnsafeChars(url) || url.startsWith("//")) {
        throw InvalidMediaUrlException()
    }
    if (url.startsWith('/')) {
        if (!isRelativeMediaPath(url)) throw InvalidMediaUrlException()
        return "$origin$url"
    }
    val (scheme, rest) = splitSchemeAndRest(url) ?: throw InvalidMediaUrlException()
    val (authority, pathAndQuery) = splitAuthorityAndTail(rest)
    if ('@' in authority || !isRelativeMediaPath(pathAndQuery) || !sameOrigin(origin, scheme, authority)) {
        throw InvalidMediaUrlException()
    }
    return "$scheme://$authority$pathAndQuery"
}

/** Atomically resolve every stream, subtitle, font, and trickplay URL inside [response]. */
fun resolvePlaybackMediaUrls(serverBaseUrl: String, response: ResolvePlaybackResponse): ResolvePlaybackResponse {
    val resolvedStream = response.primaryStream?.let { stream ->
        stream.copy(streamUrl = resolveMediaUrl(serverBaseUrl, stream.streamUrl))
    }
    val resolvedFonts = response.fontUrls.map { resolveMediaUrl(serverBaseUrl, it) }
    val resolvedSubtitles = response.subtitles.map { track ->
        track.copy(
            url = track.url?.let { resolveMediaUrl(serverBaseUrl, it) },
            fontUrls = track.fontUrls.map { resolveMediaUrl(serverBaseUrl, it) },
        )
    }
    val resolvedTrickplay = response.trickplay?.let { tp ->
        tp.copy(
            spriteUrls = tp.spriteUrls.map { resolveMediaUrl(serverBaseUrl, it) },
            vttUrl = tp.vttUrl?.let { resolveMediaUrl(serverBaseUrl, it) },
        )
    }
    return response.copy(
        primaryStream = resolvedStream,
        fontUrls = resolvedFonts,
        subtitles = resolvedSubtitles,
        trickplay = resolvedTrickplay,
    )
}

private fun hasUnsafeChars(value: String): Boolean =
    value.any { it.isWhitespace() || it.isISOControl() || it == '\\' }

private fun hasSafePathSegments(path: String): Boolean {
    val lower = path.lowercase()
    if ("%2e" in lower || "%2f" in lower || "%5c" in lower) return false
    return path.split('/').none { it == "." || it == ".." }
}

private fun splitSchemeAndRest(url: String): Pair<String, String>? {
    val sep = url.indexOf("://")
    if (sep <= 0) return null
    val scheme = when (url.substring(0, sep).lowercase()) {
        "https" -> "https"
        "http" -> "http"
        else -> return null
    }
    return scheme to url.substring(sep + 3)
}

private fun splitAuthorityAndTail(rest: String): Pair<String, String> {
    val idx = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }
    return if (idx >= 0) rest.substring(0, idx) to rest.substring(idx) else rest to ""
}

private fun hasValidHost(authority: String): Boolean {
    if (authority.startsWith('[')) {
        val close = authority.indexOf(']')
        if (close <= 1) return false
        val rest = authority.substring(close + 1)
        return rest.isEmpty() || (rest.startsWith(':') && rest.length > 1 && rest.substring(1).all { it.isDigit() })
    }
    val colon = authority.indexOf(':')
    return if (colon >= 0) {
        val host = authority.substring(0, colon)
        val port = authority.substring(colon + 1)
        host.isNotEmpty() && port.isNotEmpty() && port.all { it.isDigit() }
    } else {
        authority.isNotEmpty()
    }
}

private fun sameOrigin(expectedOrigin: String, scheme: String, authority: String): Boolean {
    val (expectedScheme, expectedAuthority) = splitSchemeAndRest(expectedOrigin) ?: return false
    return expectedScheme == scheme &&
        normalizeAuthority(expectedScheme, expectedAuthority)
            .equals(normalizeAuthority(scheme, authority), ignoreCase = true)
}

private fun normalizeAuthority(scheme: String, authority: String): String {
    val defaultPort = if (scheme == "https") ":443" else ":80"
    return if (authority.endsWith(defaultPort)) authority.dropLast(defaultPort.length) else authority
}
