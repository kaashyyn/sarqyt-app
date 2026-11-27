package com.sarqyt.server.pos

import kotlin.test.*

internal const val TEST_ORGANIZATION = "11111111-1111-4111-8111-111111111111"

internal fun posConfiguration(rows: String = """[{"merchantId":"shop-a","organizationId":"$TEST_ORGANIZATION","externalMenuId":"menu-1","apiKey":"secret-api-key"}]"""): PosConfiguration =
    PosConfiguration.fromEnv { key -> when (key) {
        "IIKO_APP_ID" -> "app-id"
        "IIKO_CLIENT_SECRET" -> "secret-client"
        "IIKO_CONNECTIONS_JSON" -> rows
        else -> null
    } }

class PosConfigurationTest {
    @Test fun `Poster and rkeeper configure independently without iiko secrets`() {
        val config = PosConfiguration.fromEnv { key -> when (key) {
            "POSTER_CONNECTIONS_JSON" -> """[{"merchantId":"poster","spotId":"1","accessToken":"poster-secret"}]"""
            "RKEEPER_CONNECTIONS_JSON" -> """[{"merchantId":"rk","restaurantId":"$RKEEPER_RESTAURANT","clientId":"client-1","clientSecret":"rk-secret"}]"""
            else -> null
        } }
        assertTrue(config.connections.isEmpty())
        assertEquals(2, config.allConnections.size)
        assertEquals("1", config.posterConnections.getValue("poster").spotId)
        assertEquals(RKEEPER_RESTAURANT, config.rkeeperConnections.getValue("rk").restaurantId)
        config.allConnections.forEach { assertFalse(it.toString().contains("secret")) }
    }

    @Test fun `bad provider configs fail without secret content and cross provider duplicates are rejected`() {
        val poster = """[{"merchantId":"same","spotId":"1","accessToken":"poster-secret"}]"""
        val rk = """[{"merchantId":"same","restaurantId":"$RKEEPER_RESTAURANT","clientId":"client-1","clientSecret":"rk-secret"}]"""
        assertFailsWith<IllegalArgumentException> {
            PosConfiguration.fromEnv { when (it) { "POSTER_CONNECTIONS_JSON" -> poster; "RKEEPER_CONNECTIONS_JSON" -> rk; else -> null } }
        }
        listOf("poster-secret", "{}", poster.replace("\"1\"", "\"../admin\""),
            poster.replace("\"accessToken\"", "\"wrong\"")).forEach { value ->
            val error = assertFailsWith<IllegalArgumentException> {
                PosConfiguration.fromEnv { if (it == "POSTER_CONNECTIONS_JSON") value else null }
            }
            assertNull(error.cause)
            assertFalse(error.stackTraceToString().contains("poster-secret"))
        }
        listOf(rk.replace("client-1", "../token"), rk.replace(RKEEPER_RESTAURANT, "bad-id"), "rk-secret").forEach { value ->
            val error = assertFailsWith<IllegalArgumentException> {
                PosConfiguration.fromEnv { if (it == "RKEEPER_CONNECTIONS_JSON") value else null }
            }
            assertNull(error.cause)
            assertFalse(error.stackTraceToString().contains("rk-secret"))
        }
    }

    @Test fun `disabled without venue connections even with app credentials`() {
        assertTrue(PosConfiguration.fromEnv { null }.connections.isEmpty())
        assertTrue(posConfiguration("[]").connections.isEmpty())
    }

    @Test fun `credentials are separate for each venue and never printed`() {
        val config = posConfiguration()
        val connection = config.connections.getValue("shop-a")
        assertEquals(TEST_ORGANIZATION, connection.organizationId)
        assertEquals("secret-api-key", connection.credentials.apiKey)
        assertNull(connection.priceCategoryId)
        listOf(config, connection, connection.credentials).forEach {
            assertFalse(it.toString().contains("secret"))
        }
    }

    @Test fun `configuration errors cannot disclose malformed source secrets`() {
        val samples = listOf(
            "secret-api-key", "{}", "[{\"apiKey\":\"secret-api-key\"}]",
            """[{"merchantId":"a","organizationId":"bad-secret-api-key","externalMenuId":"x","apiKey":"secret-api-key"}]""",
        )
        samples.forEach { raw ->
            val error = assertFailsWith<IllegalArgumentException> { posConfiguration(raw) }
            assertNull(error.cause)
            assertFalse(error.stackTraceToString().contains("secret-api-key"))
        }
    }

    @Test fun `duplicate merchants organizations unknown keys and missing app secret fail closed`() {
        val row = """{"merchantId":"a","organizationId":"$TEST_ORGANIZATION","externalMenuId":"m","apiKey":"secret"}"""
        assertFailsWith<IllegalArgumentException> { posConfiguration("[$row,$row]") }
        assertFailsWith<IllegalArgumentException> { posConfiguration("[$row,${row.replace("\"a\"", "\"b\"")}]") }
        assertFailsWith<IllegalArgumentException> { posConfiguration("[${row.dropLast(1)},\"apiUrl\":\"http://localhost\"}]") }
        assertFailsWith<IllegalArgumentException> {
            PosConfiguration.fromEnv { if (it == "IIKO_CONNECTIONS_JSON") "[$row]" else null }
        }
    }
}
