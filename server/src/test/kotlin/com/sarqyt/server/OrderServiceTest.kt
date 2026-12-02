package com.sarqyt.server

import com.sarqyt.api.PaymentStatus
import com.sarqyt.model.Category
import com.sarqyt.model.OrderStatus
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Payments
import com.sarqyt.server.db.Users
import com.sarqyt.server.service.CatalogService
import com.sarqyt.server.service.MerchantService
import com.sarqyt.server.service.OrderService
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Тесты на бизнес-правила, из-за которых в клиенте были баги:
 * перепродажа бокса, накрутка эко-статистики отменами и повторная выдача.
 */
class OrderServiceTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:test-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "SEED_ON_START" -> "false"
            "ORDER_SAVED_CO2_KG" -> "1.75"
            else -> null
        }
    }

    private lateinit var orders: OrderService
    private lateinit var merchants: MerchantService
    private var listingId = 0L
    private val userId = "user-1"
    private val shopId = "merchant-1"

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*com.sarqyt.server.db.ALL_TABLES)

            Users.insert {
                it[id] = userId
                it[phone] = "+77001234567"
                it[createdAt] = Instant.now()
            }
            Merchants.insert {
                it[id] = shopId
                it[name] = "Тестовая пекарня"
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = "https://example.invalid/x.jpg"
                it[loginCode] = "TEST-1"
                it[createdAt] = Instant.now()
            }
            listingId = Listings.insertAndGetId {
                it[Listings.merchantId] = shopId
                it[description] = "Бокс"
                it[price] = 1000
                it[oldPrice] = 3000
                it[bagsTotal] = 2
                it[bagsLeft] = 2
                it[pickupFrom] = Instant.now()
                it[pickupTo] = Instant.now().plus(2, ChronoUnit.HOURS)
                it[createdAt] = Instant.now()
            }.value
        }
        orders = OrderService(config)
        merchants = MerchantService(config)
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*com.sarqyt.server.db.ALL_TABLES) }

    private fun bagsLeft(): Int = transaction {
        Listings.selectAll().where { Listings.id eq listingId }.first()[Listings.bagsLeft]
    }

    /**
     * Двигает окно выдачи на завтра.
     *
     * Нужно тестам правки: день берётся у самой позиции, а проверка
     * «окно уже прошло» смотрит на часы. С окном на сегодня такой тест
     * зеленел бы днём и падал бы в ночном прогоне.
     */
    private fun moveWindowToTomorrow() = transaction {
        val start = Instant.now().plus(1, ChronoUnit.DAYS)
        Listings.update({ Listings.id eq listingId }) {
            it[pickupFrom] = start
            it[pickupTo] = start.plus(2, ChronoUnit.HOURS)
        }
    }

    private fun buy(): com.sarqyt.model.Order {
        val intent = orders.initPayment(userId, listingId)
        return orders.confirmPayment(intent.paymentId, "kaspi-${intent.paymentId}")
    }

    @Test
    fun `expired orders close even for withdrawn listings without changing stock or money`() {
        val order = buy()
        val cutoff = Instant.now().minusSeconds(3600)
        transaction {
            Listings.update({ Listings.id eq listingId }) {
                it[pickupTo] = cutoff
                it[active] = false
            }
        }
        assertEquals(0, merchants.expireStaleOrders("another-merchant"))
        assertEquals(1, merchants.expireStaleOrders())
        assertEquals(0, merchants.expireStaleOrders())
        assertEquals(OrderStatus.NO_SHOW, merchants.orders(shopId).single().status)
        assertEquals(1, bagsLeft())
        val payouts = merchants.payouts(shopId)
        assertEquals(1150, payouts.gross)
        assertEquals(150, payouts.commission)
        assertEquals(1000, payouts.net)
        transaction {
            val row = com.sarqyt.server.db.Orders.selectAll().single()
            assertEquals(order.id, row[com.sarqyt.server.db.Orders.id])
            assertNotNull(row[com.sarqyt.server.db.Orders.closedAt])
        }
    }

    @Test
    fun `expiry uses pickup deadline including exact boundary and keeps open windows`() {
        buy()
        val deadline = Instant.parse("2030-01-02T18:00:00Z")
        transaction { Listings.update({ Listings.id eq listingId }) { it[pickupTo] = deadline } }
        assertEquals(0, merchants.expireStaleOrders(now = deadline.minusSeconds(1)))
        assertEquals(OrderStatus.ACTIVE, merchants.orders(shopId).single().status)
        assertEquals(1, merchants.expireStaleOrders(now = deadline))
        assertEquals(OrderStatus.NO_SHOW, merchants.orders(shopId).single().status)
    }

    @Test
    fun `dashboard refresh closes old active orders without waiting for worker`() {
        buy()
        transaction {
            Listings.update({ Listings.id eq listingId }) { it[pickupTo] = Instant.now().minusSeconds(86400) }
        }
        assertEquals(OrderStatus.NO_SHOW, merchants.orders(shopId).single().status)
    }

    @Test
    fun `expiry preserves picked up and cancelled orders`() {
        val pickedUp = buy()
        val cancelled = buy()
        merchants.confirmPickup(shopId, pickedUp.pickupCode)
        orders.cancel(userId, cancelled.id)
        val before = merchants.orders(shopId).associate { it.id to it.status }
        transaction {
            Listings.update({ Listings.id eq listingId }) { it[pickupTo] = Instant.now().minusSeconds(86400) }
        }
        assertEquals(0, merchants.expireStaleOrders())
        assertEquals(before, merchants.orders(shopId).associate { it.id to it.status })
    }

    @Test
    fun `payment keeps its service fee when listing price changes`() {
        val payment = orders.initPayment(userId, listingId)
        transaction { Listings.update({ Listings.id eq listingId }) { it[price] = 2000 } }
        orders.confirmPayment(payment.paymentId, "snapshot")
        transaction {
            val row = com.sarqyt.server.db.Orders.selectAll().single()
            assertEquals(1150, row[com.sarqyt.server.db.Orders.pricePaid])
            assertEquals(150, row[com.sarqyt.server.db.Orders.serviceFee])
        }
    }

    @Test
    fun `pending payment from old tariff keeps original service fee`() {
        val payment = orders.initPayment(userId, listingId)
        transaction {
            Payments.update({ Payments.id eq payment.paymentId }) {
                it[amount] = 1380
                it[serviceFee] = null
            }
        }
        orders.confirmPayment(payment.paymentId, "legacy")
        transaction {
            assertEquals(380, com.sarqyt.server.db.Orders.selectAll().single()[com.sarqyt.server.db.Orders.serviceFee])
        }
    }

    @Test
    fun `бокс нельзя продать больше, чем есть`() {
        buy()
        buy()
        assertEquals(0, bagsLeft())

        val e = assertFailsWith<ApiException> { orders.initPayment(userId, listingId) }
        assertEquals(com.sarqyt.api.ErrorCode.SOLD_OUT, e.code)
        assertEquals(0, bagsLeft(), "неудачная попытка не должна уводить остаток в минус")
    }

    @Test
    fun `резерв бокса происходит до подтверждения оплаты`() {
        orders.initPayment(userId, listingId)
        assertEquals(1, bagsLeft(), "бокс должен быть занят сразу, иначе его купит второй покупатель")
        assertTrue(orders.orders(userId).isEmpty(), "заказа быть не должно, пока оплата не подтверждена")
    }

    @Test
    fun `неудачная оплата возвращает бокс на витрину`() {
        val intent = orders.initPayment(userId, listingId)
        assertEquals(1, bagsLeft())
        orders.failPayment(intent.paymentId)
        assertEquals(2, bagsLeft())
        assertTrue(orders.orders(userId).isEmpty())
    }

    @Test
    fun `цена за сервис растёт вместе с ценой бокса`() {
        // 1000 ₸: 15% = 150.
        assertEquals(1150, orders.initPayment(userId, listingId).amount)

        transaction {
            Listings.update({ Listings.id eq listingId }) { it[price] = 2500 }
        }

        // 2500 ₸: 15% = 375.
        assertEquals(2875, orders.initPayment(userId, listingId).amount)
    }

    @Test
    fun `цена за сервис округляется до тенге вверх с половины`() {
        transaction {
            // 15% от 1250 — 187,5 ₸, округляем до 188.
            Listings.update({ Listings.id eq listingId }) { it[price] = 1250 }
        }
        assertEquals(1250 + 188, orders.initPayment(userId, listingId).amount)
    }

    @Test
    fun `витрина показывает ту же цену за сервис, что спишет сервер`() {
        val listing = CatalogService().listings(city = "almaty", category = Category.ALL)
            .first { it.id.toLong() == listingId }
        val intent = orders.initPayment(userId, listingId)

        assertEquals(listing.totalPrice, intent.amount, "в карточке и в платеже сумма должна совпадать")
    }

    @Test
    fun `правка позиции не отбирает уже оплаченные боксы`() {
        moveWindowToTomorrow()
        // Из двух боксов один куплен: свободным остаётся один.
        buy()
        assertEquals(1, bagsLeft())

        // Заведение вспоминает, что боксов на самом деле три.
        val updated = merchants.updateListing(
            merchantId = shopId,
            listingId = listingId,
            description = "Бокс",
            price = 1100,
            oldPrice = 3000,
            bags = 3,
            from = "10:00",
            to = "23:30",
        )

        assertEquals(3, updated.bagsTotal)
        assertEquals(2, bagsLeft(), "проданный бокс остаётся проданным: свободных 3 − 1")
        assertEquals(1100, updated.price)
    }

    @Test
    fun `меньше уже разобранного выставить нельзя`() {
        moveWindowToTomorrow()
        buy()
        buy()

        val e = assertFailsWith<ApiException> {
            merchants.updateListing(
                merchantId = shopId,
                listingId = listingId,
                description = "Бокс",
                price = 1000,
                oldPrice = 3000,
                bags = 1,
                from = "10:00",
                to = "23:30",
            )
        }
        assertEquals(400, e.status)
        assertEquals(0, bagsLeft(), "остаток не должен уйти в минус")
    }

    @Test
    fun `чужую позицию править нельзя`() {
        moveWindowToTomorrow()
        transaction {
            Merchants.insert {
                it[id] = "merchant-3"
                it[name] = "Соседнее заведение"
                it[category] = Category.CAFE
                it[city] = "almaty"
                it[lat] = 43.2
                it[lng] = 76.9
                it[address] = "Абая, 2"
                it[imageUrl] = "https://example.invalid/z.jpg"
                it[loginCode] = "TEST-3"
                it[createdAt] = Instant.now()
            }
        }
        val e = assertFailsWith<ApiException> {
            merchants.updateListing(
                merchantId = "merchant-3",
                listingId = listingId,
                description = "Бокс",
                price = 100,
                oldPrice = 3000,
                bags = 5,
                from = "10:00",
                to = "23:30",
            )
        }
        assertEquals(404, e.status)
    }

    @Test
    fun `правка не пропускает старую цену ниже новой`() {
        moveWindowToTomorrow()
        val e = assertFailsWith<ApiException> {
            merchants.updateListing(
                merchantId = shopId,
                listingId = listingId,
                description = "Бокс",
                price = 2000,
                oldPrice = 1500,
                bags = 2,
                from = "10:00",
                to = "23:30",
            )
        }
        assertEquals(400, e.status)
    }

    @Test
    fun `отказ покупателя возвращает бокс сразу, не дожидаясь таймера`() {
        val intent = orders.initPayment(userId, listingId)
        assertEquals(1, bagsLeft(), "бокс снят с витрины на время оплаты")

        assertTrue(orders.cancelPayment(userId, intent.paymentId))

        assertEquals(2, bagsLeft(), "закрыл окно оплаты — бокс сразу вернулся на витрину")
        assertTrue(orders.orders(userId).isEmpty())
        val (status, _) = orders.paymentStatus(userId, intent.paymentId)
        assertEquals(PaymentStatus.FAILED, status)
    }

    @Test
    fun `кабинет отличает неоплаченный резерв от продажи`() {
        buy()
        val pending = orders.initPayment(userId, listingId)

        val held = merchants.listings(shopId).single()
        assertEquals(0, held.bagsLeft)
        assertEquals(1, held.bagsSold, "оплачен только один бокс")
        assertEquals(1, held.bagsReserved, "второй ждёт оплаты, а не продан")

        assertTrue(orders.cancelPayment(userId, pending.paymentId))
        val released = merchants.listings(shopId).single()
        assertEquals(1, released.bagsLeft)
        assertEquals(1, released.bagsSold)
        assertEquals(0, released.bagsReserved)
    }

    @Test
    fun `повторный отказ не возвращает бокс дважды`() {
        val intent = orders.initPayment(userId, listingId)
        assertTrue(orders.cancelPayment(userId, intent.paymentId))
        assertFalse(orders.cancelPayment(userId, intent.paymentId))
        assertEquals(2, bagsLeft(), "остаток не должен превысить то, что заведение выставило")
    }

    @Test
    fun `отказ после оплаты не отдаёт оплаченный бокс другому покупателю`() {
        val intent = orders.initPayment(userId, listingId)
        orders.confirmPayment(intent.paymentId, "kaspi-1")
        assertEquals(1, bagsLeft())

        assertFalse(orders.cancelPayment(userId, intent.paymentId), "платить уже поздно отменять")

        assertEquals(1, bagsLeft(), "бокс оплачен и остаётся за покупателем")
        assertEquals(1, orders.orders(userId).size)
    }

    @Test
    fun `чужой платёж отменить нельзя`() {
        val intent = orders.initPayment(userId, listingId)
        val e = assertFailsWith<ApiException> { orders.cancelPayment("someone-else", intent.paymentId) }
        assertEquals(404, e.status)
        assertEquals(1, bagsLeft(), "чужой резерв остаётся на месте")
    }

    @Test
    fun `повторный вебхук не создаёт второй заказ`() {
        val intent = orders.initPayment(userId, listingId)
        val first = orders.confirmPayment(intent.paymentId, "kaspi-1")
        val second = orders.confirmPayment(intent.paymentId, "kaspi-1")

        assertEquals(first.id, second.id)
        assertEquals(1, orders.orders(userId).size)
        val (status, _) = orders.paymentStatus(userId, intent.paymentId)
        assertEquals(PaymentStatus.SUCCESS, status)
    }

    @Test
    fun `отменённый заказ не учитывается в накопленной экономии`() {
        val order = buy()
        val (moneyBefore, co2Before) = orders.savings(userId)
        assertEquals(1850, moneyBefore, "3000 − (1000 + цена за сервис 150)")
        assertTrue(co2Before > 0f)

        orders.cancel(userId, order.id)

        val (moneyAfter, co2After) = orders.savings(userId)
        assertEquals(0, moneyAfter, "именно этот счётчик раньше накручивался отменами")
        assertEquals(0f, co2After)
        assertEquals(2, bagsLeft(), "бокс должен вернуться на витрину")
    }

    @Test
    fun `неявка остаётся в выручке заведения, но не возвращает бокс`() {
        val order = buy()
        merchants.markNoShow(shopId, order.id)

        assertEquals(1, bagsLeft(), "еда собрана и списана — бокс не возвращается")
        val payouts = merchants.payouts(shopId)
        assertEquals(1150, payouts.gross, "покупатель заплатил цену бокса и цену за сервис")
        assertEquals(150, payouts.commission, "цена за сервис: 15% от 1000")
        assertEquals(1000, payouts.net, "заведению уходит полная цена бокса")

        val (money, _) = orders.savings(userId)
        assertEquals(0, money, "покупателю неявка экономию не засчитывает")
    }

    @Test
    fun `выдача по коду закрывает заказ и повторно не срабатывает`() {
        val order = buy()
        assertTrue(order.pickupCode.isNotBlank())

        val closed = merchants.confirmPickup(shopId, order.pickupCode)
        assertEquals(OrderStatus.PICKED_UP, closed.status)

        val e = assertFailsWith<ApiException> { merchants.confirmPickup(shopId, order.pickupCode) }
        assertEquals(com.sarqyt.api.ErrorCode.ORDER_ALREADY_CLOSED, e.code)
    }

    @Test
    fun `чужой код не выдаётся другим заведением`() {
        val order = buy()
        transaction {
            Merchants.insert {
                it[id] = "merchant-2"
                it[name] = "Другое заведение"
                it[category] = Category.CAFE
                it[city] = "astana"
                it[lat] = 51.1
                it[lng] = 71.4
                it[address] = "Достык, 1"
                it[imageUrl] = "https://example.invalid/y.jpg"
                it[loginCode] = "TEST-2"
                it[createdAt] = Instant.now()
            }
        }
        val e = assertFailsWith<ApiException> { merchants.confirmPickup("merchant-2", order.pickupCode) }
        assertEquals(com.sarqyt.api.ErrorCode.ORDER_NOT_FOUND, e.code)
    }

    @Test
    fun `нельзя отменить чужой заказ`() {
        val order = buy()
        val e = assertFailsWith<ApiException> { orders.cancel("user-other", order.id) }
        assertEquals(com.sarqyt.api.ErrorCode.ORDER_NOT_FOUND, e.code)
    }

    @Test
    fun `заказ по закрывшемуся окну выдачи не оформляется`() {
        val expired = transaction {
            Listings.insertAndGetId {
                it[Listings.merchantId] = shopId
                it[description] = "Просроченный бокс"
                it[price] = 500
                it[oldPrice] = 1500
                it[bagsTotal] = 5
                it[bagsLeft] = 5
                it[pickupFrom] = Instant.now().minus(3, ChronoUnit.HOURS)
                it[pickupTo] = Instant.now().minus(1, ChronoUnit.HOURS)
                it[createdAt] = Instant.now()
            }.value
        }
        val e = assertFailsWith<ApiException> { orders.initPayment(userId, expired) }
        assertEquals(com.sarqyt.api.ErrorCode.PICKUP_WINDOW_PASSED, e.code)
    }

    @Test
    fun `заказ содержит код выдачи и сумму`() {
        val order = buy()
        assertNotNull(order.pickupCode)
        // Шесть цифр вместо четырёх: четырёхзначный код подбирался и мог
        // совпасть с чужим активным заказом того же заведения.
        assertEquals(6, order.pickupCode.length)
        assertEquals(1150, order.pricePaid, "цена бокса плюс цена за сервис 15%")
        assertEquals(1850, order.savedMoney)
        assertEquals(OrderStatus.ACTIVE, order.status)
    }

    // ── Регрессы аудита ──────────────────────────────────────

    @Test
    fun `неоплаченный резерв возвращается на витрину по таймауту`() {
        // Раньше бокс держался вечно: вернуть его мог только вебхук Kaspi,
        // а он не приходит, если человек закрыл окно оплаты. Один
        // покупатель обнулял склад заведения запросом на каждый бокс.
        val intent = orders.initPayment(userId, listingId)
        assertEquals(1, bagsLeft())

        assertEquals(0, orders.releaseStalePayments(), "свежий платёж трогать нельзя")

        transaction {
            Payments.update({ Payments.id eq intent.paymentId }) {
                it[expiresAt] = Instant.now().minus(5, ChronoUnit.MINUTES)
            }
        }
        assertEquals(1, orders.releaseStalePayments())
        assertEquals(2, bagsLeft(), "бокс должен вернуться на витрину")

        val status = transaction {
            Payments.selectAll().where { Payments.id eq intent.paymentId }.first()[Payments.status]
        }
        assertEquals(PaymentStatus.FAILED, status)
    }

    @Test
    fun `подтверждённый платёж таймаутом не трогается`() {
        val order = buy()
        transaction {
            Payments.update({ Payments.orderId eq order.id }) {
                it[createdAt] = Instant.now().minus(20, ChronoUnit.MINUTES)
            }
        }
        assertEquals(0, orders.releaseStalePayments(), "оплаченный бокс возвращать нельзя")
        assertEquals(1, bagsLeft())
    }

    @Test
    fun `больше трёх незакрытых платежей на человека не заводится`() {
        // Потолок против исчерпания склада: без него хватало по запросу
        // на бокс, чтобы витрина заведения опустела.
        val big = transaction {
            Listings.insertAndGetId {
                it[Listings.merchantId] = shopId
                it[description] = "Много боксов"
                it[price] = 900
                it[oldPrice] = 2000
                it[bagsTotal] = 20
                it[bagsLeft] = 20
                it[pickupFrom] = Instant.now()
                it[pickupTo] = Instant.now().plus(2, ChronoUnit.HOURS)
                it[createdAt] = Instant.now()
            }.value
        }
        repeat(3) { orders.initPayment(userId, big) }

        val e = assertFailsWith<ApiException> { orders.initPayment(userId, big) }
        assertEquals(com.sarqyt.api.ErrorCode.TOO_MANY_REQUESTS, e.code)

        val left = transaction {
            Listings.selectAll().where { Listings.id eq big }.first()[Listings.bagsLeft]
        }
        assertEquals(17, left, "отбитая попытка не должна резервировать бокс")
    }

    @Test
    fun `выданный заказ больше нельзя отменить`() {
        // Гонка «выдача против отмены»: раньше статус проверялся отдельным
        // SELECT, а UPDATE шёл по одному id — проходили оба, и человек
        // получал и бокс, и возврат денег.
        val order = buy()
        merchants.confirmPickup(shopId, order.pickupCode)

        val e = assertFailsWith<ApiException> { orders.cancel(userId, order.id) }
        assertEquals(com.sarqyt.api.ErrorCode.ORDER_ALREADY_CLOSED, e.code)
        assertEquals(1, bagsLeft(), "выданный бокс не возвращается на витрину")
    }

    @Test
    fun `отменённый заказ нельзя выдать`() {
        val order = buy()
        orders.cancel(userId, order.id)

        // Заказ находится, но закрыт: кассир должен увидеть внятное
        // «код уже использован», а не «код не найден».
        val e = assertFailsWith<ApiException> { merchants.confirmPickup(shopId, order.pickupCode) }
        assertEquals(com.sarqyt.api.ErrorCode.ORDER_ALREADY_CLOSED, e.code)
    }

    // ── Выдача по QR заведения ───────────────────────────────

    @Test
    fun `гость закрывает свой заказ, отсканировав QR заведения`() {
        val order = buy()
        val qr = merchants.pickupQr(shopId)

        val (closed, name) = orders.pickupByQr(userId, qr.token)

        assertEquals(order.id, closed.id)
        assertEquals(OrderStatus.PICKED_UP, closed.status)
        assertEquals("Тестовая пекарня", name)
        assertEquals(1, bagsLeft(), "выданный бокс не возвращается на витрину")
    }

    @Test
    fun `по QR заведения нельзя закрыть чужой заказ`() {
        buy()
        val qr = merchants.pickupQr(shopId)

        // Токен с наклейки видит кто угодно, кто зашёл в кафе. Он не должен
        // давать ничего, кроме собственного заказа сканирующего.
        transaction {
            Users.insert {
                it[id] = "user-2"
                it[phone] = "+77007654321"
                it[createdAt] = Instant.now()
            }
        }

        val e = assertFailsWith<ApiException> { orders.pickupByQr("user-2", qr.token) }
        assertEquals(com.sarqyt.api.ErrorCode.ORDER_NOT_FOUND, e.code)
    }

    @Test
    fun `перевыпуск QR гасит старый токен`() {
        buy()
        val old = merchants.pickupQr(shopId)
        val fresh = merchants.pickupQr(shopId, rotate = true)

        assertTrue(old.token != fresh.token)
        val e = assertFailsWith<ApiException> { orders.pickupByQr(userId, old.token) }
        assertEquals(com.sarqyt.api.ErrorCode.ORDER_NOT_FOUND, e.code)

        val (closed, _) = orders.pickupByQr(userId, fresh.token)
        assertEquals(OrderStatus.PICKED_UP, closed.status)
    }

    @Test
    fun `выданный по QR заказ не выдаётся второй раз`() {
        val order = buy()
        val qr = merchants.pickupQr(shopId)
        orders.pickupByQr(userId, qr.token)

        // Второе сканирование той же наклейки: активных заказов больше нет.
        val e = assertFailsWith<ApiException> { orders.pickupByQr(userId, qr.token) }
        assertEquals(com.sarqyt.api.ErrorCode.ORDER_NOT_FOUND, e.code)

        val byCode = assertFailsWith<ApiException> { merchants.confirmPickup(shopId, order.pickupCode) }
        assertEquals(com.sarqyt.api.ErrorCode.ORDER_ALREADY_CLOSED, byCode.code)
    }

    // ── Два типа товара ──────────────────────────────────────

    @Test
    fun `позиция публикуется с названием, а бокс без него`() {
        val item = merchants.createListing(
            merchantId = shopId,
            description = "миндальный крем",
            price = 700,
            oldPrice = 1400,
            bags = 3,
            date = java.time.LocalDate.now(com.sarqyt.server.db.KZ_ZONE).toString(),
            from = "23:00",
            to = "23:59",
            kind = com.sarqyt.model.ListingKind.ITEM,
            title = "Круассан с миндалём",
        )
        assertEquals("Круассан с миндалём", item.title)
        assertEquals("Круассан с миндалём", item.headline, "у позиции заголовок карточки — её название")

        val box = merchants.createListing(
            merchantId = shopId,
            description = "Сюрприз-бокс",
            price = 700,
            oldPrice = 2100,
            bags = 3,
            date = java.time.LocalDate.now(com.sarqyt.server.db.KZ_ZONE).toString(),
            from = "23:00",
            to = "23:59",
            title = "Название, которого у бокса быть не должно",
        )
        assertEquals("", box.title, "название бокса заранее не существует и не сохраняется")
        assertEquals("Тестовая пекарня", box.headline)
    }

    @Test
    fun `позиция без названия не публикуется`() {
        val e = assertFailsWith<ApiException> {
            merchants.createListing(
                merchantId = shopId,
                description = "что-то вкусное",
                price = 700,
                oldPrice = 1400,
                bags = 3,
                date = java.time.LocalDate.now(com.sarqyt.server.db.KZ_ZONE).toString(),
                from = "23:00",
                to = "23:59",
                kind = com.sarqyt.model.ListingKind.ITEM,
            )
        }
        assertEquals(com.sarqyt.api.ErrorCode.VALIDATION, e.code)
    }
    private fun publish(key: String = "", bags: Int = 20) = merchants.createListing(
        merchantId = shopId, description = "Publication regression", price = 1000, oldPrice = 2000,
        bags = bags, date = java.time.LocalDate.now(com.sarqyt.server.db.KZ_ZONE).plusDays(1).toString(),
        from = "20:00", to = "22:00", requestId = key,
    )

    @Test fun `eight concurrent retries create one listing and one notification`() {
        val notifications = java.util.concurrent.atomic.AtomicInteger()
        merchants.onListingPublished = { notifications.incrementAndGet() }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(8)
        val start = java.util.concurrent.CountDownLatch(1)
        try {
            val futures = (1..8).map { pool.submit<Int> { start.await(); publish("same-publication").id } }
            start.countDown()
            assertEquals(1, futures.map { it.get(20, java.util.concurrent.TimeUnit.SECONDS) }.toSet().size)
            assertEquals(1, notifications.get())
        } finally { pool.shutdownNow() }
    }

    @Test fun `legacy clients cannot publish eight identical listings at once`() {
        val pool = java.util.concurrent.Executors.newFixedThreadPool(8)
        val start = java.util.concurrent.CountDownLatch(1)
        try {
            val futures = (1..8).map { pool.submit<Int> { start.await(); publish().id } }
            start.countDown()
            assertEquals(1, futures.map { it.get(20, java.util.concurrent.TimeUnit.SECONDS) }.toSet().size)
        } finally { pool.shutdownNow() }
    }

    @Test fun `publication key cannot be reused for different content`() {
        publish("one")
        assertEquals(com.sarqyt.api.ErrorCode.VALIDATION, assertFailsWith<ApiException> { publish("one", bags = 10) }.code)
    }

    @Test fun `identical publication with a new key within two minutes is the same listing`() {
        // Клиент меняет ключ после каждой успешной публикации: повторные
        // нажатия раньше создавали дубли (Luma coffee, 29.11 — четыре
        // одинаковые позиции за 10 секунд).
        assertEquals(publish("first").id, publish("second").id)
    }

    @Test fun `different content with a new key is a new listing`() {
        assertTrue(publish("first").id != publish("second", bags = 10).id)
    }

    @Test fun `identical publication after the window is a new listing`() {
        val first = publish("first")
        transaction {
            Listings.update({ Listings.id eq first.id.toLong() }) { it[createdAt] = Instant.now().minusSeconds(121) }
        }
        assertTrue(first.id != publish("second").id)
    }

    @Test fun `identical publication after withdrawal is a new listing`() {
        val first = publish("first")
        merchants.withdrawListing(shopId, first.id.toLong())
        assertTrue(first.id != publish("second").id)
    }

    @Test fun `twenty published five paid and repeated edits leave fifteen`() {
        val listing = publish("stock")
        repeat(5) {
            val payment = orders.initPayment(userId, listing.id.toLong())
            orders.confirmPayment(payment.paymentId)
        }
        repeat(3) {
            val edited = merchants.updateListing(shopId, listing.id.toLong(), "Edited description", 1000, 2000, 20, "20:00", "22:00")
            assertEquals(20, edited.bagsTotal)
            assertEquals(15, edited.bagsLeft)
        }
        assertEquals(15, publish("stock").bagsLeft, "replaying publication must never reset stock")
    }

    @Test fun `last unpaid box returns after expiry exactly once`() {
        transaction { Listings.update({ Listings.id eq listingId }) { it[bagsTotal] = 1; it[bagsLeft] = 1 } }
        val intent = orders.initPayment(userId, listingId)
        assertEquals(0, bagsLeft())
        transaction { Payments.update({ Payments.id eq intent.paymentId }) { it[expiresAt] = Instant.now().minusSeconds(1) } }
        assertEquals(1, orders.releaseStalePayments())
        assertEquals(1, bagsLeft())
        assertEquals(0, orders.releaseStalePayments())
        assertEquals(1, bagsLeft())
    }

    @Test fun `editing while customers pay does not restore or double subtract stock`() {
        val listing = publish("concurrent-stock")
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        val start = java.util.concurrent.CountDownLatch(1)
        try {
            val buying = pool.submit {
                start.await()
                repeat(5) { orders.confirmPayment(orders.initPayment(userId, listing.id.toLong()).paymentId) }
            }
            val editing = pool.submit {
                start.await()
                repeat(20) { merchants.updateListing(shopId, listing.id.toLong(), "Editing", 1000, 2000, 20, "20:00", "22:00") }
            }
            start.countDown()
            buying.get(20, java.util.concurrent.TimeUnit.SECONDS)
            editing.get(20, java.util.concurrent.TimeUnit.SECONDS)
            assertEquals(15, publish("concurrent-stock").bagsLeft)
        } finally { pool.shutdownNow() }
    }

}
