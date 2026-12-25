package io.suyori.android.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import io.suyori.core.FetchSubtitleRequest
import io.suyori.core.MediaStreamDescriptor
import io.suyori.core.SubtitleTrack
import io.suyori.core.SuyoriConnectClient
import io.suyori.core.isRelativeMediaPath
import io.suyori.core.resolveMediaUrl
import io.suyori.core.serverOrigin
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.Base64

private const val CAPTION_SCHEME = "suyori-caption"
private const val MAX_CAPTION_BYTES = 16 * 1024 * 1024
private val reservedHeaders = setOf(
    "host", "connection", "content-length", "transfer-encoding", "range",
    "accept-encoding", "proxy-authorization", "upgrade",
)

/** Enforce same-origin `/media/` delivery and scope source-provided headers to the initial stream URL only. */
private fun streamClient(serverBaseUrl: String, streamUrl: String, headers: Map<String, String>): OkHttpClient {
    val allowedOrigin = serverOrigin(serverBaseUrl)
    val initialStreamUrl = streamUrl.toHttpUrl()
    require(headers.keys.none { it.lowercase() in reservedHeaders }) { "Unsupported stream headers" }
    return OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            val host = if (':' in request.url.host) "[${request.url.host}]" else request.url.host
            val reqOrigin = "${request.url.scheme}://$host${
                if (request.url.port == okhttp3.HttpUrl.defaultPort(request.url.scheme)) "" else ":${request.url.port}"
            }"
            val reqPath = request.url.encodedPath + (request.url.encodedQuery?.let { "?$it" }.orEmpty())
            if (!reqOrigin.equals(allowedOrigin, ignoreCase = true) || !isRelativeMediaPath(reqPath)) {
                throw IOException("Blocked non-relay media request")
            }
            val next = request.newBuilder()
            headers.forEach { (name, value) ->
                if (request.url == initialStreamUrl) next.header(name, value) else next.removeHeader(name)
            }
            chain.proceed(next.build())
        }.build()
}

@OptIn(UnstableApi::class)
internal fun streamMimeType(container: String, streamUrl: String): String? {
    if (container.equals("hls", ignoreCase = true)) return MimeTypes.APPLICATION_M3U8
    val path = streamUrl.substringBefore('?').substringBefore('#')
    if (path.endsWith(".m3u8", ignoreCase = true)) return MimeTypes.APPLICATION_M3U8
    return null
}

private fun subtitleMime(format: String) = when (format.lowercase()) {
    "ass", "ssa" -> MimeTypes.TEXT_SSA
    "srt", "subrip" -> MimeTypes.APPLICATION_SUBRIP
    "vtt", "webvtt" -> MimeTypes.TEXT_VTT
    else -> null
}

/** Signed sidecars use their actual URL. Opaque references resolve via authenticated Connect RPC on the loader thread. */
@OptIn(UnstableApi::class)
internal class PlaybackMedia(
    stream: MediaStreamDescriptor,
    subtitles: List<SubtitleTrack>,
    private val client: SuyoriConnectClient,
    private val profileId: String,
) {
    private val streamUrl = resolveMediaUrl(client.endpoint, stream.streamUrl)
    private val http = OkHttpDataSource.Factory(streamClient(client.endpoint, streamUrl, stream.requiredHeaders))
    private val references = mutableMapOf<Uri, SubtitleTrack>()

    val sourceFactory = DefaultMediaSourceFactory(DataSource.Factory {
        CaptionDataSource(http, ::loadCaption)
    })

    val item: MediaItem = MediaItem.Builder()
        .setUri(streamUrl.toUri())
        .setMediaId(stream.sessionId)
        .apply { streamMimeType(stream.container, streamUrl)?.let(::setMimeType) }
        .setSubtitleConfigurations(subtitles.mapIndexedNotNull(::caption))
        .build()

    private fun caption(index: Int, track: SubtitleTrack): MediaItem.SubtitleConfiguration? {
        val mime = subtitleMime(track.format) ?: return null
        val uri = when {
            !track.url.isNullOrBlank() -> runCatching { resolveMediaUrl(client.endpoint, track.url.orEmpty()).toUri() }
                .getOrNull() ?: return null
            track.trackId.isNotBlank() -> "$CAPTION_SCHEME://local/$index".toUri()
                .also { references[it] = track }
            else -> return null
        }
        return MediaItem.SubtitleConfiguration.Builder(uri)
            .setId(track.trackId.ifBlank { "external-$index" })
            .setMimeType(mime)
            .setLabel(track.label.ifBlank { track.language })
            .setLanguage(track.language)
            .setSelectionFlags(
                when {
                    track.forced -> C.SELECTION_FLAG_FORCED
                    index == 0 -> C.SELECTION_FLAG_DEFAULT
                    else -> 0
                },
            )
            .build()
    }

    private fun loadCaption(uri: Uri): ByteArray {
        val ref = references[uri] ?: throw IOException("Unknown subtitle")
        try {
            val subtitle = client.playback.fetchSubtitle(FetchSubtitleRequest(profileId, ref.sourcePluginId, ref.trackId))
            require(subtitle.format.isBlank() || subtitleMime(subtitle.format) == subtitleMime(ref.format))
            require(subtitle.payload.length <= ((MAX_CAPTION_BYTES + 2) / 3) * 4)
            return Base64.getDecoder().decode(subtitle.payload).also {
                require(it.isNotEmpty() && it.size <= MAX_CAPTION_BYTES)
            }
        } catch (_: Exception) {
            throw IOException("Subtitle unavailable")
        }
    }
}

@OptIn(UnstableApi::class)
private class CaptionDataSource(
    private val http: DataSource.Factory,
    private val fetch: (Uri) -> ByteArray,
) : DataSource {
    private var delegate: DataSource? = null
    private val listeners = mutableListOf<TransferListener>()

    override fun addTransferListener(listener: TransferListener) {
        listeners += listener
        delegate?.addTransferListener(listener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val source = when (dataSpec.uri.scheme) {
            CAPTION_SCHEME -> ByteArrayDataSource(fetch(dataSpec.uri))
            "https", "http" -> http.createDataSource()
            else -> throw IOException("Unsupported stream scheme")
        }
        delegate = source
        listeners.forEach(source::addTransferListener)
        return source.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        requireNotNull(delegate).read(buffer, offset, length)

    override fun getUri() = delegate?.uri

    override fun getResponseHeaders() = delegate?.responseHeaders.orEmpty()

    override fun close() {
        val current = delegate
        delegate = null
        current?.close()
    }
}
