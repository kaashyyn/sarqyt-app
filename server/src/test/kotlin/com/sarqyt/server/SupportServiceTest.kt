package com.sarqyt.server

import com.sarqyt.api.SupportAuthor
import com.sarqyt.api.SupportTicketStatus
import com.sarqyt.server.db.TelegramAlerts
import com.sarqyt.server.db.Users
import com.sarqyt.server.service.SupportService
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Правила переписки с поддержкой: одна на аккаунт, заводится первым
 * сообщением, ждущие ответа стоят первыми в очереди, а закрытие не
 * мешает человеку написать снова.
 */
class SupportServiceTest {

    private val databaseUrl = "jdbc:h2:mem:support-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1"

    private lateinit var support: SupportService
    private val userId = "user-1"
    private val otherUserId = "user-2"

    @BeforeTest
    fun setUp() {
        Database.connect(databaseUrl, driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(*com.sarqyt.server.db.ALL_TABLES)
            Users.insert {
                it[id] = userId
                it[email] = "asan@example.kz"
                it[firstName] = "Асан"
                it[createdAt] = Instant.now()
            }
            Users.insert {
                it[id] = otherUserId
                it[email] = "maria@example.kz"
                it[firstName] = "Мария"
                it[createdAt] = Instant.now()
            }
        }
        support = SupportService(
            Config.fromEnv { key ->
                when (key) {
                    "DATABASE_URL" -> databaseUrl
                    "SEED_ON_START" -> "false"
                    "TELEGRAM_BOT_TOKEN" -> "test"
                    "TELEGRAM_BOT_ADMINS" -> "100"
                    else -> null
                }
            },
        )
    }

    private fun alerts(): List<String> = transaction {
        TelegramAlerts.selectAll().orderBy(TelegramAlerts.id).map { it[TelegramAlerts.message] }
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*com.sarqyt.server.db.ALL_TABLES) }

    @Test
    fun `до первого сообщения переписки нет`() {
        val thread = support.thread(userId)

        assertEquals("", thread.ticketId)
        assertTrue(thread.messages.isEmpty())
        assertTrue(support.queue().tickets.isEmpty())
    }

    @Test
    fun `первое сообщение заводит переписку, второе пишется в неё же`() {
        support.send(userId, "  Не выдали бокс  ")
        val thread = support.send(userId, "Заказ SQ-1234")

        assertEquals(2, thread.messages.size)
        // Пробелы по краям срезаются: это чат, и лишний отступ в пузыре виден.
        assertEquals("Не выдали бокс", thread.messages.first().text)
        assertEquals(SupportAuthor.USER, thread.messages.first().author)
        assertEquals(1, support.queue().tickets.size)
    }

    @Test
    fun `пустое сообщение не принимается`() {
        assertFailsWith<ApiException> { support.send(userId, "   ") }
    }

    @Test
    fun `ответ поддержки виден покупателю и снимает переписку с очереди ждущих`() {
        val ticketId = support.send(userId, "Списались деньги").ticketId

        support.reply(ticketId, "Проверяем платёж")

        val thread = support.thread(userId)
        assertEquals(2, thread.messages.size)
        assertEquals(SupportAuthor.SUPPORT, thread.messages.last().author)
        assertEquals(0, support.queue().awaiting)
    }

    @Test
    fun `непрочитанные считаются до отметки, а не после`() {
        val ticketId = support.send(userId, "Вопрос").ticketId
        support.reply(ticketId, "Ответ")

        assertEquals(1, support.thread(userId).unread)

        support.markUserRead(userId)

        assertEquals(0, support.thread(userId).unread)
    }

    @Test
    fun `ждущие ответа стоят первыми`() {
        // Мария написала раньше, но ей уже ответили — впереди должен
        // оказаться Асан, чьё сообщение осталось без ответа.
        val answered = support.send(otherUserId, "Спасибо!").ticketId
        support.reply(answered, "Пожалуйста")
        support.send(userId, "Не пришёл код")

        val queue = support.queue()

        assertEquals(userId, queue.tickets.first().userId)
        assertTrue(queue.tickets.first().awaitingReply)
        assertEquals(1, queue.awaiting)
    }

    @Test
    fun `закрытая переписка открывается новым сообщением покупателя`() {
        val ticketId = support.send(userId, "Вопрос").ticketId
        support.reply(ticketId, "Решили")
        support.setStatus(ticketId, SupportTicketStatus.CLOSED)

        val reopened = support.send(userId, "Появился ещё один вопрос")

        assertEquals(ticketId, reopened.ticketId)
        assertEquals(SupportTicketStatus.OPEN, reopened.status)
        assertTrue(support.queue().tickets.first().awaitingReply)
    }

    @Test
    fun `удаление аккаунта стирает содержимое переписки`() {
        val ticketId = support.send(userId, "Мой адрес и телефон").ticketId
        support.reply(ticketId, "Приняли")

        support.eraseUserContent(userId)

        val thread = support.thread(userId)
        assertTrue(thread.messages.all { it.text.isEmpty() })
        assertEquals(SupportTicketStatus.CLOSED, thread.status)
    }

    @Test
    fun `новое обращение приходит в Telegram без почты покупателя`() {
        support.send(userId, "Не выдали бокс")

        val alert = alerts().single()
        assertTrue("Новое обращение" in alert)
        assertTrue("Асан" in alert)
        assertTrue("Не выдали бокс" in alert)
        assertFalse("asan@example.kz" in alert)
    }

    @Test
    fun `пока ответа нет, следующие реплики Telegram не дёргают`() {
        support.send(userId, "Не выдали бокс")
        support.send(userId, "Заказ SQ-1234")
        support.send(userId, "Жду у кассы")

        assertEquals(1, alerts().size)
    }

    @Test
    fun `сообщение после ответа поддержки и в закрытой переписке приходит снова`() {
        val ticketId = support.send(userId, "Вопрос").ticketId
        support.reply(ticketId, "Ответ")
        support.send(userId, "Не помогло")
        support.reply(ticketId, "Решили")
        support.setStatus(ticketId, SupportTicketStatus.CLOSED)
        support.send(userId, "Ещё вопрос")

        val alerts = alerts()
        assertEquals(3, alerts.size)
        assertTrue(alerts.drop(1).all { "ждёт нас" in it })
    }

    @Test
    fun `длинное обращение в Telegram обрезается`() {
        support.send(userId, "а".repeat(1000))

        // Обрезан сам текст обращения; ниже него — подсказка, как ответить.
        val alert = alerts().single()
        assertTrue("а".repeat(300) + "…" in alert)
        assertTrue("а".repeat(301) !in alert)
    }

    @Test
    fun `ответ в несуществующую переписку — 404`() {
        assertFailsWith<ApiException> { support.reply("SP-NOPE", "Здравствуйте") }
    }
}
