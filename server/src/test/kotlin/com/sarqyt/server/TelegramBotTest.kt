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
import com.sarqyt.server.service.SupportService
import com.sarqyt.api.SupportAuthor
import com.sarqyt.server.service.TelegramBot
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Telegram-бот: пульт с телефона к выплатам и возвратам.
 *
 * Сеть здесь не нужна: бот проверяется по тому, что он решил отправить,
 * а не по тому, дошло ли это до Telegram. Всё, что уходит наружу, падает
 * в [sent] и [documents].
 *
 * Главное, что проверяется, — не тексты, а три обещания: чужой чат не
 * видит ни денег, ни имён; о возврате сообщают ровно один раз; кнопка
 * меняет те же данные, что и панель.
 */
class TelegramBotTest {

    private val config = Config.fromEnv { key ->
        when (key) {
            "DATABASE_URL" -> "jdbc:h2:mem:tg-bot-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"
            "SEED_ON_START" -> "false"
            "TELEGRAM_BOT_TOKEN" -> "test"
            "TELEGRAM_BOT_ADMINS" -> "100"
            else -> null
        }
    }

    private val owner = 100L
    private val stranger = 999L

    private lateinit var orders: OrderService
    private lateinit var merchants: MerchantService
    private lateinit var admin: AdminService
    private lateinit var bot: RecordingBot
    private lateinit var support: SupportService

    private val userId = "user-1"
    private val shopId = "merchant-1"
    private var listingId = 0L

    /** Бот без сети: всё, что он отправил бы, остаётся здесь. */
    private class RecordingBot(admins: Set<Long>, admin: AdminService, support: SupportService? = null) :
        TelegramBot(token = "test", admins = admins, admin = admin, support = support) {

        val sent = mutableListOf<Pair<Long, String>>()
        val markups = mutableListOf<JsonObject?>()
        val documents = mutableListOf<Pair<String, String>>()
        val alerts = mutableListOf<String?>()
        var businessDeliveryWorks = true

        override fun sendBusinessMessage(chat: Long, text: String): Boolean {
            if (!businessDeliveryWorks) return false
            sent += chat to text
            return true
        }

        override fun sendAlert(chat: Long, text: String, markup: JsonObject?): Boolean {
            if (!businessDeliveryWorks) return false
            sent += chat to text
            markups += markup
            return true
        }

        override fun sendMessage(chat: Long, text: String, markup: JsonObject?) {
            sent += chat to text
            markups += markup
        }

        override fun editMessage(chat: Long, messageId: Long?, text: String, markup: JsonObject?) {
            sent += chat to text
            markups += markup
        }

        override fun editKeyboard(chat: Long, messageId: Long?, markup: JsonObject?) {
            markups += markup
        }

        override fun answerCallback(callbackId: String, text: String?) {
            alerts += text
        }

        override fun sendDocument(chat: Long, fileName: String, bytes: ByteArray, caption: String) {
            documents += fileName to bytes.toString(Charsets.UTF_8)
        }
    }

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
                it[name] = "Пекарня <Хлеб>"
                it[category] = Category.BAKERY
                it[city] = "almaty"
                it[lat] = 43.25
                it[lng] = 76.94
                it[address] = "Абая, 1"
                it[imageUrl] = "https://example.invalid/x.jpg"
                it[serviceFee] = 350
                it[payoutIban] = "KZ86125KZT5004100100"
                it[payoutBic] = "CASPKZKA"
                it[payoutBin] = "230540016437"
                it[payoutName] = "ТОО Пекарня"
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
        support = SupportService(config)
        bot = RecordingBot(setOf(owner), admin, support)
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    private fun buy() = orders.initPayment(userId, listingId).let { intent ->
        orders.confirmPayment(intent.paymentId, "kaspi-${intent.paymentId}")
    }

