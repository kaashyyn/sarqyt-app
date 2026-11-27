package com.sarqyt.server.pos

import com.sarqyt.server.ScriptedHttp
import kotlinx.serialization.json.*
import java.nio.ByteBuffer
import java.time.Instant
import java.util.concurrent.Flow
import kotlin.test.*

internal val tokenResponse = 200 to """{"token":"provider-token"}"""
internal val organizationsResponse = 200 to """{"organizations":[{"id":"$TEST_ORGANIZATION","name":"Кафе"}]}"""
internal val menusResponse = 200 to """{"externalMenus":[{"id":"menu-1","name":"Саркыт"}]}"""
internal val menuResponse = 200 to """{
  "id":"menu-1","name":"Саркыт","newField":"ignored",
  "products":[{"id":"product-1","sku":"SKU1","type":"DISH"}],
  "itemsGroups":[
    {"id":"bakery","name":"Выпечка","items":[
      {"productId":"product-1","menuItemId":"placement-1","name":"Круассан","description":null,
       "modifierGroups":[],"sizePrices":[{"sizeId":null,"menuItemSizeId":"size-placement","price":1200.50}]},
      {"productId":"hidden","name":"Скрытый","isHidden":true},
      {"name":"Комбо без productId"}
    ]},
    {"id":"special","name":"Акции","items":[
      {"productId":"product-1","menuItemId":"placement-2","name":"Круассан со скидкой",
       "modifierGroups":[{"name":"Добавки"}],
       "sizePrices":[{"sizeId":"large","sizeName":"Большой","price":900},{"sizeId":"hidden","isHidden":true,"price":3}]}
    ]},
    {"id":"secret","name":"Скрытая группа","isHidden":true,"items":[{"productId":"hidden","name":"Скрытый"}]}
  ]
}"""

internal class IikoScript(vararg replies: Pair<Int, String>) : IikoTransport {
    private val replies = replies.toList()
    data class Request(val endpoint: IikoReadEndpoint, val body: JsonObject, val token: String?)
    val requests = mutableListOf<Request>()
    override fun post(endpoint: IikoReadEndpoint, body: JsonObject, token: String?): PosHttpReply {
        requests += Request(endpoint, body, token)
        val reply = replies[minOf(requests.lastIndex, replies.lastIndex)]
        return PosHttpReply(reply.first, reply.second)
    }
}

class IikoCatalogClientTest {
    private val connection get() = posConfiguration().connections.getValue("shop-a")
    private val time = Instant.parse("2026-11-09T08:00:00Z")
    private fun client(script: IikoScript) = IikoCatalogClient(connection, script) { time }

    @Test fun `current v3 contract preserves placements sizes decimal prices and skips hidden rows`() {
        val script = IikoScript(tokenResponse, organizationsResponse, menusResponse, menuResponse)
        val preview = client(script).preview()
        assertEquals("Саркыт", preview.menuName)
        assertEquals(time.toString(), preview.fetchedAt)
        assertEquals(listOf("product-1", "product-1"), preview.items.map { it.productId })
        assertEquals(listOf("placement-1", "placement-2"), preview.items.map { it.menuItemId })
        assertEquals("1200.50", preview.items.first().sizes.single().sourcePrice)
        assertNull(preview.items.first().sizes.single().sizeId)
        assertEquals("size-placement", preview.items.first().sizes.single().menuItemSizeId)
        assertEquals("large", preview.items.last().sizes.single().sizeId)
        assertTrue(preview.items.last().hasModifiers)
        assertFalse(preview.items.first().hasModifiers)
        assertEquals(IikoReadEndpoint.entries.toList(), script.requests.map { it.endpoint })
        assertEquals("app-id", script.requests.first().body["appId"]!!.jsonPrimitive.content)
        assertNull(script.requests.first().token)
        assertEquals("provider-token", script.requests.last().token)
        assertEquals(TEST_ORGANIZATION, script.requests.last().body["organizationId"]!!.jsonPrimitive.content)
        assertFalse(script.requests.last().body.containsKey("priceCategoryId"))
    }

    @Test fun `unauthorized organization never triggers a menu request`() {
        val script = IikoScript(tokenResponse, 200 to """{"organizations":[{"id":"other"}]}""")
        assertEquals(PosFailure.Kind.ORGANIZATION_ACCESS, assertFailsWith<PosFailure> { client(script).preview() }.kind)
        assertEquals(2, script.requests.size)
    }

    @Test fun `configured menu must be available to organization`() {
        val script = IikoScript(tokenResponse, organizationsResponse, 200 to """{"externalMenus":[]}""")
        assertEquals(PosFailure.Kind.MENU_ACCESS, assertFailsWith<PosFailure> { client(script).preview() }.kind)
        assertEquals(3, script.requests.size)
    }

    @Test fun `expired provider token is refreshed once`() {
        val script = IikoScript(tokenResponse, 401 to "secret", 200 to """{"token":"new-token"}""", organizationsResponse, menusResponse, menuResponse)
        client(script).preview()
        assertEquals(2, script.requests.count { it.endpoint == IikoReadEndpoint.TOKEN })
        assertEquals("new-token", script.requests.last().token)
        val denied = IikoScript(tokenResponse, 401 to "secret", tokenResponse, 401 to "secret")
        assertEquals(PosFailure.Kind.AUTHENTICATION, assertFailsWith<PosFailure> { client(denied).preview() }.kind)
        assertEquals(4, denied.requests.size)
    }

