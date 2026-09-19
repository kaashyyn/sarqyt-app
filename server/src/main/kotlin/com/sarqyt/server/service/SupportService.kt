package com.sarqyt.server.service

import com.sarqyt.api.AdminSupportTicketDto
import com.sarqyt.api.AdminSupportTicketsResponse
import com.sarqyt.api.ErrorCode
import com.sarqyt.api.SUPPORT_MESSAGE_MAX
import com.sarqyt.api.SupportAuthor
import com.sarqyt.api.SupportMessageDto
import com.sarqyt.api.SupportThreadResponse
import com.sarqyt.api.SupportTicketStatus
import com.sarqyt.server.ApiException
import com.sarqyt.server.Config
import com.sarqyt.server.db.SupportMessages
import com.sarqyt.server.db.SupportTickets
import com.sarqyt.server.db.Users
import com.sarqyt.server.security.randomToken
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import java.time.Instant

/** Сколько переписок отдаём панели за раз: очередь листают, а не читают целиком. */
private const val QUEUE_LIMIT = 200

/**
 * Сколько последних реплик отдаём в одном ответе.
 *
 * Переписка с поддержкой редко бывает длиннее десятка сообщений, но
 * годовой разговор с постоянным покупателем — вполне; тянуть его целиком
 * при каждом опросе чата незачем.
 */
private const val THREAD_LIMIT = 200

/** Как подписан покупатель, у которого не осталось имени. */
private const val ANONYMOUS = "Гость"

/** Сколько текста обращения показываем в Telegram: суть видна, остальное — в панели. */
private const val ALERT_PREVIEW = 300

/**
 * Поддержка: переписка покупателя с нами.
 *
 * Одна переписка на аккаунт (см. [com.sarqyt.api.SupportThreadResponse]),
 * поэтому сервису не нужны ни номера обращений, ни назначение
 * исполнителя: отвечает один человек, и вся его работа — разобрать
 * очередь тех, кто написал последним.
 */
class SupportService(private val config: Config) {

    // ── Сторона покупателя ───────────────────────────────────

    /**
     * Переписка человека. Тикета может не быть вовсе — это не ошибка,
     * а нормальное состояние экрана, открытого впервые.
     */
    fun thread(userId: String): SupportThreadResponse = transaction {
        val ticket = ticketOf(userId) ?: return@transaction SupportThreadResponse()
        val id = ticket[SupportTickets.id]
        val readAt = ticket[SupportTickets.userReadAt]
        SupportThreadResponse(
            ticketId = id,
            status = ticket[SupportTickets.status],
            messages = messagesOf(id),
            unread = SupportMessages.selectAll()
                .where { (SupportMessages.ticketId eq id) and (SupportMessages.author eq SupportAuthor.SUPPORT) }
                .count { readAt == null || it[SupportMessages.createdAt].isAfter(readAt) },
        )
    }

