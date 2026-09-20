package com.sarqyt.server

import com.sarqyt.model.Category
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Users
import com.sarqyt.server.monitor.Monitoring
import com.sarqyt.server.service.AdminService
import com.sarqyt.server.service.MerchantService
import com.sarqyt.server.service.OrderService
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
import kotlin.test.assertTrue

/**
 * Вечерний расчёт с заведением.
 *
 * Деньги покупателя приходят нам целиком, поэтому долю заведения мы
 * переводим сами и отмечаем перевод в панели. Всё, что здесь проверяется,
 * сводится к двум вещам: заведение получает ровно цену боксов, и получает
 * её один раз.
 */
class PayoutSettlementTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:payout-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "SEED_ON_START" -> "false"
            else -> null
        }
    }

    private lateinit var orders: OrderService
    private lateinit var merchants: MerchantService
    private lateinit var admin: AdminService
    private var listingId = 0L
    private val userId = "user-1"
    private val shopId = "merchant-1"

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
            Merchants.insert {
                it[id] = shopId
                it[name] = "Пекарня"
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = "https://example.invalid/x.jpg"
                it[serviceFee] = 350
                it[payoutIban] = "KZ86125KZT5004100100"
                it[payoutBic] = "CASPKZKA"
                it[payoutBin] = "123456789012"
                it[payoutName] = "ИП Асанов"
                it[createdAt] = Instant.now()
            }
            listingId = Listings.insertAndGetId {
                it[merchantId] = shopId
                it[description] = "Бокс"
                it[price] = 1000
                it[oldPrice] = 3000
                it[bagsTotal] = 5
                it[bagsLeft] = 5
                it[pickupFrom] = Instant.now()
                it[pickupTo] = Instant.now().plus(2, ChronoUnit.HOURS)
                it[createdAt] = Instant.now()
            }.value
        }
        orders = OrderService(config)
        merchants = MerchantService(config)
        admin = AdminService(config, Monitoring(secretSegment = ""), orders)
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    /** Оплата бокса — платёж и его подтверждение, как это делает провайдер. */
    private fun buy() = orders.initPayment(userId, listingId).let { intent ->
        orders.confirmPayment(intent.paymentId, "kaspi-${intent.paymentId}")
    }

    /** Покупка с выдачей: ровно так заказ и становится долгом перед заведением. */
    private fun soldAndPickedUp() {
        val order = buy()
        merchants.confirmPickup(shopId, order.pickupCode)
    }

    @Test
    fun `закрытый заказ превращается в долг перед заведением`() {
        soldAndPickedUp()

        val queue = admin.payoutQueue()
        assertEquals(1, queue.merchants.size)
        val row = queue.merchants.first()
        assertEquals(1000, row.pending, "заведению причитается полная цена бокса")
        assertEquals(150, row.commission, "цена за сервис: 15% от 1000 — она остаётся у нас")
        assertEquals(1, row.orders)
        assertEquals("KZ86125KZT5004100100", row.payoutAccount.iban, "переводить без реквизитов некуда")
        assertEquals(1000, queue.pendingTotal)
    }

    @Test
    fun `перевод закрывает заказы и второй раз за них не платит`() {
        soldAndPickedUp()
        soldAndPickedUp()

        val payout = admin.payMerchant(shopId, note = "kaspi 42")
        assertEquals(2000, payout.amount, "два бокса по 1000")
        assertEquals(2, payout.orders)
        assertEquals(300, payout.commission, "два сбора по 15% от 1000")
        assertEquals("KZ86125KZT5004100100", payout.destination, "в истории остаётся счёт на момент перевода")
        assertEquals("ИП Асанов", payout.destinationName, "по имени получателя строку узнают в выписке")

        assertTrue(admin.payoutQueue().merchants.isEmpty(), "долга больше нет")

        // Второе нажатие «перечислил» — самый дорогой промах на этом экране:
        // без отметки в заказах оно отправило бы деньги за тот же день дважды.
        val e = assertFailsWith<ApiException> { admin.payMerchant(shopId, note = "") }
        assertEquals(400, e.status)
    }

    @Test
    fun `долг с момента оплаты и закрытие одного заказа без реестра`() {
        val paid = buy()          // оплачен, ещё не выдан
        soldAndPickedUp()         // оплачен и выдан

        val queue = admin.payoutQueue()
        assertEquals(2000, queue.pendingTotal, "долг — с момента оплаты, выдача не нужна")
        assertEquals(2, queue.owedOrders.size, "каждый заказ виден поштучно")
        assertTrue(queue.owedOrders.any { it.orderId == paid.id && it.amount == 1000 && it.paid == 1150 })

        val payout = admin.payOrder(paid.id)
        assertEquals(1000, payout.amount)
        assertEquals(1, payout.orders)
        assertEquals("", payout.batchId, "без реестра")

        val after = admin.payoutQueue()
        assertEquals(1000, after.pendingTotal, "остался только второй заказ")
        assertTrue(after.owedOrders.none { it.orderId == paid.id })

        val e = assertFailsWith<ApiException> { admin.payOrder(paid.id) }
        assertEquals(409, e.status, "второй раз за тот же заказ не платим")
    }

        @Test
    fun `кабинет заведения видит, что уже перечислено и что ждёт перевода`() {
        soldAndPickedUp()
        admin.payMerchant(shopId, note = "")
        soldAndPickedUp()

        val summary = merchants.payouts(shopId)
        assertEquals(1000, summary.paid, "первый бокс уже переведён")
        assertEquals(1000, summary.pending, "второй ждёт вечернего перевода")
        assertEquals(2000, summary.net, "за всё время заведение заработало обе цены")
        assertEquals(1, summary.payouts.size)
        assertEquals(1000, summary.payouts.first().amount)
    }

    @Test
    fun `отменённый заказ в долг не превращается`() {
        val order = buy()
        orders.cancel(userId, order.id)

        assertTrue(admin.payoutQueue().merchants.isEmpty(), "деньги вернулись покупателю, а не заведению")
        val e = assertFailsWith<ApiException> { admin.payMerchant(shopId, note = "") }
        assertEquals(400, e.status)
    }
}