    @Test
    fun `paid order alerts survive failed delivery and duplicate confirmation`() {
        val intent = orders.initPayment(userId, listingId)
        val order = orders.confirmPayment(intent.paymentId)
        orders.confirmPayment(intent.paymentId)
        bot.businessDeliveryWorks = false
        assertEquals(0, bot.pushBusinessAlerts())
        assertTrue(bot.sent.isEmpty())
        bot.businessDeliveryWorks = true
        assertEquals(1, bot.pushBusinessAlerts())
        assertEquals(0, bot.pushBusinessAlerts())
        assertEquals(owner, bot.sent.single().first)
        val alert = bot.sent.single().second
        // Как строка заказа в панели: номер и код, контакты, статус и сумма.
        assertTrue("<b>${order.id}</b> · код <code>${order.pickupCode}</code>" in alert)
        assertTrue("+77001234567 · guest@example.com" in alert)
        assertTrue("Активен · <b>${TelegramBot.tenge(order.pricePaid)}</b>" in alert)
    }

    @Test
    fun `уведомление об оплате несёт реквизиты и кнопку перевода`() {
        val order = buy()
        bot.pushBusinessAlerts()

        val alert = bot.sent.single().second
        assertTrue("КНП: <code>710</code>" in alert)
        assertTrue("БИН/ИИН: <code>" in alert)
        assertTrue("Сумма: <code>${order.listing.price}</code>" in alert)
        assertTrue("Пекарня &lt;Хлеб&gt;" in alert, "название экранировано")
        assertTrue("po:${order.id}" in bot.markups.single().toString())
    }

    @Test
    fun `кнопка Перевёл закрывает заказ переводом без реестра`() {
        val order = buy()

        press(owner, "po:${order.id}")

        assertNull(bot.alerts.last(), "кнопка сработала без ошибки")
        val payout = admin.payoutQueue().recent.single()
        assertEquals(PayoutStatus.SENT, payout.status)
        assertEquals(order.listing.price, payout.amount)
        assertEquals("", payout.batchId)
        assertTrue(admin.payoutQueue().merchants.isEmpty(), "заказ больше не в долге")

        press(owner, "po:${order.id}")
        assertEquals("По этому заказу уже переведено или он отменён", bot.alerts.last())
        assertEquals(1, admin.payoutQueue().recent.size, "второй перевод не появился")
    }

    @Test
    fun `dolg показывает каждый неоплаченный заказ с кнопкой и закрывает его`() {
        val order = buy()

        message(owner, "/dolg")
        assertTrue(order.id in bot.sent.last().second)
        assertTrue("заведению: <b>${TelegramBot.tenge(order.listing.price)}</b>" in bot.sent.last().second)
        assertTrue("po:${order.id}" in bot.markups.last().toString())

        press(owner, "po:${order.id}")
        assertTrue(admin.payoutQueue().merchants.isEmpty(), "заказ ушёл из долга без реестра")

        message(owner, "/dolg")
        assertEquals("Заведениям ничего не должны: за все оплаченные заказы переведено.", bot.sent.last().second)
    }

        @Test
    fun `чужой чат не может отметить перевод`() {
        val order = buy()
        press(stranger, "po:${order.id}")
        assertEquals("Нет доступа", bot.alerts.last())
        assertTrue(admin.payoutQueue().recent.isEmpty())
    }

    @Test
    fun `published listing alerts are durable and restricted to configured admins`() {
        merchants.createListing(
            shopId, "Бокс", 1000, 3000, 3,
            java.time.LocalDate.now(com.sarqyt.server.db.KZ_ZONE).plusDays(1).toString(),
            "18:00", "20:00",
        )
        val otherBot = RecordingBot(setOf(stranger), admin)
        assertEquals(0, otherBot.pushBusinessAlerts())
        val restarted = RecordingBot(setOf(owner), admin)
        assertEquals(1, restarted.pushBusinessAlerts())
        assertEquals(0, restarted.pushBusinessAlerts())
        assertTrue(restarted.sent.single().second.contains("Пекарня <Хлеб>"))
        assertTrue(restarted.sent.single().second.contains("Количество: 3"))
    }