    /**
     * Сообщение от покупателя.
     *
     * Закрытая переписка открывается заново: закрытие — отметка «здесь
     * всё решено» для очереди, а не запрет писать. Иначе человек с новым
     * вопросом упирался бы в дверь и шёл писать на почту.
     */
    fun send(userId: String, rawText: String): SupportThreadResponse = transaction {
        val text = validated(rawText)
        val now = Instant.now()
        val existing = ticketOf(userId)
        // В Telegram сообщаем, когда переписка начинает ждать нас, а не на
        // каждую реплику: человек, который пишет вопрос пятью сообщениями,
        // иначе присылал бы пять уведомлений подряд.
        val startsWaiting = existing == null ||
            existing[SupportTickets.lastMessageFrom] != SupportAuthor.USER ||
            existing[SupportTickets.status] != SupportTicketStatus.OPEN
        val ticketId = existing?.let {
            val id = it[SupportTickets.id]
            SupportTickets.update({ SupportTickets.id eq id }) {
                it[status] = SupportTicketStatus.OPEN
                it[lastMessageAt] = now
                it[lastMessageFrom] = SupportAuthor.USER
            }
            id
        } ?: newTicket(userId, now)

        val messageId = SupportMessages.insertAndGetId {
            it[SupportMessages.ticketId] = ticketId
            it[author] = SupportAuthor.USER
            it[SupportMessages.text] = text
            it[createdAt] = now
        }

        if (startsWaiting) {
            val name = Users.selectAll().where { Users.id eq userId }.limit(1).firstOrNull()
                ?.let { listOf(it[Users.firstName], it[Users.lastName]).filter(String::isNotBlank).joinToString(" ") }
                ?.ifBlank { null } ?: ANONYMOUS
            // Почту и телефон не шлём, как и в остальных уведомлениях:
            // ответ всё равно пишется в панели, там человек виден целиком.
            queueTelegramAlert(config, "support:${messageId.value}", buildString {
                appendLine(if (existing == null) "💬 Новое обращение в поддержку" else "💬 Ответ в поддержке ждёт нас")
                appendLine("От: $name")
                appendLine("Переписка: $ticketId")
                appendLine(if (text.length > ALERT_PREVIEW) text.take(ALERT_PREVIEW) + "…" else text)
                appendLine()
                append("↩️ Ответьте на это сообщение, чтобы написать покупателю.")
            })
        }

        // Своё же сообщение считать непрочитанным нельзя, а отметку
        // прочтения оно двигать не должно: ответ поддержки, пришедший
        // минутой раньше, остаётся непрочитанным.
        thread(userId)
    }

    /** Человек открыл чат — ответы поддержки больше не новые. */
    fun markUserRead(userId: String) = transaction {
        val ticket = ticketOf(userId) ?: return@transaction
        SupportTickets.update({ SupportTickets.id eq ticket[SupportTickets.id] }) {
            it[userReadAt] = Instant.now()
        }
    }

    // ── Сторона панели ───────────────────────────────────────

    /**
     * Очередь поддержки: ждущие ответа сверху, внутри — по давности.
     *
     * Сортируется в памяти, а не запросом: «ждут нас» — это условие на
     * `last_message_from`, и выражать его в ORDER BY одинаково для H2
     * и PostgreSQL дороже, чем отсортировать две сотни строк.
     */
    fun queue(): AdminSupportTicketsResponse = transaction {
        val tickets = SupportTickets
            .join(Users, JoinType.INNER, SupportTickets.userId, Users.id)
            .selectAll()
            .orderBy(SupportTickets.lastMessageAt to SortOrder.DESC)
            .limit(QUEUE_LIMIT)
            .map { row ->
                val id = row[SupportTickets.id]
                val last = SupportMessages.selectAll()
                    .where { SupportMessages.ticketId eq id }
                    .orderBy(SupportMessages.createdAt to SortOrder.DESC)
                    .limit(1)
                    .firstOrNull()
                AdminSupportTicketDto(
                    id = id,
                    userId = row[SupportTickets.userId],
                    userName = listOf(row[Users.firstName], row[Users.lastName])
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                        .ifBlank { ANONYMOUS },
                    userEmail = row[Users.email]?.let(::maskEmail).orEmpty(),
                    status = row[SupportTickets.status],
                    lastMessage = last?.get(SupportMessages.text).orEmpty(),
                    lastMessageAt = row[SupportTickets.lastMessageAt].epochSecond,
                    awaitingReply = row[SupportTickets.lastMessageFrom] == SupportAuthor.USER &&
                        row[SupportTickets.status] == SupportTicketStatus.OPEN,
                    messagesTotal = SupportMessages.selectAll()
                        .where { SupportMessages.ticketId eq id }
                        .count()
                        .toInt(),
                )
            }
            .sortedWith(compareByDescending<AdminSupportTicketDto> { it.awaitingReply }.thenBy { it.lastMessageAt })

        AdminSupportTicketsResponse(tickets = tickets, awaiting = tickets.count { it.awaitingReply })
    }

