package io.suyori.core

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConnectTransportTest {
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val url = "http://127.0.0.1:${server.address.port}"
    private val old = SessionTokens(UUID.randomUUID().toString(), UUID.randomUUID().toString())
    private val fresh = SessionTokens(UUID.randomUUID().toString(), UUID.randomUUID().toString())

    @AfterTest fun stop() = server.stop(0)

    @Test
    fun rejectsUnsafeEndpointsTraversalAndAnonymousProfileRequests() {
        for (bad in listOf("http://example.org", "https://user@example.org", "$url?x=1", "$url#fragment", "file:///a")) {
            assertFailsWith<IllegalArgumentException> { SuyoriConnectClient(bad) }
        }
        val server = SuyoriConnectClient(url)
        val unauth = assertFailsWith<ConnectRpcException> { server.profiles.listProfiles() }
        assertEquals("unauthenticated", unauth.code)
        for (method in listOf("../Logout", "Login?x=1", "login/../../method")) {
            val failure = assertFailsWith<ConnectRpcException> {
                server.call(
                    "AuthService", method, ListProfilesRequest(),
                    ListProfilesRequest.serializer(), ListProfilesResponse.serializer(),
                )
            }
            assertEquals("permission_denied", failure.code)
        }
    }

    @Test
    fun refreshesOnceWhenSeveralAuthenticatedCallsEncounterAnExpiredToken() {
        val refreshes = AtomicInteger()
        val invalid = AtomicInteger()
        server.createContext("/suyori.api.v1.AuthService/RefreshSession") { exchange ->
            val body = Json.parseToJsonElement(exchange.requestBody.bufferedReader().use { it.readText() }).jsonObject
            if (body["refreshToken"]?.jsonPrimitive?.content != old.refreshToken ||
                exchange.requestHeaders.containsKey("Authorization")
            ) invalid.incrementAndGet()
            refreshes.incrementAndGet()
            exchange.respond(200, Json.encodeToString(RefreshSessionResponse(fresh, UserAccount("u"))))
        }
        server.createContext("/suyori.api.v1.ProfileService/ListProfiles") { exchange ->
            when (exchange.requestHeaders.getFirst("Authorization")) {
                "Bearer ${old.accessToken}" -> exchange.respond(401, """{"code":"unauthenticated"}""")
                "Bearer ${fresh.accessToken}" -> exchange.respond(200, """{"profiles":[{"profileId":"p"}]}""")
                else -> { invalid.incrementAndGet(); exchange.respond(403, "{}") }
            }
        }
        server.start()
        val client = SuyoriConnectClient(url).withSession(old, "u")
        val pool = Executors.newFixedThreadPool(4)
        try {
            val results = pool.invokeAll(List(6) { Callable { client.profiles.listProfiles().profiles.single().profileId } })
            assertTrue(results.all { it.get() == "p" })
        } finally {
            pool.shutdownNow()
        }
        assertEquals(1, refreshes.get())
        assertEquals(0, invalid.get())
    }

    @Test
    fun rejectsIdentityChangesOnRefreshWithoutFallingBackToAnonymousAccess() {
        val requests = AtomicInteger()
        server.createContext("/") { exchange ->
            requests.incrementAndGet()
            exchange.respond(200, Json.encodeToString(RefreshSessionResponse(fresh, UserAccount("other"))))
        }
        server.start()
        val expired = old.copy(expiresAt = "2000-01-01T00:00:00Z")
        val client = SuyoriConnectClient(url).withSession(expired, "u")
        repeat(2) {
            val error = assertFailsWith<ConnectRpcException> { client.profiles.listProfiles() }
            assertEquals("unauthenticated", error.code)
        }
        assertEquals(1, requests.get())
    }

    @Test
    fun neverFollowsApiRedirectsOrLeaksServerMessages() {
        val calls = AtomicInteger()
        server.createContext("/") { exchange ->
            calls.incrementAndGet()
            exchange.responseHeaders.add("Location", "$url/untrusted")
            exchange.respond(307, """{"code":"server_supplied","message":"sensitive detail"}""")
        }
        server.start()
        val error = assertFailsWith<ConnectRpcException> { SuyoriConnectClient(url).auth.listAuthProviders() }
        assertEquals("unknown", error.code)
        assertFalse(error.toString().contains("sensitive detail"))
        assertEquals(1, calls.get())
    }

    private fun HttpExchange.respond(code: Int, json: String) {
        val bytes = json.toByteArray()
        sendResponseHeaders(code, bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }
}
