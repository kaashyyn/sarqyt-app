package com.sarqyt.server

import com.sarqyt.api.serviceFeeFor
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.PaymentProvider as ApiPaymentProvider
import com.sarqyt.api.PaymentStatus
import com.sarqyt.model.Category
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.db.Listings
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.db.Orders
import com.sarqyt.server.db.Payments
import com.sarqyt.server.db.TelegramAlerts
import com.sarqyt.server.db.Users
import com.sarqyt.server.monitor.Monitoring
import com.sarqyt.server.service.AdminService
import com.sarqyt.server.service.IPayClient
import com.sarqyt.server.service.IPayProvider
import com.sarqyt.server.service.ManualKaspiProvider
import com.sarqyt.server.service.OrderService
import com.sarqyt.server.service.ProviderPaymentStatus
import com.sarqyt.server.service.QrCreation
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * QR-оплата как основной способ и ручной счёт как запасной.
 *
 * Проверяется не столько удачный путь, сколько переключение между ними:
 * шлюз имеет право отвалиться в любой момент — от кончившейся подписки
 * до порванной сессии кассы, — и в этот момент заказы должны продолжать
 * оформляться, а боксы не должны зависать снятыми с витрины.
 */
class IPayPaymentTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:ipay-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "PAYMENTS_SIMULATED" -> "false"
            "PAYMENTS_MANUAL" -> "true"
            "ORDER_SAVED_CO2_KG" -> "1.75"
            "IPAY_ENABLED" -> "true"
            "IPAY_API_KEY" -> "kpa_live_test"
            "IPAY_WEBHOOK_SECRET" -> "hook-secret"
            // Тревоги пишутся в очередь только при настроенном боте.
            "TELEGRAM_BOT_TOKEN" -> "test-token"
            "TELEGRAM_BOT_ADMINS" -> "42"
            else -> null
        }
    }

    /** Шлюз, которым управляет тест: что ответить и сколько раз спросили. */
    private class FakeIPay : IPayClient(apiKey = "kpa_live_test", baseUrl = "https://ipay.invalid/int/v1") {
        var next: QrCreation = QrCreation.Created("op-100", PAY_URL, null)
        var status: ProviderPaymentStatus? = null
        var created = 0

        override fun createQr(amount: Int): QrCreation {
            created++
            return next
        }

        override fun paymentStatus(operationId: String): ProviderPaymentStatus? = status
    }

    private companion object {
        const val PAY_URL = "https://pay.kaspi.kz/pay/abcd1234"
        const val BUYER = "user-buyer"
        const val NO_PHONE = "user-no-phone"

        /** Цена бокса плюс сервисный сбор — столько платит покупатель. */
        val TOTAL = 1200 + serviceFeeFor(1200)
    }

    private lateinit var gateway: FakeIPay
    private lateinit var orders: OrderService
    private lateinit var admin: AdminService
    private var listingId = 0L

    @BeforeTest
    fun setUp() {
        Database.connect(config.databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*ALL_TABLES)
            Users.insert {
                it[id] = BUYER
                it[email] = "buyer@example.com"
                it[phone] = "+77001234567"
                it[firstName] = "Айгерим"
                it[createdAt] = Instant.now()
            }
            // Аккаунт без телефона: вход по почте, номер человек не оставил.
            // Для QR он и не нужен — а вот ручной счёт без него не выставить.
            Users.insert {
                it[id] = NO_PHONE
                it[email] = "nophone@example.com"
                it[firstName] = "Ерлан"
                it[createdAt] = Instant.now()
            }
            Merchants.insert {
                it[id] = "mch-1"
                it[name] = "Пекарня"
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = "https://example.invalid/x.jpg"
                it[serviceFee] = 350
                it[createdAt] = Instant.now()
            }
            listingId = Listings.insertAndGetId {
                it[merchantId] = "mch-1"
                it[description] = "Бокс"
                it[price] = 1200
                it[oldPrice] = 4000
                it[bagsTotal] = 3
                it[bagsLeft] = 3
                it[pickupFrom] = Instant.now()
                it[pickupTo] = Instant.now().plus(2, ChronoUnit.HOURS)
                it[createdAt] = Instant.now()
            }.value
        }
        gateway = FakeIPay()
        orders = OrderService(
            config,
            provider = IPayProvider(client = gateway, fallback = ManualKaspiProvider),
        )
        admin = AdminService(config, Monitoring(secretSegment = ""), orders)
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    private fun bagsLeft(): Int = transaction {
        Listings.selectAll().where { Listings.id eq listingId }.first()[Listings.bagsLeft]
    }

    private fun payment(id: String) = transaction {
        Payments.selectAll().where { Payments.id eq id }.first()
    }

    @Test
    fun `оценка CO2 сохраняется в заказе и не меняется вместе с настройкой`() {
        val intent = orders.initPayment(BUYER, listingId)
        orders.confirmPayment(intent.paymentId, kaspiId = "op-100", paidAmount = TOTAL, paidCurrency = "KZT")
        val saved = transaction { Orders.selectAll().single()[Orders.savedCo2Kg] }
        assertEquals(1.75f, saved)
        val reconfigured = OrderService(config.copy(orderSavedCo2Kg = 9f))
        assertEquals(1.75f, reconfigured.orders(BUYER).single().savedCo2Kg)
    }

    @Test
    fun `по QR покупатель платит сам — ссылка есть, человек у кассы не нужен`() {
        val intent = orders.initPayment(BUYER, listingId)

        assertEquals(PAY_URL, intent.kaspiUrl)
        assertTrue(!intent.manual, "ручной счёт не нужен")
        assertEquals(ApiPaymentProvider.IPAY, intent.provider)
        assertEquals(TOTAL, intent.amount)
        // Бокс снят с витрины, но заказа ещё нет: он появится только
        // после подтверждения оплаты.
        assertEquals(2, bagsLeft())
        assertEquals(0, transaction { Orders.selectAll().count() })
    }

    @Test
    fun `номер операции сохраняется сразу — иначе вебхук не найдёт платёж`() {
        // У QR нет поля, куда вписать наш идентификатор, поэтому связь
        // держится только на сохранённом номере операции шлюза.
        val intent = orders.initPayment(BUYER, listingId)

        val row = payment(intent.paymentId)
        assertEquals("op-100", row[Payments.providerPaymentId])
        assertEquals(PAY_URL, row[Payments.checkoutUrl])
        assertEquals(ApiPaymentProvider.IPAY, row[Payments.provider])
    }

    @Test
    fun `срок берётся у Kaspi, а не из нашей константы`() {
        gateway.next = QrCreation.Created("op-100", PAY_URL, Instant.now().plus(20, ChronoUnit.MINUTES))

        val intent = orders.initPayment(BUYER, listingId)

        assertTrue(intent.expiresInMinutes in 18..20, "срок из ExpireDate: ${intent.expiresInMinutes}")
    }

    @Test
    fun `отказ шлюза переводит оплату на ручной счёт, а не отменяет заказ`() {
        gateway.next = QrCreation.Unavailable("SUBSCRIPTION_EXPIRED", "подписка кончилась")

        val intent = orders.initPayment(BUYER, listingId)

        assertTrue(intent.manual, "оплата ушла в ручной режим")
        assertEquals("", intent.kaspiUrl)
        assertEquals("+77001234567", intent.invoicePhone)
        // В платеже остаётся то, что случилось на самом деле: в отчётах
        // такой платёж должен выглядеть ручным, а не QR-оплатой.
        assertEquals(ApiPaymentProvider.MANUAL, payment(intent.paymentId)[Payments.provider])
        assertEquals(2, bagsLeft())
    }

    @Test
    fun `порванная сессия кассы — тоже ручной счёт`() {
        gateway.next = QrCreation.Unavailable("CASHIER_SESSION_EXPIRED", "кто-то вошёл в Kaspi Pay с телефона кассы")

        assertTrue(orders.initPayment(BUYER, listingId).manual)
    }

    @Test
    fun `без QR и без телефона заказ не зависает — бокс возвращается на витрину`() {
        gateway.next = QrCreation.Unavailable("PAYMENT_LIMIT_REACHED", "лимит тарифа")

        val error = assertFailsWith<ApiException> { orders.initPayment(NO_PHONE, listingId) }

        assertEquals(ErrorCode.PHONE_REQUIRED, error.code)
        // Главное здесь: бокс не остался снятым с витрины из-за отказа,
        // который случился уже после резерва.
        assertEquals(3, bagsLeft())
    }

    @Test
    fun `человеку без телефона QR доступен — номер для него не спрашивают`() {
        val intent = orders.initPayment(NO_PHONE, listingId)

        assertEquals(PAY_URL, intent.kaspiUrl)
        assertEquals("", intent.invoicePhone)
    }

    @Test
    fun `повтор запроса не создаёт второй QR на тот же бокс`() {
        // Ретрай с плохой сети приходит с тем же ключом. Новый QR на этом
        // месте означал бы несколько живых счетов на один бокс и съеденный
        // лимит платежей по тарифу.
        val first = orders.initPayment(BUYER, listingId, idempotencyKey = "key-1")
        val second = orders.initPayment(BUYER, listingId, idempotencyKey = "key-1")

        assertEquals(1, gateway.created)
        assertEquals(first.paymentId, second.paymentId)
        assertEquals(PAY_URL, second.kaspiUrl)
        assertEquals(2, bagsLeft())
    }

    @Test
    fun `оплаченный QR с потерянным вебхуком закрывается опросом, а не отбирается`() {
        // Худший исход из возможных: деньги списаны, а заказа нет. Шлюз
        // повторяет доставку трижды и сдаётся — если все три пришлись на
        // передеплой, спасает только опрос статуса перед возвратом бокса.
        val intent = orders.initPayment(BUYER, listingId)
        expire(intent.paymentId)
        gateway.status = ProviderPaymentStatus.PAID

        val released = orders.releaseStalePayments()

        assertEquals(0, released, "бокс не отобран")
        assertEquals(PaymentStatus.SUCCESS, payment(intent.paymentId)[Payments.status])
        assertEquals(1, transaction { Orders.selectAll().count() })
        assertEquals(2, bagsLeft())
    }

    @Test
    fun `опрос статуса из приложения восстанавливает заказ при потерянном вебхуке`() {
        val intent = orders.initPayment(BUYER, listingId)
        gateway.status = ProviderPaymentStatus.PAID

        val view = orders.paymentView(BUYER, intent.paymentId)

        assertEquals(PaymentStatus.SUCCESS, view.status)
        assertTrue(view.order != null, "оплаченному пользователю сразу возвращается заказ")
        assertEquals(1, transaction { Orders.selectAll().count() })
        assertEquals(2, bagsLeft(), "оплаченный резерв не возвращается на витрину")
    }

    @Test
    fun `опрос статуса освобождает отменённый QR`() {
        val intent = orders.initPayment(BUYER, listingId)
        gateway.status = ProviderPaymentStatus.LOST

        val view = orders.paymentView(BUYER, intent.paymentId)

        assertEquals(PaymentStatus.FAILED, view.status)
        assertEquals(3, bagsLeft(), "отменённый резерв снова доступен")
    }

    @Test
    fun `неоплаченный QR по истечении срока возвращает бокс на витрину`() {
        val intent = orders.initPayment(BUYER, listingId)
        expire(intent.paymentId)
        gateway.status = ProviderPaymentStatus.LOST

        assertEquals(1, orders.releaseStalePayments())
        assertEquals(PaymentStatus.FAILED, payment(intent.paymentId)[Payments.status])
        assertEquals(3, bagsLeft())
    }

    @Test
    fun `недоступный шлюз не мешает вернуть бокс по истечении срока`() {
        // Опрос — страховка, а не условие. Если спросить не удалось,
        // бокс всё равно возвращается: иначе один сбой сети заморозил бы
        // склад заведения до ручного вмешательства.
        val intent = orders.initPayment(BUYER, listingId)
        expire(intent.paymentId)
        gateway.status = null

        assertEquals(1, orders.releaseStalePayments())
        assertEquals(3, bagsLeft())
    }

    @Test
    fun `очередь в админке не засоряется QR-оплатами`() {
        // За QR-платежом человеку делать нечего: покупатель платит сам.
        // В очереди он был бы строчкой, которую нельзя выполнить.
        orders.initPayment(BUYER, listingId)
        gateway.next = QrCreation.Unavailable("SUBSCRIPTION_EXPIRED", "подписка кончилась")
        val manual = orders.initPayment(BUYER, listingId)

        val queue = admin.pendingPayments(orders.paymentTtlMinutes)

        assertEquals(listOf(manual.paymentId), queue.map { it.paymentId })
        assertEquals("+77001234567", queue.single().customerPhone)
    }

    @Test
    fun `у ручного счёта свой короткий срок, а не срок QR`() {
        gateway.next = QrCreation.Unavailable("SUBSCRIPTION_EXPIRED", "подписка кончилась")

        val intent = orders.initPayment(BUYER, listingId)

        assertTrue(intent.expiresInMinutes in 4..5, "пять минут на ручной счёт: ${intent.expiresInMinutes}")
        assertNull(payment(intent.paymentId)[Payments.providerPaymentId], "у ручного счёта номера операции нет")
    }

    @Test
    fun `отменённый в Kaspi QR возвращает бокс сразу, не дожидаясь срока`() {
        // Срок QR назначает Kaspi, и он бывает долгим. Раньше бокс всё это
        // время пропадал с витрины, хотя человек уже отказался от оплаты.
        gateway.next = QrCreation.Created("op-100", PAY_URL, Instant.now().plus(60, ChronoUnit.MINUTES))
        val intent = orders.initPayment(BUYER, listingId)
        gateway.status = ProviderPaymentStatus.LOST

        assertEquals(1, orders.releaseStalePayments())
        assertEquals(PaymentStatus.FAILED, payment(intent.paymentId)[Payments.status])
        assertEquals(3, bagsLeft())
    }

    @Test
    fun `живой неоплаченный QR до срока не трогается`() {
        gateway.next = QrCreation.Created("op-100", PAY_URL, Instant.now().plus(60, ChronoUnit.MINUTES))
        val intent = orders.initPayment(BUYER, listingId)
        gateway.status = ProviderPaymentStatus.PENDING

        assertEquals(0, orders.releaseStalePayments())
        assertEquals(PaymentStatus.PENDING, payment(intent.paymentId)[Payments.status])
        assertEquals(2, bagsLeft())
    }

    @Test
    fun `отмена после оплаты в Kaspi создаёт заказ, а не снимает резерв`() {
        // Заплатил и сразу нажал «Отменить», вебхук ещё в пути. Снять
        // резерв здесь — значит списать деньги без заказа.
        val intent = orders.initPayment(BUYER, listingId)
        gateway.status = ProviderPaymentStatus.PAID

        assertFalse(orders.cancelPayment(BUYER, intent.paymentId))

        assertEquals(PaymentStatus.SUCCESS, payment(intent.paymentId)[Payments.status])
        assertEquals(1, transaction { Orders.selectAll().count() })
        assertEquals(2, bagsLeft())
    }

    @Test
    fun `оплата после отмены не теряется молча — ставится тревога о возврате`() {
        val intent = orders.initPayment(BUYER, listingId)
        gateway.status = ProviderPaymentStatus.PENDING
        assertTrue(orders.cancelPayment(BUYER, intent.paymentId))

        val error = assertFailsWith<ApiException> {
            orders.confirmPayment(intent.paymentId, kaspiId = "op-100", paidAmount = TOTAL, paidCurrency = "KZT")
        }
        // Повтор вебхука не должен ни падать иначе, ни слать вторую тревогу.
        assertFailsWith<ApiException> {
            orders.confirmPayment(intent.paymentId, kaspiId = "op-100", paidAmount = TOTAL, paidCurrency = "KZT")
        }

        assertEquals(409, error.status)
        assertEquals(0, transaction { Orders.selectAll().count() })
        val alerts = transaction {
            TelegramAlerts.selectAll().map { it[TelegramAlerts.event] }
        }
        assertEquals(listOf("late-paid:${intent.paymentId}"), alerts)
    }

    /** Отматывает срок резерва в прошлое — так выглядит истёкший платёж. */
    private fun expire(paymentId: String) = transaction {
        Payments.update({ Payments.id eq paymentId }) {
            it[expiresAt] = Instant.now().minus(1, ChronoUnit.MINUTES)
        }
    }
}