    /** Переписка целиком — то, что открывается по строке очереди. */
    fun ticket(ticketId: String): SupportThreadResponse = transaction {
        val ticket = SupportTickets.selectAll()
            .where { SupportTickets.id eq ticketId }
            .limit(1)
            .firstOrNull()
            ?: throw ApiException(404, ErrorCode.VALIDATION, "Переписка не найдена")

        // Открыли — значит увидели. Отдельной кнопки «прочитано» в панели нет.
        SupportTickets.update({ SupportTickets.id eq ticketId }) { it[adminReadAt] = Instant.now() }

        SupportThreadResponse(
            ticketId = ticketId,
            status = ticket[SupportTickets.status],
            messages = messagesOf(ticketId),
        )
    }

    fun reply(ticketId: String, rawText: String): SupportThreadResponse = transaction {
        val text = validated(rawText)
        val now = Instant.now()
        val changed = SupportTickets.update({ SupportTickets.id eq ticketId }) {
            it[lastMessageAt] = now
            it[lastMessageFrom] = SupportAuthor.SUPPORT
            it[adminReadAt] = now
        }
        if (changed == 0) throw ApiException(404, ErrorCode.VALIDATION, "Переписка не найдена")

        SupportMessages.insert {
            it[SupportMessages.ticketId] = ticketId
            it[author] = SupportAuthor.SUPPORT
            it[SupportMessages.text] = text
            it[createdAt] = now
        }
        ticket(ticketId)
    }

    fun setStatus(ticketId: String, status: SupportTicketStatus): SupportThreadResponse = transaction {
        val changed = SupportTickets.update({ SupportTickets.id eq ticketId }) { it[SupportTickets.status] = status }
        if (changed == 0) throw ApiException(404, ErrorCode.VALIDATION, "Переписка не найдена")
        ticket(ticketId)
    }

    /**
     * Стереть переписку удалённого аккаунта.
     *
     * Здесь, в отличие от отзывов, не остаётся ничего: отзыв держит
     * рейтинг заведения, а переписка с поддержкой — это только личные
     * данные человека и наши ответы ему.
     */
    fun eraseUserContent(userId: String): Int = transaction {
        val ticket = ticketOf(userId) ?: return@transaction 0
        val id = ticket[SupportTickets.id]
        val erased = SupportMessages.update({ SupportMessages.ticketId eq id }) { it[text] = "" }
        SupportTickets.update({ SupportTickets.id eq id }) { it[status] = SupportTicketStatus.CLOSED }
        erased
    }

    // ── Внутреннее ───────────────────────────────────────────

    private fun ticketOf(userId: String): ResultRow? = SupportTickets.selectAll()
        .where { SupportTickets.userId eq userId }
        .limit(1)
        .firstOrNull()

    private fun messagesOf(ticketId: String): List<SupportMessageDto> = SupportMessages.selectAll()
        .where { SupportMessages.ticketId eq ticketId }
        .orderBy(SupportMessages.createdAt to SortOrder.DESC)
        .limit(THREAD_LIMIT)
        .map {
            SupportMessageDto(
                id = it[SupportMessages.id].value,
                author = it[SupportMessages.author],
                text = it[SupportMessages.text],
                createdAt = it[SupportMessages.createdAt].epochSecond,
            )
        }
        // Свежие берём запросом, а показываем в порядке разговора.
        .reversed()

    private fun validated(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty()) throw ApiException(400, ErrorCode.VALIDATION, "Сообщение пустое")
        if (text.length > SUPPORT_MESSAGE_MAX) {
            throw ApiException(400, ErrorCode.VALIDATION, "Сообщение длиннее $SUPPORT_MESSAGE_MAX символов")
        }
        return text
    }

    private fun newTicket(userId: String, now: Instant): String {
        repeat(10) {
            val id = "SP-" + randomToken(8)
            if (SupportTickets.selectAll().where { SupportTickets.id eq id }.limit(1).any()) return@repeat
            SupportTickets.insert {
                it[SupportTickets.id] = id
                it[SupportTickets.userId] = userId
                it[status] = SupportTicketStatus.OPEN
                it[createdAt] = now
                it[lastMessageAt] = now
                it[lastMessageFrom] = SupportAuthor.USER
            }
            return id
        }
        throw ApiException(500, ErrorCode.INTERNAL, "Не удалось открыть переписку, попробуйте ещё раз")
    }
}