    @Test fun `tokens are reused until expiry but organization access is rechecked`() {
        var clock = time
        val script = IikoScript(tokenResponse, organizationsResponse, menusResponse, menuResponse,
            organizationsResponse, menusResponse, menuResponse,
            tokenResponse, organizationsResponse, menusResponse, menuResponse)
        val client = IikoCatalogClient(connection, script) { clock }
        client.preview()
        client.preview()
        assertEquals(1, script.requests.count { it.endpoint == IikoReadEndpoint.TOKEN })
        clock = clock.plusSeconds(3600)
        client.preview()
        assertEquals(2, script.requests.count { it.endpoint == IikoReadEndpoint.TOKEN })
        assertEquals(3, script.requests.count { it.endpoint == IikoReadEndpoint.ORGANIZATIONS })
    }

    @Test fun `rate limit and provider errors do not leak bodies or retry`() {
        listOf(429 to PosFailure.Kind.RATE_LIMITED, 500 to PosFailure.Kind.UNAVAILABLE).forEach { (code, kind) ->
            val script = IikoScript(code to "secret-api-key")
            val error = assertFailsWith<PosFailure> { client(script).preview() }
            assertEquals(kind, error.kind)
            assertNull(error.cause)
            assertFalse(error.stackTraceToString().contains("secret-api-key"))
            assertEquals(1, script.requests.size)
        }
    }

    @Test fun `malformed organization and menu responses are sanitized`() {
        listOf("secret-api-key", "[]", """{"organizations":[1]}""").forEach { malformed ->
            val script = IikoScript(tokenResponse, 200 to malformed)
            val failure = assertFailsWith<PosFailure> { client(script).preview() }
            assertEquals(PosFailure.Kind.INVALID_RESPONSE, failure.kind)
            assertNull(failure.cause)
            assertFalse(failure.stackTraceToString().contains("secret-api-key"))
        }
        listOf(
            menuResponse.second.replace("\"id\":\"menu-1\"", "\"id\":\"wrong\""),
            menuResponse.second.replace("1200.50", "-3"),
            menuResponse.second.replace("1200.50", "\"secret-api-key\""),
            menuResponse.second.replace("1200.50", "1e999999999"),
        ).forEach { malformed ->
            val script = IikoScript(tokenResponse, organizationsResponse, menusResponse, 200 to malformed)
            assertEquals(PosFailure.Kind.INVALID_RESPONSE, assertFailsWith<PosFailure> { client(script).preview() }.kind)
        }
    }

    @Test fun `transport uses fixed HTTPS address JSON and bounded timeout`() {
        val http = ScriptedHttp(200, "{}")
        JdkIikoTransport(http).post(IikoReadEndpoint.MENU, buildJsonObject { put("externalMenuId", "menu-1") }, "test-token")
        val request = http.requests.single()
        assertEquals("https://api-ru.iiko.services/api/menu/v3/by_id", request.uri.toString())
        assertEquals("POST", request.method)
        assertEquals("Bearer test-token", request.headers["authorization"])
        assertEquals("application/json", request.headers["content-type"])
        http.fail = true
        val error = assertFailsWith<PosFailure> { JdkIikoTransport(http).post(IikoReadEndpoint.TOKEN, buildJsonObject {}, null) }
        assertEquals(PosFailure.Kind.UNAVAILABLE, error.kind)
        assertNull(error.cause)
    }

    @Test fun `two configured merchants never share credentials tokens or organization IDs`() {
        val organizationB = "22222222-2222-4222-8222-222222222222"
        val config = posConfiguration("""[
          {"merchantId":"shop-a","organizationId":"$TEST_ORGANIZATION","externalMenuId":"menu-1","apiKey":"key-a"},
          {"merchantId":"shop-b","organizationId":"$organizationB","externalMenuId":"menu-1","apiKey":"key-b"}
        ]""")
        val scriptA = IikoScript(200 to """{"token":"token-a"}""", organizationsResponse, menusResponse, menuResponse)
        val scriptB = IikoScript(200 to """{"token":"token-b"}""",
            200 to organizationsResponse.second.replace(TEST_ORGANIZATION, organizationB), menusResponse, menuResponse)
        val service = PosIntegrationService(config) {
            IikoCatalogClient(it as IikoConnection, if (it.merchantId == "shop-a") scriptA else scriptB)
        }
        service.preview("shop-a")
        service.preview("shop-b")
        assertEquals("key-a", scriptA.requests.first().body["apiKey"]!!.jsonPrimitive.content)
        assertEquals("key-b", scriptB.requests.first().body["apiKey"]!!.jsonPrimitive.content)
        assertEquals("token-a", scriptA.requests.last().token)
        assertEquals("token-b", scriptB.requests.last().token)
        assertEquals(organizationB, scriptB.requests.last().body["organizationId"]!!.jsonPrimitive.content)
    }

    @Test fun `response stream is bounded and cancels before accumulating excessive bytes`() {
        val subscriber = LimitedPosBodySubscriber()
        var cancelled = false
        subscriber.onSubscribe(object : Flow.Subscription {
            override fun request(n: Long) = Unit
            override fun cancel() { cancelled = true }
        })
        subscriber.onNext(listOf(ByteBuffer.wrap(ByteArray(MAX_POS_BODY_BYTES))))
        assertFalse(cancelled)
        subscriber.onNext(listOf(ByteBuffer.wrap(byteArrayOf(1))))
        assertTrue(cancelled)
        assertTrue(subscriber.body.toCompletableFuture().isCompletedExceptionally)

        val small = LimitedPosBodySubscriber()
        small.onSubscribe(object : Flow.Subscription {
            override fun request(n: Long) = Unit
            override fun cancel() = Unit
        })
        small.onNext(listOf(ByteBuffer.wrap("Привет".toByteArray())))
        small.onComplete()
        assertEquals("Привет", small.body.toCompletableFuture().get())
    }
}
