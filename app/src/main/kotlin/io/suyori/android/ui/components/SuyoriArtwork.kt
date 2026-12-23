package io.suyori.android.ui.components

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.SubcomposeAsyncImage
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import io.suyori.android.ui.theme.SuyoriMotion
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.core.MediaDomain
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Isolated unauthenticated Coil 3 ImageLoader with bounded memory (20% heap) and disk (128 MiB) caches.
 * Never attaches Suyori session bearer tokens to third-party artwork requests.
 */
object SuyoriImageLoader {
    @Volatile private var instance: ImageLoader? = null

    fun get(context: Context): ImageLoader {
        instance?.let { return it }
        return synchronized(this) {
            instance ?: build(context.applicationContext).also { instance = it }
        }
    }

    private fun build(context: Context): ImageLoader {
        val http = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { http }))
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(context.cacheDir, "suyori_artwork").toOkioPath())
                    .maxSizeBytes(128L * 1024L * 1024L)
                    .build()
            }
            .build()
    }
}

/** Bounded memory set so already-loaded artwork renders immediately without re-fading on back-nav. */
private object LoadedArtworkMemory {
    private val seen = object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 256
    }

    @Synchronized fun contains(url: String): Boolean = seen.containsKey(url)
    @Synchronized fun markLoaded(url: String) { seen[url] = true }
}

/** Artwork primitive rendering remote images with clean neutral vector fallback per media domain. */
@Composable
fun SuyoriArtwork(
    url: String?,
    contentDescription: String?,
    domain: MediaDomain = MediaDomain.MEDIA_DOMAIN_UNSPECIFIED,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(SuyoriRadii.Md),
    contentScale: ContentScale = ContentScale.Crop,
    iconSize: Dp = 24.dp,
    alpha: Float = 1f,
) {
    val cleanUrl = url?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://127.0.0.1") }
    Box(
        modifier = modifier
            .clip(shape)
            .background(SuyoriPalette.ArtworkFallback),
        contentAlignment = Alignment.Center,
    ) {
        if (cleanUrl == null) {
            ArtworkFallbackGlyph(domain = domain, iconSize = iconSize)
        } else {
            val reduceMotion = isReduceMotionEnabled()
            val alreadyLoaded = remember(cleanUrl) { LoadedArtworkMemory.contains(cleanUrl) }
            var loaded by remember(cleanUrl) { mutableStateOf(alreadyLoaded) }
            val fadeAlpha by animateFloatAsState(
                targetValue = if (loaded) alpha else 0f,
                animationSpec = tween(
                    durationMillis = if (reduceMotion || alreadyLoaded) 0 else SuyoriMotion.ArtworkFadeMs,
                    easing = SuyoriMotion.EasingStandard,
                ),
                label = "artworkFade",
            )
            SubcomposeAsyncImage(
                model = cleanUrl,
                contentDescription = contentDescription,
                contentScale = contentScale,
                alpha = if (reduceMotion || alreadyLoaded) alpha else fadeAlpha,
                onSuccess = {
                    LoadedArtworkMemory.markLoaded(cleanUrl)
                    loaded = true
                },
                modifier = Modifier.fillMaxSize(),
                loading = {
                    Box(Modifier.fillMaxSize().background(SuyoriPalette.SurfaceElevated))
                },
                error = {
                    ArtworkFallbackGlyph(domain = domain, iconSize = iconSize)
                },
            )
        }
    }
}

@Composable
fun PosterArtwork(
    url: String?,
    title: String,
    domain: MediaDomain,
    modifier: Modifier = Modifier,
) {
    SuyoriArtwork(
        url = url,
        contentDescription = title,
        domain = domain,
        modifier = modifier.aspectRatio(2f / 3f),
        shape = RoundedCornerShape(SuyoriRadii.Md),
    )
}

@Composable
fun StillArtwork(
    url: String?,
    contentDescription: String?,
    domain: MediaDomain,
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
) {
    SuyoriArtwork(
        url = url,
        contentDescription = contentDescription,
        domain = domain,
        modifier = modifier.aspectRatio(16f / 9f),
        shape = RoundedCornerShape(SuyoriRadii.Md),
        alpha = alpha,
    )
}

@Composable
fun ArtworkFallbackGlyph(
    domain: MediaDomain,
    iconSize: Dp = 24.dp,
) {
    val icon = when (domain) {
        MediaDomain.MEDIA_DOMAIN_MOVIE -> Icons.Outlined.Movie
        MediaDomain.MEDIA_DOMAIN_SHOW -> Icons.Outlined.Tv
        MediaDomain.MEDIA_DOMAIN_ANIME -> Icons.Outlined.AutoAwesome
        MediaDomain.MEDIA_DOMAIN_UNSPECIFIED -> Icons.Outlined.Movie
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SuyoriPalette.ArtworkFallback),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = SuyoriPalette.TextDisabled,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** Minimal vector brand mark for Sign-In and the slim left rail. */
@Composable
fun SuyoriBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    primaryColor: Color = SuyoriPalette.TextPrimary,
    accentColor: Color = SuyoriPalette.Accent,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.085f
        drawRoundRect(
            color = primaryColor,
            topLeft = Offset(stroke, stroke),
            size = Size(w - stroke * 2, h - stroke * 2),
            cornerRadius = CornerRadius(w * 0.24f, w * 0.24f),
            style = Stroke(width = stroke),
        )
        val play = Path().apply {
            moveTo(w * 0.41f, h * 0.32f)
            lineTo(w * 0.69f, h * 0.50f)
            lineTo(w * 0.41f, h * 0.68f)
            close()
        }
        drawPath(play, color = primaryColor)
        drawCircle(
            color = accentColor,
            radius = w * 0.075f,
            center = Offset(w * 0.72f, h * 0.28f),
        )
    }
}
