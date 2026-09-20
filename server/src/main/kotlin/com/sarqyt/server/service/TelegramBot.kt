package com.sarqyt.server.service

import com.sarqyt.api.AdminOrderDto
import com.sarqyt.api.PAYOUT_KNP
import com.sarqyt.api.PayoutDto
import com.sarqyt.api.payoutKbe
import com.sarqyt.api.payoutPurpose
import com.sarqyt.api.PayoutStatus
import com.sarqyt.api.RefundDto
import com.sarqyt.server.ApiException
import com.sarqyt.server.db.KZ_ZONE
import com.sarqyt.server.db.TelegramAlerts
import org.jetbrains.exposed.dao.id.EntityID
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.transactions.transaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import org.slf4j.LoggerFactory
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext

private val log = LoggerFactory.getLogger("TelegramBot")

/**
 * Бот для вечерней работы с телефона: сверка, выплаты и возвраты.
 *
 * Бот — пульт к тем же данным, что и панель, а не отдельный учёт. Он не
 * держит у себя ни сумм, ни состояний: каждая кнопка идёт в [AdminService],
 * и в панели сразу видно то же самое. Денег бот тоже не двигает — перевод
 * и возврат по-прежнему делаются в банке, а здесь ставится отметка.
 *
 * Два направления:
 *  - **от человека** — команды и кнопки: сводка, очередь выплат, реестр,
 *    статусы переводов, очередь возвратов;
 *  - **к человеку** — сообщение о каждом отменённом оплаченном заказе:
 *    деньги пришли через I-Pay, а вернуть их покупателю надо руками
 *    в Kaspi Pay, и узнать об этом надо сразу, а не когда он напишет сам.
 *
 * Слушает long polling, а не вебхук: у сервера и так один публичный адрес,
 * и открывать на нём ещё один вход ради бота, которым пользуются два
 * человека, — лишняя поверхность атаки.
 *
 * Подчиняется только чатам из [admins]. Остальным отвечает одним — их
 * chat id, чтобы владелец мог добавить новый телефон, не копаясь в логах.
 * Ни сумм, ни имён посторонний не видит.
 */
