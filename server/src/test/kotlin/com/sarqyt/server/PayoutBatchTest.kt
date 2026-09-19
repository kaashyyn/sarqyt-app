package com.sarqyt.server

import com.sarqyt.api.PayoutStatus
import com.sarqyt.model.Category
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Users
import com.sarqyt.server.monitor.Monitoring
import com.sarqyt.server.service.AdminService
import com.sarqyt.server.service.MerchantService
import com.sarqyt.server.service.OrderService
import com.sarqyt.server.service.PAYOUT_KNP
import com.sarqyt.server.service.payoutKbe
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Вечерний расчёт одним реестром.
 *
 * Переводы делались по одному: человек открывал Kaspi, набирал реквизиты
 * с экрана панели и возвращался нажать «Перечислил». Здесь проверяется
 * то же самое, но пачкой — и главное в этом не скорость, а то, что
 * реквизиты в банк уезжают из базы, а не из-под пальцев.
 *
 * Проверок три: в файл попадают все, кому должны, и ровно по одному разу;
 * заведение без счёта не попадает, но и не теряется; вернувшийся из банка
 * перевод возвращает свои заказы в очередь.
 */
class PayoutBatchTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:payout-batch-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "SEED_ON_START" -> "false"
            else -> null
        }
    }

    private lateinit var orders: OrderService
    private lateinit var merchants: MerchantService
    private lateinit var admin: AdminService

    private val userId = "user-1"

    /** Пекарня с реквизитами ТОО: ей реестр платит. */
    private val bakery = "merchant-bakery"
    private var bakeryListing = 0L

    /** Кофейня, которая счёт ещё не назвала: её реестр обязан пропустить. */
    private val coffee = "merchant-coffee"
    private var coffeeListing = 0L

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            Users.insert {
                it[id] = userId
                it[email] = "guest@example.com"
                it[phone] = "+77001234567"
                it[firstName] = "Таир"
                it[createdAt] = Instant.now()
            }
            bakeryListing = venue(
                id = bakery,
                name = "Пекарня",
                price = 1000,
                iban = "KZ86125KZT5004100100",
                bin = "230540016437",
                payee = "ТОО Пекарня",
            )
            coffeeListing = venue(
                id = coffee,
                name = "Кофейня",
                price = 2000,
                iban = "",
                bin = "",
                payee = "",
            )
        }
        orders = OrderService(config)
        merchants = MerchantService(config)
        admin = AdminService(config, Monitoring(secretSegment = ""), orders)
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    private fun venue(id: String, name: String, price: Int, iban: String, bin: String, payee: String): Long {
        Merchants.insert {
            it[Merchants.id] = id
            it[Merchants.name] = name
            it[category] = Category.BAKERY
            it[city] = "almaty"
            it[lat] = 43.25
            it[lng] = 76.94
            it[address] = "Абая, 1"
            it[imageUrl] = "https://example.invalid/x.jpg"
            it[serviceFee] = 350
            it[payoutIban] = iban.ifBlank { null }
            it[payoutBic] = if (iban.isBlank()) "" else "CASPKZKA"
            it[payoutBin] = bin
            it[payoutName] = payee
            it[createdAt] = Instant.now()
        }
        return Listings.insertAndGetId {
            it[merchantId] = id
            it[description] = "Бокс"
            it[Listings.price] = price
            it[oldPrice] = price * 3
            it[bagsTotal] = 5
            it[bagsLeft] = 5
            it[pickupFrom] = Instant.now()
            it[pickupTo] = Instant.now().plus(2, ChronoUnit.HOURS)
            it[createdAt] = Instant.now()
        }.value
    }

    /** Покупка с выдачей: ровно так заказ и становится долгом заведения. */
    private fun soldAndPickedUp(merchantId: String, listingId: Long) {
        val intent = orders.initPayment(userId, listingId)
        val order = orders.confirmPayment(intent.paymentId, "kaspi-${intent.paymentId}")
        merchants.confirmPickup(merchantId, order.pickupCode)
    }

    @Test
    fun `реестр собирает всех, кому должны, и закрывает их заказы разом`() {
        soldAndPickedUp(bakery, bakeryListing)
        soldAndPickedUp(bakery, bakeryListing)
        soldAndPickedUp(coffee, coffeeListing)

        val batch = admin.payBatch("реестр от 11 сентября")

        assertEquals(1, batch.payouts.size, "кофейня без счёта в файл попасть не может")
        val payout = batch.payouts.first()
        assertEquals(bakery, payout.merchantId)
        assertEquals(2000, payout.amount, "две коробки по тысяче — цена за сервис сверху и остаётся у нас")
        assertEquals(2, payout.orders)
        assertEquals(PayoutStatus.PENDING, payout.status, "деньги ещё у нас: файл только собран")
        assertEquals(batch.batchId, payout.batchId)
        assertEquals(2000, batch.total)

        // Пропущенное заведение не молчит: иначе о нём вспомнят через
        // неделю и не от нас.
        assertEquals(1, batch.skipped.size)
        val skipped = batch.skipped.first()
        assertEquals(coffee, skipped.merchantId)
        assertEquals(2000, skipped.pending, "долг за ним остаётся целиком")
        assertTrue("реквизит" in skipped.reason, "причина должна называть саму причину: ${skipped.reason}")

        // Заказы закреплены за переводом сразу, до отправки файла в банк:
        // второй реестр, собранный следом, увёз бы их ещё раз.
        assertFailsWith<ApiException> { admin.payBatch("") }

        val queue = admin.payoutQueue()
        assertEquals(1, queue.merchants.size, "в очереди осталась только кофейня")
        assertEquals(coffee, queue.merchants.first().merchantId)
    }

    @Test
    fun `в файле для банка лежат реквизиты, КНП и сумма`() {
        soldAndPickedUp(bakery, bakeryListing)
        val batch = admin.payBatch("")

        val csv = admin.payoutRegistry(batch.batchId)
        val row = csv.lineSequence().drop(1).first { it.isNotBlank() }.split(";")

        assertEquals("ТОО Пекарня", row[0], "получатель — как он записан в банке")
        assertEquals("230540016437", row[1])
        assertEquals("KZ86125KZT5004100100", row[2])
        assertEquals("CASPKZKA", row[3])
        assertEquals("1000", row[4])
        assertEquals(PAYOUT_KNP, row[5], "оплата за товар, а не за услугу")
        assertEquals("17", row[6], "ТОО — юрлицо-резидент")
        assertTrue(batch.payouts.first().id in row[7], "по назначению платежа перевод и находят")

        // Заголовок нужен импорту в банке: без него колонки сопоставляют
        // наугад, и сумма уезжает в поле БИН.
        assertTrue(csv.lineSequence().first().contains("IBAN"))
    }

    @Test
    fun `вернувшийся перевод возвращает заказы в очередь`() {
        soldAndPickedUp(bakery, bakeryListing)
        val payout = admin.payBatch("").payouts.first()

        admin.setPayoutStatus(payout.id, PayoutStatus.SENT, "реестр подписан")
        val returned = admin.setPayoutStatus(payout.id, PayoutStatus.RETURNED, "возврат: неверный счёт")
        assertEquals(PayoutStatus.RETURNED, returned.status)

        val queue = admin.payoutQueue()
        assertEquals(1000, queue.merchants.first { it.merchantId == bakery }.pending, "долг вернулся целиком")

        // Заведение не должно увидеть эти деньги как полученные.
        assertEquals(0, merchants.payouts(bakery).paid)
        assertTrue(merchants.payouts(bakery).payouts.isEmpty(), "перевода, которого не было, в истории нет")

        // Из возврата пути нет: деньги уйдут новой строкой в новом реестре.
        assertFailsWith<ApiException> { admin.setPayoutStatus(payout.id, PayoutStatus.SETTLED, "") }

        val again = admin.payBatch("реестр следующего дня")
        assertEquals(1000, again.total, "те же заказы уезжают заново")
        assertFalse(again.payouts.first().id == payout.id, "новая строка, а не воскресшая старая")
    }

    @Test
    fun `перевод доходит до выписки`() {
        soldAndPickedUp(bakery, bakeryListing)
        val payout = admin.payBatch("").payouts.first()

        admin.setPayoutStatus(payout.id, PayoutStatus.SENT, "")
        val settled = admin.setPayoutStatus(payout.id, PayoutStatus.SETTLED, "№ 4417 в выписке")
        assertEquals(PayoutStatus.SETTLED, settled.status)
        assertEquals("№ 4417 в выписке", settled.note, "по номеру операции строку и узнают")

        // Возврат в реестр невозможен: файл уже в банке.
        assertFailsWith<ApiException> { admin.setPayoutStatus(payout.id, PayoutStatus.PENDING, "") }

        assertEquals(1000, merchants.payouts(bakery).paid)
    }

    @Test
    fun `КБе выводится из номера получателя`() {
        assertEquals("17", payoutKbe("230540016437"), "БИН ТОО: пятый знак — 4")
        assertEquals("19", payoutKbe("910820300123"), "ИИН физлица")
        assertEquals("19", payoutKbe("940660000123"), "БИН ИП: пятый знак — 6")
        assertEquals("27", payoutKbe("180550001234"), "юрлицо-нерезидент")
        assertEquals("19", payoutKbe(""), "пустой номер не должен ронять сборку файла")
    }
}