    @Test
    fun `rolled back publication does not notify`() {
        runCatching {
            transaction {
                merchants.createListing(
                    shopId, "Бокс", 1000, 3000, 3,
                    java.time.LocalDate.now(com.sarqyt.server.db.KZ_ZONE).plusDays(1).toString(),
                    "18:00", "20:00",
                )
                error("rollback")
            }
        }
        assertEquals(0, bot.pushBusinessAlerts())
    }

    private fun message(chat: Long, text: String) = update(
        """{"update_id":1,"message":{"message_id":1,"chat":{"id":$chat},"text":"$text"}}""",
    )

    private fun press(chat: Long, data: String) = update(
        """{"update_id":2,"callback_query":{"id":"cb","data":"$data","message":{"message_id":7,"chat":{"id":$chat}}}}""",
    )

    private fun update(json: String) = bot.handle(Json.parseToJsonElement(json).jsonObject)

    /** Ответ на сообщение бота: Telegram кладёт исходный текст в reply_to_message. */
    private fun replyTo(chat: Long, original: String, text: String) = bot.handle(
        kotlinx.serialization.json.buildJsonObject {
            put("update_id", kotlinx.serialization.json.JsonPrimitive(3))
            put("message", kotlinx.serialization.json.buildJsonObject {
                put("message_id", kotlinx.serialization.json.JsonPrimitive(2))
                put("chat", kotlinx.serialization.json.buildJsonObject { put("id", kotlinx.serialization.json.JsonPrimitive(chat)) })
                put("text", kotlinx.serialization.json.JsonPrimitive(text))
                put("reply_to_message", kotlinx.serialization.json.buildJsonObject {
                    put("message_id", kotlinx.serialization.json.JsonPrimitive(1))
                    put("text", kotlinx.serialization.json.JsonPrimitive(original))
                })
            })
        },
    )

    @Test
    fun `ответ на уведомление об обращении уходит покупателю`() {
        val ticketId = support.send(userId, "Где мой заказ?").ticketId
        bot.pushBusinessAlerts()
        val alert = bot.sent.last { ticketId in it.second }.second

        replyTo(owner, alert, "Заказ готов, заходите до 19:00")

        val thread = support.thread(userId)
        assertEquals(SupportAuthor.SUPPORT, thread.messages.last().author)
        assertEquals("Заказ готов, заходите до 19:00", thread.messages.last().text)
        assertTrue(bot.sent.last().second.startsWith("✅"), "бот подтверждает отправку")
    }

    @Test
    fun `ответ командой otvet и очередь support`() {
        val ticketId = support.send(userId, "Не пришёл код").ticketId

        message(owner, "/support")
        assertTrue(bot.sent.any { ticketId in it.second && "Не пришёл код" in it.second })

        message(owner, "/otvet ${ticketId.lowercase()} Проверьте папку Спам")
        assertEquals("Проверьте папку Спам", support.thread(userId).messages.last().text)

        message(owner, "/support")
        assertEquals("💬 Все обращения отвечены.", bot.sent.last().second)
    }

    @Test
    fun `чужой чат не может ответить покупателю`() {
        val ticketId = support.send(userId, "Вопрос").ticketId

        replyTo(stranger, "Переписка: $ticketId", "подделка")

        assertEquals(SupportAuthor.USER, support.thread(userId).messages.last().author)
    }

    @Test
    fun `очередь выплат показывает КНП, КБе и назначение для ручного перевода`() {
        merchants.confirmPickup(shopId, buy().pickupCode)

        message(owner, "/payouts")

        val text = bot.sent.last().second
        assertTrue("КНП: <code>710</code>" in text)
        assertTrue("КБе: <code>17</code>" in text, "БИН ТОО — юрлицо-резидент")
        assertTrue("Назначение: <code>Оплата за реализованные товары через сервис Sarqyt, заказов: 1. Без НДС</code>" in text)
    }

