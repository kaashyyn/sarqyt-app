package com.sarqyt.server.pos

import com.sarqyt.api.PosProvider
import com.sarqyt.server.ScriptedHttp
import java.time.Instant
import kotlin.test.*

internal val posterSpots = 200 to """{"response":[{"spot_id":1,"name":"Пекарня"},{"spot_id":2,"name":"Другая точка"}]}"""
internal val posterCategories = 200 to """{"response":[
 {"category_id":"10","category_name":"Выпечка","parent_category":"0","category_hidden":"0"},
 {"category_id":"20","category_name":"Скрыто","category_hidden":"1"},
 {"category_id":"21","category_name":"Дочерняя","parent_category":"20","category_hidden":"0"}
]}"""
internal val posterProducts = 200 to """{"response":[
 {"product_id":"1","product_name":"Хлеб","type":"3","menu_category_id":"10","unit":"kg","weight_flag":"1",
  "spots":[{"spot_id":"1","visible":"1","price":"123450"},{"spot_id":"2","visible":"1","price":"99999"}]},
 {"product_id":"2","product_name":"Булочка","type":"2","menu_category_id":"10","modifications":[
  {"modificator_id":"8","modificator_name":"Большая","spots":[{"spot_id":"1","visible":"1","price":"24000"}]},
  {"modificator_id":"9","modificator_name":"Скрытый вариант","spots":[{"spot_id":"1","visible":"0","price":"29000"}]}
 ]},
 {"product_id":"3","product_name":"Скрытый товар","type":"3","hidden":"1"},
 {"product_id":"4","product_name":"Полуфабрикат","type":"1"},
 {"product_id":"5","product_name":"Другая точка","type":"3","menu_category_id":"10",
  "spots":[{"spot_id":"2","visible":"1","price":"900"}]},
 {"product_id":"6","product_name":"В скрытой группе","type":"3","menu_category_id":"21"},
 {"product_id":"7","product_name":"Нет в кассе","type":"3","menu_category_id":"10",
  "spots":[{"spot_id":"1","visible":"0","price":"900"}]}
]}"""

class PosterCatalogClientTest {
    private val connection = PosterConnection("poster-shop", "1", "secret-token:&+/?")
    private val time = Instant.parse("2026-11-09T08:00:00Z")

    @Test fun `spot prices are converted from minor units and variant IDs remain separate from iiko sizes`() {
        val http = ScriptedHttp(listOf(posterSpots, posterCategories, posterProducts))
        val preview = PosterCatalogClient(connection, http) { time }.preview()
        assertEquals(PosProvider.POSTER, preview.provider)
        assertEquals("spot:1", preview.menuId)
        assertEquals("Пекарня", preview.menuName)
        assertEquals(listOf("1", "2"), preview.items.map { it.productId })
        assertEquals("1234.50", preview.items.first().sizes.single().sourcePrice)
        assertEquals("kg", preview.items.first().unit)
        assertTrue(preview.items.first().soldByWeight)
        assertEquals("Выпечка", preview.items.first().groupName)
        val variant = preview.items.last().sizes.single()
        assertEquals("8", variant.modificationId)
        assertNull(variant.sizeId)
        assertEquals("240.00", variant.sourcePrice)
        assertTrue(preview.items.last().hasModifiers)
        assertEquals(listOf("/api/spots.getSpots", "/api/menu.getCategories", "/api/menu.getProducts"), http.requests.map { it.uri.path })
        http.requests.forEach {
            assertEquals("https", it.uri.scheme)
            assertEquals("joinposter.com", it.uri.host)
            assertEquals("GET", it.method)
            assertTrue(it.uri.rawQuery.startsWith("token=secret-token%3A%26%2B%2F%3F"))
            assertFalse(it.headers.containsKey("authorization"))
        }
    }

    @Test fun `unknown spot stops before requesting menu`() {
        val http = ScriptedHttp(listOf(posterSpots, posterCategories, posterProducts))
        val wrong = PosterCatalogClient(PosterConnection("other", "99", "secret"), http)
        assertEquals(PosFailure.Kind.ORGANIZATION_ACCESS, assertFailsWith<PosFailure> { wrong.preview() }.kind)
        assertEquals(1, http.calls)
    }

    @Test fun `HTTP 200 vendor authentication and rate errors are not successful empty menus`() {
        mapOf(11 to PosFailure.Kind.AUTHENTICATION, 12 to PosFailure.Kind.AUTHENTICATION,
            20 to PosFailure.Kind.AUTHENTICATION, 700 to PosFailure.Kind.RATE_LIMITED,
            44 to PosFailure.Kind.UNAVAILABLE).forEach { (code, kind) ->
            val http = ScriptedHttp(200, """{"error":{"code":$code,"message":"secret-token"}}""")
            val failure = assertFailsWith<PosFailure> { PosterCatalogClient(connection, http).preview() }
            assertEquals(kind, failure.kind)
            assertNull(failure.cause)
            assertFalse(failure.stackTraceToString().contains("secret-token"))
            assertEquals(1, http.calls)
        }
    }

    @Test fun `bad JSON missing arrays conflicting prices and decimal minor units are rejected`() {
        listOf("secret-token", "{}", "[]").forEach { response ->
            assertEquals(PosFailure.Kind.INVALID_RESPONSE, assertFailsWith<PosFailure> {
                PosterCatalogClient(connection, ScriptedHttp(200, response)).preview()
            }.kind)
        }
        listOf(
            posterProducts.second.replace("123450", "12.5"),
            posterProducts.second.replace("123450", "-1"),
            posterProducts.second.replace("123450", "1e9999999"),
            posterProducts.second.replace("\"spot_id\":\"2\",\"visible\":\"1\",\"price\":\"99999\"", "\"spot_id\":\"1\",\"visible\":\"1\",\"price\":\"99999\""),
        ).forEach { response ->
            val http = ScriptedHttp(listOf(posterSpots, posterCategories, 200 to response))
            assertEquals(PosFailure.Kind.INVALID_RESPONSE, assertFailsWith<PosFailure> { PosterCatalogClient(connection, http).preview() }.kind)
        }
    }

    @Test fun `network failure and redirect cannot disclose token URL or secret`() {
        val http = ScriptedHttp(200, "{}").apply { fail = true }
        val failure = assertFailsWith<PosFailure> { PosterCatalogClient(connection, http).preview() }
        assertEquals(PosFailure.Kind.UNAVAILABLE, failure.kind)
        assertNull(failure.cause)
        assertFalse(failure.stackTraceToString().contains("secret-token"))
        assertEquals(PosFailure.Kind.UNAVAILABLE, assertFailsWith<PosFailure> {
            PosterCatalogClient(connection, ScriptedHttp(302, "secret-token")).preview()
        }.kind)
    }
}
