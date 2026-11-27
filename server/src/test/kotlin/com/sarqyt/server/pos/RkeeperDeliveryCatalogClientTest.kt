package com.sarqyt.server.pos

import com.sarqyt.api.PosProvider
import com.sarqyt.server.ScriptedHttp
import java.time.Instant
import kotlin.test.*

internal const val RKEEPER_RESTAURANT = "33333333-3333-4333-8333-333333333333"
internal val rkeeperToken = 200 to """{"access_token":"rkeeper-token","expires_in":3600,"token_type":"Bearer"}"""
internal val rkeeperRestaurants = 200 to """{"result":[{"id":"$RKEEPER_RESTAURANT","name":"Кафе","state":"active"}]}"""
internal val rkeeperMenu = 200 to """{"result":{
 "name":"Меню Саркыт","categories":[{"id":"bakery","name":"Выпечка"}],
 "products":[
  {"id":"delivery-product-1","externalId":"rk7-guid-1","categoryId":"bakery","name":"Круассан",
   "price":1500.50,"schemeId":null,"measure":{"unit":"шт","priceMode":"PerPiece"},"isContainInStopList":[]},
  {"id":"delivery-product-2","externalId":"rk7-guid-2","categoryId":"bakery","name":"Салат на вес",
   "price":"2100.25","schemeId":"modifier-scheme","measure":{"unit":"кг","priceMode":"PerWeight"},"isContainInStopList":[]},
  {"id":"stopped","categoryId":"bakery","name":"Закончился","price":300,"isContainInStopList":["$RKEEPER_RESTAURANT"]}
 ]
}}"""

class RkeeperDeliveryCatalogClientTest {
    private val connection = RkeeperDeliveryConnection("rkeeper-shop", RKEEPER_RESTAURANT, "client-id", "secret&+value")
    private val time = Instant.parse("2026-11-09T08:00:00Z")

    @Test fun `OAuth form restaurant binding and menu IDs follow Delivery contract`() {
        val http = ScriptedHttp(listOf(rkeeperToken, rkeeperRestaurants, rkeeperMenu))
        val preview = RkeeperDeliveryCatalogClient(connection, http) { time }.preview()
        assertEquals(PosProvider.RKEEPER_DELIVERY, preview.provider)
        assertEquals("Меню Саркыт", preview.menuName)
        assertEquals(2, preview.items.size)
        assertEquals("delivery-product-1", preview.items.first().productId)
        assertEquals("rk7-guid-1", preview.items.first().externalProductId)
        assertEquals("1500.50", preview.items.first().sizes.single().sourcePrice)
        assertEquals("2100.25", preview.items.last().sizes.single().sourcePrice)
        assertTrue(preview.items.last().hasModifiers)
        assertTrue(preview.items.last().soldByWeight)
        assertFalse(preview.items.first().soldByWeight)
        val login = http.requests.first()
        assertEquals("https://auth-delivery.ucs.ru/connect/token", login.uri.toString())
        assertEquals("POST", login.method)
        assertEquals("application/x-www-form-urlencoded", login.headers["content-type"])
        assertTrue(login.body.contains("client_Id=client-id"))
        assertTrue(login.body.contains("client_secret=secret%26%2Bvalue"))
        assertTrue(login.body.contains("grant_type=client_credentials&scopes=orders"))
        assertEquals("/orders/api/v1/orderSources/client-id/restaurants", http.requests[1].uri.path)
        assertEquals("restaurantId=$RKEEPER_RESTAURANT", http.requests.last().uri.rawQuery)
        assertEquals("Bearer rkeeper-token", http.requests.last().headers["authorization"])
    }

    @Test fun `restaurant not authorized stops before reading menu`() {
        val http = ScriptedHttp(listOf(rkeeperToken, 200 to """{"result":[]}"""))
        assertEquals(PosFailure.Kind.ORGANIZATION_ACCESS, assertFailsWith<PosFailure> {
            RkeeperDeliveryCatalogClient(connection, http).preview()
        }.kind)
        assertEquals(2, http.calls)
    }

    @Test fun `token is reused and refreshed according to expires_in`() {
        var clock = time
        val http = ScriptedHttp(listOf(rkeeperToken, rkeeperRestaurants, rkeeperMenu,
            rkeeperRestaurants, rkeeperMenu, rkeeperToken, rkeeperRestaurants, rkeeperMenu))
        val client = RkeeperDeliveryCatalogClient(connection, http) { clock }
        client.preview()
        client.preview()
        assertEquals(1, http.requests.count { it.uri.path == "/connect/token" })
        clock = clock.plusSeconds(3600)
        client.preview()
        assertEquals(2, http.requests.count { it.uri.path == "/connect/token" })
    }

    @Test fun `401 triggers exactly one OAuth refresh and failed retries are surfaced`() {
        val http = ScriptedHttp(listOf(rkeeperToken, 401 to "secret", rkeeperToken, rkeeperRestaurants, rkeeperMenu))
        RkeeperDeliveryCatalogClient(connection, http).preview()
        assertEquals(2, http.requests.count { it.uri.path == "/connect/token" })
        val denied = ScriptedHttp(listOf(rkeeperToken, 401 to "secret", rkeeperToken, 401 to "secret"))
        assertEquals(PosFailure.Kind.AUTHENTICATION, assertFailsWith<PosFailure> {
            RkeeperDeliveryCatalogClient(connection, denied).preview()
        }.kind)
        assertEquals(4, denied.calls)
    }

    @Test fun `JWT tokens longer than product IDs are accepted and invalid expiry never grants access`() {
        val jwt = "a".repeat(2048)
        val http = ScriptedHttp(listOf(200 to """{"access_token":"$jwt","expires_in":60}""", rkeeperRestaurants, rkeeperMenu))
        RkeeperDeliveryCatalogClient(connection, http).preview()
        assertEquals("Bearer $jwt", http.requests.last().headers["authorization"])
        listOf("{}", """{"access_token":"x"}""", """{"access_token":"x","expires_in":-1}""",
            """{"access_token":"x","expires_in":60,"token_type":"Basic"}""").forEach { malformed ->
            assertEquals(PosFailure.Kind.INVALID_RESPONSE, assertFailsWith<PosFailure> {
                RkeeperDeliveryCatalogClient(connection, ScriptedHttp(200, malformed)).preview()
            }.kind)
        }
    }

    @Test fun `bad responses and OAuth HTTP failures are sanitized`() {
        mapOf(400 to PosFailure.Kind.AUTHENTICATION, 403 to PosFailure.Kind.AUTHENTICATION,
            429 to PosFailure.Kind.RATE_LIMITED, 500 to PosFailure.Kind.UNAVAILABLE).forEach { (code, kind) ->
            val failure = assertFailsWith<PosFailure> {
                RkeeperDeliveryCatalogClient(connection, ScriptedHttp(code, "secret&+value")).preview()
            }
            assertEquals(kind, failure.kind)
            assertNull(failure.cause)
            assertFalse(failure.stackTraceToString().contains("secret&+value"))
        }
        listOf("{}", """{"result":{}}""", rkeeperMenu.second.replace("1500.50", "-1")).forEach { response ->
            val http = ScriptedHttp(listOf(rkeeperToken, rkeeperRestaurants, 200 to response))
            assertEquals(PosFailure.Kind.INVALID_RESPONSE, assertFailsWith<PosFailure> {
                RkeeperDeliveryCatalogClient(connection, http).preview()
            }.kind)
        }
    }
}
