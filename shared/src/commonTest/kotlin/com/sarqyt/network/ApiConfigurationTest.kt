package com.sarqyt.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class ApiConfigurationTest {
    @Test fun missingConfigurationNeverSendsCredentials() = runTest {
        for (baseUrl in listOf("", " ", "\$(SARQYT_API_BASE_URL)")) {
            var requests = 0
            val api = SarqytApi(baseUrl, { "private-session" }, HttpClient(MockEngine {
                requests++
                respond("{}")
            }))
            try {
                assertFailsWith<IllegalStateException> { api.markSupportRead() }
                assertEquals(0, requests)
            } finally { api.close() }
        }
    }
}
