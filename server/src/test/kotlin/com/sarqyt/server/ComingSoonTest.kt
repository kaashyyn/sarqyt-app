package com.sarqyt.server

import com.sarqyt.api.ComingSoonUpsertRequest
import com.sarqyt.api.CreateMerchantRequest
import com.sarqyt.model.Category
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.monitor.Monitoring
import com.sarqyt.server.service.AdminService
import com.sarqyt.server.service.CatalogService
import com.sarqyt.server.service.ComingSoonService
import com.sarqyt.server.service.OrderService
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * «Скоро в Sarqyt»: витринное обещание, которым управляет человек.
 *
 * Список переехал из кода в базу ровно потому, что договорённости
 * меняются чаще релизов, — и эти проверки держат то, ради чего переезд
 * затевался: строку видно сразу, снять её можно сразу, а подключившееся
 * заведение уходит из обещаний само.
 */
class ComingSoonTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:soon-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "JWT_SECRET" -> "x".repeat(40)
            else -> null
        }
    }

    private lateinit var soon: ComingSoonService
    private lateinit var admin: AdminService

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction { SchemaUtils.create(*ALL_TABLES) }
        admin = AdminService(config, Monitoring(), OrderService(config))
        soon = ComingSoonService(CatalogService())
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    private fun promise(
        id: String = "flask-kurmangazy",
        name: String = "Flask Specialty Coffee",
        city: String = "almaty",
        address: String = "ул. Курмангазы, 54",
        lat: Double = 43.244406,
        lng: Double = 76.945219,
        published: Boolean = true,
    ) = ComingSoonUpsertRequest(
        id = id, name = name, city = city, address = address,
        lat = lat, lng = lng, category = Category.COFFEE, published = published,
    )

    @Test fun emptyListPromisesNobody() {
        assertTrue(soon.published("almaty").venues.isEmpty())
        assertTrue(soon.all().items.isEmpty())
    }

    @Test fun savedPromiseReachesCustomersWithoutARelease() {
        soon.upsert(promise())
        val venues = soon.published("almaty").venues
        assertEquals(listOf("flask-kurmangazy"), venues.map { it.id })
        assertEquals("ул. Курмангазы, 54", venues.first().address)
    }

    @Test fun deletedPromiseDisappearsAtOnce() {
        soon.upsert(promise())
        soon.delete("flask-kurmangazy")
        assertTrue(soon.published("almaty").venues.isEmpty())
    }

    @Test fun deletingSomethingThatIsNotThereSaysSo() {
        val gone = assertFailsWith<ApiException> { soon.delete("nobody") }
        assertEquals(404, gone.status)
    }

    @Test fun hiddenPromiseStaysInThePanelButNotInTheApp() {
        soon.upsert(promise(published = false))
        assertTrue(soon.published("almaty").venues.isEmpty())
        assertEquals(1, soon.all().items.size)
        assertFalse(soon.all().items.first().published)
    }

    @Test fun editingAPromiseDoesNotCreateASecondOne() {
        soon.upsert(promise())
        soon.upsert(promise(name = "Flask Coffee"))
        val items = soon.all().items
        assertEquals(1, items.size)
        assertEquals("Flask Coffee", items.first().venue.name)
    }

    @Test fun promiseOfAnotherCityIsNotShownHere() {
        soon.upsert(promise(id = "astana-one", city = "astana", lat = 51.128207, lng = 71.430420))
        assertTrue(soon.published("almaty").venues.isEmpty())
        assertEquals(1, soon.published("astana").venues.size)
    }

    @Test fun withoutACityWePromiseNothingRatherThanEverything() {
        soon.upsert(promise())
        assertTrue(soon.published(null).venues.isEmpty())
        assertTrue(soon.published("").venues.isEmpty())
    }

    @Test fun connectedVenueLeavesThePromiseOnItsOwn() {
        soon.upsert(promise())
        // Заведение подключилось: карточка в каталоге и обещание рядом —
        // это одна и та же кофейня, показывать её дважды нельзя.
        admin.createMerchant(
            CreateMerchantRequest(
                name = "Flask Specialty Coffee", city = "almaty", address = "ул. Курмангазы, 54",
                category = Category.COFFEE, lat = 43.244406, lng = 76.945219, ownerEmail = "", active = true,
            ),
        )
        assertTrue(soon.published("almaty").venues.isEmpty())

        // В панели строка остаётся, но помечена: иначе непонятно, почему
        // она есть здесь и её нет в приложении.
        assertTrue(soon.all().items.first().liveInCatalog)
    }

    @Test fun badIdIsRefused() {
        val bad = assertFailsWith<ApiException> { soon.upsert(promise(id = "флask kurmangazy")) }
        assertEquals(400, bad.status)
    }

    @Test fun coordinatesOutsideTheWorldAreRefused() {
        val bad = assertFailsWith<ApiException> { soon.upsert(promise(lat = 143.0)) }
        assertEquals(400, bad.status)
    }

    @Test fun nameIsRequired() {
        val bad = assertFailsWith<ApiException> { soon.upsert(promise(name = "   ")) }
        assertEquals(400, bad.status)
    }
}
