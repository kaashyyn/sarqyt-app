package com.sarqyt.server.pos

import com.sarqyt.api.PosApi
import com.sarqyt.api.PosCatalogPreview
import com.sarqyt.api.PosConnectionStatus
import com.sarqyt.model.Category
import com.sarqyt.server.Config
import com.sarqyt.server.db.*
import com.sarqyt.server.module
import com.sarqyt.server.service.AuthService
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.sql.*
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import kotlin.test.*

class PosRoutesTest {
    private val config = Config.fromEnv { key -> when (key) {
        "DATABASE_URL" -> "jdbc:h2:mem:pos-routes-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
        "JWT_SECRET" -> "x".repeat(40)
        "ALLOW_DEMO_MODE" -> "true"
        "SEED_ON_START" -> "false"
        else -> null
    } }
    private lateinit var owner: String
    private lateinit var otherOwner: String
    private lateinit var staff: String
    private lateinit var customer: String
    private lateinit var script: IikoScript
    private lateinit var service: PosIntegrationService
    private val json = Json { ignoreUnknownKeys = true }

    @BeforeTest fun setup() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            listOf("shop-a", "shop-b", "shop-c").forEach { shop -> Merchants.insert {
                it[id] = shop; it[name] = shop; it[category] = Category.BAKERY
                it[city] = "almaty"; it[lat] = 43.25; it[lng] = 76.94
                it[address] = "Абая, 1"; it[imageUrl] = ""; it[createdAt] = Instant.now()
                it[ownerEmail] = "$shop@example.com"
            } }
        }
        val auth = AuthService(config)
        owner = auth.issueToken("shop-a", "merchant", merchantOwnerEmail = "shop-a@example.com")
        otherOwner = auth.issueToken("shop-b", "merchant", merchantOwnerEmail = "shop-b@example.com")
        staff = auth.issueToken("shop-a", "merchant")
        customer = auth.issueToken("user-1", "user")
        script = IikoScript(tokenResponse, organizationsResponse, menusResponse, menuResponse)
        service = PosIntegrationService(posConfiguration()) { connection -> IikoCatalogClient(connection as IikoConnection, script) }
    }

    @AfterTest fun cleanup() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    @Test fun `owner previews own catalog without publishing writing sales or exposing credentials`() = testApplication {
        application { module(config, posIntegration = service) }
        val status = client.get(PosApi.CONNECTION) { bearerAuth(owner) }
        assertEquals(HttpStatusCode.OK, status.status)
        val connection = json.decodeFromString<PosConnectionStatus>(status.bodyAsText())
        assertTrue(connection.configured)
        assertTrue(connection.catalogPreviewSupported)
        assertFalse(connection.orderExportSupported)
        assertFalse(connection.stockSyncSupported)
        assertFalse(connection.automaticPayoutsSupported)
        assertTrue(script.requests.isEmpty(), "Configuration status must not imply a live verification")

        val result = client.post(PosApi.CATALOG_PREVIEW) { bearerAuth(owner) }
        assertEquals(HttpStatusCode.OK, result.status, result.bodyAsText())
        assertEquals(2, json.decodeFromString<PosCatalogPreview>(result.bodyAsText()).items.size)
        listOf("secret-api-key", "secret-client", "provider-token").forEach {
            assertFalse((status.bodyAsText() + result.bodyAsText()).contains(it))
        }
        transaction {
            assertEquals(0, Listings.selectAll().count())
            assertEquals(0, SavedPositions.selectAll().count())
            assertEquals(0, Orders.selectAll().count())
            assertEquals(0, Payments.selectAll().count())
        }
    }

    @Test fun `both routes require current owner email authentication`() = testApplication {
        application { module(config, posIntegration = service) }
        listOf(null, customer, staff).forEach { token ->
            val expected = if (token == staff) HttpStatusCode.Forbidden else HttpStatusCode.Unauthorized
            assertEquals(expected, client.get(PosApi.CONNECTION) { token?.let { bearerAuth(it) } }.status)
            assertEquals(expected, client.post(PosApi.CATALOG_PREVIEW) { token?.let { bearerAuth(it) } }.status)
        }
        assertTrue(script.requests.isEmpty())
    }

    @Test fun `venue cannot select another venue by body or query`() = testApplication {
        application { module(config, posIntegration = service) }
        val status = client.get("${PosApi.CONNECTION}?merchantId=shop-a") { bearerAuth(otherOwner) }
        assertFalse(json.decodeFromString<PosConnectionStatus>(status.bodyAsText()).configured)
        val preview = client.post(PosApi.CATALOG_PREVIEW) {
            bearerAuth(otherOwner)
            contentType(ContentType.Application.Json)
            setBody("""{"merchantId":"shop-a","apiKey":"secret-api-key"}""")
        }
        assertEquals(HttpStatusCode.Conflict, preview.status)
        assertTrue(preview.bodyAsText().contains("POS_NOT_CONFIGURED"))
        assertTrue(script.requests.isEmpty())
    }

    @Test fun `disabled module makes no provider requests`() = testApplication {
        application { module(config, posIntegration = PosIntegrationService(PosConfiguration.disabled())) }
        val status = client.get(PosApi.CONNECTION) { bearerAuth(owner) }
        assertFalse(json.decodeFromString<PosConnectionStatus>(status.bodyAsText()).configured)
        assertEquals(HttpStatusCode.Conflict, client.post(PosApi.CATALOG_PREVIEW) { bearerAuth(owner) }.status)
    }

    @Test fun `same owner API selects all three providers without crossing credentials or merchant IDs`() = testApplication {
        val config = PosConfiguration.fromEnv { key -> when (key) {
            "IIKO_APP_ID" -> "app"
            "IIKO_CLIENT_SECRET" -> "secret-client"
            "IIKO_CONNECTIONS_JSON" -> """[{"merchantId":"shop-a","organizationId":"$TEST_ORGANIZATION","externalMenuId":"menu-1","apiKey":"iiko-secret"}]"""
            "POSTER_CONNECTIONS_JSON" -> """[{"merchantId":"shop-b","spotId":"1","accessToken":"poster-secret"}]"""
            "RKEEPER_CONNECTIONS_JSON" -> """[{"merchantId":"shop-c","restaurantId":"$RKEEPER_RESTAURANT","clientId":"client-id","clientSecret":"rkeeper-secret"}]"""
            else -> null
        } }
        val posterHttp = com.sarqyt.server.ScriptedHttp(listOf(posterSpots, posterCategories, posterProducts))
        val rkeeperHttp = com.sarqyt.server.ScriptedHttp(listOf(rkeeperToken, rkeeperRestaurants, rkeeperMenu))
        val all = PosIntegrationService(config) { connection -> when (connection) {
            is IikoConnection -> IikoCatalogClient(connection, script)
            is PosterConnection -> PosterCatalogClient(connection, posterHttp)
            is RkeeperDeliveryConnection -> RkeeperDeliveryCatalogClient(connection, rkeeperHttp)
        } }
        val rkOwner = AuthService(this@PosRoutesTest.config).issueToken("shop-c", "merchant", merchantOwnerEmail = "shop-c@example.com")
        application { module(this@PosRoutesTest.config, posIntegration = all) }
        val cases = listOf(owner to com.sarqyt.api.PosProvider.IIKO,
            otherOwner to com.sarqyt.api.PosProvider.POSTER, rkOwner to com.sarqyt.api.PosProvider.RKEEPER_DELIVERY)
        for ((token, provider) in cases) {
            val status = client.get(PosApi.CONNECTION) { bearerAuth(token) }
            val dto = json.decodeFromString<PosConnectionStatus>(status.bodyAsText())
            assertEquals(provider, dto.provider)
            assertFalse(dto.orderExportSupported)
            val preview = client.post("${PosApi.CATALOG_PREVIEW}?merchantId=shop-a") {
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody("""{"merchantId":"shop-a","provider":"IIKO"}""")
            }
            assertEquals(HttpStatusCode.OK, preview.status, preview.bodyAsText())
            assertEquals(provider, json.decodeFromString<PosCatalogPreview>(preview.bodyAsText()).provider)
            assertFalse(preview.bodyAsText().contains("secret"))
        }
        assertEquals(4, script.requests.size)
        assertEquals(3, posterHttp.calls)
        assertEquals(3, rkeeperHttp.calls)
        transaction {
            assertEquals(0, Listings.selectAll().count())
            assertEquals(0, Orders.selectAll().count())
        }
    }

    @Test fun `provider failures are sanitized through HTTP and requests are rate limited`() = testApplication {
        val failing = IikoScript(429 to "secret-api-key secret-client provider-token")
        val unavailable = PosIntegrationService(posConfiguration()) { IikoCatalogClient(it as IikoConnection, failing) }
        application { module(config, posIntegration = unavailable) }
        repeat(3) {
            val result = client.post(PosApi.CATALOG_PREVIEW) { bearerAuth(owner) }
            assertEquals(HttpStatusCode.ServiceUnavailable, result.status)
            assertTrue(result.bodyAsText().contains("POS_RATE_LIMITED"))
            assertFalse(result.bodyAsText().contains("secret"))
        }
        assertEquals(HttpStatusCode.TooManyRequests, client.post(PosApi.CATALOG_PREVIEW) { bearerAuth(owner) }.status)
        assertEquals(3, failing.requests.size)
    }
}
