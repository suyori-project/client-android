package io.suyori.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.time.Duration
import java.time.Instant

/** Do not propagate server-controlled error messages, request URLs or response bodies to the UI. */
class ConnectRpcException(val code: String, val httpStatus: Int) :
    RuntimeException("ConnectRPC $code (HTTP $httpStatus)")

@Serializable
private data class ConnectErrorBody(val code: String? = null)

internal val wireJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

private val jsonType = "application/json".toMediaType()
private val connectCodes = setOf(
    "canceled", "unknown", "invalid_argument", "deadline_exceeded", "not_found", "already_exists",
    "permission_denied", "resource_exhausted", "failed_precondition", "aborted", "out_of_range",
    "unimplemented", "internal", "unavailable", "data_loss", "unauthenticated",
)
private val anonymousMethods = setOf(
    "ListAuthProviders", "BeginLogin", "FinishLogin", "BeginDeviceLogin", "PollDeviceLogin",
)
private val methodName = Regex("[A-Za-z][A-Za-z0-9]*")
private val loopback = setOf("127.0.0.1", "::1", "localhost")

/** Allow loopback HTTP for a local test server. Remote requests must use TLS. */
fun trustedHttpUrl(value: String): String {
    val parsed = requireNotNull(value.trim().toHttpUrlOrNull()) { "Invalid URL" }
    require(parsed.isHttps || parsed.host in loopback) { "HTTPS is required" }
    require(parsed.username.isEmpty() && parsed.password.isEmpty() && parsed.fragment == null) {
        "URLs with credentials or fragments are unsupported"
    }
    return parsed.toString()
}

internal class ConnectTransport(
    baseUrl: String,
    timeout: Duration,
    initial: SessionTokens?,
    private val userId: String?,
    client: OkHttpClient,
) {
    private val endpoint = requireNotNull(trustedHttpUrl(baseUrl).toHttpUrlOrNull()).also {
        require(it.query == null) { "Specify a server URL without a query" }
    }
    val origin: String = endpoint.toString().trimEnd('/')
    private val http = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .connectTimeout(timeout)
        .callTimeout(timeout)
        .build()

    @Volatile private var session = initial

    @Synchronized
    fun setSession(value: SessionTokens?) {
        session = value
    }

    private fun url(vararg path: String): HttpUrl {
        val builder = endpoint.newBuilder()
        for (segment in path) builder.addPathSegment(segment)
        return builder.build()
    }

    private fun activeSession(): SessionTokens? {
        val current = session ?: return null
        val expires = current.expiresAt?.let(Instant::parse)
        return if (expires != null && !expires.isAfter(Instant.now().plusSeconds(10)) &&
            current.refreshToken.isNotBlank()
        ) refresh(current) else current
    }

    /** Serialize rotation. Concurrent requests observing the old token reuse the first successful refresh. */
    @Synchronized
    private fun refresh(stale: SessionTokens): SessionTokens {
        val current = session ?: throw ConnectRpcException("unauthenticated", 401)
        if (current !== stale) return current
        val body = wireJson.encodeToString(RefreshSessionRequest(stale.refreshToken))
        val raw = execute(url("suyori.api.v1.AuthService", "RefreshSession"), body, null)
        val result = wireJson.decodeFromString<RefreshSessionResponse>(raw)
        val replacement = result.tokens
        if (replacement == null || replacement.accessToken.isBlank() || replacement.refreshToken.isBlank() ||
            userId.isNullOrBlank() || result.user?.userId != userId
        ) {
            session = null
            throw ConnectRpcException("unauthenticated", 401)
        }
        session = replacement
        return replacement
    }

    fun post(service: String, method: String, body: String): String {
        if (service !in SuyoriConnectClient.PUBLIC_API_SERVICES || !method.matches(methodName)) {
            throw ConnectRpcException("permission_denied", 403)
        }
        val target = url("suyori.api.v1.$service", method)
        val current = activeSession()
        if (current == null && (service != "AuthService" || method !in anonymousMethods)) {
            throw ConnectRpcException("unauthenticated", 401)
        }
        try {
            return execute(target, body, current)
        } catch (error: ConnectRpcException) {
            if (error.code != "unauthenticated" || current == null || current.refreshToken.isBlank()) throw error
            return execute(target, body, refresh(current))
        }
    }

    private fun execute(target: HttpUrl, body: String, tokens: SessionTokens?): String {
        val request = Request.Builder().url(target)
            .header("Connect-Protocol-Version", "1")
            .apply { tokens?.let { header("Authorization", "Bearer ${it.accessToken}") } }
            .post(body.toRequestBody(jsonType))
            .build()
        http.newCall(request).execute().use { response ->
            // A 16 MiB subtitle expands to just over 21 MiB in the protobuf JSON envelope.
            val limit = if (target.pathSegments.last() == "FetchSubtitle") 24L shl 20 else 8L shl 20
            if (response.body?.source()?.request(limit + 1) == true) {
                throw ConnectRpcException("resource_exhausted", response.code)
            }
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val code = runCatching { wireJson.decodeFromString<ConnectErrorBody>(raw).code }.getOrNull()
                    ?.takeIf { it in connectCodes } ?: when (response.code) {
                    401 -> "unauthenticated"
                    429 -> "resource_exhausted"
                    in 500..599 -> "unavailable"
                    else -> "unknown"
                }
                throw ConnectRpcException(code, response.code)
            }
            return raw.ifBlank { "{}" }
        }
    }

    fun subscribe(
        profileId: String,
        roomId: String,
        onEvent: (WatchTogetherEvent) -> Unit,
        onDisconnect: () -> Unit,
    ): AutoCloseable {
        val current = activeSession() ?: throw ConnectRpcException("unauthenticated", 401)
        val target = url("ws", "watch-together", roomId).newBuilder()
            .addQueryParameter("profile_id", profileId).build()
        val request = Request.Builder().url(target)
            .header("Authorization", "Bearer ${current.accessToken}").build()
        val listener = object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                val message = runCatching { wireJson.decodeFromString<WatchTogetherEnvelope>(text) }
                    .getOrElse {
                        webSocket.close(1002, "Invalid room event")
                        return
                    }
                onEvent(message.event)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = onDisconnect()

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = onDisconnect()
        }
        val socket = http.newWebSocket(request, listener)
        return AutoCloseable { socket.close(1000, null) }
    }
}