open class TelegramBot(
    private val token: String,
    private val admins: Set<Long>,
    private val admin: AdminService,
    /** Поддержка: отвечать покупателям прямо из чата. null — бот без поддержки. */
    private val support: SupportService? = null,
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build(),
) {

    /** Номер последнего обработанного обновления: Telegram отдаёт всё после него. */
    private var offset = 0L

    // ── Циклы ────────────────────────────────────────────────

    /**
     * Приём команд. Работает, пока жив сервер.
     *
     * Ошибки сети — не повод падать: Telegram из Казахстана отваливается
     * на минуты, и бот, умерший при первом таймауте, узнали бы мёртвым
     * как раз в тот вечер, когда он нужен.
     */
    suspend fun poll() {
        withContext(Dispatchers.IO) {
            // Вебхук, оставшийся от прошлых опытов с ботом, запрещает
            // getUpdates — снимаем его, иначе бот молчит без объяснений.
            call("deleteWebhook", buildJsonObject { })
            call(
                "setMyCommands",
                buildJsonObject {
                    put("commands", buildJsonArray {
                        COMMANDS.forEach { (command, description) ->
                            add(buildJsonObject {
                                put("command", JsonPrimitive(command))
                                put("description", JsonPrimitive(description))
                            })
                        }
                    })
                },
            )
            log.info("Telegram-бот слушает команды, чатов с доступом: {}", admins.size)

            while (coroutineContext.isActive) {
                val updates = call(
                    "getUpdates",
                    buildJsonObject {
                        put("offset", JsonPrimitive(offset))
                        put("timeout", JsonPrimitive(POLL_TIMEOUT_SECONDS))
                        put("allowed_updates", buildJsonArray {
                            add(JsonPrimitive("message"))
                            add(JsonPrimitive("callback_query"))
                        })
                    },
                    timeout = Duration.ofSeconds(POLL_TIMEOUT_SECONDS + 10),
                )
                if (updates == null) {
                    delay(RETRY_DELAY_MS)
                    continue
                }
                (updates as? JsonArray).orEmpty().forEach { raw ->
                    val update = raw.jsonObject
                    offset = (update["update_id"]?.jsonPrimitive?.longOrNull ?: offset) + 1
                    // Одна сломанная команда не должна останавливать приём
                    // остальных — и тем более не должна заново приходить
                    // после рестарта, поэтому offset сдвигается до обработки.
                    runCatching { handle(update) }
                        .onFailure { log.error("Команда Telegram не обработана", it) }
                }
            }
        }
    }

    /**
     * Разослать новые возвраты. Вызывается по расписанию.
     *
     * Отметка «сообщили» ставится до отправки ([AdminService.claimRefundAlerts]):
     * лучше один раз не дослать, чем прислать дважды — дважды присланный
     * возврат человек сделает дважды. Недосланный при этом не теряется:
     * он лежит в /refunds и в сводке, пока его не отметят.
     */
    fun pushRefundAlerts(): Int {
        val fresh = admin.claimRefundAlerts()
        fresh.forEach { refund ->
            admins.forEach { chat ->
                sendMessage(chat, refundText(refund, fresh = true), refundKeyboard(refund))
            }
        }
        return fresh.size
    }

    /** Only acknowledge successful deliveries; failed chats are retried on the next poll. */
    fun pushBusinessAlerts(): Int {
        if (admins.isEmpty()) return 0
        val pending = transaction {
            TelegramAlerts.selectAll()
                .where { TelegramAlerts.sentAt.isNull() and (TelegramAlerts.chatId inList admins) }
                .orderBy(TelegramAlerts.id)
                .limit(50)
                .map { BusinessAlert(it[TelegramAlerts.id], it[TelegramAlerts.chatId], it[TelegramAlerts.event], it[TelegramAlerts.message]) }
        }
        var delivered = 0
        for ((id, chat, event, message) in pending) {
            // Оплата — не просто новость: за ней следует перевод заведению,
            // и реквизиты для него приходят тем же сообщением.
            val sent = if (event.startsWith(PAID_EVENT)) {
                sendPaidAlert(chat, message, event.removePrefix(PAID_EVENT))
            } else {
                sendBusinessMessage(chat, message)
            }
            if (!sent) continue
            transaction {
                TelegramAlerts.update({ TelegramAlerts.id eq id }) { it[sentAt] = Instant.now() }
            }
            delivered++
        }
        return delivered
    }

    /** Plain text: venue names and titles cannot inject Telegram HTML. */
    protected open fun sendBusinessMessage(chat: Long, text: String): Boolean =
        call("sendMessage", buildJsonObject {
            put("chat_id", chat)
            put("text", text.take(MESSAGE_LIMIT))
            put("disable_notification", false)
            put("disable_web_page_preview", true)
        }) != null

    /**
     * Уведомление об оплате с переводом заведению.
     *
     * Каждое поле, которое спросит банк, — отдельным `<code>`: в Telegram
     * он копируется одним касанием. Под сообщением — кнопка «Перевёл»:
     * заказ закрывается переводом сразу, и собирать реестр не нужно.
     */
    private fun sendPaidAlert(chat: Long, message: String, orderId: String): Boolean {
        val order = admin.order(orderId)
        val payout = admin.orderPayout(orderId)
        if (order == null || payout == null) return sendBusinessMessage(chat, message)
        val text = paidOrderText(order) + "\n\n" + orderPayoutText(payout)
        return sendAlert(chat, text, orderPayoutKeyboard(payout))
    }

    /** HTML-сообщение, о доставке которого надо знать: неотправленное повторится. */
    protected open fun sendAlert(chat: Long, text: String, markup: JsonObject?): Boolean =
        call("sendMessage", buildJsonObject {
            put("chat_id", JsonPrimitive(chat))
            put("text", JsonPrimitive(text.take(MESSAGE_LIMIT)))
            put("parse_mode", JsonPrimitive("HTML"))
            put("disable_web_page_preview", JsonPrimitive(true))
            if (markup != null) put("reply_markup", markup)
        }) != null

    // ── Разбор обновлений ────────────────────────────────────

    internal fun handle(update: JsonObject) {
        update["message"]?.jsonObject?.let { onMessage(it); return }
        update["callback_query"]?.jsonObject?.let { onCallback(it) }
    }

    private fun onMessage(message: JsonObject) {
        val chat = message["chat"]?.jsonObject?.get("id")?.jsonPrimitive?.longOrNull ?: return
        val text = message["text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

        if (chat !in admins) {
            sendMessage(
                chat,
                "Этот бот работает только для команды Sarqyt.\n" +
                    "Ваш chat id: <code>$chat</code> — передайте его владельцу, чтобы получить доступ.",
            )
            log.warn("Telegram: команда из чужого чата {}", chat)
            return
        }

        // Ответ на уведомление об обращении — это ответ покупателю. Номер
        // переписки берём из текста уведомления: так не нужно ни помнить
        // его, ни набирать команду — смахнул сообщение и написал.
        val repliedTo = message["reply_to_message"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull
        val repliedTicket = repliedTo?.let { TICKET_ID.find(it)?.value }
        if (repliedTicket != null && text.isNotBlank() && !text.startsWith("/")) {
            replySupport(chat, repliedTicket, text)
            return
        }

        // «/payouts@SarqytBot» в группе и «/payouts» в личке — одна команда.
        val command = text.substringBefore(' ').substringBefore('@').lowercase()
        val argument = text.substringAfter(' ', "").trim()

        when (command) {
            "/start", "/help" -> sendMessage(chat, HELP, mainKeyboard())
            "/svod" -> sendMessage(chat, summaryText(), mainKeyboard())
            "/payouts" -> sendPayoutQueue(chat)
            "/dolg" -> sendOwedOrders(chat)
            "/payall" -> askPayAll(chat)
            "/recent" -> sendRecentPayouts(chat)
            "/registry" -> if (argument.isBlank()) {
                sendMessage(chat, "Укажите номер реестра: <code>/registry BT-xxxxxx</code>")
            } else {
                sendRegistry(chat, argument.uppercase())
            }
            "/refunds" -> sendRefunds(chat)
            "/support" -> sendSupportQueue(chat)
            "/otvet" -> {
                val ticketId = argument.substringBefore(' ').uppercase()
                val reply = argument.substringAfter(' ', "").trim()
                if (!TICKET_ID.matches(ticketId) || reply.isBlank()) {
                    sendMessage(chat, "Формат: <code>/otvet SP-XXXXXXXX текст ответа</code>\nИли просто ответьте на уведомление об обращении.")
                } else {
                    replySupport(chat, ticketId, reply)
                }
            }
            else -> sendMessage(chat, "Не знаю такой команды.\n\n$HELP", mainKeyboard())
        }
    }

    /**
     * Кнопки. Формат данных — `действие:аргумент`, коротко: Telegram
     * отдаёт на них 64 байта, а номер платежа сам по себе занимает 36.
     */
    private fun onCallback(query: JsonObject) {
        val id = query["id"]?.jsonPrimitive?.contentOrNull ?: return
        val message = query["message"]?.jsonObject
        val chat = message?.get("chat")?.jsonObject?.get("id")?.jsonPrimitive?.longOrNull
        val messageId = message?.get("message_id")?.jsonPrimitive?.longOrNull
        val data = query["data"]?.jsonPrimitive?.contentOrNull.orEmpty()

        if (chat == null || chat !in admins) {
            answerCallback(id, "Нет доступа")
            return
        }

        val action = data.substringBefore(':')
        val arg = data.substringAfter(':', "")

        // Ответ сервиса с ошибкой — нормальный исход кнопки: реестр уже
        // собран с другого телефона, возврат уже отмечен. Человеку нужна
        // причина во всплывашке, а не молчание.
        val outcome = runCatching {
            when (action) {
                "menu" -> when (arg) {
                    "svod" -> sendMessage(chat, summaryText(), mainKeyboard())
                    "payouts" -> sendPayoutQueue(chat)
                    "owed" -> sendOwedOrders(chat)
                    "recent" -> sendRecentPayouts(chat)
                    "refunds" -> sendRefunds(chat)
                    "payall" -> askPayAll(chat)
                }

                "payall" -> {
                    removeKeyboard(chat, messageId)
                    if (arg == "ok") payAll(chat) else sendMessage(chat, "Реестр не собирали.")
                }

                "reg" -> sendRegistry(chat, arg)

                // Отдан банку и есть в выписке — в одно касание: оба шага
                // идут вперёд по пути денег и ничего не отпускают.
                "sent" -> updatePayout(chat, messageId, arg, PayoutStatus.SENT)
                "settled" -> updatePayout(chat, messageId, arg, PayoutStatus.SETTLED)

                // Возврат перевода возвращает заказы в очередь — в два касания.
                "ret?" -> editKeyboard(
                    chat,
                    messageId,
                    keyboard(
                        listOf(
                            button("Да, платёж вернулся", "ret:$arg"),
                            button("Нет", "keep:$arg"),
                        ),
                    ),
                )
                "ret" -> updatePayout(chat, messageId, arg, PayoutStatus.RETURNED)
                "keep" -> editKeyboard(chat, messageId, null)

                // Отметка о возврате покупателю — тоже в два касания:
                // отменить её нечем, а случайная означала бы, что человек
                // остался без денег, а у нас в учёте всё сошлось.
                "rf?" -> editKeyboard(
                    chat,
                    messageId,
                    keyboard(
                        listOf(
                            button("Да, деньги вернул", "rf:$arg"),
                            button("Нет", "rfkeep:$arg"),
                        ),
                    ),
                )
                "rf" -> {
                    val refund = admin.markRefunded(arg, note = "отмечено в Telegram")
                    editMessage(chat, messageId, refundText(refund, fresh = false) + "\n\n✅ <b>Возврат отмечен</b>")
                }
                "rfkeep" -> editKeyboard(chat, messageId, keyboard(listOf(button("✅ Вернул деньги", "rf?:$arg"))))

                // Перевод по одному заказу — одно касание: ошибочную отметку
                // исправляет «↩️ Вернулся» в /recent, заказ уходит обратно в долг.
                "po" -> {
                    val payout = admin.payOrder(arg)
                    editKeyboard(chat, messageId, keyboard(listOf(button("✅ Переведено · ${tenge(payout.amount)}", "po-done:${payout.id}"))))
                }
                "po-done" -> Unit
            }
        }

        answerCallback(id, outcome.exceptionOrNull()?.let { (it as? ApiException)?.message ?: "Не получилось" })
        outcome.exceptionOrNull()?.takeIf { it !is ApiException }?.let { log.error("Кнопка Telegram не сработала: {}", data, it) }
    }

    // ── Экраны ───────────────────────────────────────────────

    /**
     * Сверка одним сообщением: сколько пришло, сколько должны отдать
     * заведениям и сколько — покупателям. Три числа, по которым вечером
     * решают, что делать дальше.
     */
    private fun summaryText(): String {
        val business = admin.overview().business
        val queue = admin.payoutQueue()
        val refunds = admin.refundQueue()
        val inFlight = queue.recent.filter { it.status == PayoutStatus.PENDING || it.status == PayoutStatus.SENT }
        val returned = queue.recent.filter { it.status == PayoutStatus.RETURNED }

        return buildString {
            appendLine("<b>Сверка на ${TIME.format(Instant.now())}</b>")
            appendLine()
            appendLine("🧾 <b>Сегодня оплатили: ${tenge(business.revenueToday)}</b> (${business.ordersToday} зак.)")
            appendLine("   заведениям: ${tenge(business.revenueToday - business.feeToday)}")
            appendLine("   наш сбор: ${tenge(business.feeToday)}")
            appendLine("⏳ Ещё не выданы: ${business.ordersActive}")
            if (business.paymentsStuck > 0) {
                appendLine("⚠️ Платежей зависло больше получаса: ${business.paymentsStuck}")
            }
            appendLine()
            val owedOrders = queue.merchants.sumOf { it.orders }
            appendLine("🏪 <b>Должны заведениям: ${tenge(queue.pendingTotal)}</b> ($owedOrders зак., заведений: ${queue.merchants.size})")
            appendLine("   все оплаченные и ещё не переведённые заказы, за любой день")
            val noAccount = queue.merchants.count { !it.payoutAccount.filled }
            if (noAccount > 0) appendLine("   из них без реквизитов: $noAccount")
            if (inFlight.isNotEmpty()) {
                appendLine("🚚 Переводы в пути: ${inFlight.size} на ${tenge(inFlight.sumOf { it.amount })}")
            }
            if (returned.isNotEmpty()) {
                appendLine("↩️ Вернулись из банка: ${returned.size} — их заказы снова в долге")
            }
            appendLine()
            if (refunds.refunds.isEmpty()) {
                append("💸 Возвратов покупателям нет")
            } else {
                append("💸 <b>Вернуть покупателям: ${tenge(refunds.total)} (${refunds.refunds.size})</b> — /refunds")
            }
        }
    }

    private fun sendPayoutQueue(chat: Long) {
        val queue = admin.payoutQueue()
        if (queue.merchants.isEmpty()) {
            sendMessage(chat, "Никому ничего не должны: все закрытые заказы перечислены.", mainKeyboard())
            return
        }

        val text = buildString {
            appendLine("<b>К выплате: ${tenge(queue.pendingTotal)}</b>")
            appendLine()
            queue.merchants.forEach { row ->
                val warn = if (row.payoutAccount.filled) "" else " ⚠️ нет реквизитов"
                appendLine("• <b>${esc(row.name)}</b> — ${tenge(row.pending)}, ${row.orders} зак.$warn")
                if (row.payoutAccount.filled) {
                    // Всё, что спросит банк при ручном переводе, — здесь же,
                    // каждое поле отдельно: <code> копируется одним касанием.
                    appendLine("  Получатель: ${esc(row.payoutAccount.name)}")
                    appendLine("  IBAN: <code>${esc(row.payoutAccount.iban)}</code>")
                    appendLine("  БИК: <code>${esc(row.payoutAccount.bic)}</code> · БИН/ИИН: <code>${esc(row.payoutAccount.bin)}</code>")
                    appendLine("  КНП: <code>$PAYOUT_KNP</code> · КБе: <code>${payoutKbe(row.payoutAccount.bin)}</code>")
                    appendLine("  Назначение: <code>${esc(payoutPurpose(row.orders))}</code>")
                }
                row.since?.let { appendLine("  копится с ${TIME.format(Instant.parse(it))}") }
            }
        }
        val payable = queue.merchants.count { it.payoutAccount.filled }
        val markup = keyboard(
            listOfNotNull(
                button("🧾 По заказам", "menu:owed"),
                if (payable > 0) button("📤 Реестр на всех ($payable)", "menu:payall") else null,
            ),
        )
        sendMessage(chat, text, markup)
    }

    /**
     * Долг по заказам — каждый отдельным сообщением со своей кнопкой
     * «Перевёл». Так закрывают и свежую оплату, и давний заказ, за который
     * заведению уже заплатили мимо системы: второй перевод не нужен.
     */
    private fun sendOwedOrders(chat: Long) {
        val owed = admin.owedOrders(OWED_LIMIT)
        if (owed.isEmpty()) {
            sendMessage(chat, "Заведениям ничего не должны: за все оплаченные заказы переведено.")
            return
        }
        owed.forEach { order ->
            val text = buildString {
                appendLine("<b>${esc(order.orderId)}</b> · ${esc(order.merchant)}")
                appendLine("оплачен ${TIME.format(Instant.parse(order.createdAt))} · ${order.status.label} · заплатили ${tenge(order.paid)}")
                append("заведению: <b>${tenge(order.amount)}</b>")
            }
            sendMessage(chat, text, keyboard(listOf(button("✅ Перевёл заведению", "po:${order.orderId}"))))
        }
        if (owed.size == OWED_LIMIT) sendMessage(chat, "Показаны первые $OWED_LIMIT, самые старые. Остальные — в панели.")
    }

    private fun askPayAll(chat: Long) {
        val payable = admin.payoutQueue().merchants.filter { it.payoutAccount.filled }
        if (payable.isEmpty()) {
            sendMessage(chat, "Переводить некому: нет долгов или не заполнены реквизиты.")
            return
        }
        val total = payable.sumOf { it.pending }
        // Подтверждение отдельным сообщением: реестр закрепляет за собой
        // заказы всех заведений разом, и нажатие не должно случаться
        // из-за того, что палец попал в соседнюю кнопку меню.
        sendMessage(
            chat,
            "Собрать реестр на <b>${tenge(total)}</b> для ${payable.size} заведений?\n\n" +
                "Заказы закрепятся за переводами, а файл придёт сюда — его загружают в банк.",
            keyboard(listOf(button("Да, собрать", "payall:ok"), button("Нет", "payall:no"))),
        )
    }

    private fun payAll(chat: Long) {
        val batch = admin.payBatch("собран в Telegram")
        sendRegistry(chat, batch.batchId)

        sendMessage(
            chat,
            buildString {
                appendLine("<b>Реестр ${batch.batchId}</b>: ${tenge(batch.total)} на ${batch.payouts.size} заведений")
                if (batch.skipped.isNotEmpty()) {
                    appendLine()
                    appendLine("Не вошли:")
                    batch.skipped.forEach { appendLine("• ${esc(it.name)} — ${tenge(it.pending)}: ${esc(it.reason)}") }
                }
                appendLine()
                append("Когда подпишете в банке — отметьте переводы ниже.")
            },
        )
        batch.payouts.forEach { sendMessage(chat, payoutText(it), payoutKeyboard(it)) }
    }

    private fun sendRecentPayouts(chat: Long) {
        val recent = admin.payoutQueue().recent.take(RECENT_LIMIT)
        if (recent.isEmpty()) {
            sendMessage(chat, "Переводов ещё не было.")
            return
        }
        // Каждый перевод — отдельным сообщением: кнопки статуса у каждого
        // свои, а одно длинное сообщение с десятком клавиатур Telegram
        // не умеет.
        recent.forEach { sendMessage(chat, payoutText(it), payoutKeyboard(it)) }
    }

    private fun sendRegistry(chat: Long, batchId: String) {
        val csv = try {
            admin.payoutRegistry(batchId)
        } catch (e: ApiException) {
            sendMessage(chat, esc(e.message ?: "Реестр не найден"))
            return
        }
        sendDocument(
            chat,
            fileName = "sarqyt-$batchId.csv",
            bytes = csv.toByteArray(Charsets.UTF_8),
            caption = "Реестр $batchId — загрузите в банк и подпишите ЭЦП",
        )
    }

    private fun updatePayout(chat: Long, messageId: Long?, payoutId: String, status: PayoutStatus) {
        val payout = admin.setPayoutStatus(payoutId, status, note = "")
        editMessage(chat, messageId, payoutText(payout), payoutKeyboard(payout))
    }

    // ── Поддержка ────────────────────────────────────────────

    /**
     * Ответ покупателю. Тот же [SupportService.reply], что у панели: ответ
     * появляется в чате поддержки в приложении, а переписка перестаёт
     * числиться ждущей нас.
     */
    private fun replySupport(chat: Long, ticketId: String, text: String) {
        val service = support ?: return sendMessage(chat, "Поддержка в боте не подключена.")
        runCatching { service.reply(ticketId, text) }
            .onSuccess { sendMessage(chat, "✅ Ответ отправлен покупателю · <code>${esc(ticketId)}</code>") }
            .onFailure { e ->
                val reason = (e as? ApiException)?.message ?: "не получилось отправить"
                sendMessage(chat, "❌ ${esc(reason)} · <code>${esc(ticketId)}</code>")
            }
    }

    /** Переписки, которые ждут ответа: с последней репликой и тем, как ответить. */
    private fun sendSupportQueue(chat: Long) {
        val service = support ?: return sendMessage(chat, "Поддержка в боте не подключена.")
        val waiting = service.queue().tickets.filter { it.awaitingReply }
        if (waiting.isEmpty()) return sendMessage(chat, "💬 Все обращения отвечены.")
        waiting.take(SUPPORT_QUEUE_LIMIT).forEach { ticket ->
            // Каждая переписка — отдельным сообщением с номером в тексте:
            // на него можно ответить так же, как на уведомление.
            sendBusinessMessage(chat, buildString {
                appendLine("💬 Ждёт ответа")
                appendLine("От: ${ticket.userName.ifBlank { "Гость" }}")
                appendLine("Переписка: ${ticket.id}")
                appendLine(ticket.lastMessage.take(SUPPORT_PREVIEW))
                appendLine()
                append("↩️ Ответьте на это сообщение, чтобы написать покупателю.")
            })
        }
        if (waiting.size > SUPPORT_QUEUE_LIMIT) {
            sendMessage(chat, "Показаны первые $SUPPORT_QUEUE_LIMIT из ${waiting.size}. Остальные — в панели.")
        }
    }

    private fun sendRefunds(chat: Long) {
        val queue = admin.refundQueue()
        if (queue.refunds.isEmpty()) {
            sendMessage(chat, "Возвращать некому: все отменённые заказы закрыты.", mainKeyboard())
            return
        }
        sendMessage(chat, "<b>Вернуть покупателям: ${tenge(queue.total)}</b> (${queue.refunds.size})")
        queue.refunds.forEach { sendMessage(chat, refundText(it, fresh = false), refundKeyboard(it)) }
    }

    // ── Тексты ───────────────────────────────────────────────

    private fun payoutText(payout: PayoutDto): String = buildString {
        appendLine("<b>${esc(payout.merchant)}</b> — ${tenge(payout.amount)}")
        appendLine("${statusLabel(payout.status)} · ${payout.orders} зак. · ${TIME.format(Instant.parse(payout.paidAt))}")
        appendLine("<code>${esc(payout.destination)}</code> · ${esc(payout.destinationName)}")
        appendLine("КНП <code>$PAYOUT_KNP</code> · назначение: <code>${esc(payoutPurpose(payout.orders, payout.id))}</code>")
        if (payout.batchId.isNotBlank()) appendLine("реестр ${payout.batchId}")
        if (payout.note.isNotBlank()) append(esc(payout.note))
    }.trimEnd()

    /**
     * Возврат глазами человека, который его делает: сколько, кому и по
     * какому платежу. Номер телефона — первым делом: в Kaspi Pay возврат
     * ищут по нему.
     */
    private fun refundText(refund: RefundDto, fresh: Boolean): String = buildString {
        if (fresh) appendLine("🔴 <b>Заказ отменён — нужен возврат</b>") else appendLine("💸 <b>Возврат</b>")
        appendLine()
        appendLine("Сумма: <b>${tenge(refund.amount)}</b>")
        val guest = listOf(refund.guestName, refund.guestPhone).filter { it.isNotBlank() }.joinToString(", ")
        if (guest.isNotBlank()) appendLine("Покупатель: ${esc(guest)}")
        if (refund.guestEmail.isNotBlank()) appendLine("Почта: ${esc(refund.guestEmail)}")
        if (refund.merchant.isNotBlank()) appendLine("Заведение: ${esc(refund.merchant)}")
        appendLine("Заказ: <code>${esc(refund.orderId)}</code>")
        val via = when (refund.provider.name) {
            "IPAY" -> "I-Pay (Kaspi QR)"
            "MANUAL" -> "счёт Kaspi Pay"
            else -> refund.provider.name
        }
        appendLine("Оплата: $via" + if (refund.providerPaymentId.isNotBlank()) ", № <code>${esc(refund.providerPaymentId)}</code>" else "")
        if (refund.cancelledAt.isNotBlank()) appendLine("Отменён: ${TIME.format(Instant.parse(refund.cancelledAt))}")
        if (refund.merchantPayoutId.isNotBlank()) {
            append("⚠️ Заведению по этому заказу уже переведено (${esc(refund.merchantPayoutId)}) — попросите вернуть его долю.")
        }
    }.trimEnd()

    /**
     * Оплаченный заказ — строка за строкой как в списке заказов панели:
     * номер и код, заведение и окно, операция Kaspi с контактами
     * покупателя, кто и когда заказал, статус и сумма.
     */
    private fun paidOrderText(order: AdminOrderDto): String = buildString {
        appendLine("✅ <b>Заказ оплачен</b>")
        appendLine()
        appendLine("<b>${esc(order.id)}</b> · код <code>${esc(order.pickupCode)}</code>")
        appendLine("${esc(order.merchant)} · ${esc(order.city)} · ${esc(order.window)}")
        val kaspiOperation = order.kaspiPaymentId?.takeIf { it.isNotBlank() && it.all(Char::isDigit) }
        val payment = listOfNotNull(
            kaspiOperation?.let { "операция Kaspi <code>$it</code>" },
            order.paidAt?.let { "оплачено ${TIME.format(Instant.parse(it))}" },
            order.customerPhone.takeIf { it.isNotBlank() }?.let(::esc),
            order.customerEmail.takeIf { it.isNotBlank() }?.let(::esc),
        )
        if (payment.isNotEmpty()) appendLine(payment.joinToString(" · "))
        appendLine("${esc(order.customer)} · ${CLOCK.format(Instant.parse(order.createdAt))}")
        append("${order.status.label} · <b>${tenge(order.pricePaid)}</b>")
    }

    /** Реквизиты перевода по заказу — в том порядке, в каком их спрашивает банк. */
    private fun orderPayoutText(payout: OrderPayout): String = buildString {
        val account = payout.account
        appendLine("🏪 <b>Перевести заведению: ${tenge(payout.amount)}</b>")
        when {
            payout.cancelled -> append("Заказ отменён — переводить не нужно.")
            payout.payoutId != null -> append("✅ Уже переведено (${esc(payout.payoutId)}).")
            !account.filled -> append("⚠️ У заведения не заполнены реквизиты — переводить пока некуда.")
            else -> {
                appendLine("КНП: <code>$PAYOUT_KNP</code>")
                appendLine("БИН/ИИН: <code>${esc(account.bin)}</code>")
                appendLine("IBAN: <code>${esc(account.iban)}</code>")
                appendLine("Сумма: <code>${payout.amount}</code>")
                appendLine("Получатель: ${esc(account.name)}")
                appendLine("БИК: <code>${esc(account.bic)}</code> · КБе: <code>${payoutKbe(account.bin)}</code>")
                append("Назначение: <code>${esc(payoutPurpose(1))}</code>")
            }
        }
    }

    private fun orderPayoutKeyboard(payout: OrderPayout): JsonObject? {
        if (payout.cancelled || payout.payoutId != null || !payout.account.filled) return null
        return keyboard(listOf(button("✅ Перевёл заведению", "po:${payout.orderId}")))
    }

    private fun statusLabel(status: PayoutStatus) = when (status) {
        PayoutStatus.PENDING -> "📝 в реестре"
        PayoutStatus.SENT -> "🚚 в банке"
        PayoutStatus.SETTLED -> "✅ в выписке"
        PayoutStatus.RETURNED -> "↩️ вернулся"
    }

    // ── Клавиатуры ───────────────────────────────────────────

    private fun mainKeyboard() = keyboard(
        listOf(button("📊 Сверка", "menu:svod"), button("💸 Возвраты", "menu:refunds")),
        listOf(button("🏪 К выплате", "menu:payouts"), button("🧾 Переводы", "menu:recent")),
    )

    private fun payoutKeyboard(payout: PayoutDto): JsonObject? {
        val registry = payout.batchId.takeIf { it.isNotBlank() }?.let { button("📎 Реестр", "reg:$it") }
        val steps = when (payout.status) {
            PayoutStatus.PENDING -> listOf(button("🚚 Отдал банку", "sent:${payout.id}"), button("↩️ Вернулся", "ret?:${payout.id}"))
            PayoutStatus.SENT -> listOf(button("✅ Есть в выписке", "settled:${payout.id}"), button("↩️ Вернулся", "ret?:${payout.id}"))
            PayoutStatus.SETTLED -> listOf(button("↩️ Вернулся", "ret?:${payout.id}"))
            PayoutStatus.RETURNED -> emptyList()
        }
        val rows = listOfNotNull(steps.takeIf { it.isNotEmpty() }, registry?.let { listOf(it) })
        return if (rows.isEmpty()) null else keyboard(*rows.toTypedArray())
    }

    private fun refundKeyboard(refund: RefundDto) = keyboard(listOf(button("✅ Вернул деньги", "rf?:${refund.paymentId}")))

    private fun keyboard(vararg rows: List<JsonObject>) = buildJsonObject {
        put("inline_keyboard", buildJsonArray {
            rows.forEach { row -> add(JsonArray(row)) }
        })
    }

    private fun button(text: String, data: String) = buildJsonObject {
        put("text", JsonPrimitive(text))
        put("callback_data", JsonPrimitive(data.take(64)))
    }

    // ── Bot API ──────────────────────────────────────────────

    protected open fun sendMessage(chat: Long, text: String, markup: JsonObject? = null) {
        call("sendMessage", buildJsonObject {
            put("chat_id", JsonPrimitive(chat))
            put("text", JsonPrimitive(text.take(MESSAGE_LIMIT)))
            put("parse_mode", JsonPrimitive("HTML"))
            put("disable_web_page_preview", JsonPrimitive(true))
            if (markup != null) put("reply_markup", markup)
        })
    }

    protected open fun editMessage(chat: Long, messageId: Long?, text: String, markup: JsonObject? = null) {
        if (messageId == null) return sendMessage(chat, text, markup)
        call("editMessageText", buildJsonObject {
            put("chat_id", JsonPrimitive(chat))
            put("message_id", JsonPrimitive(messageId))
            put("text", JsonPrimitive(text.take(MESSAGE_LIMIT)))
            put("parse_mode", JsonPrimitive("HTML"))
            if (markup != null) put("reply_markup", markup)
        })
    }

    protected open fun editKeyboard(chat: Long, messageId: Long?, markup: JsonObject?) {
        if (messageId == null) return
        call("editMessageReplyMarkup", buildJsonObject {
            put("chat_id", JsonPrimitive(chat))
            put("message_id", JsonPrimitive(messageId))
            put("reply_markup", markup ?: buildJsonObject { put("inline_keyboard", JsonArray(emptyList())) })
        })
    }

    private fun removeKeyboard(chat: Long, messageId: Long?) = editKeyboard(chat, messageId, null)

    protected open fun answerCallback(callbackId: String, text: String?) {
        call("answerCallbackQuery", buildJsonObject {
            put("callback_query_id", JsonPrimitive(callbackId))
            if (text != null) {
                put("text", JsonPrimitive(text.take(200)))
                put("show_alert", JsonPrimitive(true))
            }
        })
    }

    /**
     * Файл — multipart руками: JDK-клиент его не собирает, а тянуть ради
     * одного вызова HTTP-клиент Ktor на сервер не хочется.
     */
    protected open fun sendDocument(chat: Long, fileName: String, bytes: ByteArray, caption: String) {
        val boundary = "sarqyt-" + UUID.randomUUID()
        val body = ByteArrayOutputStream().apply {
            fun field(name: String, value: String) {
                write("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n".toByteArray())
            }
            field("chat_id", chat.toString())
            field("caption", caption)
            write(
                ("--$boundary\r\nContent-Disposition: form-data; name=\"document\"; filename=\"$fileName\"\r\n" +
                    "Content-Type: text/csv; charset=utf-8\r\n\r\n").toByteArray(),
            )
            write(bytes)
            write("\r\n--$boundary--\r\n".toByteArray())
        }.toByteArray()

        val request = HttpRequest.newBuilder(URI.create("$BASE_URL$token/sendDocument"))
            .header("Content-Type", "multipart/form-data; boundary=$boundary")
            .timeout(Duration.ofSeconds(30))
            .POST(HttpRequest.BodyPublishers.ofByteArray(body))
            .build()
        runCatching { http.send(request, HttpResponse.BodyHandlers.ofString()) }
            .onSuccess { if (it.statusCode() != 200) log.warn("Telegram не принял файл: {}", it.body().take(300)) }
            .onFailure { log.warn("Telegram недоступен (sendDocument): {}", it.toString()) }
    }

    /**
     * Вызов Bot API. Возвращает `result` или `null`, если не вышло.
     *
     * Токен в адресе — так устроен Bot API; поэтому в лог уходит только
     * имя метода, а не URL: лог читают при разборе инцидентов, и токен
     * в нём означал бы бота в чужих руках.
     */
    private fun call(method: String, body: JsonObject, timeout: Duration = Duration.ofSeconds(15)): kotlinx.serialization.json.JsonElement? {
        val request = HttpRequest.newBuilder(URI.create("$BASE_URL$token/$method"))
            .header("Content-Type", "application/json")
            .timeout(timeout)
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build()

        val raw = runCatching { http.send(request, HttpResponse.BodyHandlers.ofString()) }
            .getOrElse {
                log.warn("Telegram недоступен ({}): {}", method, it.javaClass.simpleName)
                return null
            }
        val json = runCatching { JSON.parseToJsonElement(raw.body()).jsonObject }.getOrNull() ?: return null
        if (json["ok"]?.jsonPrimitive?.booleanOrNull == true) return json["result"]

        // «message is not modified» — повторное нажатие той же кнопки,
        // а не ошибка: сообщение уже в нужном виде.
        val description = json["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if ("not modified" !in description) log.warn("Telegram отказал ({}): {}", method, description)
        return null
    }

    companion object {
        private const val BASE_URL = "https://api.telegram.org/bot"
        private const val POLL_TIMEOUT_SECONDS = 25L
        private const val RETRY_DELAY_MS = 5_000L
        private const val RECENT_LIMIT = 10

        /** Сколько заказов долга присылать по /dolg: одно сообщение на заказ. */
        private const val OWED_LIMIT = 20

        /** Предел Telegram на сообщение — 4096 символов. */
        private const val MESSAGE_LIMIT = 4000

        /** Номер переписки поддержки: «SP-» и восемь знаков [com.sarqyt.server.security.randomToken]. */
        private val TICKET_ID = Regex("SP-[A-Z0-9]{8}")

        /** Сколько ждущих переписок присылать по /support: дальше — в панели. */
        private const val SUPPORT_QUEUE_LIMIT = 10

        private const val SUPPORT_PREVIEW = 300

        private val JSON = Json { ignoreUnknownKeys = true }

        private val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm").withZone(KZ_ZONE)

        private val TIME: DateTimeFormatter =
            DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.forLanguageTag("ru")).withZone(KZ_ZONE)

        private val COMMANDS = listOf(
            "svod" to "Сверка: пришло, к выплате, к возврату",
            "refunds" to "Кому вернуть деньги",
            "payouts" to "Кому и сколько перевести",
            "dolg" to "Долг по заказам — отметить перевод поштучно",
            "payall" to "Собрать реестр на всех",
            "recent" to "Последние переводы и их статусы",
            "registry" to "Прислать файл реестра: /registry BT-…",
            "support" to "Обращения в поддержку, которые ждут ответа",
            "otvet" to "Ответить покупателю: /otvet SP-… текст",
        )

        private val HELP = """
            <b>Sarqyt · выплаты, возвраты и поддержка</b>

            /svod — сверка: сколько пришло, сколько отдать заведениям и покупателям
            /refunds — отменённые заказы, по которым надо вернуть деньги
            /payouts — кому и сколько перевести
            /dolg — долг по каждому заказу с кнопкой «Перевёл» (и для давно оплаченных)
            /payall — собрать реестр на всех и получить файл для банка
            /recent — последние переводы: отметить «отдал банку», «есть в выписке», «вернулся»
            /registry BT-… — прислать файл реестра ещё раз
            /support — обращения в поддержку, которые ждут ответа
            /otvet SP-… текст — ответить покупателю

            Чтобы ответить в поддержку, проще всего ответить на моё уведомление об обращении: смахните его влево и напишите текст.

            О новых боксах, оплаченных заказах и возвратах я пишу сам.
            В сообщении об оплате — реквизиты заведения: КНП, БИН/ИИН, IBAN и сумма копируются касанием. Перевели в банке — нажмите «✅ Перевёл заведению», реестр собирать не нужно.
        """.trimIndent()

        /** Тенге с разрядами: «2 100 ₸». Узкий пробел не переносится. */
        internal fun tenge(amount: Int): String =
            "%,d".format(Locale.US, amount).replace(',', ' ') + " ₸"

        /** HTML-разметка Telegram: название заведения приходит от людей. */
        internal fun esc(text: String): String =
            text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    }
}

private const val PAID_EVENT = "paid:"

private data class BusinessAlert(val id: EntityID<Long>, val chat: Long, val event: String, val message: String)

private fun JsonArray?.orEmpty(): List<kotlinx.serialization.json.JsonElement> = this ?: emptyList()
