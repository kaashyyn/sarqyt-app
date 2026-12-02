package com.sarqyt.server

import com.sarqyt.api.CreateMerchantRequest
import com.sarqyt.model.Category
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.monitor.Monitoring
import com.sarqyt.server.service.AdminService
import com.sarqyt.server.service.CatalogService
import com.sarqyt.server.service.MerchantService
import com.sarqyt.server.service.OrderService
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Заведение, заведённое из админки без заявки.
 *
 * Договариваться начинают с людьми, а не с формой на сайте: витрина в
 * районе должна быть не пустой к тому дню, когда кофейня придёт
 * подключаться. Кабинет при этом заводится тот же самый.
 */
class MerchantCreationTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:create-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "JWT_SECRET" -> "x".repeat(40)
            else -> null
        }
    }

    private lateinit var admin: AdminService
    private lateinit var merchants: MerchantService
    private lateinit var catalog: CatalogService

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction { SchemaUtils.create(*ALL_TABLES) }
        merchants = MerchantService(config)
        catalog = CatalogService()
        admin = AdminService(config, Monitoring(), OrderService(config))
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    private fun request(
        name: String = "Flask Specialty Coffee",
        city: String = "almaty",
        address: String = "пр. Аль-Фараби, 77/8",
        lat: Double = 43.218239,
        lng: Double = 76.928188,
        ownerEmail: String = "",
        active: Boolean = true,
    ) = CreateMerchantRequest(
        name = name, city = city, address = address, category = Category.COFFEE,
        lat = lat, lng = lng, ownerEmail = ownerEmail, active = active,
    )

    @Test fun createdVenueReachesTheCatalogAndItsOwnDashboard() {
        val created = admin.createMerchant(request())

        val venues = catalog.venues("almaty")
        assertEquals(1, venues.size)
        assertEquals("Flask Specialty Coffee", venues.first().name)
        assertEquals("пр. Аль-Фараби, 77/8", venues.first().address)

        // Код входа выдаётся сразу: заведение заводят до того, как у
        // него появится почта, и войти ему больше нечем.
        assertEquals(created.merchantId, merchants.loginByCode(created.loginCode).id)
    }

    @Test fun venuePreparedInAdvanceStaysOffTheCatalog() {
        admin.createMerchant(request(active = false))
        assertTrue(catalog.venues("almaty").isEmpty())
    }

    @Test fun secondPressOfTheButtonDoesNotDoubleTheVenue() {
        admin.createMerchant(request())
        val again = assertFailsWith<ApiException> { admin.createMerchant(request()) }
        assertEquals(409, again.status)
        assertEquals(1, transaction { Merchants.selectAll().count() })
    }

    @Test fun otherBranchesOfTheSameChainAreNotADuplicate() {
        admin.createMerchant(request())
        admin.createMerchant(request(address = "ул. Курмангазы, 54", lat = 43.244406, lng = 76.945219))
        assertEquals(2, catalog.venues("almaty").size)
    }

    @Test fun ownerEmailMayBeSharedByBranches() {
        admin.createMerchant(request(ownerEmail = "owner@flask.kz"))
        admin.createMerchant(
            request(name = "Buna Tea", address = "ул. Рыскулбекова, 26/1", lat = 43.206150, lng = 76.878149, ownerEmail = "OWNER@flask.kz"),
        )
        assertEquals(2, transaction { Merchants.selectAll().where { Merchants.ownerEmail eq "owner@flask.kz" }.count() })
    }

    @Test fun unknownCityIsRefusedBeforeAnythingIsWritten() {
        val bad = assertFailsWith<ApiException> { admin.createMerchant(request(city = "paris")) }
        assertEquals(400, bad.status)
        assertEquals(0, transaction { Merchants.selectAll().count() })
    }

    @Test fun blankNameAndAddressAreRefused() {
        assertEquals(400, assertFailsWith<ApiException> { admin.createMerchant(request(name = "  ")) }.status)
        assertEquals(400, assertFailsWith<ApiException> { admin.createMerchant(request(address = " ")) }.status)
    }

    @Test fun coordinatesOutsideTheGlobeAreRefused() {
        assertEquals(400, assertFailsWith<ApiException> { admin.createMerchant(request(lat = 143.0)) }.status)
    }

    @Test fun loginCodeIsStoredHashedOnly() {
        val created = admin.createMerchant(request())
        val stored = transaction {
            Merchants.selectAll().where { Merchants.id eq created.merchantId }.single()[Merchants.loginCodeHash]
        }
        assertTrue(stored != null && !stored.contains(created.loginCode))
    }
}