    @Test
    fun `чужой чат узнаёт только свой id`() {
        merchants.confirmPickup(shopId, buy().pickupCode)

        message(stranger, "/payouts")

        assertEquals(1, bot.sent.size)
        val (chat, text) = bot.sent.single()
        assertEquals(stranger, chat)
        assertTrue("999" in text, "id нужен, чтобы владелец мог выдать доступ")
        assertFalse("₸" in text, "ни одной суммы постороннему")
        assertFalse("Пекарня" in text, "ни одного заведения постороннему")
    }

    @Test
    fun `кнопка из чужого чата ничего не меняет`() {
        val order = buy()
        orders.cancel(userId, order.id)
        val paymentId = admin.refundQueue().refunds.single().paymentId

        press(stranger, "rf:$paymentId")

        assertEquals(1, admin.refundQueue().refunds.size, "возврат не отмечен чужим нажатием")
        assertEquals("Нет доступа", bot.alerts.single())
    }

    @Test
    fun `сверка показывает долг заведениям и возвраты`() {
        merchants.confirmPickup(shopId, buy().pickupCode)
        orders.cancel(userId, buy().id)

        message(owner, "/svod")

        val text = bot.sent.single().second
        // Сумма сравнивается через тот же форматтер: разряды в ней
        // разделены неразрывным пробелом, чтобы «1 000 ₸» не переносилось
        // по строкам на узком экране телефона.
        assertTrue("Сегодня оплатили: ${TelegramBot.tenge(1150)}</b> (1 зак.)" in text, "отменённый заказ не в счёт: $text")
        assertTrue("заведениям: ${TelegramBot.tenge(1000)}" in text, "доля заведения — цена бокса: $text")
        assertTrue("наш сбор: ${TelegramBot.tenge(150)}" in text, "наш сбор — 15%: $text")
        assertTrue("Должны заведениям: ${TelegramBot.tenge(1000)}</b>" in text, "долг — цена выданного бокса: $text")
        assertTrue("Вернуть покупателям" in text, "висящий возврат виден в сводке: $text")
    }

    @Test
    fun `об отменённом заказе сообщают один раз`() {
        val order = buy()
        orders.cancel(userId, order.id)

        assertEquals(1, bot.pushRefundAlerts())
        val text = bot.sent.single().second
        assertTrue("нужен возврат" in text)
        assertTrue("+77001234567" in text, "в Kaspi Pay возврат ищут по номеру")
        assertTrue(order.id in text)

        // Следующий опрос через минуту — и тот же возврат не приходит снова:
        // дважды присланный его и сделают дважды.
        assertEquals(0, bot.pushRefundAlerts())
        assertEquals(1, bot.sent.size)
    }

    @Test
    fun `возврат отмечается в два касания`() {
        orders.cancel(userId, buy().id)
        val paymentId = admin.refundQueue().refunds.single().paymentId

        press(owner, "rf?:$paymentId")
        assertEquals(1, admin.refundQueue().refunds.size, "первое касание только спрашивает")

        press(owner, "rf:$paymentId")
        assertTrue(admin.refundQueue().refunds.isEmpty(), "второе — отмечает")
        assertTrue(bot.sent.last().second.contains("Возврат отмечен"))

        // Повторное нажатие на старом сообщении — внятная причина, а не
        // второй возврат в учёте.
        press(owner, "rf:$paymentId")
        assertTrue(bot.alerts.last().orEmpty().contains("уже отмечен"))
    }

    @Test
    fun `реестр из бота приходит файлом`() {
        merchants.confirmPickup(shopId, buy().pickupCode)

        press(owner, "payall:ok")

        val (name, csv) = bot.documents.single()
        assertTrue(name.startsWith("sarqyt-BT-"))
        assertTrue("KZ86125KZT5004100100" in csv)
        assertTrue(";710;17;" in csv, "КНП и КБе на месте: $csv")
        assertTrue(admin.payoutQueue().merchants.isEmpty(), "заказы закреплены за реестром")

        // Имя заведения в HTML-разметке Telegram экранируется: иначе
        // «<Хлеб>» ломает всё сообщение, и оно не уходит вовсе.
        assertTrue(bot.sent.any { "&lt;Хлеб&gt;" in it.second })
    }
}
