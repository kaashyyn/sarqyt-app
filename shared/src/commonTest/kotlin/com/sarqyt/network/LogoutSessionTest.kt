package com.sarqyt.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class LogoutSessionTest {
    @Test fun deferredExitUsesOldCredentialAndNeverTheCurrentSession() = runTest {
        val paths = mutableListOf<String>()
        val client = HttpClient(MockEngine { request ->
            paths += request.url.encodedPath
            assertEquals("Bearer old-session", request.headers[HttpHeaders.Authorization])
            respond("{}", HttpStatusCode.OK)
        })
        val api = SarqytApi("https://example.invalid", { "new-session" }, client)
        try {
            assertTrue(api.logoutSession("old-session"))
            assertTrue(api.logoutSession("old-session", partner = true))
            assertEquals(listOf("/api/v1/auth/logout-session", "/api/v1/merchant/logout-session"), paths)
        } finally { api.close() }
    }

    @Test fun onlySuccessOrAlreadyRevokedSessionAcknowledgesExit() = runTest {
        for (code in listOf(200, 204, 401, 403, 404, 429, 500, 503)) {
            val api = SarqytApi("https://example.invalid", { null }, HttpClient(MockEngine { respond("", HttpStatusCode.fromValue(code)) }))
            try { assertEquals(code in listOf(200, 204, 401), api.logoutSession("old"), "HTTP $code") }
            finally { api.close() }
        }
    }
}
